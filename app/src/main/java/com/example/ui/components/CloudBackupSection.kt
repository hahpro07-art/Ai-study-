package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.core.StudyStrings
import com.example.data.backup.BackupFrequency
import com.example.data.backup.BackupSnapshotEntry
import com.example.data.backup.BackupState
import com.example.data.backup.CloudBackupUiState
import com.example.data.backup.ConflictResolutionStrategy
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.scholarColors
import com.example.ui.theme.studioHairlineBorder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

import androidx.compose.foundation.layout.heightIn
import com.example.ui.theme.ScholarSizes

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CloudBackupSection(
    strings: StudyStrings,
    language: AppLanguage,
    backupUiState: CloudBackupUiState,
    onOpenAccountClick: () -> Unit,
    onConnectGoogleDrive: () -> Unit,
    onDisconnectGoogleDrive: () -> Unit,
    onBackupNow: () -> Unit,
    onRefreshBackupHistory: () -> Unit,
    onEditSnapshot: (String, String?, (Boolean) -> Unit) -> Unit = { _, _, done -> done(false) },
    onRestoreSnapshot: (BackupSnapshotEntry, ConflictResolutionStrategy) -> Unit,
    onSetAutoBackupEnabled: (Boolean) -> Unit,
    onSetWifiOnly: (Boolean) -> Unit,
    onSetBackupFrequency: (BackupFrequency) -> Unit,
    onClaimLocalForNewAccount: () -> Unit,
    onDismissAccountSwitchNotice: () -> Unit,
    onDisconnectOneDrive: () -> Unit,
    showAccountCard: Boolean = true,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    var showRestoreDialog by remember { mutableStateOf(false) }
    var showHistoryDialog by remember { mutableStateOf(false) }
    var showDisconnectDriveConfirm by remember { mutableStateOf(false) }
    var showOneDriveInfoDialog by remember { mutableStateOf(false) }

    val isBusy = backupUiState.progress.state in setOf(
        BackupState.PREPARING,
        BackupState.COLLECTING,
        BackupState.COMPRESSING,
        BackupState.UPLOADING,
        BackupState.VERIFYING,
        BackupState.RESTORING
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 0. Executive Backup Status Summary
        BackupExecutiveSummaryCard(
            backupUiState = backupUiState,
            isAr = isAr
        )

        // 1. Google Account Identity Card (skipped when already hosted in unified Settings Account header)
        if (showAccountCard) {
        Card(
            shape = RoundedCornerShape(ScholarRadius.lg),
            border = studioHairlineBorder(0.72f),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (backupUiState.isSignedIn) Icons.Rounded.CloudDone else Icons.Rounded.AccountCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = if (isAr) "حساب Google" else "Google Account",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    StatusBadgePill(
                        label = if (backupUiState.isSignedIn) {
                            if (isAr) "متصل" else "Signed In"
                        } else {
                            if (isAr) "محلي" else "Local"
                        },
                        isPositive = backupUiState.isSignedIn
                    )
                }

                if (backupUiState.isSignedIn) {
                    val displayName = backupUiState.userDisplayName.ifBlank {
                        backupUiState.userEmail.substringBefore("@").ifBlank { "Google User" }
                    }
                    val initial = displayName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "G"
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = initial,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = displayName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (backupUiState.userEmail.isNotBlank()) {
                                Text(
                                    text = backupUiState.userEmail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        text = if (isAr) {
                            "سجّل الدخول بحساب Google فقط لحفظ هويتك وتفعيل النسخ الاحتياطي الكامل والاستعادة عبر Google Drive."
                        } else {
                            "Sign in exclusively with Google to maintain your identity and enable complete Google Drive backup & restore."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Account switch safety guard
                backupUiState.accountSwitchNotice?.let { notice ->
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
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
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                            Text(
                                text = if (isAr) {
                                    "توجد بيانات محلية من حساب سابق على هذا الجهاز. لمنع اختلاط البيانات، أوقفنا النسخ التلقائي حتى تختار ربط البيانات المحلية بالحساب الجديد (${notice.newAccountEmail}) أو استعادة نسخة هذا الحساب من Google Drive."
                                } else {
                                    "Local study data on this device belonged to a previous account. Auto-backup is paused to prevent cross-account leakage until you either claim local data for ${notice.newAccountEmail} or restore this account's Drive backup."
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

                FilledTonalButton(
                    onClick = onOpenAccountClick,
                    shape = RoundedCornerShape(ScholarRadius.md),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = ScholarSizes.minTouchTarget)
                        .testTag("settings_manage_account_button")
                ) {
                    Text(
                        text = if (backupUiState.isSignedIn) {
                            strings.settingsManageAccount
                        } else {
                            strings.signInWithGoogle
                        }
                    )
                }
            }
        }
        }

        // 2. Google Drive Personal Cloud Backup Card (PRIMARY)
        Card(
            shape = RoundedCornerShape(ScholarRadius.lg),
            border = studioHairlineBorder(0.72f),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Backup,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column {
                            Text(
                                text = if (isAr) "النسخ الاحتياطي على Google Drive" else "Google Drive Personal Backup",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "ScholarAI Backup/ • drive.file",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = MonoFontFamily,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    StatusBadgePill(
                        label = when {
                            backupUiState.googleDriveNeedsReauth -> if (isAr) "إعادة ربط" else "Reconnect"
                            backupUiState.googleDriveConnected -> if (isAr) "متصل" else "Connected"
                            else -> if (isAr) "غير متصل" else "Not Connected"
                        },
                        isPositive = backupUiState.googleDriveConnected && !backupUiState.googleDriveNeedsReauth,
                        isWarning = backupUiState.googleDriveNeedsReauth
                    )
                }

                // Last backup stats summary
                if (backupUiState.lastBackupAtMillis > 0L) {
                    val formattedTime = formatBackupTimestamp(backupUiState.lastBackupAtMillis)
                    val formattedSize = formatBytesHuman(backupUiState.lastBackupSizeBytes)
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = if (isAr) "آخر نسخة احتياطية: $formattedTime" else "Last backup: $formattedTime",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (isAr) {
                                    "الحجم الإجمالي: $formattedSize • المستندات: ${backupUiState.lastBackupDocumentCount}"
                                } else {
                                    "Total size: $formattedSize • Documents: ${backupUiState.lastBackupDocumentCount}"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = MonoFontFamily,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    Text(
                        text = if (isAr) {
                            "يحفظ تلقائياً جميع المواد وملفات PDF والتعليقات والمحادثات والاختبارات والبطاقات والسبورة في حسابك الشخصي على Google Drive (بدون مشاركة مفاتيح API أو كلمات المرور)."
                        } else {
                            "Backs up all subjects, PDFs, annotations, conversations, quizzes, flashcards, and smartboards to your personal Google Drive (API keys and credentials are strictly excluded)."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Live progress indicator
                if (isBusy) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LinearProgressIndicator(
                            progress = { backupUiState.progress.fraction.coerceIn(0.05f, 1f) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = if (isAr) backupUiState.progress.messageAr else backupUiState.progress.messageEn,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                } else if (backupUiState.progress.state == BackupState.SUCCESS && backupUiState.progress.messageEn.isNotBlank()) {
                    Text(
                        text = if (isAr) backupUiState.progress.messageAr else backupUiState.progress.messageEn,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.scholarColors.success,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                // Error banner
                if (backupUiState.lastBackupError.isNotBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = backupUiState.lastBackupError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }

                if (!backupUiState.googleDriveConnected || backupUiState.googleDriveNeedsReauth) {
                    Button(
                        onClick = {
                            if (!backupUiState.isSignedIn) {
                                onOpenAccountClick()
                            } else {
                                onConnectGoogleDrive()
                            }
                        },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_connect_google_drive_button")
                    ) {
                        Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = when {
                                !backupUiState.isSignedIn -> if (isAr) "سجّل الدخول بـ Google أولاً" else "Sign In with Google First"
                                backupUiState.googleDriveNeedsReauth -> if (isAr) "إعادة ربط Google Drive" else "Reconnect Google Drive"
                                else -> if (isAr) "ربط Google Drive للنسخ الاحتياطي" else "Connect Google Drive"
                            }
                        )
                    }
                } else {
                    // Auto-Backup & Wi-Fi Only Switches
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.CloudSync, contentDescription = null, modifier = Modifier.size(20.dp))
                            Column {
                                Text(
                                    text = if (isAr) "النسخ الاحتياطي التلقائي" else "Automatic Backup",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (isAr) "رفع التغييرات الجديدة تلقائياً بالخلفية" else "Automatically sync incremental changes in background",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = backupUiState.autoBackupEnabled,
                            onCheckedChange = onSetAutoBackupEnabled,
                            modifier = Modifier.testTag("settings_auto_backup_switch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Wifi, contentDescription = null, modifier = Modifier.size(20.dp))
                            Column {
                                Text(
                                    text = if (isAr) "عبر Wi-Fi فقط" else "Wi-Fi Only",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (isAr) "توفير بيانات الجوال عند رفع ملفات PDF" else "Avoid mobile data charges for large PDF uploads",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = backupUiState.wifiOnly,
                            onCheckedChange = onSetWifiOnly,
                            modifier = Modifier.testTag("settings_backup_wifi_only_switch")
                        )
                    }

                    // Frequency Selector Chips
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = if (isAr) "تكرار النسخ الاحتياطي" else "Backup Frequency",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            BackupFrequency.entries.forEach { freq ->
                                FilterChip(
                                    selected = backupUiState.frequency == freq,
                                    onClick = { onSetBackupFrequency(freq) },
                                    label = {
                                        Text(
                                            text = frequencyLabel(freq, isAr),
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    },
                                    modifier = Modifier.testTag("backup_freq_${freq.key.lowercase()}")
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    // Action Buttons Row 1: Backup Now + Restore Backup
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onBackupNow,
                            enabled = !isBusy,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("settings_backup_now_button")
                        ) {
                            Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isAr) "نسخ الآن" else "Backup Now",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        FilledTonalButton(
                            onClick = {
                                onRefreshBackupHistory()
                                showRestoreDialog = true
                            },
                            enabled = !isBusy,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("settings_restore_backup_button")
                        ) {
                            Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isAr) "استعادة" else "Restore",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Action Buttons Row 2: History + Disconnect
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                onRefreshBackupHistory()
                                showHistoryDialog = true
                            },
                            enabled = !isBusy,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("settings_backup_history_button")
                        ) {
                            Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isAr) "سجل النسخ" else "History",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = { showDisconnectDriveConfirm = true },
                            enabled = !isBusy,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("settings_disconnect_drive_button")
                        ) {
                            Icon(Icons.Rounded.LinkOff, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isAr) "فصل Drive" else "Disconnect",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // 3. Optional Microsoft OneDrive Secondary Destination Card
        Card(
            shape = RoundedCornerShape(ScholarRadius.lg),
            border = studioHairlineBorder(0.72f),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (backupUiState.oneDriveConnected) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary
                        )
                        Text(
                            text = if (isAr) "Microsoft OneDrive (اختياري)" else "Microsoft OneDrive (Optional)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    StatusBadgePill(
                        label = if (backupUiState.oneDriveConnected) {
                            if (isAr) "متصل" else "Connected"
                        } else {
                            if (isAr) "وجهة ثانوية" else "Secondary"
                        },
                        isPositive = backupUiState.oneDriveConnected
                    )
                }
                Text(
                    text = if (isAr) {
                        "وجهة نسخ احتياطي اختيارية إضافية عبر Microsoft Graph API (للتخزين فقط وليست لتسجيل الدخول، ومعزولة تماماً عن بيانات اعتماد Google)."
                    } else {
                        "Optional secondary cloud backup destination via Microsoft Graph API (storage only — never app login, strictly isolated from Google credentials)."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (backupUiState.oneDriveConnected) {
                    OutlinedButton(
                        onClick = onDisconnectOneDrive,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_disconnect_onedrive_button")
                    ) {
                        Text(if (isAr) "فصل OneDrive" else "Disconnect OneDrive")
                    }
                } else {
                    OutlinedButton(
                        onClick = { showOneDriveInfoDialog = true },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_onedrive_setup_button")
                    ) {
                        Text(if (isAr) "تفاصيل ربط OneDrive (Azure OAuth)" else "OneDrive Setup Details (Azure OAuth)")
                    }
                }
            }
        }
    }

    if (showRestoreDialog) {
        RestoreBackupDialog(
            language = language,
            snapshots = backupUiState.availableSnapshots,
            isLoading = backupUiState.isLoadingHistory,
            onRefresh = onRefreshBackupHistory,
            onConfirmRestore = { snap, strategy ->
                showRestoreDialog = false
                onRestoreSnapshot(snap, strategy)
            },
            onDismiss = { showRestoreDialog = false }
        )
    }

    if (showHistoryDialog) {
        BackupHistoryDialog(
            onEditSnapshot = onEditSnapshot,
            language = language,
            snapshots = backupUiState.availableSnapshots,
            isLoading = backupUiState.isLoadingHistory,
            onRefresh = onRefreshBackupHistory,
            onDismiss = { showHistoryDialog = false }
        )
    }

    if (showDisconnectDriveConfirm) {
        AlertDialog(
            onDismissRequest = { showDisconnectDriveConfirm = false },
            title = { Text(if (isAr) "فصل Google Drive؟" else "Disconnect Google Drive?") },
            text = {
                Text(
                    if (isAr) {
                        "سيتم إيقاف النسخ الاحتياطي التلقائي وفصل صلاحية Google Drive. لن تُحذف بياناتك المحلية ولا النسخ الاحتياطية المحفوظة مسبقاً في Google Drive."
                    } else {
                        "Automatic cloud backups will stop. Your local study data and existing backup files in Google Drive will NOT be deleted."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDisconnectDriveConfirm = false
                        onDisconnectGoogleDrive()
                    }
                ) {
                    Text(if (isAr) "فصل" else "Disconnect")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDisconnectDriveConfirm = false }) {
                    Text(if (isAr) "إلغاء" else "Cancel")
                }
            }
        )
    }

    if (showOneDriveInfoDialog) {
        AlertDialog(
            onDismissRequest = { showOneDriveInfoDialog = false },
            title = { Text(if (isAr) "ربط Microsoft OneDrive الاختياري" else "Optional OneDrive Integration") },
            text = {
                Text(
                    if (isAr) {
                        "طبقة التخزين الخاصة بـ Microsoft OneDrive (Microsoft Graph API v1.0) جاهزة داخل التطبيق ومعزولة عن حساب Google. لتفعيل تسجيل دخول Microsoft OAuth للمستخدمين النهائيين، يجب تسجيل تطبيق في Microsoft Entra ID / Azure Portal بصلاحية Files.ReadWrite.AppFolder وإضافة معرف العميل (Client ID) عبر MSAL."
                    } else {
                        "The Microsoft OneDrive storage provider (Microsoft Graph API v1.0) is implemented and strictly isolated from Google credentials. To enable end-user Microsoft OAuth sign-in, register an Android app in Microsoft Entra ID / Azure Portal with Files.ReadWrite.AppFolder scope and configure its MSAL Client ID."
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = { showOneDriveInfoDialog = false }) {
                    Text(if (isAr) "حسناً" else "Got It")
                }
            }
        )
    }
}

@Composable
private fun RestoreBackupDialog(
    language: AppLanguage,
    snapshots: List<BackupSnapshotEntry>,
    isLoading: Boolean,
    onRefresh: () -> Unit,
    onConfirmRestore: (BackupSnapshotEntry, ConflictResolutionStrategy) -> Unit,
    onDismiss: () -> Unit
) {
    val isAr = language == AppLanguage.AR
    var selectedSnapshot by remember(snapshots) { mutableStateOf(snapshots.firstOrNull()) }
    var selectedStrategy by remember { mutableStateOf(ConflictResolutionStrategy.KEEP_NEWER) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isAr) "استعادة نسخة احتياطية من Google Drive" else "Restore Backup from Google Drive",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (isLoading) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text(if (isAr) "جارٍ فحص النسخ الاحتياطية..." else "Checking cloud snapshots...")
                    }
                } else if (snapshots.isEmpty()) {
                    Text(
                        text = if (isAr) {
                            "لم يتم العثور على نسخ احتياطية بعد في مجلد ScholarAI Backup على Google Drive."
                        } else {
                            "No backups found yet in your Google Drive ScholarAI Backup folder."
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    Text(
                        text = if (isAr) "اختر النسخة الاحتياطية:" else "Select snapshot:",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    snapshots.forEach { snap ->
                        val isSelected = selectedSnapshot?.snapshotId == snap.snapshotId
                        Surface(
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedSnapshot = snap }
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                RadioButton(selected = isSelected, onClick = { selectedSnapshot = snap })
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${formatBackupTimestamp(snap.createdAtMillis)} (${snap.slot})",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = if (isAr) {
                                            "المواد: ${snap.subjectCount} • الملفات: ${snap.documentCount} • المحادثات: ${snap.conversationCount} • ${formatBytesHuman(snap.totalBackupBytes)}"
                                        } else {
                                            "Subjects: ${snap.subjectCount} • Docs: ${snap.documentCount} • Chats: ${snap.conversationCount} • ${formatBytesHuman(snap.totalBackupBytes)}"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    Text(
                        text = if (isAr) "استراتيجية التعامل مع البيانات الحالية:" else "Conflict resolution strategy:",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    ConflictResolutionStrategy.entries.forEach { strat ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedStrategy = strat }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selectedStrategy == strat,
                                onClick = { selectedStrategy = strat }
                            )
                            Text(
                                text = strategyLabel(strat, isAr),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }

                    selectedSnapshot?.let { snap ->
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        Surface(
                            color = if (selectedStrategy == ConflictResolutionStrategy.REPLACE_LOCAL) {
                                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
                            } else {
                                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("restore_review_summary_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = if (isAr) "ملخص المراجعة قبل الاستعادة:" else "Pre-restore Review:",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (isAr) {
                                        "سيتم استعادة الملفات الثنائية الأصلية (PDF/DOCX/PPTX/XLSX) والتحقق من SHA-256 وترويسة الملفات مع تراجع تلقائي عند أي خطأ."
                                    } else {
                                        "Restores original binary files (PDF/DOCX/PPTX/XLSX) with SHA-256 + magic-byte checks and automatic rollback on failure."
                                    },
                                    style = MaterialTheme.typography.labelSmall
                                )
                                if (selectedStrategy == ConflictResolutionStrategy.REPLACE_LOCAL) {
                                    Text(
                                        text = if (isAr) {
                                            "تنبيه: سيؤدي خيار الاستبدال الكامل إلى استبدال بياناتك المحلية الحالية بهذه النسخة (${snap.documentCount} ملف)."
                                        } else {
                                            "Warning: Full Replace overwrites current local records with this snapshot (${snap.documentCount} files)."
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (selectedSnapshot != null) {
                Button(
                    onClick = { selectedSnapshot?.let { onConfirmRestore(it, selectedStrategy) } },
                    modifier = Modifier.testTag("confirm_restore_snapshot_button")
                ) {
                    Text(if (isAr) "بدء الاستعادة الآمنة" else "Start Verified Restore")
                }
            } else {
                TextButton(onClick = onRefresh) {
                    Text(if (isAr) "تحديث" else "Refresh")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isAr) "إغلاق" else "Close")
            }
        }
    )
}

@Composable
private fun BackupHistoryDialog(
    onEditSnapshot: (String, String?, (Boolean) -> Unit) -> Unit,
    language: AppLanguage,
    snapshots: List<BackupSnapshotEntry>,
    isLoading: Boolean,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit
) {
    val isAr = language == AppLanguage.AR
    var editing by remember { mutableStateOf<BackupSnapshotEntry?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    editing?.let { entry ->
        var name by remember(entry.snapshotId) { mutableStateOf(entry.label) }
        AlertDialog(
            onDismissRequest = { if (!busy) editing = null },
            title = { Text(if (deleting) (if (isAr) "حذف النسخة القديمة؟" else "Delete older backup?")
                else (if (isAr) "تسمية النسخة" else "Rename backup")) },
            text = {
                if (deleting) Text(entry.label + " " + formatBackupTimestamp(entry.createdAtMillis) +
                    if (isAr) " — لا يمكن التراجع عن الحذف من Drive." else " — Deletion from Drive cannot be undone.")
                else androidx.compose.material3.OutlinedTextField(
                    value = name, onValueChange = { name = it.take(80) }, singleLine = true
                )
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    busy = true
                    onEditSnapshot(entry.snapshotId, if (deleting) null else name) { ok ->
                        busy = false
                        editing = null
                        if (!ok) android.widget.Toast.makeText(context,
                            if (isAr) "تعذر إتمام العملية. حدّث السجل وتحقق من Drive."
                            else "Could not complete the change. Refresh history and check Drive.",
                            android.widget.Toast.LENGTH_LONG).show()
                    }
                }) { Text(if (deleting) (if (isAr) "حذف" else "Delete") else (if (isAr) "حفظ" else "Save")) }
            },
            dismissButton = { TextButton(enabled = !busy, onClick = { editing = null }) {
                Text(if (isAr) "إلغاء" else "Cancel")
            } }
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isAr) "سجل النسخ الاحتياطية" else "Backup History", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isLoading) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text(if (isAr) "جارٍ التحميل..." else "Loading history...")
                    }
                } else if (snapshots.isEmpty()) {
                    Text(
                        text = if (isAr) "لا توجد نسخ احتياطية محفوظة بعد." else "No cloud snapshots recorded yet.",
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    snapshots.forEach { snap ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (snap.label.isNotBlank()) Text(snap.label, fontWeight = FontWeight.Bold)
                                Row {
                                    TextButton(onClick = { deleting = false; editing = snap }) {
                                        Text(if (isAr) "تسمية" else "Rename")
                                    }
                                    if (!snap.slot.equals("latest", true)) {
                                        TextButton(onClick = { deleting = true; editing = snap }) {
                                            Text(if (isAr) "حذف" else "Delete", color = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                                Text(
                                    text = "${formatBackupTimestamp(snap.createdAtMillis)} • ${snap.slot.uppercase()}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (isAr) {
                                        "المواد: ${snap.subjectCount} | المستندات: ${snap.documentCount} | المحادثات: ${snap.conversationCount} | الرسائل: ${snap.messageCount}"
                                    } else {
                                        "Subjects: ${snap.subjectCount} | Docs: ${snap.documentCount} | Chats: ${snap.conversationCount} | Messages: ${snap.messageCount}"
                                    },
                                    style = MaterialTheme.typography.labelSmall
                                )
                                Text(
                                    text = "v${snap.appVersion} • Schema v${snap.dbSchemaVersion} • ${formatBytesHuman(snap.totalBackupBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = MonoFontFamily,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onRefresh) { Text(if (isAr) "تحديث" else "Refresh") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(if (isAr) "إغلاق" else "Close") }
        }
    )
}

@Composable
private fun StatusBadgePill(
    label: String,
    isPositive: Boolean,
    isWarning: Boolean = false
) {
    val semantic = MaterialTheme.scholarColors
    val bgColor = when {
        isWarning -> MaterialTheme.colorScheme.errorContainer
        isPositive -> semantic.successContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val textColor = when {
        isWarning -> MaterialTheme.colorScheme.onErrorContainer
        isPositive -> semantic.onSuccessContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(color = bgColor, shape = RoundedCornerShape(ScholarRadius.pill)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = textColor,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

private fun frequencyLabel(freq: BackupFrequency, isAr: Boolean): String = when (freq) {
    BackupFrequency.ON_CHANGES -> if (isAr) "عند التغيير" else "On Changes"
    BackupFrequency.DAILY -> if (isAr) "يومياً" else "Daily"
    BackupFrequency.WEEKLY -> if (isAr) "أسبوعياً" else "Weekly"
    BackupFrequency.MANUAL_ONLY -> if (isAr) "يدوي فقط" else "Manual"
}

private fun strategyLabel(strategy: ConflictResolutionStrategy, isAr: Boolean): String = when (strategy) {
    ConflictResolutionStrategy.KEEP_NEWER -> if (isAr) "دمج والاحتفاظ بالأحدث (موصى به)" else "Merge & Keep Newer (Recommended)"
    ConflictResolutionStrategy.REPLACE_LOCAL -> if (isAr) "استبدال جميع البيانات المحلية بالنسخة" else "Replace Local Data Completely"
    ConflictResolutionStrategy.SKIP_EXISTING -> if (isAr) "إضافة المفقود فقط وتجاهل الموجود محلياً" else "Add Missing Items Only (Skip Existing)"
}

private fun formatBackupTimestamp(millis: Long): String = runCatching {
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(millis))
}.getOrDefault("")

private fun formatBytesHuman(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    else -> "$bytes B"
}

internal data class BackupExecutiveStatus(
    val labelAr: String,
    val labelEn: String,
    val isPositive: Boolean,
    val detailNoteAr: String = "",
    val detailNoteEn: String = ""
)

internal fun resolveBackupExecutiveStatus(state: CloudBackupUiState): BackupExecutiveStatus {
    val activeProgress = state.progress.state in setOf(
        BackupState.PREPARING,
        BackupState.COLLECTING,
        BackupState.COMPRESSING,
        BackupState.UPLOADING,
        BackupState.VERIFYING,
        BackupState.RESTORING
    )
    val providerConnected = when (state.primaryProvider) {
        com.example.data.backup.CloudBackupProviderType.GOOGLE_DRIVE -> state.googleDriveConnected
        com.example.data.backup.CloudBackupProviderType.ONEDRIVE -> state.oneDriveConnected
    }
    val hasError = state.lastBackupError.isNotBlank() ||
        state.progress.state == BackupState.ERROR ||
        state.lastBackupStatus.equals("ERROR", ignoreCase = true) ||
        state.lastBackupStatus.equals("FAILED", ignoreCase = true)
    val hasVerifiedSuccess = state.lastBackupAtMillis > 0L &&
        state.lastBackupStatus.equals("SUCCESS", ignoreCase = true)

    return when {
        activeProgress -> BackupExecutiveStatus(
            labelAr = if (state.progress.state == BackupState.RESTORING) "جارٍ الاستعادة..." else "جارٍ المزامنة...",
            labelEn = if (state.progress.state == BackupState.RESTORING) "Restoring..." else "Syncing...",
            isPositive = false
        )
        hasError -> BackupExecutiveStatus(
            labelAr = "فشلت آخر نسخة",
            labelEn = "Last Backup Failed",
            isPositive = false,
            detailNoteAr = state.lastBackupError,
            detailNoteEn = state.lastBackupError
        )
        !state.isSignedIn -> BackupExecutiveStatus(
            labelAr = "غير مسجّل الدخول",
            labelEn = "Not Signed In",
            isPositive = false,
            detailNoteAr = "سجّل الدخول بحساب Google لتفعيل النسخ السحابي والتحقق من الحالة.",
            detailNoteEn = "Sign in with Google to enable cloud backup and verify sync status."
        )
        state.googleDriveNeedsReauth && state.primaryProvider == com.example.data.backup.CloudBackupProviderType.GOOGLE_DRIVE ->
            BackupExecutiveStatus(
                labelAr = "يتطلب إعادة ربط",
                labelEn = "Reconnect Required",
                isPositive = false,
                detailNoteAr = "انتهت صلاحية ربط Google Drive. أعد الربط لاستئناف النسخ التلقائي.",
                detailNoteEn = "Google Drive authorization expired. Reconnect to resume backups."
            )
        !providerConnected -> BackupExecutiveStatus(
            labelAr = "المزوّد غير متصل",
            labelEn = "Provider Disconnected",
            isPositive = false,
            detailNoteAr = "اربط حساب التخزين السحابي أولاً لتأمين بياناتك.",
            detailNoteEn = "Connect a cloud storage provider first to back up your data."
        )
        state.hasPendingLocalChanges -> BackupExecutiveStatus(
            labelAr = "تغييرات بانتظار النسخ",
            labelEn = "Pending Changes",
            isPositive = false,
            detailNoteAr = "أُجريت تعديلات محلية بعد آخر نسخة احتياطية ناجحة.",
            detailNoteEn = "Local changes were made after your last successful backup."
        )
        hasVerifiedSuccess -> BackupExecutiveStatus(
            labelAr = "محدّثة وسليمة",
            labelEn = "Up to Date",
            isPositive = true
        )
        state.lastBackupAtMillis > 0L -> BackupExecutiveStatus(
            labelAr = "تحتاج إلى تحقق",
            labelEn = "Verification Needed",
            isPositive = false,
            detailNoteAr = "يوجد سجل نسخة سابقة لكن حالتها غير مؤكدة. نفّذ نسخة يدوية للتأكد.",
            detailNoteEn = "A previous backup timestamp exists, but its status is unverified."
        )
        else -> BackupExecutiveStatus(
            labelAr = "لم تُنشأ نسخة بعد",
            labelEn = "No Backup Yet",
            isPositive = false
        )
    }
}

@Composable
private fun BackupExecutiveSummaryCard(
    backupUiState: CloudBackupUiState,
    isAr: Boolean
) {
    val providerName = when (backupUiState.primaryProvider) {
        com.example.data.backup.CloudBackupProviderType.GOOGLE_DRIVE -> "Google Drive"
        com.example.data.backup.CloudBackupProviderType.ONEDRIVE -> "OneDrive"
    }
    val hasBackup = backupUiState.lastBackupAtMillis > 0L
    val execStatus = remember(backupUiState) { resolveBackupExecutiveStatus(backupUiState) }
    val statusText = if (isAr) execStatus.labelAr else execStatus.labelEn
    val detailNote = if (isAr) execStatus.detailNoteAr else execStatus.detailNoteEn
    val hasError = backupUiState.lastBackupError.isNotBlank() ||
        backupUiState.progress.state == BackupState.ERROR

    Card(
        shape = RoundedCornerShape(ScholarRadius.lg),
        border = studioHairlineBorder(0.75f),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("backup_executive_summary_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (isAr) "ملخص النسخ الاحتياطي" else "Backup Summary",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                StatusBadgePill(label = statusText, isPositive = execStatus.isPositive)
            }
            Text(
                text = buildString {
                    append(if (isAr) "الوجهة: " else "Destination: ").append(providerName)
                    if (hasBackup) {
                        append(" • ").append(formatBackupTimestamp(backupUiState.lastBackupAtMillis))
                        if (backupUiState.lastBackupSizeBytes > 0L) {
                            append(" • ").append(formatBytesHuman(backupUiState.lastBackupSizeBytes))
                        }
                        if (backupUiState.lastBackupDocumentCount > 0) {
                            append(" • ").append(
                                if (isAr) "${backupUiState.lastBackupDocumentCount} ملف"
                                else "${backupUiState.lastBackupDocumentCount} files"
                            )
                        }
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = if (isAr) {
                    "يدوي: حفظ فوري الآن • تلقائي: ${if (backupUiState.autoBackupEnabled) "مفعّل (${frequencyLabel(backupUiState.frequency, true)})" else "متوقف"} • استعادة: تتيح الدمج أو الاستبدال مع تأكيد صريح."
                } else {
                    "Manual: save now • Auto: ${if (backupUiState.autoBackupEnabled) "On (${frequencyLabel(backupUiState.frequency, false)})" else "Off"} • Restore: merge or replace with confirmation."
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (detailNote.isNotBlank()) {
                Text(
                    text = detailNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (hasError) MaterialTheme.colorScheme.error else MaterialTheme.scholarColors.warning
                )
            }
        }
    }
}

