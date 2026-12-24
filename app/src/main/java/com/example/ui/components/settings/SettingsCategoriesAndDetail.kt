package com.example.ui.components.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.core.StudyStrings
import com.example.data.ai.AiUsageStats
import com.example.data.ai.GeminiModelOption
import com.example.data.backup.BackupFrequency
import com.example.data.backup.BackupSnapshotEntry
import com.example.data.backup.CloudBackupUiState
import com.example.data.backup.ConflictResolutionStrategy
import com.example.data.update.UpdateProcessStage
import com.example.data.update.UpdateUiState
import com.example.domain.pdf.HandwritingToolSettings
import com.example.ui.components.CloudBackupSection
import com.example.ui.components.KnowraHeroSurfaceCard
import com.example.ui.components.ScholarAtelierMonogram
import com.example.ui.components.ScholarBadgeTone
import com.example.ui.components.ScholarGroupedContainer
import com.example.ui.components.ScholarHairlineDivider
import com.example.ui.components.ScholarSectionHeader
import com.example.ui.components.ScholarStatusBadge
import com.example.ui.components.materials.formatLibraryStorageBytes
import com.example.ui.theme.KnowraIceCyan
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.ScholarSpacing
import com.example.ui.theme.studioHairlineBorder

enum class SettingsCategory {
    ACCOUNT,
    APPEARANCE,
    ECOSYSTEM_AND_READER,
    AI_AND_TOOLS,
    DATA_AND_BACKUP,
    UPDATES_AND_ABOUT
}

