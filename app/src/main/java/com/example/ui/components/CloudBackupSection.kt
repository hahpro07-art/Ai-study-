package com.example.ui.components

import com.example.ui.components.KnowraAlert as AlertDialog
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
import androidx.compose.material3.OutlinedTextField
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
    onRestoreDriveLink: (String, ConflictResolutionStrategy) -> Unit = { _, _ -> },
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
    var restoreId by remember { mutableStateOf<String?>(null) }
    var showDriveOptions by remember { mutableStateOf(false) }
    var showDriveLinkDialog by remember { mutableStateOf(false) }
    var showHistoryDialog by remember { mutableStateOf(false) }
    var showDisconnectDriveConfirm by remember { mutableStateOf(false) }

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
                            text = if (isAr) "حساب Google" else com.example.core.uiLabel("Google Account"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    StatusBadgePill(
                        label = if (backupUiState.isSignedIn) {
                            if (isAr) "متصل" else com.example.core.uiLabel("Signed In")
                        } else {
                            if (isAr) "محلي" else com.example.core.uiLabel("Local")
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
                            "${com.example.core.uiLabel("Sign in exclusively with Google to maintain your identity and enable complete Google Drive backup & restore")}."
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
                                    text = if (isAr) "تم اكتشاف تبديل حساب Google" else com.example.core.uiLabel("Different Google Account Detected"),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                            Text(
                                text = if (isAr) {
                                    "توجد بيانات محلية من حساب سابق على هذا الجهاز. لمنع اختلاط البيانات، أوقفنا النسخ التلقائي حتى تختار ربط البيانات المحلية بالحساب الجديد (${notice.newAccountEmail}) أو استعادة نسخة هذا الحساب من Google Drive."
                                } else {
                                    "${com.example.core.uiLabel("Local study data on this device belonged to a previous account. Auto-backup is paused to prevent cross-account leakage until you either claim local data for")} ${notice.newAccountEmail} ${com.example.core.uiLabel("or restore this account's Drive backup")}."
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
                                        text = if (isAr) "ربط البيانات المحلية" else com.example.core.uiLabel("Keep & Claim Local"),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                TextButton(
                                    onClick = onDismissAccountSwitchNotice,
                                    modifier = Modifier.heightIn(min = ScholarSizes.minTouchTarget)
                                ) {
                                    Text(if (isAr) "لاحقاً" else com.example.core.uiLabel("Later"))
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
                                text = "Google Drive",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    StatusBadgePill(
                        label = when {
                            backupUiState.googleDriveNeedsReauth -> if (isAr) "إعادة ربط" else com.example.core.uiLabel("Reconnect")
                            backupUiState.googleDriveConnected -> if (isAr) "متصل" else com.example.core.uiLabel("Connected")
                            else -> if (isAr) "غير متصل" else com.example.core.uiLabel("Not Connected")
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
                                text = if (isAr) "آخر نسخة احتياطية: $formattedTime" else "${com.example.core.uiLabel("Last backup")}: $formattedTime",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (isAr) {
                                    "الحجم الإجمالي: $formattedSize • المستندات: ${backupUiState.lastBackupDocumentCount}"
                                } else {
                                    "${com.example.core.uiLabel("Total size")}: $formattedSize • ${com.example.core.uiLabel("Documents")}: ${backupUiState.lastBackupDocumentCount}"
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
                            "${com.example.core.uiLabel("Backs up all subjects, PDFs, annotations, conversations, quizzes, flashcards, and smartboards to your personal Google Drive (API keys and credentials are strictly excluded")})."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (!backupUiState.googleDriveConnected || backupUiState.googleDriveNeedsReauth) {
                    Text(
                        if (isAr) "يتطلب اكتشاف النسخ القديمة إذن قراءة Drive. يقتصر التعديل على ملفات Knowra المصرح بها."
                        else "Finding older backups requires Drive read access. Writes remain limited to authorized Knowra files.",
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
                            text = if (isAr) backupUiState.progress.messageAr else com.example.core.uiLabel(backupUiState.progress.messageEn),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                } else if (backupUiState.progress.state == BackupState.SUCCESS && backupUiState.progress.messageEn.isNotBlank()) {
                    Text(
                        text = if (isAr) backupUiState.progress.messageAr else com.example.core.uiLabel(backupUiState.progress.messageEn),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.scholarColors.success,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                // Error banner
                if (!isBusy && (backupUiState.lastBackupError.isNotBlank() || backupUiState.progress.state == BackupState.ERROR)) {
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
                                text = (if (isAr) backupUiState.progress.messageAr else backupUiState.progress.messageEn)
                                    .takeIf { backupUiState.progress.state == BackupState.ERROR && it.isNotBlank() }
                                    ?: backupUiState.lastBackupError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }

                if (backupUiState.initialRestorePending && !backupUiState.googleDriveNeedsReauth) {
                    Button(onClick = {
                        if (backupUiState.availableSnapshots.isNotEmpty()) showHistoryDialog = true
                        else onConnectGoogleDrive()
                    }, enabled = !isBusy && !backupUiState.isLoadingHistory, modifier = Modifier.fillMaxWidth()) {
                        Text(if (isAr) "إتمام استعادة حسابك" else com.example.core.uiLabel("Complete account restore"))
                    }
                    Text(if (isAr) "النسخ متوقف حتى تكتمل الاستعادة حمايةً لملفاتك."
                        else "${com.example.core.uiLabel("Backups are paused until restoration is complete to protect your files")}.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { onRefreshBackupHistory(); showHistoryDialog = true }, enabled = !isBusy) {
                        Text(if (isAr) "النسخ المتاحة" else com.example.core.uiLabel("Available snapshots"))
                    }
                } else if (!backupUiState.googleDriveConnected || backupUiState.googleDriveNeedsReauth) {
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
                                !backupUiState.isSignedIn -> if (isAr) "سجّل الدخول بـ Google أولاً" else com.example.core.uiLabel("Sign In with Google First")
                                backupUiState.googleDriveNeedsReauth -> if (isAr) "إعادة ربط Google Drive" else com.example.core.uiLabel("Reconnect Google Drive")
                                else -> if (isAr) "ربط Google Drive للنسخ الاحتياطي" else com.example.core.uiLabel("Connect Google Drive")
                            }
                        )
                    }
                } else {
                    // Backup and history are the primary actions.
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
                                text = if (isAr) "نسخ الآن" else com.example.core.uiLabel("Backup Now"),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        FilledTonalButton(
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
                                text = if (isAr) "إدارة النسخ" else com.example.core.uiLabel("Backups"),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    TextButton(onClick = { showDriveOptions = !showDriveOptions },
                        modifier = Modifier.testTag("backup_options")) {
                        Text(if (showDriveOptions) (if (isAr) "إخفاء الخيارات" else com.example.core.uiLabel("Hide options"))
                            else (if (isAr) "الجدولة والاتصال" else com.example.core.uiLabel("Schedule and connection")))
                    }
                    if (showDriveOptions) {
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
                                        text = if (isAr) "النسخ الاحتياطي التلقائي" else com.example.core.uiLabel("Automatic Backup"),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = if (isAr) "رفع التغييرات الجديدة تلقائياً بالخلفية" else com.example.core.uiLabel("Automatically sync incremental changes in background"),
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

                        if (backupUiState.autoBackupEnabled) {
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
                                            text = if (isAr) "عبر Wi-Fi فقط" else com.example.core.uiLabel("Wi-Fi Only"),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = if (isAr) "توفير بيانات الجوال عند رفع ملفات PDF" else com.example.core.uiLabel("Avoid mobile data charges for large PDF uploads"),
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
                                    text = if (isAr) "تكرار النسخ الاحتياطي" else com.example.core.uiLabel("Backup Frequency"),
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
                        }
                        TextButton(
                            onClick = { showDisconnectDriveConfirm = true },
                            enabled = !isBusy,
                            modifier = Modifier.testTag("settings_disconnect_drive_button")
                        ) { Text(if (isAr) "فصل Drive" else com.example.core.uiLabel("Disconnect Drive")) }
                    }
                }
            }
        }

        if (backupUiState.isSignedIn && backupUiState.googleDriveConnected) {
            OutlinedButton(onClick = { showDriveLinkDialog = true }, enabled = !isBusy,
                modifier = Modifier.fillMaxWidth().testTag("restore_drive_link_button")) {
                Text(if (isAr) "استعادة من رابط Google Drive" else "Restore from Google Drive link")
            }
        }

        if (backupUiState.oneDriveConnected) {
            TextButton(onClick = onDisconnectOneDrive, enabled = !isBusy,
                modifier = Modifier.testTag("settings_disconnect_onedrive_button")) {
                Text(if (isAr) "فصل OneDrive" else com.example.core.uiLabel("Disconnect OneDrive"))
            }
        }
    }

    if (showDriveLinkDialog) {
        RestoreDriveLinkDialog(language, onDismiss = { showDriveLinkDialog = false },
            onRestore = { link ->
                showDriveLinkDialog = false
                onRestoreDriveLink(link, ConflictResolutionStrategy.KEEP_NEWER)
            })
    }

    restoreId?.let { id ->
        RestoreBackupDialog(
            language = language,
            snapshots = backupUiState.availableSnapshots.filter { it.snapshotId == id },
            isLoading = backupUiState.isLoadingHistory,
            onRefresh = onRefreshBackupHistory,
            onConfirmRestore = { snap, strategy ->
                restoreId = null
                onRestoreSnapshot(snap, strategy)
            },
            onDismiss = { restoreId = null; showHistoryDialog = true }
        )
    }

    if (showHistoryDialog) {
        BackupHistoryDialog(
            onReview = { snap ->
                showHistoryDialog = false
                restoreId = snap.snapshotId
            },
            busyElsewhere = isBusy,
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
            title = { Text(if (isAr) "فصل Google Drive؟" else "${com.example.core.uiLabel("Disconnect Google Drive")}?") },
            text = {
                Text(
                    if (isAr) {
                        "سيتم إيقاف النسخ الاحتياطي التلقائي وفصل صلاحية Google Drive. لن تُحذف بياناتك المحلية ولا النسخ الاحتياطية المحفوظة مسبقاً في Google Drive."
                    } else {
                        "${com.example.core.uiLabel("Automatic cloud backups will stop. Your local study data and existing backup files in Google Drive will NOT be deleted")}."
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
                    Text(if (isAr) "فصل" else com.example.core.uiLabel("Disconnect"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDisconnectDriveConfirm = false }) {
                    Text(if (isAr) "إلغاء" else com.example.core.uiLabel("Cancel"))
                }
            }
        )
    }

}

@Composable
internal fun RestoreBackupDialog(
    language: AppLanguage,
    snapshots: List<BackupSnapshotEntry>,
    isLoading: Boolean,
    onRefresh: () -> Unit,
    onConfirmRestore: (BackupSnapshotEntry, ConflictResolutionStrategy) -> Unit,
    onDismiss: () -> Unit
) {
    val isAr = language == AppLanguage.AR
    val selectedSnapshot = snapshots.singleOrNull()
    var selectedStrategy by remember { mutableStateOf(ConflictResolutionStrategy.KEEP_NEWER) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isAr) "استعادة نسخة احتياطية من Google Drive" else com.example.core.uiLabel("Restore Backup from Google Drive"),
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
                        Text(if (isAr) "جارٍ فحص النسخ الاحتياطية..." else "${com.example.core.uiLabel("Checking cloud snapshots")}...")
                    }
                } else if (snapshots.isEmpty()) {
                    Text(
                        text = if (isAr) {
                            "النسخة لم تعد متاحة. ارجع إلى السجل."
                        } else {
                            "${com.example.core.uiLabel("Backup unavailable. Return to history")}."
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    selectedSnapshot?.let { snap ->
                        if (snap.label.isNotBlank()) Text(snap.label, fontWeight = FontWeight.Bold)
                        Text("${formatBackupTimestamp(snap.createdAtMillis)} • ${formatBytesHuman(snap.totalBackupBytes)}")
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    Text(
                        text = if (isAr) "استراتيجية التعامل مع البيانات الحالية:" else "${com.example.core.uiLabel("Conflict resolution strategy")}:",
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
                                    text = if (isAr) "ملخص المراجعة قبل الاستعادة:" else "${com.example.core.uiLabel("Pre-restore Review")}:",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (isAr) {
                                        "سيتم استعادة الملفات الثنائية الأصلية (PDF/DOCX/PPTX/XLSX) والتحقق من SHA-256 وترويسة الملفات مع تراجع تلقائي عند أي خطأ."
                                    } else {
                                        "${com.example.core.uiLabel("Restores original binary files (PDF/DOCX/PPTX/XLSX) with SHA-256 + magic-byte checks and automatic rollback on failure")}."
                                    },
                                    style = MaterialTheme.typography.labelSmall
                                )
                                if (selectedStrategy == ConflictResolutionStrategy.REPLACE_LOCAL) {
                                    Text(
                                        text = if (isAr) {
                                            "تنبيه: سيؤدي خيار الاستبدال الكامل إلى استبدال بياناتك المحلية الحالية بهذه النسخة (${snap.documentCount} ملف)."
                                        } else {
                                            "${com.example.core.uiLabel("Warning: Full Replace overwrites current local records with this snapshot")} (${snap.documentCount} ${com.example.core.uiLabel("files")})."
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
            if (selectedSnapshot != null && !isLoading) {
                Button(
                    onClick = { onConfirmRestore(selectedSnapshot, selectedStrategy) },
                    modifier = Modifier.testTag("confirm_restore_snapshot_button")
                ) {
                    Text(if (isAr) "بدء الاستعادة الآمنة" else com.example.core.uiLabel("Start Verified Restore"))
                }
            } else {
                TextButton(onClick = onRefresh) {
                    Text(if (isAr) "تحديث" else com.example.core.uiLabel("Refresh"))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isAr) "إغلاق" else com.example.core.uiLabel("Close"))
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BackupHistoryDialog(
    onReview: (BackupSnapshotEntry) -> Unit,
    busyElsewhere: Boolean,
    onEditSnapshot: (String, String?, (Boolean) -> Unit) -> Unit,
    language: AppLanguage,
    snapshots: List<BackupSnapshotEntry>,
    isLoading: Boolean,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit
) {
    val isAr = language == AppLanguage.AR
    var query by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<BackupSnapshotEntry?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    editing?.let { entry ->
        var name by remember(entry.snapshotId) { mutableStateOf(entry.label) }
        AlertDialog(
            onDismissRequest = { if (!busy) editing = null },
            title = { Text(if (deleting) (if (isAr) "حذف النسخة القديمة؟" else "${com.example.core.uiLabel("Delete older backup")}?")
                else (if (isAr) "تسمية النسخة" else com.example.core.uiLabel("Rename backup"))) },
            text = {
                if (deleting) Text(entry.label + " " + formatBackupTimestamp(entry.createdAtMillis) +
                    if (isAr) " — لا يمكن التراجع عن الحذف من Drive." else " — ${com.example.core.uiLabel("Deletion from Drive cannot be undone")}.")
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
                            else "${com.example.core.uiLabel("Could not complete the change. Refresh history and check Drive")}.",
                            android.widget.Toast.LENGTH_LONG).show()
                    }
                }) { Text(if (deleting) (if (isAr) "حذف" else com.example.core.uiLabel("Delete")) else (if (isAr) "حفظ" else com.example.core.uiLabel("Save"))) }
            },
            dismissButton = { TextButton(enabled = !busy, onClick = { editing = null }) {
                Text(if (isAr) "إلغاء" else com.example.core.uiLabel("Cancel"))
            } }
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isAr) "إدارة النسخ الاحتياطية" else com.example.core.uiLabel("Backup history"), fontWeight = FontWeight.Bold) },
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
                        Text(if (isAr) "جارٍ التحميل..." else "${com.example.core.uiLabel("Loading history")}...")
                    }
                } else if (snapshots.isEmpty()) {
                    Text(
                        text = if (isAr) "لا توجد نسخ احتياطية محفوظة بعد." else "${com.example.core.uiLabel("No cloud snapshots recorded yet")}.",
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    if (snapshots.size > 3 || query.isNotEmpty()) {
                        androidx.compose.material3.OutlinedTextField(
                            value = query, onValueChange = { query = it }, singleLine = true,
                            placeholder = { Text(if (isAr) "الاسم أو التاريخ" else com.example.core.uiLabel("Name or date")) },
                            modifier = Modifier.testTag("backup_search")
                        )
                    }
                    val matches = snapshots.filter { it.matchesBackupQuery(query) }
                    if (matches.isEmpty()) Text(if (isAr) "لا توجد نتائج" else com.example.core.uiLabel("No matches"))
                    matches.forEach { snap ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                val latest = snap.slot.equals("latest", true)
                                val date = formatBackupTimestamp(snap.createdAtMillis)
                                Text(snap.label.ifBlank { date }, fontWeight = FontWeight.Bold)
                                if (snap.label.isNotBlank()) Text(date, style = MaterialTheme.typography.bodySmall)
                                val status = if (latest) (if (isAr) "الأحدث • " else "${com.example.core.uiLabel("Latest")} • ") else ""
                                Text(status + formatBytesHuman(snap.totalBackupBytes) +
                                    if (isAr) " • ${snap.documentCount} ملف" else " • ${snap.documentCount} ${com.example.core.uiLabel("files")}",
                                    style = MaterialTheme.typography.bodySmall)
                                FlowRow {
                                    TextButton(enabled = !busyElsewhere, onClick = { onReview(snap) },
                                        modifier = Modifier.testTag("backup_restore_${snap.snapshotId}")) {
                                        Text(if (isAr) "استعادة" else com.example.core.uiLabel("Restore"))
                                    }
                                    if (snap.slot != "legacy") TextButton(enabled = !busyElsewhere, onClick = { deleting = false; editing = snap }) {
                                        Text(if (isAr) "تسمية" else com.example.core.uiLabel("Rename"))
                                    }
                                    if (!latest && snap.slot != "legacy") TextButton(enabled = !busyElsewhere, onClick = { deleting = true; editing = snap }) {
                                        Text(if (isAr) "حذف" else com.example.core.uiLabel("Delete"), color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onRefresh) { Text(if (isAr) "تحديث" else com.example.core.uiLabel("Refresh")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(if (isAr) "إغلاق" else com.example.core.uiLabel("Close")) }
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
    BackupFrequency.ON_CHANGES -> if (isAr) "عند التغيير (٥ دقائق)" else com.example.core.uiLabel("On Changes") + " (5 min)"
    BackupFrequency.DAILY -> if (isAr) "يومياً" else com.example.core.uiLabel("Daily")
    BackupFrequency.WEEKLY -> if (isAr) "أسبوعياً" else com.example.core.uiLabel("Weekly")
    BackupFrequency.MANUAL_ONLY -> if (isAr) "يدوي فقط" else com.example.core.uiLabel("Manual")
}

private fun strategyLabel(strategy: ConflictResolutionStrategy, isAr: Boolean): String = when (strategy) {
    ConflictResolutionStrategy.KEEP_NEWER -> if (isAr) "دمج والاحتفاظ بالأحدث (موصى به)" else "${com.example.core.uiLabel("Merge & Keep Newer (Recommended")})"
    ConflictResolutionStrategy.REPLACE_LOCAL -> if (isAr) "استبدال جميع البيانات المحلية بالنسخة" else com.example.core.uiLabel("Replace Local Data Completely")
    ConflictResolutionStrategy.SKIP_EXISTING -> if (isAr) "إضافة المفقود فقط وتجاهل الموجود محلياً" else "${com.example.core.uiLabel("Add Missing Items Only (Skip Existing")})"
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

internal fun BackupSnapshotEntry.matchesBackupQuery(query: String): Boolean {
    val term = query.trim()
    return term.isEmpty() || label.contains(term, ignoreCase = true) ||
        formatBackupTimestamp(createdAtMillis).contains(term, ignoreCase = true)
}


@Composable
internal fun RestoreDriveLinkDialog(language: AppLanguage, onDismiss: () -> Unit, onRestore: (String) -> Unit) {
    val isAr = language == AppLanguage.AR
    var link by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isAr) "استعادة من رابط Drive" else "Restore from Drive link") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (isAr) "الصق رابط مجلد النسخة القديمة أو ملف manifest.json أو أرشيف ZIP. سيتم التحقق من ملكيتك للنسخة، ودمج بياناتها مع حسابك دون حذف النسخة الأصلية."
                    else "Paste the backup folder, manifest.json or ZIP link. Ownership will be verified and data merged without deleting the original backup.")
                OutlinedTextField(value = link, onValueChange = { link = it },
                    singleLine = true, modifier = Modifier.fillMaxWidth().testTag("restore_drive_link_input"),
                    label = { Text(if (isAr) "رابط Google Drive" else "Google Drive link") })
            }
        },
        confirmButton = { TextButton(onClick = { onRestore(link.trim()) }, enabled = link.isNotBlank(),
            modifier = Modifier.testTag("restore_drive_link_confirm")) {
            Text(if (isAr) "استعادة" else "Restore")
        } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(if (isAr) "إلغاء" else "Cancel") } }
    )
}
