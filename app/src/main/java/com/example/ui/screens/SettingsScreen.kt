package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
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
import com.example.ui.components.ConfigureUpdateEndpointDialog
import com.example.ui.components.HandwritingToolSettingsDialog
import com.example.ui.components.ScholarBadgeTone
import com.example.ui.components.ScholarGroupedContainer
import com.example.ui.components.ScholarHairlineDivider
import com.example.ui.components.ScholarInlineMetricItem
import com.example.ui.components.ScholarScreenHeader
import com.example.ui.components.ScholarSectionHeader
import com.example.ui.components.ScholarSettingsRow
import com.example.ui.components.ScholarStatusBadge
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.ScholarSpacing
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    strings: StudyStrings,
    language: AppLanguage,
    isDarkTheme: Boolean,
    keepScreenOn: Boolean = false,
    handwritingSettings: HandwritingToolSettings = HandwritingToolSettings(),
    isSignedIn: Boolean,
    userEmail: String?,
    selectedModel: GeminiModelOption,
    hasCustomApiKey: Boolean,
    aiUsageStats: AiUsageStats,
    subjectCount: Int,
    dueFlashcardsCount: Int,
    solvedHomeworkCount: Int,
    onOpenAccountClick: () -> Unit,
    onOpenAiEngineClick: () -> Unit,
    onToggleTheme: () -> Unit,
    onToggleLanguage: () -> Unit,
    onToggleKeepScreenOn: () -> Unit = {},
    onUpdateHandwritingSettings: (HandwritingToolSettings) -> Unit = {},
    backupUiState: CloudBackupUiState = CloudBackupUiState(
        isSignedIn = isSignedIn,
        userEmail = userEmail.orEmpty()
    ),
    onConnectGoogleDrive: () -> Unit = {},
    onDisconnectGoogleDrive: () -> Unit = {},
    onBackupNow: () -> Unit = {},
    onRefreshBackupHistory: () -> Unit = {},
    onRestoreSnapshot: (BackupSnapshotEntry, ConflictResolutionStrategy) -> Unit = { _, _ -> },
    onSetAutoBackupEnabled: (Boolean) -> Unit = {},
    onSetWifiOnly: (Boolean) -> Unit = {},
    onSetBackupFrequency: (BackupFrequency) -> Unit = {},
    onClaimLocalForNewAccount: () -> Unit = {},
    onDismissAccountSwitchNotice: () -> Unit = {},
    onDisconnectOneDrive: () -> Unit = {},
    updateUiState: UpdateUiState = UpdateUiState(),
    onCheckForUpdatesClick: () -> Unit = {},
    onOpenUpdateDialogClick: () -> Unit = {},
    onSaveCustomUpdateEndpoint: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    var showHandwritingDialog by remember { mutableStateOf(false) }
    var showConfigureEndpointDialog by remember { mutableStateOf(false) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            contentPadding = PaddingValues(horizontal = ScholarSpacing.md, vertical = ScholarSpacing.md),
            verticalArrangement = Arrangement.spacedBy(ScholarSpacing.lg),
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = ScholarSizes.maxReadableWidth)
        ) {
            // Editorial Header
            item {
                ScholarScreenHeader(
                    eyebrow = if (isAr) "التفضيلات" else "PREFERENCES",
                    title = strings.navSettings,
                    subtitle = if (isAr) "تخصيص المظهر، محرك الذكاء الاصطناعي، القلم والنسخ الاحتياطي"
                    else "Appearance, AI engine, stylus calibration, and cloud backup"
                )
            }

            // 1. Account & Workspace Summary (Clean Grouped Sheet)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(ScholarSpacing.xs)) {
                    ScholarSectionHeader(
                        title = if (isAr) "الحساب ومساحة العمل" else "Account & Workspace",
                        icon = Icons.Rounded.AccountCircle
                    )
                    ScholarGroupedContainer {
                        ScholarSettingsRow(
                            icon = if (isSignedIn) Icons.Rounded.CloudDone else Icons.Rounded.AccountCircle,
                            title = if (isSignedIn) {
                                userEmail?.takeIf { it.isNotBlank() } ?: if (isAr) "حساب Google متصل" else "Google Account Connected"
                            } else {
                                strings.signInWithGoogle
                            },
                            subtitle = if (isSignedIn) {
                                if (isAr) "إدارة الجلسة والمزامنة السحابية" else "Manage account session and cloud sync"
                            } else {
                                if (isAr) "سجّل الدخول لمزامنة المواد والنسخ الاحتياطي" else "Sign in to sync subjects and cloud backups"
                            },
                            iconTint = if (isSignedIn) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                            onClick = onOpenAccountClick,
                            modifier = Modifier.testTag("settings_account_row"),
                            trailing = {
                                ScholarStatusBadge(
                                    label = if (isSignedIn) {
                                        if (isAr) "متصل" else "Signed In"
                                    } else {
                                        if (isAr) "محلي" else "Local"
                                    },
                                    tone = if (isSignedIn) ScholarBadgeTone.SUCCESS else ScholarBadgeTone.NEUTRAL
                                )
                            }
                        )
                        ScholarHairlineDivider(horizontalInset = ScholarSpacing.md)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = ScholarSpacing.md, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ScholarInlineMetricItem(
                                value = "$subjectCount",
                                label = strings.subjects,
                                modifier = Modifier.weight(1f)
                            )
                            ScholarInlineMetricItem(
                                value = "$dueFlashcardsCount",
                                label = if (isAr) "بطاقات مستحقة" else "Cards Due",
                                valueColor = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.weight(1f)
                            )
                            ScholarInlineMetricItem(
                                value = "$solvedHomeworkCount",
                                label = if (isAr) "واجبات محلولة" else "Solved Tasks",
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // 2. Appearance, Language & Display
            item {
                Column(verticalArrangement = Arrangement.spacedBy(ScholarSpacing.xs)) {
                    ScholarSectionHeader(
                        title = strings.settingsAppearanceSection,
                        icon = Icons.Rounded.Palette
                    )
                    ScholarGroupedContainer {
                        ScholarSettingsRow(
                            icon = if (isDarkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                            title = if (isAr) "المظهر" else "Theme",
                            subtitle = if (isDarkTheme) {
                                if (isAr) "كحلي ليلي داكن (Midnight Navy)" else "Midnight Navy Dark Mode"
                            } else {
                                if (isAr) "ورقي نهاري هادئ (Light Mode)" else "Calm Academic Light Mode"
                            },
                            onClick = onToggleTheme,
                            modifier = Modifier.testTag("settings_toggle_theme"),
                            trailing = {
                                Switch(
                                    checked = isDarkTheme,
                                    onCheckedChange = { onToggleTheme() }
                                )
                            }
                        )
                        ScholarHairlineDivider(horizontalInset = ScholarSpacing.md)
                        ScholarSettingsRow(
                            icon = Icons.Rounded.Translate,
                            title = if (isAr) "لغة الواجهة" else "Language",
                            subtitle = if (isAr) "العربية (RTL) — انقر للتبديل إلى الإنجليزية" else "English (LTR) — Tap to switch to Arabic",
                            onClick = onToggleLanguage,
                            modifier = Modifier.testTag("settings_toggle_language"),
                            trailing = {
                                ScholarStatusBadge(
                                    label = strings.toggleLanguage,
                                    tone = ScholarBadgeTone.SECONDARY
                                )
                            }
                        )
                        ScholarHairlineDivider(horizontalInset = ScholarSpacing.md)
                        ScholarSettingsRow(
                            icon = Icons.Rounded.WbSunny,
                            title = if (isAr) "إبقاء الشاشة مضاءة أثناء الدراسة" else "Keep Screen Awake",
                            subtitle = if (isAr) "منع انطفاء الشاشة أثناء قراءة ملفات PDF أو الكتابة" else "Prevent screen timeout while reading PDFs and taking notes",
                            iconTint = if (keepScreenOn) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                            trailing = {
                                Switch(
                                    checked = keepScreenOn,
                                    onCheckedChange = { onToggleKeepScreenOn() },
                                    modifier = Modifier.testTag("settings_keep_screen_on_switch")
                                )
                            }
                        )
                    }
                }
            }

            // 3. AI Engine & Stylus Preferences (Unified Grouped Rows)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(ScholarSpacing.xs)) {
                    ScholarSectionHeader(
                        title = if (isAr) "الذكاء الاصطناعي والأدوات" else "AI Engine & Study Tools",
                        icon = Icons.Rounded.AutoAwesome
                    )
                    ScholarGroupedContainer {
                        ScholarSettingsRow(
                            icon = Icons.Rounded.AutoAwesome,
                            title = strings.settingsManageGemini,
                            subtitle = "${selectedModel.displayName} • ${strings.aiModelUsageLine(aiUsageStats.totalRequests, "${aiUsageStats.totalTokens}")}",
                            onClick = onOpenAiEngineClick,
                            modifier = Modifier.testTag("settings_manage_gemini_button"),
                            trailing = {
                                ScholarStatusBadge(
                                    label = if (hasCustomApiKey) {
                                        if (isAr) "مفتاح شخصي" else "Custom Key"
                                    } else {
                                        if (isAr) "افتراضي" else "Default"
                                    },
                                    tone = if (hasCustomApiKey) ScholarBadgeTone.SUCCESS else ScholarBadgeTone.NEUTRAL,
                                    icon = Icons.Rounded.Key
                                )
                            }
                        )
                        ScholarHairlineDivider(horizontalInset = ScholarSpacing.md)
                        val penPct = (handwritingSettings.penSensitivity * 100f).roundToInt()
                        val eraserPct = (handwritingSettings.eraserSensitivity * 100f).roundToInt()
                        val doubleTapBadge = if (isAr) {
                            handwritingSettings.stylusDoubleTapAction.shortBadgeAr
                        } else {
                            handwritingSettings.stylusDoubleTapAction.shortBadgeEn
                        }
                        ScholarSettingsRow(
                            icon = Icons.Rounded.Draw,
                            title = if (isAr) "إعدادات القلم والستيلس" else "Handwriting & Stylus Settings",
                            subtitle = if (isAr) {
                                "حساسية القلم $penPct% • الممحاة $eraserPct% • النقر المزدوج: $doubleTapBadge"
                            } else {
                                "Pen $penPct% • Eraser $eraserPct% • Double-tap: $doubleTapBadge"
                            },
                            onClick = { showHandwritingDialog = true },
                            modifier = Modifier.testTag("settings_open_handwriting_stylus_button")
                        )
                    }
                }
            }

            // 4. Cloud Account & Backup (Existing full Drive/OneDrive integration)
            item {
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
                    onDisconnectOneDrive = onDisconnectOneDrive
                )
            }

            // 5. App Updates & About
            item {
                val (badgeLabel, badgeTone) = when (updateUiState.stage) {
                    UpdateProcessStage.UP_TO_DATE -> (if (isAr) "محدّث" else "Up to Date") to ScholarBadgeTone.SUCCESS
                    UpdateProcessStage.UPDATE_AVAILABLE,
                    UpdateProcessStage.DOWNLOADING,
                    UpdateProcessStage.VERIFYING -> {
                        val vName = updateUiState.availableManifest?.versionName ?: ""
                        (if (isAr) "تحديث v$vName" else "Update v$vName") to ScholarBadgeTone.WARNING
                    }
                    UpdateProcessStage.READY_TO_INSTALL,
                    UpdateProcessStage.INSTALLING,
                    UpdateProcessStage.INSTALL_CANCELLED -> (if (isAr) "جاهز للتثبيت" else "Ready") to ScholarBadgeTone.SUCCESS
                    UpdateProcessStage.CHECKING -> (if (isAr) "جارٍ الفحص" else "Checking") to ScholarBadgeTone.INFO
                    else -> {
                        if (updateUiState.configuredManifestEndpoint.isNotBlank()) {
                            (if (isAr) "متصل" else "Configured") to ScholarBadgeTone.NEUTRAL
                        } else {
                            (if (isAr) "بانتظار الرابط" else "No Endpoint") to ScholarBadgeTone.NEUTRAL
                        }
                    }
                }
                val isChecking = updateUiState.stage == UpdateProcessStage.CHECKING ||
                    updateUiState.stage == UpdateProcessStage.DOWNLOADING ||
                    updateUiState.stage == UpdateProcessStage.VERIFYING

                Column(verticalArrangement = Arrangement.spacedBy(ScholarSpacing.xs)) {
                    ScholarSectionHeader(
                        title = if (isAr) "التحديثات وحول التطبيق" else "Updates & About",
                        icon = Icons.Rounded.SystemUpdate
                    )
                    ScholarGroupedContainer(modifier = Modifier.testTag("settings_app_updates_card")) {
                        ScholarSettingsRow(
                            icon = Icons.Rounded.SystemUpdate,
                            title = if (isAr) "التحقق من التحديثات" else "Check for Updates",
                            subtitle = "ScholarAI v${updateUiState.installedVersionName} (build ${updateUiState.installedVersionCode})",
                            onClick = if (!isChecking) onCheckForUpdatesClick else null,
                            modifier = Modifier.testTag("settings_check_updates_button"),
                            trailing = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    if (updateUiState.stage == UpdateProcessStage.CHECKING) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    } else {
                                        ScholarStatusBadge(label = badgeLabel, tone = badgeTone)
                                    }
                                    IconButton(
                                        onClick = { showConfigureEndpointDialog = true },
                                        modifier = Modifier.testTag("settings_configure_update_endpoint_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Link,
                                            contentDescription = if (isAr) "إعداد مصدر التحديث" else "Configure Update Endpoint",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        )

                        if (updateUiState.stage == UpdateProcessStage.ERROR && !updateUiState.errorMessage.isNullOrBlank()) {
                            Text(
                                text = updateUiState.errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(horizontal = ScholarSpacing.md, vertical = 6.dp)
                            )
                        }

                        if (updateUiState.availableManifest != null) {
                            Box(modifier = Modifier.padding(horizontal = ScholarSpacing.md, vertical = 10.dp)) {
                                Button(
                                    onClick = onOpenUpdateDialogClick,
                                    shape = RoundedCornerShape(ScholarRadius.sm),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = ScholarSizes.buttonHeight)
                                        .testTag("settings_open_update_dialog_button")
                                ) {
                                    Icon(
                                        imageVector = if (updateUiState.stage == UpdateProcessStage.READY_TO_INSTALL) {
                                            Icons.Rounded.CheckCircle
                                        } else {
                                            Icons.Rounded.CloudDownload
                                        },
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = if (updateUiState.stage == UpdateProcessStage.READY_TO_INSTALL) {
                                            if (isAr) "تثبيت التحديث (v${updateUiState.availableManifest.versionName})"
                                            else "Install Update (v${updateUiState.availableManifest.versionName})"
                                        } else {
                                            if (isAr) "عرض وتنزيل التحديث (v${updateUiState.availableManifest.versionName})"
                                            else "View & Download (v${updateUiState.availableManifest.versionName})"
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        ScholarHairlineDivider(horizontalInset = ScholarSpacing.md)
                        ScholarSettingsRow(
                            icon = Icons.Rounded.Info,
                            title = "ScholarAI",
                            subtitle = if (isAr) "بيئة دراسية محلية وآمنة • قاعدة بيانات Room v15" else "Local-first academic workspace • Room v15 database"
                        )
                    }
                }
            }

            item { Spacer(Modifier.height(ScholarSpacing.md)) }
        }
    }

    if (showHandwritingDialog) {
        HandwritingToolSettingsDialog(
            settings = handwritingSettings,
            language = language,
            onUpdateSettings = onUpdateHandwritingSettings,
            onDismiss = { showHandwritingDialog = false }
        )
    }

    if (showConfigureEndpointDialog) {
        ConfigureUpdateEndpointDialog(
            currentEndpoint = updateUiState.configuredManifestEndpoint,
            language = language,
            onSaveEndpoint = onSaveCustomUpdateEndpoint,
            onDismiss = { showConfigureEndpointDialog = false }
        )
    }
}