@Composable
private fun SettingsGroupTitle(
    title: String,
    subtitle: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        ScholarSectionHeader(title = title)
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun SettingsCategoryRailRow(
    icon: ImageVector,
    title: String,
    valueSummary: String,
    selected: Boolean,
    badgeLabel: String? = null,
    badgeTone: ScholarBadgeTone = ScholarBadgeTone.NEUTRAL,
    onClick: () -> Unit,
    testTag: String
) {
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
    val border = if (selected) {
        BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
    } else {
        studioHairlineBorder(0.65f)
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(ScholarRadius.md),
        color = bg,
        border = border,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(ScholarRadius.sm))
                    .background(
                        if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceContainerHigh
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = valueSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!badgeLabel.isNullOrBlank()) {
                ScholarStatusBadge(label = badgeLabel, tone = badgeTone)
            } else {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun SettingsAccountDetailContent(
    strings: StudyStrings,
    language: AppLanguage,
    isSignedIn: Boolean,
    userEmail: String?,
    backupUiState: CloudBackupUiState,
    onOpenAccountClick: () -> Unit,
    onClaimLocalForNewAccount: () -> Unit,
    onDismissAccountSwitchNotice: () -> Unit
) {
    val isAr = language == AppLanguage.AR
    val displayName = backupUiState.userDisplayName.ifBlank {
        userEmail?.substringBefore("@").orEmpty().ifBlank { "Google" }
    }
    val initial = displayName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "G"

    Column(verticalArrangement = Arrangement.spacedBy(ScholarSpacing.md)) {
        SettingsGroupTitle(
            title = if (isAr) "الحساب والهوية السحابية" else "Account & Cloud Identity",
            subtitle = if (isAr) {
                "إدارة حساب Google المرتبط بمساحتك الدراسية والنسخ الاحتياطي"
            } else {
                "Manage the Google account linked to your workspace and cloud backups"
            }
        )

        ScholarGroupedContainer(modifier = Modifier.testTag("settings_account_detail_card")) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenAccountClick)
                    .padding(ScholarSpacing.md)
                    .heightIn(min = ScholarSizes.minTouchTarget)
                    .testTag("settings_account_row"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (isSignedIn) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = initial,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AccountCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isSignedIn) displayName else strings.signInWithGoogle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (isSignedIn) {
                            userEmail ?: backupUiState.userEmail
                        } else {
                            if (isAr) "سجّل الدخول لحماية دراستك وتفعيل الاستعادة السحابية" else "Sign in to protect study data and enable cloud restore"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                ScholarStatusBadge(
                    label = if (isSignedIn) {
                        if (isAr) "متصل" else "Connected"
                    } else {
                        if (isAr) "محلي" else "Local"
                    },
                    tone = if (isSignedIn) ScholarBadgeTone.SUCCESS else ScholarBadgeTone.NEUTRAL
                )
            }

            backupUiState.accountSwitchNotice?.let { notice ->
                ScholarHairlineDivider()
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(ScholarRadius.md),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(ScholarSpacing.md)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (isAr) "تم اكتشاف تبديل حساب Google" else "Different Google Account Detected",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                        Text(
                            text = if (isAr) {
                                "توجد بيانات محلية من حساب سابق على هذا الجهاز. أوقفنا النسخ التلقائي لحمايتها حتى تربطها بالحساب (${notice.newAccountEmail}) أو تستعيد نسخته."
                            } else {
                                "Local data on this device belonged to a previous account. Auto-backup is paused until you claim local data for ${notice.newAccountEmail} or restore its Drive backup."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onClaimLocalForNewAccount,
                                shape = RoundedCornerShape(ScholarRadius.md),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = ScholarSizes.minTouchTarget)
                                    .testTag("settings_claim_local_data_button")
                            ) {
                                Text(
                                    text = if (isAr) "ربط البيانات المحلية" else "Keep & Claim Local",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            TextButton(
                                onClick = onDismissAccountSwitchNotice,
                                modifier = Modifier.heightIn(min = ScholarSizes.minTouchTarget)
                            ) {
                                Text(if (isAr) "لاحقاً" else "Later")
                            }
                        }
                    }
                }
            }

            ScholarHairlineDivider()

            Box(modifier = Modifier.padding(ScholarSpacing.md)) {
                FilledTonalButton(
                    onClick = onOpenAccountClick,
                    shape = RoundedCornerShape(ScholarRadius.md),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = ScholarSizes.minTouchTarget)
                        .testTag("settings_manage_account_button")
                ) {
                    Text(
                        text = if (isSignedIn) strings.settingsManageAccount else strings.signInWithGoogle,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
fun SettingsAppearanceAndLanguageCard(
    language: AppLanguage,
    isDarkTheme: Boolean,
    keepScreenOn: Boolean,
    onToggleTheme: () -> Unit,
    onToggleLanguage: () -> Unit,
    onToggleKeepScreenOn: () -> Unit
) {
    val isAr = language == AppLanguage.AR

    Column(verticalArrangement = Arrangement.spacedBy(ScholarSpacing.md)) {
        SettingsGroupTitle(
            title = if (isAr) "المظهر واللغة والعرض" else "Appearance, Language & Display",
            subtitle = if (isAr) "خصص السمة واللغة وبقاء الشاشة مضاءة أثناء المذاكرة" else "Customize theme, language direction, and reading wake lock"
        )

        ScholarGroupedContainer {
            SettingsActionRow(
                icon = if (isDarkTheme) Icons.Rounded.DarkMode else Icons.Rounded.LightMode,
                title = if (isAr) "المظهر" else "Theme Mode",
                subtitle = if (isDarkTheme) {
                    if (isAr) "الوضع الداكن" else "Dark Mode"
                } else {
                    if (isAr) "الوضع الفاتح" else "Light Mode"
                },
                badgeText = if (isDarkTheme) {
                    if (isAr) "داكن" else "Dark"
                } else {
                    if (isAr) "فاتح" else "Light"
                },
                onClick = onToggleTheme,
                testTag = "settings_toggle_theme"
            )
            ScholarHairlineDivider()
            SettingsActionRow(
                icon = Icons.Rounded.Translate,
                title = if (isAr) "لغة التطبيق والاتجاه" else "Language & Layout",
                subtitle = if (isAr) "العربية (من اليمين لليسار RTL)" else "English (Left-to-Right LTR)",
                badgeText = if (isAr) "العربية" else "English",
                onClick = onToggleLanguage,
                testTag = "settings_toggle_language"
            )
            ScholarHairlineDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleKeepScreenOn)
                    .padding(horizontal = ScholarSpacing.md, vertical = 12.dp)
                    .heightIn(min = ScholarSizes.minTouchTarget),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(ScholarRadius.sm))
                        .background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PhoneAndroid,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isAr) "إبقاء الشاشة مضاءة" else "Keep Screen Awake",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (isAr) "تمنع انطفاء الشاشة أثناء القراءة أو المذاكرة" else "Prevent screen timeout during study sessions",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = keepScreenOn,
                    onCheckedChange = { onToggleKeepScreenOn() },
                    modifier = Modifier.testTag("settings_keep_screen_on_switch")
                )
            }
        }
    }
}

