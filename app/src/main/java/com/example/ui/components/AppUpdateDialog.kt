package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.AppLanguage
import com.example.data.update.UpdateProcessStage
import com.example.data.update.UpdateUiState
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.ScholarSpacing
import com.example.ui.theme.scholarColors
import com.example.ui.theme.studioHairlineBorder
import java.util.Locale

/**
 * Polished ScholarAI Atelier In-App Update Dialog.
 *
 * Displays:
 * - Current installed version vs. new remote version (`versionName` & `versionCode`).
 * - Mandatory update banner when `isMandatory == true` (without force-closing the app).
 * - Release notes & formatted APK size (if available).
 * - Live download progress bar, SHA-256 + signing certificate verification state, and ready-to-install state.
 * - Unknown-source installation permission guidance (`ACTION_MANAGE_UNKNOWN_APP_SOURCES`).
 * - "Update Now" and "Remind Me Later" actions.
 */
@Composable
fun AppUpdateDialog(
    updateState: UpdateUiState,
    language: AppLanguage,
    onUpdateNowClick: () -> Unit,
    onInstallVerifiedApkClick: () -> Unit,
    onGrantInstallPermissionClick: () -> Unit,
    onRemindMeLaterClick: () -> Unit
) {
    val manifest = updateState.availableManifest ?: return
    val isAr = language == AppLanguage.AR
    val semantic = MaterialTheme.scholarColors
    val isBusy = updateState.stage == UpdateProcessStage.DOWNLOADING ||
        updateState.stage == UpdateProcessStage.VERIFYING

    Dialog(
        onDismissRequest = {
            if (!isBusy) {
                onRemindMeLaterClick()
            }
        },
        properties = DialogProperties(
            dismissOnBackPress = !isBusy,
            dismissOnClickOutside = !isBusy && !updateState.isMandatory
        )
    ) {
        Surface(
            shape = RoundedCornerShape(ScholarRadius.lg),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("scholarai_app_update_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(ScholarSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(ScholarSpacing.md)
            ) {
                // Header Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(ScholarRadius.sm),
                            color = semantic.obsidianSurface,
                            border = BorderStroke(1.dp, semantic.brassOnDark.copy(alpha = 0.5f)),
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SystemUpdate,
                                contentDescription = null,
                                tint = semantic.brassOnDark,
                                modifier = Modifier.padding(9.dp)
                            )
                        }
                        Column {
                            Text(
                                text = if (isAr) "تحديث جديد متاح لـ ScholarAI" else "ScholarAI Update Available",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = manifest.apkFileName,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    ScholarStatusBadge(
                        label = if (updateState.isMandatory) {
                            if (isAr) "إلزامي" else "Required"
                        } else {
                            "v${manifest.versionName}"
                        },
                        tone = if (updateState.isMandatory) ScholarBadgeTone.WARNING else ScholarBadgeTone.PRIMARY
                    )
                }

                // Mandatory Explanation Banner (Never force-closes the app)
                if (updateState.isMandatory) {
                    Surface(
                        shape = RoundedCornerShape(ScholarRadius.sm),
                        color = semantic.warningContainer,
                        border = BorderStroke(1.dp, semantic.warning.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("update_dialog_mandatory_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(ScholarSpacing.sm),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = semantic.warning,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = if (isAr) {
                                    "هذا التحديث مطلوب لضمان استمرار توافق ميزات الذكاء الاصطناعي والمزامنة بأمان. يمكنك حفظ عملك الحالي ثم التحديث الآن."
                                } else {
                                    "This update is required to maintain compatibility and security. You may save your current work and update now."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = semantic.onWarningContainer
                            )
                        }
                    }
                }

                // Version Comparison & File Size Metadata Strip
                Surface(
                    shape = RoundedCornerShape(ScholarRadius.sm),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = studioHairlineBorder(0.65f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(ScholarSpacing.sm),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (isAr) "الإصدار الحالي المثبت:" else "Installed Version:",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "v${updateState.installedVersionName} (${updateState.installedVersionCode})",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (isAr) "الإصدار الجديد:" else "New Version:",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "v${manifest.versionName} (${manifest.versionCode})",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (manifest.fileSizeBytes > 0L) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = if (isAr) "حجم التحديث:" else "Update Size:",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = formatBytesToMb(manifest.fileSizeBytes),
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "SHA-256:",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "${manifest.sha256.take(10)}…${manifest.sha256.takeLast(8)}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Release Notes Box
                if (manifest.releaseNotes.isNotBlank()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = if (isAr) "ملاحظات الإصدار:" else "Release Notes:",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Surface(
                            shape = RoundedCornerShape(ScholarRadius.sm),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            border = studioHairlineBorder(0.6f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 150.dp)
                        ) {
                            Text(
                                text = manifest.releaseNotes,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .verticalScroll(rememberScrollState())
                                    .padding(ScholarSpacing.sm)
                            )
                        }
                    }
                }

                // Dynamic Stage Status Section (Downloading, Verifying, Ready to Install, Permission Required, Error)
                when (updateState.stage) {
                    UpdateProcessStage.DOWNLOADING -> {
                        Surface(
                            shape = RoundedCornerShape(ScholarRadius.sm),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("update_dialog_downloading_section")
                        ) {
                            Column(
                                modifier = Modifier.padding(ScholarSpacing.sm),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (isAr) "جارٍ تنزيل حزمة التحديث..." else "Downloading APK package...",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "${updateState.downloadProgressPercent}%",
                                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                if (updateState.totalBytes > 0L) {
                                    LinearProgressIndicator(
                                        progress = { (updateState.downloadProgressPercent / 100f).coerceIn(0f, 1f) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(7.dp)
                                            .clip(RoundedCornerShape(ScholarRadius.pill))
                                    )
                                    Text(
                                        text = "${formatBytesToMb(updateState.downloadedBytes)} / ${formatBytesToMb(updateState.totalBytes)}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    LinearProgressIndicator(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(7.dp)
                                            .clip(RoundedCornerShape(ScholarRadius.pill))
                                    )
                                }
                            }
                        }
                    }

                    UpdateProcessStage.VERIFYING -> {
                        Surface(
                            shape = RoundedCornerShape(ScholarRadius.sm),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("update_dialog_verifying_section")
                        ) {
                            Row(
                                modifier = Modifier.padding(ScholarSpacing.sm),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.5.dp
                                )
                                Column {
                                    Text(
                                        text = if (isAr) "جارٍ التحقق من البصمة الرقمية SHA-256 وتوقيع التطبيق..." else "Verifying SHA-256 hash & APK signing certificate...",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = if (isAr) "حماية ضد الملفات التالفة أو غير الموقّعة" else "Ensuring package integrity before installation",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    UpdateProcessStage.READY_TO_INSTALL,
                    UpdateProcessStage.INSTALLING,
                    UpdateProcessStage.INSTALL_CANCELLED -> {
                        Surface(
                            shape = RoundedCornerShape(ScholarRadius.sm),
                            color = semantic.successContainer,
                            border = BorderStroke(1.dp, semantic.success.copy(alpha = 0.4f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("update_dialog_ready_to_install_section")
                        ) {
                            Row(
                                modifier = Modifier.padding(ScholarSpacing.sm),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.VerifiedUser,
                                    contentDescription = null,
                                    tint = semantic.success,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column {
                                    Text(
                                        text = if (isAr) "تم التحقق من SHA-256 والتوقيع بنجاح — جاهز للتثبيت" else "SHA-256 & Signing Certificate Verified — Ready to Install",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = semantic.onSuccessContainer
                                    )
                                    if (updateState.stage == UpdateProcessStage.INSTALL_CANCELLED) {
                                        Text(
                                            text = if (isAr) "تم إلغاء التثبيت سابقاً. الملف الموثّق جاهز للتثبيت في أي وقت دون إعادة تنزيل." else "Installation was cancelled earlier. The verified APK is ready to install without re-downloading.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = semantic.onSuccessContainer
                                        )
                                    }
                                }
                            }
                        }
                    }

                    UpdateProcessStage.PERMISSION_REQUIRED -> {
                        Surface(
                            shape = RoundedCornerShape(ScholarRadius.sm),
                            color = semantic.warningContainer,
                            border = BorderStroke(1.dp, semantic.warning.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("update_dialog_permission_required_section")
                        ) {
                            Row(
                                modifier = Modifier.padding(ScholarSpacing.sm),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Security,
                                    contentDescription = null,
                                    tint = semantic.warning,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = if (isAr) {
                                        "يتطلب نظام Android السماح بتثبيت التحديثات من هذا التطبيق. اضغط على «منح الإذن» لتفعيل الخيار ثم عد لإكمال التثبيت."
                                    } else {
                                        "Android requires permission to install app updates from ScholarAI. Tap 'Grant Permission' to enable it, then return to install."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    color = semantic.onWarningContainer
                                )
                            }
                        }
                    }

                    UpdateProcessStage.ERROR -> {
                        if (!updateState.errorMessage.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(ScholarRadius.sm),
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("update_dialog_error_section")
                            ) {
                                Row(
                                    modifier = Modifier.padding(ScholarSpacing.sm),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = updateState.errorMessage,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                            }
                        }
                    }

                    else -> Unit
                }

                // Action Buttons Row: "Update Now" & "Remind Me Later"
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onRemindMeLaterClick,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(ScholarRadius.sm),
                        modifier = Modifier
                            .weight(1f)
                            .height(ScholarSizes.buttonHeight)
                            .testTag("update_dialog_remind_later_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (isAr) "تذكيري لاحقاً" else "Remind Me Later",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }

                    when (updateState.stage) {
                        UpdateProcessStage.READY_TO_INSTALL,
                        UpdateProcessStage.INSTALLING,
                        UpdateProcessStage.INSTALL_CANCELLED -> {
                            Button(
                                onClick = onInstallVerifiedApkClick,
                                shape = RoundedCornerShape(ScholarRadius.sm),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary
                                ),
                                modifier = Modifier
                                    .weight(1.15f)
                                    .height(ScholarSizes.buttonHeight)
                                    .testTag("update_dialog_install_now_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (isAr) "تثبيت التحديث" else "Install Update",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        UpdateProcessStage.PERMISSION_REQUIRED -> {
                            Button(
                                onClick = onGrantInstallPermissionClick,
                                shape = RoundedCornerShape(ScholarRadius.sm),
                                modifier = Modifier
                                    .weight(1.15f)
                                    .height(ScholarSizes.buttonHeight)
                                    .testTag("update_dialog_grant_permission_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Security,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (isAr) "منح الإذن" else "Grant Permission",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        else -> {
                            Button(
                                onClick = onUpdateNowClick,
                                enabled = !isBusy,
                                shape = RoundedCornerShape(ScholarRadius.sm),
                                modifier = Modifier
                                    .weight(1.15f)
                                    .height(ScholarSizes.buttonHeight)
                                    .testTag("update_dialog_update_now_button")
                            ) {
                                Icon(
                                    imageVector = if (updateState.stage == UpdateProcessStage.ERROR || updateState.hasPartialResumableDownload) {
                                        Icons.Rounded.Refresh
                                    } else {
                                        Icons.Rounded.CloudDownload
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = when {
                                        updateState.hasPartialResumableDownload -> {
                                            if (isAr) "استئناف التنزيل" else "Resume Update"
                                        }
                                        updateState.stage == UpdateProcessStage.ERROR -> {
                                            if (isAr) "إعادة المحاولة" else "Retry Update"
                                        }
                                        else -> {
                                            if (isAr) "التحديث الآن" else "Update Now"
                                        }
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Dialog allowing configuration of the `update.json` HTTPS endpoint or Google Drive File ID
 * when not pre-injected via `BuildConfig`.
 */
@Composable
fun ConfigureUpdateEndpointDialog(
    currentEndpoint: String,
    language: AppLanguage,
    onSaveEndpoint: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val isAr = language == AppLanguage.AR
    var inputText by rememberSaveable(currentEndpoint) { mutableStateOf(currentEndpoint) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(ScholarRadius.lg),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("configure_update_endpoint_dialog")
        ) {
            Column(
                modifier = Modifier.padding(ScholarSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(ScholarSpacing.md)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Link,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = if (isAr) "إعداد رابط ملف التحديث (update.json)" else "Configure Update Manifest Endpoint",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                val isDriveFolderLink = inputText.contains("drive.google.com/drive/", ignoreCase = true) &&
                    inputText.contains("/folders/", ignoreCase = true)

                Text(
                    text = if (isAr) {
                        "الصق رابط مشاركة ملف update.json من Google Drive (مثل drive.google.com/file/d/.../view) أو معرّف الملف (File ID) أو رابط Cloudflare Worker. سيتم تحويل رابط Drive تلقائياً للتنزيل المباشر — تأكد من مشاركة الملف كـ «أي شخص لديه الرابط ← عارض» وليس رابط المجلد."
                    } else {
                        "Paste the Google Drive share link of the update.json file (e.g. drive.google.com/file/d/.../view), its Drive File ID, or your Cloudflare Worker /v1/update/manifest URL. Drive file links are auto-converted for raw download — ensure the file (not a folder) is shared as 'Anyone with the link (Viewer)'."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    isError = isDriveFolderLink,
                    label = {
                        Text(
                            if (isAr) "رابط ملف update.json أو File ID" else "update.json URL or Drive File ID"
                        )
                    },
                    supportingText = if (isDriveFolderLink) {
                        {
                            Text(
                                text = if (isAr) {
                                    "هذا رابط مجلد Drive وليس رابط ملف update.json. افتح المجلد وانسخ رابط ملف update.json نفسه."
                                } else {
                                    "This is a Drive folder link. Open the folder and copy the share link of update.json itself."
                                },
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    } else null,
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("update_endpoint_input_field")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(if (isAr) "إلغاء" else "Cancel")
                    }
                    Spacer(Modifier.width(8.dp))
                    FilledTonalButton(
                        onClick = {
                            onSaveEndpoint(inputText.trim())
                            onDismiss()
                        },
                        enabled = !isDriveFolderLink,
                        modifier = Modifier.testTag("save_update_endpoint_button")
                    ) {
                        Text(if (isAr) "حفظ" else "Save")
                    }
                }
            }
        }
    }
}

private fun formatBytesToMb(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes.toDouble() / (1024.0 * 1024.0)
    return String.format(Locale.US, "%.1f MB", mb)
}
