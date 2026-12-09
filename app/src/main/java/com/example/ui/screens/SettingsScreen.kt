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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.text.style.TextOverflow
import com.example.R
import com.example.core.AppLanguage
import com.example.core.StudyStrings
import com.example.data.ai.AiUsageStats
import com.example.data.ai.GeminiModelOption
import com.example.data.backup.BackupFrequency
import com.example.data.backup.BackupSnapshotEntry
import com.example.data.backup.CloudBackupUiState
import com.example.data.backup.ConflictResolutionStrategy
import com.example.domain.pdf.HandwritingToolSettings
import com.example.ui.components.CloudBackupSection
import com.example.ui.components.HandwritingToolSettingsDialog
import com.example.ui.components.ScholarArchitecturalMasthead
import com.example.ui.components.ScholarAtelierMonogram
import com.example.ui.components.ScholarBadgeTone
import com.example.ui.components.ScholarHairlineDivider
import com.example.ui.components.ScholarSectionHeader
import com.example.ui.components.ScholarSettingsRow
import com.example.ui.components.ScholarStatusBadge
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.ScholarSpacing
import com.example.ui.theme.scholarColors
import com.example.ui.theme.studioHairlineBorder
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
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    var showHandwritingDialog by remember { mutableStateOf(false) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            contentPadding = PaddingValues(horizontal = ScholarSpacing.md, vertical = ScholarSpacing.md),
            verticalArrangement = Arrangement.spacedBy(ScholarSpacing.md),
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = ScholarSizes.maxReadableWidth)
        ) {
            // 1. Quick Preferences Dock: Theme, Language & Screen Awake in One Clean Card at Top
            item {
                Column(verticalArrangement = Arrangement.spacedBy(ScholarSpacing.xs)) {
                    ScholarSectionHeader(
                        title = strings.settingsAppearanceSection,
                        icon = Icons.Rounded.Palette
                    )
                    Surface(
                        shape = RoundedCornerShape(ScholarRadius.md),
                        color = MaterialTheme.colorScheme.surface,
                        border = studioHairlineBorder(0.72f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(ScholarSpacing.md),
                                horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.sm)
                            ) {
                                OutlinedButton(
                                    onClick = onToggleTheme,
                                    shape = RoundedCornerShape(ScholarRadius.sm),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(ScholarSizes.buttonHeight)
                                        .testTag("settings_toggle_theme")
                                ) {
                                    Icon(
                                        imageVector = if (isDarkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.toggleTheme, style = MaterialTheme.typography.labelLarge)
                                }
                                OutlinedButton(
                                    onClick = onToggleLanguage,
                                    shape = RoundedCornerShape(ScholarRadius.sm),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(ScholarSizes.buttonHeight)
                                        .testTag("settings_toggle_language")
                                ) {
                                    Icon(Icons.Rounded.Translate, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.toggleLanguage, style = MaterialTheme.typography.labelLarge)
                                }
                            }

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
            }

            // 2. AI Engine & Providers (Single, Un-duplicated Section)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(ScholarSpacing.xs)) {
                    ScholarSectionHeader(
                        title = strings.settingsAiSection,
                        icon = Icons.Rounded.AutoAwesome
                    )
                    Surface(
                        shape = RoundedCornerShape(ScholarRadius.md),
                        color = MaterialTheme.colorScheme.surface,
                        border = studioHairlineBorder(0.72f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(ScholarSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(ScholarSpacing.sm)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = selectedModel.displayName,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                ScholarStatusBadge(
                                    label = if (hasCustomApiKey) {
                                        if (isAr) "مفتاح شخصي نشط" else "Custom API Key"
                                    } else {
                                        if (isAr) "الوضع الافتراضي" else "Default Engine"
                                    },
                                    tone = if (hasCustomApiKey) ScholarBadgeTone.SUCCESS else ScholarBadgeTone.NEUTRAL,
                                    icon = Icons.Rounded.Key
                                )
                            }
                            Text(
                                text = strings.aiModelUsageLine(aiUsageStats.totalRequests, "${aiUsageStats.totalTokens}"),
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = MonoFontFamily,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FilledTonalButton(
                                onClick = onOpenAiEngineClick,
                                shape = RoundedCornerShape(ScholarRadius.sm),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(ScholarSizes.buttonHeight)
                                    .testTag("settings_manage_gemini_button")
                            ) {
                                Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(strings.settingsManageGemini, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }

            // 3. Stylus & Handwriting Precision
            item {
                Column(verticalArrangement = Arrangement.spacedBy(ScholarSpacing.xs)) {
                    ScholarSectionHeader(
                        title = if (isAr) "القلم والكتابة اليدوية" else "Stylus & Handwriting",
                        icon = Icons.Rounded.Draw
                    )
                    Surface(
                        shape = RoundedCornerShape(ScholarRadius.md),
                        color = MaterialTheme.colorScheme.surface,
                        border = studioHairlineBorder(0.72f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val penPct = (handwritingSettings.penSensitivity * 100f).roundToInt()
                        val eraserPct = (handwritingSettings.eraserSensitivity * 100f).roundToInt()
                        val doubleTapBadge = if (isAr) {
                            handwritingSettings.stylusDoubleTapAction.shortBadgeAr
                        } else {
                            handwritingSettings.stylusDoubleTapAction.shortBadgeEn
                        }

                        Column(
                            modifier = Modifier.padding(ScholarSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(ScholarSpacing.sm)
                        ) {
                            Text(
                                text = if (isAr) {
                                    "حساسية القلم: $penPct%  •  الممحاة: $eraserPct%  •  النقر المزدوج: $doubleTapBadge"
                                } else {
                                    "Pen: $penPct%  •  Eraser: $eraserPct%  •  Double-tap: $doubleTapBadge"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FilledTonalButton(
                                onClick = { showHandwritingDialog = true },
                                shape = RoundedCornerShape(ScholarRadius.sm),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(ScholarSizes.buttonHeight)
                                    .testTag("settings_open_handwriting_stylus_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Gesture,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (isAr) "إعدادات القلم والستيلس" else "Handwriting & Stylus Settings",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }
                }
            }

            // 4. Cloud Account & Backup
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
}