@Composable
fun SettingsAiAndStudyToolsContent(
    strings: StudyStrings,
    language: AppLanguage,
    selectedModel: GeminiModelOption,
    hasCustomApiKey: Boolean,
    aiUsageStats: AiUsageStats,
    handwritingSettings: HandwritingToolSettings,
    onOpenAiEngineClick: () -> Unit,
    onOpenHandwritingClick: () -> Unit,
    showInlineHandwritingSettings: Boolean = false,
    onUpdateHandwritingSettings: (HandwritingToolSettings) -> Unit = {}
) {
    val isAr = language == AppLanguage.AR

    Column(verticalArrangement = Arrangement.spacedBy(ScholarSpacing.md)) {
        SettingsGroupTitle(
            title = if (isAr) "الذكاء الاصطناعي وأدوات الدراسة" else "AI Engine & Study Tools",
            subtitle = if (isAr) "إدارة النماذج والمفاتيح وإعدادات القلم والسبورة" else "Manage AI models, provider keys, usage telemetry, and stylus input"
        )

        ScholarGroupedContainer {
            SettingsActionRow(
                icon = Icons.Rounded.AutoAwesome,
                title = strings.aiEngineTitle,
                subtitle = buildString {
                    append(selectedModel.displayName)
                    if (hasCustomApiKey) append(if (isAr) " • مفتاح مخصص" else " • Custom Key")
                    if (aiUsageStats.totalRequests > 0L) {
                        append(" • ${aiUsageStats.totalRequests} ").append(if (isAr) "طلب" else "req")
                    }
                },
                badgeText = selectedModel.provider.shortBadge,
                badgeTone = if (hasCustomApiKey) ScholarBadgeTone.SUCCESS else ScholarBadgeTone.PRIMARY,
                onClick = onOpenAiEngineClick,
                testTag = "settings_manage_gemini_button"
            )
            if (!showInlineHandwritingSettings) {
                ScholarHairlineDivider()
                SettingsActionRow(
                    icon = Icons.Rounded.Draw,
                    title = if (isAr) "إعدادات القلم والكتابة اليدوية" else "Handwriting & Stylus",
                    subtitle = buildString {
                        append(
                            if (handwritingSettings.palmRejectionStylusOnly) {
                                if (isAr) "الكتابة بالقلم فقط مفعّلة" else "Stylus-only palm rejection on"
                            } else {
                                if (isAr) "الكتابة باللمس والقلم" else "Touch + stylus drawing"
                            }
                        )
                        if (handwritingSettings.enableCanvasStylusDoubleTap) {
                            append(if (isAr) " • نقر مزدوج" else " • Double-tap")
                        }
                    },
                    badgeText = if (isAr) "معايرة" else "Configure",
                    onClick = onOpenHandwritingClick,
                    testTag = "settings_open_handwriting_stylus_button"
                )
            }
        }

        if (showInlineHandwritingSettings) {
            ScholarGroupedContainer(
                modifier = Modifier.testTag("settings_inline_handwriting_card")
            ) {
                com.example.ui.components.HandwritingToolSettingsContent(
                    settings = handwritingSettings,
                    language = language,
                    onUpdateSettings = onUpdateHandwritingSettings,
                    embedded = true
                )
            }
        }
    }
}

