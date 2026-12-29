package com.example.ui.components.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.example.domain.ecosystem.NotificationPreferences
import com.example.domain.ecosystem.ReaderPreferences
import com.example.domain.ecosystem.StudyNotificationManager
import com.example.ui.components.ScholarGroupedContainer
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.ScholarSpacing

import androidx.compose.material3.*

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
                else if (isAr) "تذكيرات الدراسة" else "Study reminders",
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
            leadingIcon = com.example.ui.components.ReaderIcons.Bell,
            testTag = "notifications_enabled"
        )
    }
}

@Composable
internal fun NightReadingSetting(
    language: AppLanguage, readerPrefs: ReaderPreferences, onUpdateReaderPrefs: (ReaderPreferences) -> Unit
) {
    val isAr = language == AppLanguage.AR
    ScholarGroupedContainer {
            EcoToggleRow(
                title = if (isAr) "القراءة الليلية لملفات PDF" else "PDF Night Reading Mode",
                subtitle = if (isAr) "عكس ألوان الصفحات لراحة العين" else "Invert bright pages for comfortable night reading",
                checked = readerPrefs.pdfNightMode,
                onCheckedChange = { onUpdateReaderPrefs(readerPrefs.copy(pdfNightMode = it)) },
                testTag = "settings_reader_night_mode"
            )
    }
}

@Composable
private fun EcoToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ScholarSpacing.md, vertical = 10.dp)
            .heightIn(min = ScholarSizes.minTouchTarget),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        leadingIcon?.let { com.example.ui.components.DialogBadge(it) }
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
