package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.AppLanguage
import com.example.domain.pdf.HandwritingToolSettings
import com.example.domain.pdf.StylusHardwareEventBus
import com.example.domain.pdf.StylusShortcutAction
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.studioHairlineBorder
import kotlin.math.roundToInt

private enum class StylusBindingField {
    DOUBLE_TAP,
    BUTTON_LONG_PRESS,
    MAIN_BUTTON_CLICK,
    SECONDARY_BUTTON_CLICK,
    SWIPE_UP_DOWN
}

/**
 * Clean, FreeNote/GoodNotes-inspired "Handwriting Tool Settings" dialog.
 *
 * Includes:
 * 1. Pen Sensitivity slider (live stroke responsiveness & pressure curve)
 * 2. Eraser Sensitivity slider (live eraser hit radius with visual size preview)
 * 3. Grouped Stylus Shortcut bindings:
 *    - Huawei / Honor / OPPO / vivo / Xiaomi Stylus: Stylus (Double Tap) + On-screen double tap toggle
 *    - Lenovo Stylus / vivo Pen / Samsung S Pen: Button (Long Press)
 *    - OPPO Pencil 3 / 2 & Xiaomi Stylus / vivo Pencil 2S: Main Button & Secondary Button (Single Click)
 *    - Xiaomi Focus Pen Pro: Up/Down Swipe
 */
