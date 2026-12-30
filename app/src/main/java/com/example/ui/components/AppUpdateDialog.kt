package com.example.ui.components

import com.example.ui.components.KnowraDialog as Dialog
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

    var details by rememberSaveable(manifest.versionCode) { mutableStateOf(false) }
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
            shape = com.example.ui.components.KnowraDialogShape,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            tonalElevation = 0.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("scholarai_app_update_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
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
                        ScholarAtelierMonogram(size = 46.dp)
                        Column {
                            Text(
                                text = if (isAr) "تحديث Knowra" else com.example.core.uiLabel("Knowra update"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "v${manifest.versionName}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (updateState.isMandatory) ScholarStatusBadge(
                        label = if (isAr) "إلزامي" else com.example.core.uiLabel("Required"), tone = ScholarBadgeTone.WARNING
                    )
                }

                // Mandatory Explanation Banner (Never force-closes the app)
                if (updateState.isMandatory) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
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
                                    "تحديث مطلوب لاستمرار التوافق والأمان."
                                } else {
                                    "${com.example.core.uiLabel("Required update for compatibility and security")}."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = semantic.onWarningContainer
                            )
                        }
                    }
                }

                TextButton(onClick = { details = !details }, modifier = Modifier.testTag("update_details_toggle")) {
                    Text(if (details) {
                        if (isAr) "عرض أقل" else com.example.core.uiLabel("See less")
                    } else if (isAr) "عرض المزيد" else com.example.core.uiLabel("See more"))
                }
                androidx.compose.animation.AnimatedVisibility(visible = details) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(manifest.apkFileName, style = MaterialTheme.typography.labelSmall)
                        // Version Comparison & File Size Metadata Strip
                        Surface(
                            shape = RoundedCornerShape(16.dp),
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
                                        text = if (isAr) "الإصدار الحالي المثبت:" else "${com.example.core.uiLabel("Installed Version")}:",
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
                                        text = if (isAr) "الإصدار الجديد:" else "${com.example.core.uiLabel("New Version")}:",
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
                                            text = if (isAr) "حجم التحديث:" else "${com.example.core.uiLabel("Update Size")}:",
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
                                    text = if (isAr) "ملاحظات الإصدار:" else "${com.example.core.uiLabel("Release Notes")}:",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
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

                    }
                }

                // Dynamic Stage Status Section (Downloading, Verifying, Ready to Install, Permission Required, Error)
                when (updateState.stage) {
                    UpdateProcessStage.DOWNLOADING -> {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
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
                                        text = if (isAr) "جارٍ تنزيل حزمة التحديث..." else "${com.example.core.uiLabel("Downloading APK package")}...",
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
                            shape = RoundedCornerShape(16.dp),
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
                                        text = if (isAr) "جارٍ التحقق من الحزمة..." else "${com.example.core.uiLabel("Verifying update package")}...",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = if (isAr) "التحقق من SHA-256 والتوقيع" else com.example.core.uiLabel("Checking SHA-256 & signature"),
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
                            shape = RoundedCornerShape(16.dp),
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
                                        text = if (isAr) "تم التحقق — جاهز للتثبيت" else com.example.core.uiLabel("Verified — ready to install"),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = semantic.onSuccessContainer
                                    )
                                    if (updateState.stage == UpdateProcessStage.INSTALL_CANCELLED) {
                                        Text(
                                            text = if (isAr) "أُلغي التثبيت. الملف جاهز لإعادة المحاولة." else "${com.example.core.uiLabel("Install cancelled. File is ready to install")}.",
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
                            shape = RoundedCornerShape(16.dp),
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
                                        "اسمح بتثبيت التحديثات من Knowra ثم عد للإكمال."
                                    } else {
                                        "${com.example.core.uiLabel("Allow installs from Knowra, then return to continue")}."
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
                                shape = RoundedCornerShape(16.dp),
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
                        shape = RoundedCornerShape(16.dp),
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
                            text = if (isAr) "تذكيري لاحقاً" else com.example.core.uiLabel("Remind Me Later"),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }

                    when (updateState.stage) {
                        UpdateProcessStage.READY_TO_INSTALL,
                        UpdateProcessStage.INSTALLING,
                        UpdateProcessStage.INSTALL_CANCELLED -> {
                            Button(
                                onClick = onInstallVerifiedApkClick,
                                shape = RoundedCornerShape(16.dp),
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
                                    text = if (isAr) "تثبيت التحديث" else com.example.core.uiLabel("Install Update"),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        UpdateProcessStage.PERMISSION_REQUIRED -> {
                            Button(
                                onClick = onGrantInstallPermissionClick,
                                shape = RoundedCornerShape(16.dp),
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
                                    text = if (isAr) "منح الإذن" else com.example.core.uiLabel("Grant Permission"),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        else -> {
                            Button(
                                onClick = onUpdateNowClick,
                                enabled = !isBusy,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .weight(1.15f)
                                    .height(ScholarSizes.buttonHeight)
                                    .testTag("update_dialog_update_now_button")
                            ) {
                                Icon(
                                    imageVector = if (updateState.stage == UpdateProcessStage.ERROR || updateState.hasPartialResumableDownload) {
                                        Icons.Rounded.Refresh
                                    } else {
                                        ReaderIcons.FileDown
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = when {
                                        updateState.hasPartialResumableDownload -> {
                                            if (isAr) "استئناف التنزيل" else com.example.core.uiLabel("Resume Update")
                                        }
                                        updateState.stage == UpdateProcessStage.ERROR -> {
                                            if (isAr) "إعادة المحاولة" else com.example.core.uiLabel("Retry Update")
                                        }
                                        else -> {
                                            if (isAr) "التحديث الآن" else com.example.core.uiLabel("Update Now")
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
            shape = com.example.ui.components.KnowraDialogShape,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            tonalElevation = 0.dp,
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
                        text = if (isAr) "إعداد رابط ملف التحديث (update.json)" else com.example.core.uiLabel("Configure Update Manifest Endpoint"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                val isDriveFolderLink = inputText.contains("drive.google.com/drive/", ignoreCase = true) &&
                    inputText.contains("/folders/", ignoreCase = true)

                Text(
                    text = if (isAr) {
                        "أدخل رابط ملف update.json أو معرّف Google Drive (تأكد من مشاركة الملف للعرض)."
                    } else {
                        "${com.example.core.uiLabel("Enter the update.json URL or Google Drive File ID (shared as Viewer")})."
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
                            if (isAr) "رابط ملف update.json أو File ID" else com.example.core.uiLabel("update.json URL or Drive File ID")
                        )
                    },
                    supportingText = if (isDriveFolderLink) {
                        {
                            Text(
                                text = if (isAr) {
                                    "هذا رابط مجلد Drive وليس رابط ملف update.json. افتح المجلد وانسخ رابط ملف update.json نفسه."
                                } else {
                                    "${com.example.core.uiLabel("This is a Drive folder link. Open the folder and copy the share link of update.json itself")}."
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
                        Text(if (isAr) "إلغاء" else com.example.core.uiLabel("Cancel"))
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
                        Text(if (isAr) "حفظ" else com.example.core.uiLabel("Save"))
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