@Composable
fun SettingsDataAndBackupContent(
    strings: StudyStrings,
    language: AppLanguage,
    subjectCount: Int,
    totalActiveDocsCount: Int,
    trashedDocsCount: Int,
    totalStorageBytes: Long,
    backupUiState: CloudBackupUiState,
    onOpenAccountClick: () -> Unit,
    onConnectGoogleDrive: () -> Unit,
    onDisconnectGoogleDrive: () -> Unit,
    onBackupNow: () -> Unit,
    onRefreshBackupHistory: () -> Unit,
    onRestoreSnapshot: (BackupSnapshotEntry, ConflictResolutionStrategy) -> Unit,
    onSetAutoBackupEnabled: (Boolean) -> Unit,
    onSetWifiOnly: (Boolean) -> Unit,
    onSetBackupFrequency: (BackupFrequency) -> Unit,
    onClaimLocalForNewAccount: () -> Unit,
    onDismissAccountSwitchNotice: () -> Unit,
    onDisconnectOneDrive: () -> Unit
) {
    val isAr = language == AppLanguage.AR
    val storageFormatted = remember(totalStorageBytes, isAr) {
        formatLibraryStorageBytes(totalStorageBytes, isAr)
    }

    Column(verticalArrangement = Arrangement.spacedBy(ScholarSpacing.md)) {
        SettingsGroupTitle(
            title = if (isAr) "البيانات والتخزين والنسخ الاحتياطي" else "Data, Storage & Cloud Backup",
            subtitle = if (isAr) "استعراض المساحة المحلية وإدارة النسخ الاحتياطي عبر Google Drive" else "Inspect real local storage usage and manage Google Drive backup & restore"
        )

        ScholarGroupedContainer(modifier = Modifier.testTag("settings_local_storage_card")) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(ScholarSpacing.md),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(ScholarRadius.sm))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Storage,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isAr) "مساحة المكتبة المحلية" else "Local Library Storage",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (isAr) {
                            "$totalActiveDocsCount مستند في $subjectCount مادة • $trashedDocsCount في السلة"
                        } else {
                            "$totalActiveDocsCount active doc(s) across $subjectCount subject(s) • $trashedDocsCount in Trash"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                ScholarStatusBadge(
                    label = storageFormatted,
                    tone = ScholarBadgeTone.PRIMARY
                )
            }
        }

        CloudBackupSection(
            strings = strings,
            language = language,
            backupUiState = backupUiState,
            onOpenAccountClick = onOpenAccountClick,
            onConnectGoogleDrive = onConnectGoogleDrive,
            onDisconnectGoogleDrive = onDisconnectGoogleDrive,
            onBackupNow = onBackupNow,
            onRefreshBackupHistory = onRefreshBackupHistory,
            onRestoreSnapshot = onRestoreSnapshot,
            onSetAutoBackupEnabled = onSetAutoBackupEnabled,
            onSetWifiOnly = onSetWifiOnly,
            onSetBackupFrequency = onSetBackupFrequency,
            onClaimLocalForNewAccount = onClaimLocalForNewAccount,
            onDismissAccountSwitchNotice = onDismissAccountSwitchNotice,
            onDisconnectOneDrive = onDisconnectOneDrive,
            showAccountCard = false
        )
    }
}