@Composable
fun HandwritingToolSettingsDialog(
    settings: HandwritingToolSettings,
    language: AppLanguage = AppLanguage.AR,
    onUpdateSettings: (HandwritingToolSettings) -> Unit,
    onDismiss: () -> Unit
) {
    val isAr = language == AppLanguage.AR
    var pickingField by remember { mutableStateOf<StylusBindingField?>(null) }
    var isListeningForHardwareBind by remember { mutableStateOf(false) }
    var lastCapturedMessage by remember { mutableStateOf<String?>(null) }
    val hardwareCaps by StylusHardwareEventBus.capabilities.collectAsStateWithLifecycle()

    DisposableEffect(isListeningForHardwareBind) {
        StylusHardwareEventBus.isCapturingCustomBinding = isListeningForHardwareBind
        onDispose {
            StylusHardwareEventBus.isCapturingCustomBinding = false
        }
    }

    LaunchedEffect(isListeningForHardwareBind, settings) {
        if (!isListeningForHardwareBind) return@LaunchedEffect
        StylusHardwareEventBus.capturedEvents.collect { captured ->
            if (captured.keyCode > 0) {
                onUpdateSettings(settings.copy(customDoubleTapKeyCode = captured.keyCode))
                lastCapturedMessage = if (isAr) {
                    "✓ تم ربط القلم بنجاح (${captured.summary})"
                } else {
                    "✓ Bound stylus automatically (${captured.summary})"
                }
            } else {
                lastCapturedMessage = if (isAr) {
                    "✓ تم استقبال إشارة القلم بنجاح (${captured.summary})"
                } else {
                    "✓ Stylus signal received (${captured.summary})"
                }
            }
            isListeningForHardwareBind = false
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(ScholarRadius.xl),
            color = MaterialTheme.colorScheme.surface,
            border = studioHairlineBorder(0.85f),
            tonalElevation = 2.dp,
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 580.dp)
                .heightIn(max = 760.dp)
                .testTag("handwriting_tool_settings_dialog")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            if (pickingField != null) pickingField = null else onDismiss()
                        },
                        modifier = Modifier
                            .size(ScholarSizes.minTouchTarget)
                            .testTag("handwriting_settings_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = if (isAr) "رجوع" else "Back"
                        )
                    }
                    Text(
                        text = when {
                            pickingField != null -> if (isAr) "اختر الوظيفة المطلوبة" else "Select Stylus Action"
                            isAr -> "إعدادات القلم والستيلس"
                            else -> "Handwriting Tool Settings"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    if (pickingField == null) {
                        TextButton(
                            onClick = { onUpdateSettings(HandwritingToolSettings()) },
                            modifier = Modifier.testTag("handwriting_settings_reset_button")
                        ) {
                            Text(if (isAr) "افتراضي" else "Reset")
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                val activeField = pickingField
                if (activeField != null) {
                    // Action Picker Sub-Screen
                    val currentSelected = when (activeField) {
                        StylusBindingField.DOUBLE_TAP -> settings.stylusDoubleTapAction
                        StylusBindingField.BUTTON_LONG_PRESS -> settings.stylusButtonLongPressAction
                        StylusBindingField.MAIN_BUTTON_CLICK -> settings.stylusMainButtonAction
                        StylusBindingField.SECONDARY_BUTTON_CLICK -> settings.stylusSecondaryButtonAction
                        StylusBindingField.SWIPE_UP_DOWN -> settings.stylusSwipeAction
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StylusShortcutAction.entries.forEach { action ->
                            val isSelected = action == currentSelected
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surface,
                                border = BorderStroke(
                                    width = if (isSelected) 1.5.dp else 1.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        val updated = when (activeField) {
                                            StylusBindingField.DOUBLE_TAP ->
                                                settings.copy(stylusDoubleTapAction = action)
                                            StylusBindingField.BUTTON_LONG_PRESS ->
                                                settings.copy(stylusButtonLongPressAction = action)
                                            StylusBindingField.MAIN_BUTTON_CLICK ->
                                                settings.copy(stylusMainButtonAction = action)
                                            StylusBindingField.SECONDARY_BUTTON_CLICK ->
                                                settings.copy(stylusSecondaryButtonAction = action)
                                            StylusBindingField.SWIPE_UP_DOWN ->
                                                settings.copy(stylusSwipeAction = action)
                                        }
                                        onUpdateSettings(updated)
                                        pickingField = null
                                    }
                                    .testTag("stylus_action_option_${action.name.lowercase()}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = if (isAr) action.titleAr else action.titleEn,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                                        else MaterialTheme.colorScheme.onSurface
                                    )
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // Main Handwriting Tool Settings View
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // SECTION 1: Pen Sensitivity & Eraser Sensitivity
                        SectionHeaderLabel(
                            text = if (isAr) "حساسية القلم والممحاة (Pen & Eraser Sensitivity)" else "Pen & Eraser Sensitivity"
                        )

                        Card(
                            shape = RoundedCornerShape(ScholarRadius.md),
                            border = studioHairlineBorder(0.72f),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                // Pen Sensitivity
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                                                imageVector = Icons.Rounded.Draw,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                text = if (isAr) "حساسية القلم (Pen Sensitivity)" else "Pen Sensitivity",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                        val penPct = (settings.penSensitivity * 100f).roundToInt()
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer
                                        ) {
                                            Text(
                                                text = "$penPct%",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = if (isAr) {
                                            "القيمة الأعلى تلتقط أدق حركات القلم وضغطه فوراً، والقيمة الأقل تزيد تنعيم الخط وثباته."
                                        } else {
                                            "Higher values respond faster to light pressure & micro-strokes; lower values add smoothing."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Slider(
                                        value = settings.penSensitivity,
                                        onValueChange = { next ->
                                            onUpdateSettings(settings.copy(penSensitivity = next))
                                        },
                                        valueRange = HandwritingToolSettings.MIN_PEN_SENSITIVITY..HandwritingToolSettings.MAX_PEN_SENSITIVITY,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("pen_sensitivity_slider")
                                    )
                                }

                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                                // Eraser Sensitivity
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                                                imageVector = Icons.Rounded.CleaningServices,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                text = if (isAr) "حساسية الممحاة (Eraser Sensitivity)" else "Eraser Sensitivity",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            // Live eraser tip size preview dot
                                            val previewDp = (10f + settings.eraserSensitivity * 8f).coerceIn(12f, 28f).dp
                                            Box(
                                                modifier = Modifier
                                                    .size(previewDp)
                                                    .clip(CircleShape)
                                                    .background(Color(0xFFE53935).copy(alpha = 0.22f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(4.dp)
                                                        .clip(CircleShape)
                                                        .background(Color(0xFFE53935))
                                                )
                                            }
                                            val eraserPct = (settings.eraserSensitivity * 100f).roundToInt()
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = MaterialTheme.colorScheme.errorContainer
                                            ) {
                                                Text(
                                                    text = "$eraserPct%",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = if (isAr) {
                                            "تتحكم في نطاق المسح واستجابة الممحاة (قيمة أقل لمسح دقيق، وأعلى لمسح سريع وواسع)."
                                        } else {
                                            "Controls eraser hit radius & sensitivity (lower for fine detail, higher for fast broad erasing)."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Slider(
                                        value = settings.eraserSensitivity,
                                        onValueChange = { next ->
                                            onUpdateSettings(settings.copy(eraserSensitivity = next))
                                        },
                                        valueRange = HandwritingToolSettings.MIN_ERASER_SENSITIVITY..HandwritingToolSettings.MAX_ERASER_SENSITIVITY,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("eraser_sensitivity_slider")
                                    )
                                }

                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                                // Palm Rejection (Stylus-Only Drawing)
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
                                        Icon(
                                            imageVector = Icons.Rounded.PanTool,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Column {
                                            Text(
                                                text = if (isAr) "الكتابة بالقلم فقط (Palm Rejection)" else "Stylus-Only Drawing (Palm Rejection)",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = if (isAr) {
                                                    "ارفع يدك براحة على الشاشة: قلم M-Pencil يكتب ويمسح فقط، بينما إصبعك يمرّر ويحرّك الصفحة."
                                                } else {
                                                    "Rest your palm naturally: stylus draws/erases while finger scrolls and pans."
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Switch(
                                        checked = settings.palmRejectionStylusOnly,
                                        onCheckedChange = { enabled ->
                                            onUpdateSettings(settings.copy(palmRejectionStylusOnly = enabled))
                                        },
                                        modifier = Modifier.testTag("palm_rejection_stylus_only_switch")
                                    )
                                }

                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                                // Opt-in Pressure-Activated Eraser (M-Pencil / Variable-Pressure Stylus)
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                                            Icon(
                                                imageVector = Icons.Rounded.CleaningServices,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.tertiary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Column {
                                                Text(
                                                    text = if (isAr) {
                                                        "تفعيل الممحاة بالضغط القوي على القلم (اختياري)"
                                                    } else {
                                                        "Pressure-Activated Eraser (Optional)"
                                                    },
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Text(
                                                    text = if (isAr) {
                                                        "عند الضغط بقوة على سن القلم فوق العتبة المحددة يتحوّل تلقائياً إلى الممحاة، ويعود للقلم فور تخفيف الضغط أو رفع القلم. يتطلب قلماً يدعم مستشعر ضغط حقيقي."
                                                    } else {
                                                        "Press firmly past the threshold to erase temporarily, then release to return to pen. Requires real variable stylus pressure."
                                                    },
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        Switch(
                                            checked = settings.pressureEraserEnabled,
                                            onCheckedChange = { enabled ->
                                                onUpdateSettings(settings.copy(pressureEraserEnabled = enabled))
                                            },
                                            modifier = Modifier.testTag("pressure_eraser_enabled_switch")
                                        )
                                    }

                                    // Honest live pressure telemetry badge
                                    val pressureStatusText = when {
                                        hardwareCaps.hasReliableVariablePressure -> if (isAr) {
                                            "✓ تم التحقق من ضغط حقيقي متغيّر (${(hardwareCaps.minObservedPressure * 100).roundToInt()}% – ${(hardwareCaps.maxObservedPressure * 100).roundToInt()}% | آخر قراءة: ${(hardwareCaps.lastObservedPressure * 100).roundToInt()}%)"
                                        } else {
                                            "✓ Variable pressure verified (${(hardwareCaps.minObservedPressure * 100).roundToInt()}% – ${(hardwareCaps.maxObservedPressure * 100).roundToInt()}% | last: ${(hardwareCaps.lastObservedPressure * 100).roundToInt()}%)"
                                        }
                                        hardwareCaps.pressureSamplesCount >= 4 -> if (isAr) {
                                            "⚠ القلم يرسل ضغطاً ثابتاً حالياً (${(hardwareCaps.lastObservedPressure * 100).roundToInt()}%). لن يتم تفعيل ممحاة الضغط لمنع المسح بالخطأ — استخدم النقر المزدوج على M-Pencil أو الممحاة اليدوية."
                                        } else {
                                            "⚠ Stylus reports constant pressure (${(hardwareCaps.lastObservedPressure * 100).roundToInt()}%). Pressure-eraser stays safely disabled — use M-Pencil double-tap or manual eraser."
                                        }
                                        else -> if (isAr) {
                                            "ℹ اكتب بضع ضربات خفيفة وقوية بالقلم لقياس مدى الضغط الحقيقي على جهازك."
                                        } else {
                                            "ℹ Write a few light & firm strokes with your stylus to verify real variable pressure."
                                        }
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (hardwareCaps.hasReliableVariablePressure) {
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = pressureStatusText,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (hardwareCaps.hasReliableVariablePressure) {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                        )
                                    }

                                    if (settings.pressureEraserEnabled) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = if (isAr) "عتبة الضغط لتفعيل الممحاة" else "Activation Pressure Threshold",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Medium
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = MaterialTheme.colorScheme.tertiaryContainer
                                            ) {
                                                Text(
                                                    text = "${(settings.clampedPressureEraserThreshold * 100f).roundToInt()}%",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                )
                                            }
                                        }
                                        Slider(
                                            value = settings.clampedPressureEraserThreshold,
                                            onValueChange = { next ->
                                                onUpdateSettings(settings.copy(pressureEraserThreshold = next))
                                            },
                                            valueRange = HandwritingToolSettings.MIN_PRESSURE_ERASER_THRESHOLD..HandwritingToolSettings.MAX_PRESSURE_ERASER_THRESHOLD,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("pressure_eraser_threshold_slider")
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = if (isAr) {
                                                    "العودة التلقائية للقلم عند تخفيف الضغط أو رفع القلم"
                                                } else {
                                                    "Auto-return to Pen when pressure eases or lifts"
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Switch(
                                                checked = settings.pressureEraserReturnToPen,
                                                onCheckedChange = { ret ->
                                                    onUpdateSettings(settings.copy(pressureEraserReturnToPen = ret))
                                                },
                                                modifier = Modifier.testTag("pressure_eraser_return_switch")
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // SECTION 1.5: Real Huawei M-Pencil & Universal Stylus Connection + Live Auto-Bind
                        SectionHeaderLabel(
                            text = if (isAr) "ربط Huawei M-Pencil والأقلام الذكية (اتصال مباشر)" else "Huawei M-Pencil & Stylus Connection"
                        )
                        Card(
                            shape = RoundedCornerShape(ScholarRadius.md),
                            border = studioHairlineBorder(0.72f),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val deviceTag = hardwareCaps.deviceModelLabel.ifBlank {
                                    if (isAr) "الجهاز اللوحي الحالي" else "Current Tablet"
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = if (hardwareCaps.stylusDetected || hardwareCaps.connectedStylusDeviceNames.isNotEmpty()) {
                                            Icons.Rounded.Verified
                                        } else {
                                            Icons.Rounded.Info
                                        },
                                        contentDescription = null,
                                        tint = if (hardwareCaps.stylusDetected || hardwareCaps.connectedStylusDeviceNames.isNotEmpty()) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.secondary
                                        },
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = if (isAr) {
                                            if (hardwareCaps.connectedStylusDeviceNames.isNotEmpty()) {
                                                "الأقلام المتصلة: ${hardwareCaps.connectedStylusDeviceNames.joinToString(" • ")}"
                                            } else if (hardwareCaps.stylusDetected) {
                                                "تم اكتشاف القلم على: $deviceTag"
                                            } else {
                                                "مستمع الأقلام جاهز على: $deviceTag"
                                            }
                                        } else {
                                            if (hardwareCaps.connectedStylusDeviceNames.isNotEmpty()) {
                                                "Connected Stylus: ${hardwareCaps.connectedStylusDeviceNames.joinToString(" • ")}"
                                            } else {
                                                "Stylus listener ready on: $deviceTag"
                                            }
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                val hwBroadcastStatus = if (hardwareCaps.huaweiBroadcastRegistered) {
                                    if (isAr) "مفعّل (com.huawei.stylus.action.BUTTON_DOUBLE_PRESSED)" else "Active (Huawei/OEM Broadcast)"
                                } else {
                                    if (isAr) "غير متاح" else "Unavailable"
                                }
                                val hwSysSettingLabel = when (hardwareCaps.huaweiSystemDoubleClickMode) {
                                    0 -> if (isAr) "التبديل للممحاة" else "Switch to Eraser"
                                    1 -> if (isAr) "الأداة السابقة" else "Previous Tool"
                                    2 -> if (isAr) "لوحة الألوان" else "Color Palette"
                                    else -> if (isAr) "مُدار بواسطة النظام" else "System Managed"
                                }

                                Text(
                                    text = if (isAr) {
                                        "• مستمع Huawei M-Pencil & OEM: $hwBroadcastStatus\n" +
                                            "• وضع النقر المزدوج في نظام التابلت: $hwSysSettingLabel" +
                                            (if (hardwareCaps.huaweiBroadcastReceivedCount > 0) "\n• تم استلام ${hardwareCaps.huaweiBroadcastReceivedCount} نقرة مزدوجة من القلم ✓" else "") +
                                            (if (settings.customDoubleTapKeyCode > 0) "\n• زر مخصص مربوط: KeyCode ${settings.customDoubleTapKeyCode} ✓" else "") +
                                            (if (hardwareCaps.lastRawEventSummary.isNotBlank()) "\n• آخر إشارة مستلمة: ${hardwareCaps.lastRawEventSummary}" else "")
                                    } else {
                                        "• Huawei M-Pencil / OEM Receiver: $hwBroadcastStatus\n" +
                                            "• Tablet double-tap system mode: $hwSysSettingLabel" +
                                            (if (hardwareCaps.huaweiBroadcastReceivedCount > 0) "\n• Received ${hardwareCaps.huaweiBroadcastReceivedCount} M-Pencil double-tap(s) ✓" else "") +
                                            (if (settings.customDoubleTapKeyCode > 0) "\n• Learned custom binding: KeyCode ${settings.customDoubleTapKeyCode} ✓" else "") +
                                            (if (hardwareCaps.lastRawEventSummary.isNotBlank()) "\n• Last hardware signal: ${hardwareCaps.lastRawEventSummary}" else "")
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )

                                // Interactive Auto-Detect & Bind Button
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Button(
                                        onClick = {
                                            lastCapturedMessage = null
                                            isListeningForHardwareBind = !isListeningForHardwareBind
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("stylus_auto_bind_button")
                                    ) {
                                        Text(
                                            text = if (isListeningForHardwareBind) {
                                                if (isAr) "انقر مرتين على القلم الآن... (إلغاء)" else "Double-tap stylus now... (Cancel)"
                                            } else {
                                                if (isAr) "اختبار وربط زر القلم تلقائياً" else "Test & Auto-Bind Stylus"
                                            },
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1
                                        )
                                    }
                                    if (settings.customDoubleTapKeyCode > 0) {
                                        OutlinedButton(
                                            onClick = {
                                                onUpdateSettings(settings.copy(customDoubleTapKeyCode = 0))
                                                lastCapturedMessage = null
                                            },
                                            modifier = Modifier.testTag("stylus_clear_custom_bind_button")
                                        ) {
                                            Text(if (isAr) "إلغاء الربط" else "Clear", style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }

                                if (!lastCapturedMessage.isNullOrBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = lastCapturedMessage.orEmpty(),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(10.dp)
                                        )
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = if (isAr) {
                                            "نصيحة لتشغيل M-Pencil بأفضل شكل على Huawei MatePad:\n" +
                                                "1) تأكد من تفعيل النقر المزدوج من: الإعدادات ← ميزات إمكانية الوصول ← القلم ← النقر المزدوج.\n" +
                                                "2) يدعم التطبيق الآن مستمع بث Huawei M-Pencil الرسمي (BUTTON_DOUBLE_PRESSED) + التبديل التلقائي للممحاة (TOOL_TYPE_ERASER) + الربط المباشر للأزرار الجانبية."
                                        } else {
                                            "Best setup for Huawei MatePad + M-Pencil:\n" +
                                                "1) Enable Double-tap in Tablet Settings → Accessibility → Stylus → Double-tap.\n" +
                                                "2) ScholarAI now listens to Huawei's M-Pencil double-tap broadcast (BUTTON_DOUBLE_PRESSED), automatic TOOL_TYPE_ERASER switching, and custom stylus keycodes."
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }
                        }

                        // SECTION 2: Huawei/Honor/OPPO/vivo/Xiaomi Stylus (Double Tap)
                        SectionHeaderLabel(text = "Huawei / Honor / OPPO / vivo / Xiaomi Stylus")
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                StylusSettingNavigationRow(
                                    title = if (isAr) "النقر المزدوج على زر/جسم القلم (Double Tap)" else "Stylus Button / Barrel (Double Tap)",
                                    currentAction = settings.stylusDoubleTapAction,
                                    isAr = isAr,
                                    testTagName = "stylus_double_tap_row",
                                    onClick = { pickingField = StylusBindingField.DOUBLE_TAP }
                                )
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 14.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.TouchApp,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Column {
                                            Text(
                                                text = if (isAr) "بديل النقر المزدوج على الشاشة (اختياري)" else "On-Screen Double Tap Fallback (Optional)",
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = if (isAr) {
                                                    "النقر المزدوج على زر القلم يعمل تلقائياً (حتى بدون لمس الشاشة). فعّل هذا الخيار فقط إذا كان قلمك بلا زر جانبي."
                                                } else {
                                                    "Stylus barrel/button double-tap works automatically (even while hovering). Enable this only if your pen has no button."
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Switch(
                                        checked = settings.enableCanvasStylusDoubleTap,
                                        onCheckedChange = { enabled ->
                                            onUpdateSettings(settings.copy(enableCanvasStylusDoubleTap = enabled))
                                        },
                                        modifier = Modifier.testTag("stylus_canvas_double_tap_switch")
                                    )
                                }
                            }
                        }

                        // SECTION 3: Lenovo Stylus / vivo First Generation Pen / Samsung S Pen
                        SectionHeaderLabel(text = "Lenovo Stylus / vivo Pen / Samsung S Pen")
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            StylusSettingNavigationRow(
                                title = if (isAr) "الضغط المطوّل على زر القلم (Long Press)" else "Button (Long Press)",
                                currentAction = settings.stylusButtonLongPressAction,
                                isAr = isAr,
                                testTagName = "stylus_long_press_row",
                                onClick = { pickingField = StylusBindingField.BUTTON_LONG_PRESS }
                            )
                        }

                        // SECTION 4: OPPO Pencil 3/2 & Xiaomi Stylus / vivo Pencil 2S
                        SectionHeaderLabel(text = "OPPO Pencil / Xiaomi Stylus / vivo Pencil 2S")
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                StylusSettingNavigationRow(
                                    title = if (isAr) "الزر الرئيسي (ضغطة واحدة)" else "Main Button (Single Click)",
                                    currentAction = settings.stylusMainButtonAction,
                                    isAr = isAr,
                                    testTagName = "stylus_main_button_row",
                                    onClick = { pickingField = StylusBindingField.MAIN_BUTTON_CLICK }
                                )
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 14.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                )
                                StylusSettingNavigationRow(
                                    title = if (isAr) "الزر الثانوي (ضغطة واحدة)" else "Secondary Button (Single Click)",
                                    currentAction = settings.stylusSecondaryButtonAction,
                                    isAr = isAr,
                                    testTagName = "stylus_secondary_button_row",
                                    onClick = { pickingField = StylusBindingField.SECONDARY_BUTTON_CLICK }
                                )
                            }
                        }

                        // SECTION 5: Xiaomi Focus Pen Pro
                        SectionHeaderLabel(text = "Xiaomi Focus Pen Pro")
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            StylusSettingNavigationRow(
                                title = if (isAr) "السحب لأعلى / لأسفل (Up/Down Swipe)" else "Up/Down Swipe",
                                currentAction = settings.stylusSwipeAction,
                                isAr = isAr,
                                testTagName = "stylus_swipe_row",
                                onClick = { pickingField = StylusBindingField.SWIPE_UP_DOWN }
                            )
                        }

                        Spacer(modifier = Modifier.height(4.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeaderLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(horizontal = 4.dp)
    )
}

@Composable
private fun StylusSettingNavigationRow(
    title: String,
    currentAction: StylusShortcutAction,
    isAr: Boolean,
    testTagName: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag(testTagName),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = Icons.Rounded.Gesture,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = if (isAr) currentAction.shortBadgeAr else currentAction.shortBadgeEn,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (currentAction != StylusShortcutAction.NONE) FontWeight.Bold else FontWeight.Normal,
                color = if (currentAction != StylusShortcutAction.NONE) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
