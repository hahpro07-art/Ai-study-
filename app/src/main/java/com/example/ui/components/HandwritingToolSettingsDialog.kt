package com.example.ui.components

import com.example.ui.components.KnowraDialog as Dialog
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
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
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
import androidx.compose.ui.window.DialogProperties
import com.example.core.AppLanguage
import com.example.domain.pdf.HandwritingToolSettings
import com.example.domain.pdf.StylusShortcutAction
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.ScholarSpacing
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
 * Dialog wrapper for real pen & stylus preferences inside PDF/document tools.
 * Contains only real, supported preferences backed by DataStore and the drawing pipeline,
 * without automatic M-Pencil test/diagnostic launches.
 */
@Composable
fun HandwritingToolSettingsDialog(
    settings: HandwritingToolSettings,
    language: AppLanguage = AppLanguage.AR,
    onUpdateSettings: (HandwritingToolSettings) -> Unit,
    onDismiss: () -> Unit,
    gesturesOnly: Boolean = false
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = com.example.ui.components.KnowraDialogShape,
            color = MaterialTheme.colorScheme.surface,
            border = studioHairlineBorder(0.85f),
            tonalElevation = 2.dp,
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 580.dp)
                .heightIn(max = 760.dp)
                .testTag("handwriting_tool_settings_dialog")
        ) {
            HandwritingToolSettingsContent(
                settings = settings,
                language = language,
                onUpdateSettings = onUpdateSettings,
                onDismiss = onDismiss,
                embedded = false,
                showHeader = true,
                gesturesOnly = gesturesOnly
            )
        }
    }
}

