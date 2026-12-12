package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeviceThermostat
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.ocr.DeviceCompatibilityOutcome
import com.example.domain.ocr.DeviceOcrCompatibilityReport
import com.example.domain.ocr.LocalOcrModelStatus
import com.example.domain.ocr.LocalOcrPerformanceProfile
import com.example.domain.ocr.LocalOcrSessionState
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ScholarAmberLight
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.SuccessGreen
import java.util.Locale

@Composable
internal fun LocalOcrDeviceCompatibilityPanel(
    isArabic: Boolean,
    report: DeviceOcrCompatibilityReport,
    onRefreshDiagnostics: () -> Unit
) {
    val caps = report.capabilities
    val outcomeColor = when (report.outcome) {
        DeviceCompatibilityOutcome.FULLY_COMPATIBLE -> SuccessGreen
        DeviceCompatibilityOutcome.PARTIALLY_COMPATIBLE -> ScholarAmberLight
        DeviceCompatibilityOutcome.NOT_COMPATIBLE -> MaterialTheme.colorScheme.error
    }
    val outcomeBadge = when (report.outcome) {
        DeviceCompatibilityOutcome.FULLY_COMPATIBLE ->
            if (isArabic) "متوافق بالكامل" else "Fully Compatible"
        DeviceCompatibilityOutcome.PARTIALLY_COMPATIBLE ->
            if (isArabic) "متوافق جزئياً • آمن" else "Partially Compatible"
        DeviceCompatibilityOutcome.NOT_COMPATIBLE ->
            if (isArabic) "غير متوافق" else "Not Compatible"
    }

    val ramText = if (caps.totalRamBytes > 0L) {
        String.format(Locale.US, "%.1f GB (%.1f GB free)", caps.totalRamGb, caps.availableRamGb)
    } else {
        if (isArabic) "غير متاح" else "N/A"
    }
    val storageText = if (caps.availableStorageBytes > 0L) {
        String.format(Locale.US, "%.2f GB", caps.availableStorageGb)
    } else {
        if (isArabic) "غير متاح" else "N/A"
    }
    val abiText = caps.supportedAbis.firstOrNull().orEmpty().ifBlank { "unknown" }

    Surface(
        shape = RoundedCornerShape(ScholarRadius.xs),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, outcomeColor.copy(alpha = 0.42f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("local_ocr_compatibility_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = when (report.outcome) {
                            DeviceCompatibilityOutcome.FULLY_COMPATIBLE -> Icons.Rounded.CheckCircle
                            DeviceCompatibilityOutcome.PARTIALLY_COMPATIBLE -> Icons.Rounded.Memory
                            DeviceCompatibilityOutcome.NOT_COMPATIBLE -> Icons.Rounded.WarningAmber
                        },
                        contentDescription = outcomeBadge,
                        tint = outcomeColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (isArabic) report.headlineAr else report.headlineEn,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(ScholarRadius.xs),
                        color = outcomeColor.copy(alpha = 0.14f),
                        modifier = Modifier.testTag("local_ocr_compatibility_badge")
                    ) {
                        Text(
                            text = outcomeBadge,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = outcomeColor,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    IconButton(
                        onClick = onRefreshDiagnostics,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("local_ocr_recheck_device_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = if (isArabic) "إعادة فحص الجهاز" else "Re-check device",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Detected dynamic hardware specs (never hardcoded)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                DeviceSpecRow(
                    label = if (isArabic) "المعالج / البنية" else "Chipset / ABI",
                    value = "${caps.displayChipset} • $abiText (${caps.cpuCoreCount}c)"
                )
                DeviceSpecRow(
                    label = if (isArabic) "النظام" else "OS Environment",
                    value = caps.displayOsEnvironment
                )
                DeviceSpecRow(
                    label = if (isArabic) "الرسوميات / APIs" else "GPU / APIs",
                    value = "${caps.displayGpu} • ${caps.supportedApisSummary}"
                )
                DeviceSpecRow(
                    label = if (isArabic) "الذاكرة / التخزين" else "RAM / Storage",
                    value = "$ramText • $storageText"
                )
                DeviceSpecRow(
                    label = if (isArabic) "الحرارة / المحرك" else "Thermal / Runtime",
                    value = "${if (isArabic) caps.thermalLevel.labelAr else caps.thermalLevel.labelEn} • ${
                        if (isArabic) report.recommendedRuntimeAr else report.recommendedRuntimeEn
                    }"
                )
            }

            Text(
                text = if (isArabic) report.detailReasonAr else report.detailReasonEn,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            val warnings = if (isArabic) report.warningsAr else report.warningsEn
            warnings.forEach { warning ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = ScholarAmberLight,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(12.dp)
                    )
                    Text(
                        text = warning,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (report.outcome != DeviceCompatibilityOutcome.FULLY_COMPATIBLE) {
                Text(
                    text = if (isArabic) report.minimumRequirementsAr else report.minimumRequirementsEn,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                )
            }
        }
    }
}

@Composable
private fun DeviceSpecRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 8.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun LocalOcrGovernanceControls(
    isArabic: Boolean,
    localStatus: LocalOcrModelStatus,
    onToggleAutoProfile: (Boolean) -> Unit,
    onSelectProfile: (LocalOcrPerformanceProfile) -> Unit,
    onToggleLocalOnlyMode: (Boolean) -> Unit,
    onClearCircuitBreaker: () -> Unit,
    onPauseSession: () -> Unit,
    onResumeSession: () -> Unit,
    onCancelSession: () -> Unit,
    onUnloadModelRam: () -> Unit
) {
    val telemetry = localStatus.telemetry

    // 1) Circuit-breaker load failure banner (prevents repeated freezes on incompatible setups)
    if (localStatus.loadFailureBlockedReason.isNotBlank()) {
        Surface(
            shape = RoundedCornerShape(ScholarRadius.xs),
            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("local_ocr_circuit_breaker_banner")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = if (isArabic) {
                        "تم إيقاف التحميل التلقائي لحماية الجهاز بعد فشل سابق:"
                    } else {
                        "Load-failure protection active (auto-retry blocked to prevent freezes):"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
                Text(
                    text = localStatus.loadFailureBlockedReason,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
                OutlinedButton(
                    onClick = onClearCircuitBreaker,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("local_ocr_reset_guard_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (isArabic) "إعادة تعيين الحماية" else "Reset Guard & Retry")
                }
            }
        }
    }

    // 2) Adaptive Performance Profiles (Auto / Battery Saver / Balanced / Performance)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Speed,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = if (isArabic) {
                    "ملف الأداء التكيفي (يحمي الذاكرة والحرارة)"
                } else {
                    "Adaptive Performance Profile (RAM & Thermal Guard)"
                },
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .testTag("local_ocr_profile_row"),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(
                selected = localStatus.autoSelectProfile,
                onClick = { onToggleAutoProfile(!localStatus.autoSelectProfile) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                },
                label = {
                    Text(
                        text = if (isArabic) "تلقائي" else "Auto",
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1
                    )
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("local_ocr_profile_auto")
            )
            LocalOcrPerformanceProfile.entries.forEach { profile ->
                val selected = !localStatus.autoSelectProfile && localStatus.performanceProfile == profile
                val detailSuffix = "${profile.maxImageSidePx}px"
                FilterChip(
                    selected = selected,
                    onClick = { onSelectProfile(profile) },
                    label = {
                        Text(
                            text = "${if (isArabic) profile.labelAr else profile.labelEn} ($detailSuffix)",
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1
                        )
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("local_ocr_profile_${profile.storageKey}")
                )
            }
        }
    }

    // 3) Strict Local-Only Mode Toggle (never silently sends any page to Cloud / Gemini!)
    Surface(
        shape = RoundedCornerShape(ScholarRadius.xs),
        color = if (localStatus.localOnlyMode) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLowest
        },
        border = BorderStroke(
            1.dp,
            if (localStatus.localOnlyMode) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("local_ocr_only_mode_row")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = if (isArabic) "وضع محلي فقط" else "Strict Local-Only Mode",
                    tint = if (localStatus.localOnlyMode) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Column {
                    Text(
                        text = if (isArabic) "وضع محلي فقط (منع السحابة)" else "Strict Local-Only Mode",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (isArabic) {
                            "يمنع إرسال أي صفحة إلى Baidu Cloud أو Gemini تلقائياً حتى لو توقف المعالج المحلي."
                        } else {
                            "Never silently sends pages to Baidu Cloud or Gemini even if local OCR pauses."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Switch(
                checked = localStatus.localOnlyMode,
                onCheckedChange = onToggleLocalOnlyMode,
                modifier = Modifier.testTag("local_ocr_only_mode_toggle")
            )
        }
    }

    // 4) Active Session Controls (Pause / Resume / Cancel)
    val isSessionActive = telemetry.sessionState == LocalOcrSessionState.RUNNING ||
        telemetry.sessionState == LocalOcrSessionState.PAUSED_BY_USER ||
        telemetry.sessionState == LocalOcrSessionState.THROTTLED_THERMAL ||
        telemetry.sessionState == LocalOcrSessionState.LOADING_MODEL

    if (isSessionActive) {
        val isPaused = telemetry.sessionState == LocalOcrSessionState.PAUSED_BY_USER
        Surface(
            shape = RoundedCornerShape(ScholarRadius.xs),
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("local_ocr_session_controls")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = when (telemetry.sessionState) {
                        LocalOcrSessionState.LOADING_MODEL -> if (isArabic) "جارٍ تحميل النموذج..." else "Loading model..."
                        LocalOcrSessionState.PAUSED_BY_USER -> if (isArabic) "متوقف مؤقتاً" else "Paused by user"
                        LocalOcrSessionState.THROTTLED_THERMAL -> if (isArabic) "تهدئة حرارية..." else "Thermal cooldown..."
                        else -> if (isArabic) "جارٍ المسح المحلي..." else "Local OCR running..."
                    },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.weight(1f)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = { if (isPaused) onResumeSession() else onPauseSession() },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("local_ocr_pause_resume_button")
                    ) {
                        Icon(
                            imageVector = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (isPaused) {
                                if (isArabic) "استئناف" else "Resume"
                            } else {
                                if (isArabic) "إيقاف مؤقت" else "Pause"
                            },
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    IconButton(
                        onClick = onCancelSession,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("local_ocr_cancel_session_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = if (isArabic) "إلغاء جلسة OCR" else "Cancel OCR session",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }

    // 5) Measured Real-Device Telemetry & Quick RAM Release
    if (localStatus.isModelFilePresent || telemetry.totalMeasuredPages > 0 || telemetry.lastModelLoadTimeMs > 0L) {
        Surface(
            shape = RoundedCornerShape(ScholarRadius.xs),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("local_ocr_telemetry_strip")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeviceThermostat,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (isArabic) "القياسات الفعلية على الجهاز" else "Measured Device Telemetry",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    OutlinedButton(
                        onClick = onUnloadModelRam,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("local_ocr_unload_ram_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CleaningServices,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (isArabic) "تحرير RAM" else "Unload RAM",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
                val loadStr = if (telemetry.lastModelLoadTimeMs > 0L) {
                    String.format(Locale.US, "%.1fs", telemetry.lastModelLoadTimeMs / 1000.0)
                } else "—"
                val avgStr = if (telemetry.avgPageLatencyMs > 0L) {
                    String.format(Locale.US, "%.1fs/pg", telemetry.avgPageLatencyMs / 1000.0)
                } else "—"
                val peakRamStr = if (telemetry.peakObservedUsedRamMb > 0L) {
                    "${telemetry.peakObservedUsedRamMb} MB"
                } else "—"
                val backendStr = telemetry.activeBackendLabel.ifBlank {
                    if (isArabic) localStatus.preferredAccelerator.labelAr
                    else localStatus.preferredAccelerator.labelEn
                }
                DeviceSpecRow(
                    label = if (isArabic) "وقت التحميل / متوسط الصفحة" else "Load / Avg Page",
                    value = "$loadStr • $avgStr (${telemetry.totalMeasuredPages} pg)"
                )
                DeviceSpecRow(
                    label = if (isArabic) "ذروة الذاكرة / المسار النشط" else "Peak RAM / Backend",
                    value = "$peakRamStr • $backendStr"
                )
                if (telemetry.lastSafetyNotice.isNotBlank()) {
                    Text(
                        text = telemetry.lastSafetyNotice,
                        style = MaterialTheme.typography.labelSmall,
                        color = ScholarAmberLight
                    )
                }
            }
        }
    }
}
