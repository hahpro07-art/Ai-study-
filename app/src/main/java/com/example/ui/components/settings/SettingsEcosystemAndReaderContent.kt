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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsEcosystemAndReaderContent(
    language: AppLanguage,
    notificationPrefs: NotificationPreferences,
    readerPrefs: ReaderPreferences,
    onUpdateNotificationPrefs: (NotificationPreferences) -> Unit,
    onUpdateReaderPrefs: (ReaderPreferences) -> Unit,
    onRequestNotificationPermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isAr = language == AppLanguage.AR
    val hasPermission = remember(context, notificationPrefs) {
        StudyNotificationManager.hasNotificationPermission(context)
    }
    var showAddExamDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(ScholarSpacing.md)
    ) {
        // 1. Notifications & Permission
        ScholarSectionHeader(
            title = if (isAr) "الإشعارات الذكية والنظام" else "Smart Notifications & System"
        )
        ScholarGroupedContainer(modifier = Modifier.testTag("settings_notifications_card")) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(ScholarSpacing.md),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = if (hasPermission) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsOff,
                    contentDescription = null,
                    tint = if (hasPermission) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isAr) "حالة إذن الإشعارات" else "Notification Permission",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (hasPermission) {
                            if (isAr) "مفعّلة وجاهزة للتنبيهات" else "Allowed for reminders and playback controls"
                        } else {
                            if (isAr) "غير مفعّلة — اضغط للسماح بالتنبيهات" else "Disabled — grant permission to receive reminders"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (!hasPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    FilledTonalButton(
                        onClick = onRequestNotificationPermission,
                        modifier = Modifier
                            .heightIn(min = ScholarSizes.minTouchTarget)
                            .testTag("settings_request_notif_permission_button")
                    ) {
                        Text(if (isAr) "سماح" else "Allow")
                    }
                } else {
                    ScholarStatusBadge(
                        label = if (hasPermission) (if (isAr) "مفعّل" else "On") else (if (isAr) "مغلق" else "Off"),
                        tone = if (hasPermission) ScholarBadgeTone.SUCCESS else ScholarBadgeTone.NEUTRAL
                    )
                }
            }

            ScholarHairlineDivider()
            EcoToggleRow(
                title = if (isAr) "تذكيرات البطاقات (SM-2)" else "Flashcard Reminders (SM-2)",
                subtitle = if (isAr) "البطاقات المستحقة والمتأخرة" else "Due & overdue cards",
                checked = notificationPrefs.flashcardRemindersEnabled,
                onCheckedChange = { onUpdateNotificationPrefs(notificationPrefs.copy(flashcardRemindersEnabled = it)) },
                testTag = "settings_notif_flashcards"
            )
            ScholarHairlineDivider()
            EcoToggleRow(
                title = if (isAr) "تذكيرات جلسات المذاكرة" else "Study Session Reminders",
                subtitle = if (isAr) "مواعيد المذاكرة واستئناف الجلسة" else "Scheduled reminders & unfinished sessions",
                checked = notificationPrefs.studySessionRemindersEnabled,
                onCheckedChange = { onUpdateNotificationPrefs(notificationPrefs.copy(studySessionRemindersEnabled = it)) },
                testTag = "settings_notif_sessions"
            )
            ScholarHairlineDivider()
            EcoToggleRow(
                title = if (isAr) "تنبيهات الاختبارات" else "Exam Reminders",
                subtitle = if (isAr) "الاختبارات القادمة ومواعيدها" else "Upcoming scheduled exams",
                checked = notificationPrefs.examRemindersEnabled,
                onCheckedChange = { onUpdateNotificationPrefs(notificationPrefs.copy(examRemindersEnabled = it)) },
                testTag = "settings_notif_exams"
            )
            ScholarHairlineDivider()
            EcoToggleRow(
                title = if (isAr) "إشعارات معالجة الذكاء الاصطناعي" else "AI Processing Alerts",
                subtitle = if (isAr) "اكتمال المهام الطويلة وإعادة المحاولة" else "Progress, completion & retry actions",
                checked = notificationPrefs.aiProcessingNotificationsEnabled,
                onCheckedChange = { onUpdateNotificationPrefs(notificationPrefs.copy(aiProcessingNotificationsEnabled = it)) },
                testTag = "settings_notif_ai"
            )
            ScholarHairlineDivider()
            EcoToggleRow(
                title = if (isAr) "عناصر تحكم الأستاذ الذكي" else "AI Professor Playback Notification",
                subtitle = if (isAr) "إيقاف مؤقت / متابعة / إنهاء من شريط الإشعارات" else "Pause, resume & stop controls in background",
                checked = notificationPrefs.professorPlaybackNotificationsEnabled,
                onCheckedChange = { onUpdateNotificationPrefs(notificationPrefs.copy(professorPlaybackNotificationsEnabled = it)) },
                testTag = "settings_notif_professor"
            )
            ScholarHairlineDivider()
            EcoToggleRow(
                title = if (isAr) "الملخص اليومي" else "Daily Progress Summary",
                subtitle = if (isAr) "ملخص البطاقات والمواضيع في نهاية اليوم" else "Daily recap of reviews & weak topics",
                checked = notificationPrefs.dailySummaryEnabled,
                onCheckedChange = { onUpdateNotificationPrefs(notificationPrefs.copy(dailySummaryEnabled = it)) },
                testTag = "settings_notif_summary"
            )
            ScholarHairlineDivider()
            EcoToggleRow(
                title = if (isAr) "ساعات الهدوء" else "Quiet Hours",
                subtitle = if (isAr) "من ${notificationPrefs.quietHoursStartHour}:00 إلى ${notificationPrefs.quietHoursEndHour}:00"
                else "Silence alerts ${notificationPrefs.quietHoursStartHour}:00 – ${notificationPrefs.quietHoursEndHour}:00",
                checked = notificationPrefs.quietHoursEnabled,
                onCheckedChange = { onUpdateNotificationPrefs(notificationPrefs.copy(quietHoursEnabled = it)) },
                testTag = "settings_notif_quiet_hours"
            )
            if (notificationPrefs.quietHoursEnabled) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = ScholarSpacing.md, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    HourStepper(
                        label = if (isAr) "البداية" else "Start",
                        hour = notificationPrefs.quietHoursStartHour,
                        isAr = isAr,
                        onChange = { onUpdateNotificationPrefs(notificationPrefs.copy(quietHoursStartHour = it)) },
                        modifier = Modifier.weight(1f)
                    )
                    HourStepper(
                        label = if (isAr) "النهاية" else "End",
                        hour = notificationPrefs.quietHoursEndHour,
                        isAr = isAr,
                        onChange = { onUpdateNotificationPrefs(notificationPrefs.copy(quietHoursEndHour = it)) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            ScholarHairlineDivider()
            Column(modifier = Modifier.padding(ScholarSpacing.md), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = if (isAr) "تكرار التذكير" else "Reminder Frequency",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ReminderFrequency.entries.forEach { freq ->
                        FilterChip(
                            selected = notificationPrefs.reminderFrequency == freq,
                            onClick = { onUpdateNotificationPrefs(notificationPrefs.copy(reminderFrequency = freq)) },
                            label = { Text(if (isAr) freq.labelAr else freq.labelEn) },
                            modifier = Modifier.heightIn(min = ScholarSizes.minTouchTarget)
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    HourStepper(
                        label = if (isAr) "وقت المذاكرة" else "Study Hour",
                        hour = notificationPrefs.studyReminderHour,
                        isAr = isAr,
                        onChange = { onUpdateNotificationPrefs(notificationPrefs.copy(studyReminderHour = it)) },
                        modifier = Modifier.weight(1f)
                    )
                    HourStepper(
                        label = if (isAr) "وقت الملخص" else "Summary Hour",
                        hour = notificationPrefs.dailySummaryHour,
                        isAr = isAr,
                        onChange = { onUpdateNotificationPrefs(notificationPrefs.copy(dailySummaryHour = it)) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 2. Exam Reminders Schedule
        ScholarSectionHeader(
            title = if (isAr) "جدول تذكيرات الاختبارات" else "Exam Schedule Reminders"
        )
        ScholarGroupedContainer(modifier = Modifier.testTag("settings_exam_reminders_card")) {
            val fmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }
            if (notificationPrefs.examReminders.isEmpty()) {
                Text(
                    text = if (isAr) "لا توجد اختبارات مجدولة بعد." else "No exam reminders scheduled yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(ScholarSpacing.md)
                )
            } else {
                notificationPrefs.examReminders.forEachIndexed { idx, exam ->
                    if (idx > 0) ScholarHairlineDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = ScholarSpacing.md, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(exam.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = listOfNotNull(
                                    exam.subjectName.takeIf { it.isNotBlank() },
                                    fmt.format(Date(exam.examEpochMillis))
                                ).joinToString(" • "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = {
                                val next = notificationPrefs.examReminders.filterNot { it.id == exam.id }
                                onUpdateNotificationPrefs(notificationPrefs.copy(examReminders = next))
                            },
                            modifier = Modifier.size(ScholarSizes.minTouchTarget)
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = if (isAr) "حذف" else "Delete")
                        }
                    }
                }
            }
            ScholarHairlineDivider()
            OutlinedButton(
                onClick = { showAddExamDialog = true },
                shape = RoundedCornerShape(ScholarRadius.md),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(ScholarSpacing.md)
                    .heightIn(min = ScholarSizes.minTouchTarget)
                    .testTag("settings_add_exam_reminder_button")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (isAr) "إضافة تذكير اختبار" else "Add Exam Reminder")
            }
        }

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
            ScholarHairlineDivider()
            EcoToggleRow(
                title = if (isAr) "تشغيل الأستاذ الذكي في الخلفية" else "AI Professor Background Playback",
                subtitle = if (isAr) "إظهار عناصر تحكم MediaSession عند الخروج" else "Show MediaSession playback controls outside the app",
                checked = readerPrefs.professorBackgroundPlaybackEnabled,
                onCheckedChange = { onUpdateReaderPrefs(readerPrefs.copy(professorBackgroundPlaybackEnabled = it)) },
                testTag = "settings_reader_bg_playback"
            )
        }

        // 4. Home Screen Widgets Picker & Quick Settings Tile Guide
        ScholarSectionHeader(
            title = if (isAr) "أدوات الشاشة الرئيسية والبلاطات السريعة" else "Home Screen Widgets & Quick Tiles"
        )
        ScholarGroupedContainer(modifier = Modifier.testTag("settings_widgets_card")) {
            StudyWidgetType.entries.forEachIndexed { idx, type ->
                if (idx > 0) ScholarHairlineDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = ScholarSpacing.md, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.Widgets, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isAr) type.labelAr else type.labelEn,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (isAr) type.descAr else type.descEn,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            val ok = StudyWidgetUpdater.requestPinWidget(context, type)
                            if (!ok) {
                                Toast.makeText(
                                    context,
                                    if (isAr) "أضف الأداة يدوياً من الضغط المطوّل على الشاشة الرئيسية"
                                    else "Long-press your home screen and open Widgets to add it",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        },
                        modifier = Modifier
                            .heightIn(min = ScholarSizes.minTouchTarget)
                            .testTag("settings_pin_widget_${type.name.lowercase()}")
                    ) {
                        Icon(Icons.Rounded.PushPin, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isAr) "إضافة" else "Add")
                    }
                }
            }
            ScholarHairlineDivider()
            Text(
                text = if (isAr) {
                    "بلاطات الإعدادات السريعة: اسحب شريط الإشعارات ثم اضغط تعديل لإضافة «Study Session» أو «AI Solver»."
                } else {
                    "Quick Settings Tiles: pull down Quick Settings, tap Edit, and add \"Study Session\" or \"AI Solver\"."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(ScholarSpacing.md)
            )
        }
    }

    if (showAddExamDialog) {
        var title by remember { mutableStateOf("") }
        var subject by remember { mutableStateOf("") }
        var daysAhead by remember { mutableIntStateOf(3) }
        AlertDialog(
            onDismissRequest = { showAddExamDialog = false },
            title = { Text(if (isAr) "تذكير اختبار جديد" else "New Exam Reminder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text(if (isAr) "عنوان الاختبار" else "Exam title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = subject,
                        onValueChange = { subject = it },
                        label = { Text(if (isAr) "المادة (اختياري)" else "Subject (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text(if (isAr) "بعد كم يوم؟" else "Days from now")
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { daysAhead = (daysAhead - 1).coerceAtLeast(1) },
                                modifier = Modifier.size(ScholarSizes.minTouchTarget)
                            ) { Icon(Icons.Rounded.Remove, contentDescription = "-") }
                            Text("$daysAhead", fontWeight = FontWeight.Bold)
                            IconButton(
                                onClick = { daysAhead = (daysAhead + 1).coerceAtMost(90) },
                                modifier = Modifier.size(ScholarSizes.minTouchTarget)
                            ) { Icon(Icons.Rounded.Add, contentDescription = "+") }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val cleanTitle = title.trim()
                        if (cleanTitle.isNotEmpty()) {
                            val newItem = ExamReminderItem(
                                id = UUID.randomUUID().toString(),
                                title = cleanTitle,
                                subjectName = subject.trim(),
                                examEpochMillis = System.currentTimeMillis() + daysAhead * 86_400_000L,
                                remindHoursBefore = 24,
                                enabled = true
                            )
                            onUpdateNotificationPrefs(
                                notificationPrefs.copy(
                                    examReminders = (notificationPrefs.examReminders + newItem).sortedBy { it.examEpochMillis }
                                )
                            )
                            showAddExamDialog = false
                        }
                    },
                    modifier = Modifier.heightIn(min = ScholarSizes.minTouchTarget)
                ) { Text(if (isAr) "حفظ" else "Save") }
            },
            dismissButton = {
                TextButton(
                    onClick = { showAddExamDialog = false },
                    modifier = Modifier.heightIn(min = ScholarSizes.minTouchTarget)
                ) { Text(if (isAr) "إلغاء" else "Cancel") }
            }
        )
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

@Composable
private fun HourStepper(
    label: String,
    hour: Int,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    isAr: Boolean = true
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = { onChange((hour + 23) % 24) },
                modifier = Modifier.size(ScholarSizes.minTouchTarget)
            ) { Icon(Icons.Rounded.Remove, contentDescription = if (isAr) "إنقاص الساعة" else "Decrease hour") }
            Text(
                text = String.format(Locale.US, "%02d:00", hour),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
            IconButton(
                onClick = { onChange((hour + 1) % 24) },
                modifier = Modifier.size(ScholarSizes.minTouchTarget)
            ) { Icon(Icons.Rounded.Add, contentDescription = if (isAr) "زيادة الساعة" else "Increase hour") }
        }
    }
}