@Composable
fun HandwritingToolSettingsContent(
    settings: HandwritingToolSettings,
    language: AppLanguage = AppLanguage.AR,
    onUpdateSettings: (HandwritingToolSettings) -> Unit,
    onDismiss: (() -> Unit)? = null,
    embedded: Boolean = false,
    showHeader: Boolean = true,
    modifier: Modifier = Modifier,
    gesturesOnly: Boolean = false
) {
    val isAr = language == AppLanguage.AR
    var pickingField by remember { mutableStateOf<StylusBindingField?>(null) }

    Column(modifier = modifier.fillMaxWidth()) {
        if (showHeader || pickingField != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (embedded) ScholarSpacing.sm else ScholarSpacing.xs, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!embedded || pickingField != null) {
                    IconButton(
                        onClick = {
                            if (pickingField != null) pickingField = null else onDismiss?.invoke()
                        },
                        modifier = Modifier.testTag("handwriting_settings_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = if (isAr) "رجوع" else com.example.core.uiLabel("Back")
                        )
                    }
                }
                Text(
                    text = when {
                        pickingField != null -> if (isAr) "اختر الوظيفة" else com.example.core.uiLabel("Select Action")
                        gesturesOnly -> com.example.core.readerCopy(com.example.core.ReaderCopy.PEN_GESTURES, language)
                        else -> com.example.core.settingsLabels(language).pen
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (pickingField == null) {
                    TextButton(
                        onClick = {
                            val defaults = HandwritingToolSettings()
                            onUpdateSettings(if (gesturesOnly) settings.copy(
                                stylusDoubleTapAction = defaults.stylusDoubleTapAction,
                                stylusButtonLongPressAction = defaults.stylusButtonLongPressAction,
                                stylusMainButtonAction = defaults.stylusMainButtonAction,
                                stylusSecondaryButtonAction = defaults.stylusSecondaryButtonAction,
                                stylusSwipeAction = defaults.stylusSwipeAction,
                                enableCanvasStylusDoubleTap = defaults.enableCanvasStylusDoubleTap
                            ) else defaults)
                        },
                        modifier = Modifier
                            .heightIn(min = ScholarSizes.minTouchTarget)
                            .testTag("handwriting_settings_reset_button")
                    ) {
                        Text(if (isAr) "إعادة ضبط" else com.example.core.uiLabel("Reset"))
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        }

        val bodyModifier = if (embedded) {
            Modifier.fillMaxWidth()
        } else {
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
        }

        val activeField = pickingField
        if (activeField != null) {
            val currentSelected = when (activeField) {
                StylusBindingField.DOUBLE_TAP -> settings.stylusDoubleTapAction
                StylusBindingField.BUTTON_LONG_PRESS -> settings.stylusButtonLongPressAction
                StylusBindingField.MAIN_BUTTON_CLICK -> settings.stylusMainButtonAction
                StylusBindingField.SECONDARY_BUTTON_CLICK -> settings.stylusSecondaryButtonAction
                StylusBindingField.SWIPE_UP_DOWN -> settings.stylusSwipeAction
            }
            Column(
                modifier = bodyModifier.padding(ScholarSpacing.md),
                verticalArrangement = Arrangement.spacedBy(ScholarSpacing.xs)
            ) {
                StylusShortcutAction.entries.forEach { action ->
                    val isSelected = action == currentSelected
                    Surface(
                        onClick = {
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
                        },
                        shape = RoundedCornerShape(ScholarRadius.sm),
                        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = ScholarSizes.minTouchTarget)
                            .testTag("stylus_action_option_${action.name.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = ScholarSpacing.md, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (isAr) action.titleAr else com.example.core.uiLabel(action.titleEn),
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
                                    modifier = Modifier.size(ScholarSizes.iconMd)
                                )
                            }
                        }
                    }
                }
            }
        } else {
            val penPct = (settings.penSensitivity * 100f).roundToInt()
            val eraserPct = (settings.eraserSensitivity * 100f).roundToInt()
            Column(
                modifier = bodyModifier.padding(
                    horizontal = if (embedded && !showHeader) 0.dp else ScholarSpacing.md,
                    vertical = ScholarSpacing.sm
                ),
                verticalArrangement = Arrangement.spacedBy(ScholarSpacing.md)
            ) {
                if (!gesturesOnly) {
                // 0. Live Status Summary Banner (Pen Dash at a glance)
                Surface(
                    shape = RoundedCornerShape(ScholarRadius.lg),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pen_settings_summary_card")
                ) {
                    Column(
                        modifier = Modifier.padding(ScholarSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(ScholarSpacing.xs)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.xs)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Draw,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(ScholarSizes.iconMd)
                                )
                                Text(
                                    text = if (isAr) "ملخص إعدادات القلم" else com.example.core.uiLabel("Pen Dash Summary"),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            ScholarStatusBadge(
                                label = if (settings.palmRejectionStylusOnly) {
                                    if (isAr) "رفض اليد مفعّل" else com.example.core.uiLabel("Palm Guard On")
                                } else {
                                    if (isAr) "اللمس والقلم" else com.example.core.uiLabel("Touch + Stylus")
                                },
                                tone = if (settings.palmRejectionStylusOnly) ScholarBadgeTone.SUCCESS else ScholarBadgeTone.NEUTRAL
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PenSummaryStatChip(
                                label = if (isAr) "القلم" else com.example.core.uiLabel("Pen"),
                                value = "$penPct%",
                                modifier = Modifier.weight(1f)
                            )
                            PenSummaryStatChip(
                                label = if (isAr) "الممحاة" else com.example.core.uiLabel("Eraser"),
                                value = "$eraserPct%",
                                modifier = Modifier.weight(1f)
                            )
                            PenSummaryStatChip(
                                label = if (isAr) "التنعيم" else com.example.core.uiLabel("Smooth"),
                                value = if (isAr) settings.smoothingLevel.titleAr else com.example.core.uiLabel(settings.smoothingLevel.titleEn),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // 1. Input & Palm Rejection
                ScholarSectionHeader(
                    title = if (isAr) "الإدخال وراحة اليد" else com.example.core.uiLabel("Input & Palm Rejection")
                )
                ScholarGroupedContainer {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = ScholarSizes.minTouchTarget)
                            .clickable {
                                onUpdateSettings(
                                    settings.copy(palmRejectionStylusOnly = !settings.palmRejectionStylusOnly)
                                )
                            }
                            .padding(horizontal = ScholarSpacing.md, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.xs),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PanTool,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(ScholarSizes.iconMd)
                            )
                            Column {
                                Text(
                                    text = if (isAr) "رفض راحة اليد" else com.example.core.uiLabel("Palm Rejection"),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (isAr) "القلم للكتابة والإصبع للتمرير والتكبير" else com.example.core.uiLabel("Stylus writes, finger scrolls & zooms"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(Modifier.width(ScholarSpacing.xs))
                        Switch(
                            checked = settings.palmRejectionStylusOnly,
                            onCheckedChange = { enabled ->
                                onUpdateSettings(settings.copy(palmRejectionStylusOnly = enabled))
                            },
                            modifier = Modifier.testTag("palm_rejection_stylus_only_switch")
                        )
                    }

                }

                // 2. Precision, Sensitivity & Pressure Eraser
                ScholarSectionHeader(
                    title = if (isAr) "الحساسية والضغط" else com.example.core.uiLabel("Sensitivity & Pressure")
                )

                ScholarGroupedContainer {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = ScholarSpacing.md, vertical = ScholarSpacing.sm),
                        verticalArrangement = Arrangement.spacedBy(ScholarSpacing.xxs)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.xs)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Draw,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(ScholarSizes.iconMd)
                                )
                                Text(
                                    text = if (isAr) "حساسية القلم" else com.example.core.uiLabel("Pen Sensitivity"),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            ScholarStatusBadge(label = "$penPct%", tone = ScholarBadgeTone.PRIMARY)
                        }
                        com.example.ui.components.KnowraSlider(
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

                    ScholarHairlineDivider()

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = ScholarSpacing.md, vertical = ScholarSpacing.sm),
                        verticalArrangement = Arrangement.spacedBy(ScholarSpacing.xxs)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.xs)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CleaningServices,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(ScholarSizes.iconMd)
                                )
                                Text(
                                    text = if (isAr) "حساسية الممحاة" else com.example.core.uiLabel("Eraser Sensitivity"),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.xs)
                            ) {
                                val previewDp = (10f + settings.eraserSensitivity * 8f).coerceIn(12f, 28f).dp
                                val eraserAccent = MaterialTheme.colorScheme.error
                                Box(
                                    modifier = Modifier
                                        .size(previewDp)
                                        .clip(CircleShape)
                                        .background(eraserAccent.copy(alpha = 0.22f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(4.dp)
                                            .clip(CircleShape)
                                            .background(eraserAccent)
                                    )
                                }
                                ScholarStatusBadge(label = "$eraserPct%", tone = ScholarBadgeTone.ERROR)
                            }
                        }
                        com.example.ui.components.KnowraSlider(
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

                    ScholarHairlineDivider()

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = ScholarSpacing.md, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(ScholarSpacing.xs)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = ScholarSizes.minTouchTarget)
                                .clickable {
                                    onUpdateSettings(
                                        settings.copy(pressureEraserEnabled = !settings.pressureEraserEnabled)
                                    )
                                },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.xs),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CleaningServices,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(ScholarSizes.iconMd)
                                )
                                Column {
                                    Text(
                                        text = if (isAr) "ممحاة الضغط" else com.example.core.uiLabel("Pressure Eraser"),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = if (isAr) "يتطلب قلماً يدعم الضغط المتغيّر" else com.example.core.uiLabel("Requires a variable-pressure stylus"),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Spacer(Modifier.width(ScholarSpacing.xs))
                            Switch(
                                checked = settings.pressureEraserEnabled,
                                onCheckedChange = { enabled ->
                                    onUpdateSettings(settings.copy(pressureEraserEnabled = enabled))
                                },
                                modifier = Modifier.testTag("pressure_eraser_enabled_switch")
                            )
                        }

                        if (settings.pressureEraserEnabled) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = if (isAr) "عتبة الضغط" else com.example.core.uiLabel("Pressure Threshold"),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                ScholarStatusBadge(
                                    label = "${(settings.clampedPressureEraserThreshold * 100f).roundToInt()}%",
                                    tone = ScholarBadgeTone.NEUTRAL
                                )
                            }
                            com.example.ui.components.KnowraSlider(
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
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = ScholarSizes.minTouchTarget),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = if (isAr) "العودة التلقائية للقلم" else com.example.core.uiLabel("Auto-return to Pen"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(ScholarSpacing.xs))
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
                // 3. Hardware Button & Gesture Shortcuts
                ScholarSectionHeader(
                    title = if (isAr) "اختصارات الأزرار والإيماءات" else com.example.core.uiLabel("Button & Gesture Shortcuts")
                )

                Text(
                    text = if (isAr) {
                        "اختر وظيفة لكل إيماءة أو زر يدعمه قلمك."
                    } else {
                        "${com.example.core.uiLabel("Shortcut availability depends on your stylus hardware (separate from the PDF floating dock")})."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = ScholarSpacing.xxs)
                )

                ScholarGroupedContainer {
                    StylusSettingNavigationRow(
                        title = if (isAr) "النقر المزدوج" else com.example.core.uiLabel("Double Tap"),
                        currentAction = settings.stylusDoubleTapAction,
                        isAr = isAr,
                        testTagName = "stylus_double_tap_row",
                        onClick = { pickingField = StylusBindingField.DOUBLE_TAP }
                    )
                    ScholarHairlineDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = ScholarSizes.minTouchTarget)
                            .clickable {
                                onUpdateSettings(
                                    settings.copy(enableCanvasStylusDoubleTap = !settings.enableCanvasStylusDoubleTap)
                                )
                            }
                            .padding(horizontal = ScholarSpacing.md, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.xs),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.TouchApp,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(ScholarSizes.iconMd)
                            )
                            Column {
                                Text(
                                    text = if (isAr) "النقر المزدوج على الشاشة" else com.example.core.uiLabel("On-Screen Double Tap"),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (isAr) "بديل للأقلام بدون زر جانبي" else com.example.core.uiLabel("Fallback for buttonless styluses"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(Modifier.width(ScholarSpacing.xs))
                        Switch(
                            checked = settings.enableCanvasStylusDoubleTap,
                            onCheckedChange = { enabled ->
                                onUpdateSettings(settings.copy(enableCanvasStylusDoubleTap = enabled))
                            },
                            modifier = Modifier.testTag("stylus_canvas_double_tap_switch")
                        )
                    }
                    ScholarHairlineDivider()
                    StylusSettingNavigationRow(
                        title = if (isAr) "الضغط المطوّل على الزر" else com.example.core.uiLabel("Button Long Press"),
                        currentAction = settings.stylusButtonLongPressAction,
                        isAr = isAr,
                        testTagName = "stylus_long_press_row",
                        onClick = { pickingField = StylusBindingField.BUTTON_LONG_PRESS }
                    )
                    ScholarHairlineDivider()
                    StylusSettingNavigationRow(
                        title = if (isAr) "الزر الرئيسي" else com.example.core.uiLabel("Main Button"),
                        currentAction = settings.stylusMainButtonAction,
                        isAr = isAr,
                        testTagName = "stylus_main_button_row",
                        onClick = { pickingField = StylusBindingField.MAIN_BUTTON_CLICK }
                    )
                    ScholarHairlineDivider()
                    StylusSettingNavigationRow(
                        title = if (isAr) "الزر الثانوي" else com.example.core.uiLabel("Secondary Button"),
                        currentAction = settings.stylusSecondaryButtonAction,
                        isAr = isAr,
                        testTagName = "stylus_secondary_button_row",
                        onClick = { pickingField = StylusBindingField.SECONDARY_BUTTON_CLICK }
                    )
                    ScholarHairlineDivider()
                    StylusSettingNavigationRow(
                        title = if (isAr) "السحب لأعلى / لأسفل" else com.example.core.uiLabel("Up / Down Swipe"),
                        currentAction = settings.stylusSwipeAction,
                        isAr = isAr,
                        testTagName = "stylus_swipe_row",
                        onClick = { pickingField = StylusBindingField.SWIPE_UP_DOWN }
                    )
                }

                if (embedded && !showHeader) {
                    Spacer(modifier = Modifier.height(ScholarSpacing.xs))
                }
            }
        }
    }
}

@Composable
private fun PenSummaryStatChip(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(ScholarRadius.sm),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
        border = studioHairlineBorder(0.55f),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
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
            .heightIn(min = ScholarSizes.minTouchTarget)
            .clickable(onClick = onClick)
            .padding(horizontal = ScholarSpacing.md, vertical = 12.dp)
            .testTag(testTagName),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.xs),
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = Icons.Rounded.Gesture,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(ScholarSizes.iconMd)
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
                text = if (isAr) currentAction.shortBadgeAr else com.example.core.uiLabel(currentAction.shortBadgeEn),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (currentAction != StylusShortcutAction.NONE) FontWeight.Bold else FontWeight.Normal,
                color = if (currentAction != StylusShortcutAction.NONE) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(ScholarSizes.iconMd)
            )
        }
    }
}