@Composable
fun SettingsUpdatesAndAboutContent(
    strings: StudyStrings,
    language: AppLanguage,
    updateUiState: UpdateUiState,
    onCheckForUpdatesClick: () -> Unit,
    onOpenUpdateDialogClick: () -> Unit,
    onOpenConfigureEndpoint: () -> Unit
) {
    val isAr = language == AppLanguage.AR

    Column(verticalArrangement = Arrangement.spacedBy(ScholarSpacing.md)) {
        SettingsGroupTitle(
            title = if (isAr) "التحديثات وحول التطبيق" else "Updates & About",
            subtitle = if (isAr) "الإصدار المثبت والتحقق من التحديثات ومعلومات التطبيق" else "Installed build details, verified APK updates, and app info"
        )

        ScholarGroupedContainer(modifier = Modifier.testTag("settings_app_updates_card")) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        enabled = updateUiState.stage != UpdateProcessStage.CHECKING,
                        onClick = onCheckForUpdatesClick
                    )
                    .padding(horizontal = ScholarSpacing.md, vertical = 14.dp)
                    .heightIn(min = ScholarSizes.minTouchTarget)
                    .testTag("settings_check_updates_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(ScholarRadius.sm))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SystemUpdate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isAr) "تحديثات KNOWRA" else "KNOWRA App Updates",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    val subtitleText = when {
                        updateUiState.stage == UpdateProcessStage.CHECKING ->
                            if (isAr) "جارٍ التحقق من وجود تحديثات..." else "Checking for updates..."
                        updateUiState.availableManifest != null ->
                            if (isAr) {
                                "يتوفر الإصدار الجديد v${updateUiState.availableManifest.versionName}"
                            } else {
                                "New update available: v${updateUiState.availableManifest.versionName}"
                            }
                        updateUiState.stage == UpdateProcessStage.UP_TO_DATE ->
                            if (isAr) {
                                "أنت على أحدث إصدار (v${updateUiState.installedVersionName})"
                            } else {
                                "You are up to date (v${updateUiState.installedVersionName})"
                            }
                        !updateUiState.errorMessage.isNullOrBlank() -> updateUiState.errorMessage
                        else -> if (isAr) {
                            "الإصدار المثبت: v${updateUiState.installedVersionName} (${updateUiState.installedVersionCode})"
                        } else {
                            "Installed: v${updateUiState.installedVersionName} (${updateUiState.installedVersionCode})"
                        }
                    }
                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (updateUiState.availableManifest != null) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }

                if (updateUiState.stage == UpdateProcessStage.CHECKING) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    ScholarStatusBadge(
                        label = if (updateUiState.availableManifest != null) {
                            if (isAr) "متاح" else "Available"
                        } else {
                            "v${updateUiState.installedVersionName}"
                        },
                        tone = if (updateUiState.availableManifest != null) {
                            ScholarBadgeTone.PRIMARY
                        } else {
                            ScholarBadgeTone.NEUTRAL
                        }
                    )
                }
            }

            ScholarHairlineDivider()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ScholarSpacing.md, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onCheckForUpdatesClick,
                    enabled = updateUiState.stage != UpdateProcessStage.CHECKING,
                    shape = RoundedCornerShape(ScholarRadius.md),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = ScholarSizes.minTouchTarget)
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isAr) "فحص الآن" else "Check Now", maxLines = 1)
                }

                OutlinedButton(
                    onClick = onOpenConfigureEndpoint,
                    shape = RoundedCornerShape(ScholarRadius.md),
                    modifier = Modifier
                        .heightIn(min = ScholarSizes.minTouchTarget)
                        .testTag("settings_configure_update_endpoint_button")
                ) {
                    Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (isAr) "الرابط" else "Endpoint", maxLines = 1)
                }
            }

            if (updateUiState.availableManifest != null) {
                ScholarHairlineDivider()
                Box(modifier = Modifier.padding(horizontal = ScholarSpacing.md, vertical = 10.dp)) {
                    Button(
                        onClick = onOpenUpdateDialogClick,
                        shape = RoundedCornerShape(ScholarRadius.md),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = ScholarSizes.minTouchTarget)
                            .testTag("settings_open_update_dialog_button")
                    ) {
                        Text(
                            text = if (isAr) "عرض تفاصيل التحديث والتثبيت" else "View Update & Install",
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        KnowraHeroSurfaceCard(contentPadding = ScholarSpacing.md) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                ScholarAtelierMonogram(size = 48.dp)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = strings.appTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = "v${updateUiState.installedVersionName} • ${if (isAr) "منصة المعرفة الذكية" else "Smart Knowledge Platform"}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = KnowraIceCyan
                    )
                    Text(
                        text = if (isAr) {
                            "ملفاتك الدراسية محفوظة محلياً بجودتها الأصلية مع دعم النسخ السحابي الموثّق."
                        } else {
                            "Study files stay local at native quality with verified cloud backup."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }
            }
        }
    }
}

@Composable
fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    badgeText: String? = null,
    badgeTone: ScholarBadgeTone = ScholarBadgeTone.NEUTRAL,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = ScholarSpacing.md, vertical = 12.dp)
            .heightIn(min = ScholarSizes.minTouchTarget)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(ScholarRadius.sm))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (!badgeText.isNullOrBlank()) {
            ScholarStatusBadge(label = badgeText, tone = badgeTone)
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
