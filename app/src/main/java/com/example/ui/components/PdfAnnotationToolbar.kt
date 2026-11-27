package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.Highlight
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.pdf.EraserBehaviorMode
import com.example.domain.pdf.HandwritingToolSettings
import com.example.domain.pdf.MarkupSubTool
import com.example.domain.pdf.PdfAnnotationTool
import com.example.domain.pdf.PdfInteractionMode
import com.example.domain.pdf.PenToolSettings
import kotlin.math.roundToInt

/**
 * Decluttered, contextual PDF Annotation Strip shown ONLY when the user is actively in
 * `PEN` or `MARKUP` mode (in `READ` mode, this bar stays completely hidden for clean reading).
 *
 * Includes:
 * - Compact single-row strip of all 9 Annotation Tools (PEN mode) or Highlight/Underline (MARKUP mode)
 * - Undo, Redo, Tool Settings Drawer toggle, and Stylus Shortcut Settings launcher
 * - Expandable contextual settings panel with Color swatches, Stroke Width, Opacity,
 *   Pen Sensitivity slider, Eraser Sensitivity slider, and Pressure Sensitivity toggle
 */
@Composable
fun PdfAnnotationToolbar(
    interactionMode: PdfInteractionMode,
    activeTool: PdfAnnotationTool,
    activeToolSettings: PenToolSettings,
    handwritingSettings: HandwritingToolSettings,
    eraserBehaviorMode: EraserBehaviorMode,
    markupSubTool: MarkupSubTool,
    hasActiveLassoSelection: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    onSelectTool: (PdfAnnotationTool) -> Unit,
    onUpdateToolSettings: (PenToolSettings) -> Unit,
    onUpdateHandwritingSettings: (HandwritingToolSettings) -> Unit,
    onSelectEraserBehavior: (EraserBehaviorMode) -> Unit,
    onSelectMarkupSubTool: (MarkupSubTool) -> Unit,
    onClearCurrentPageAnnotations: () -> Unit,
    onDeleteLassoSelection: () -> Unit,
    onClearLassoSelection: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onOpenStylusSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (interactionMode == PdfInteractionMode.READ) return

    var showSettingsPanel by remember { mutableStateOf(false) }

    val colorPresets = remember {
        listOf(
            0xFF1A237EL, // Deep Indigo
            0xFF111827L, // Charcoal Black
            0xFF00796BL, // Scholar Emerald
            0xFFD32F2FL, // Academic Crimson
            0xFF1976D2L, // Royal Blue
            0xFFE65100L, // Deep Amber
            0xFF6A1B9AL, // Violet
            0xFFFFEB3BL, // Classic Yellow Highlighter
            0xFF69F0AEL, // Mint Highlighter
            0xFFFF80ABL  // Rose Highlighter
        )
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("pdf_annotation_toolbar"),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 5.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            // Single compact tools + quick actions row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (interactionMode == PdfInteractionMode.PEN) {
                    PdfAnnotationTool.entries.forEach { tool ->
                        val isSelected = activeTool == tool
                        val toolColor = if (tool.isDrawingTool) {
                            Color(activeToolSettings.colorArgb.takeIf { isSelected } ?: tool.defaultColorArgb)
                        } else {
                            MaterialTheme.colorScheme.primary
                        }
                        Surface(
                            onClick = {
                                if (activeTool == tool) {
                                    showSettingsPanel = !showSettingsPanel
                                } else {
                                    onSelectTool(tool)
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surface
                            },
                            border = if (isSelected) {
                                BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                            } else {
                                null
                            },
                            modifier = Modifier.testTag("pdf_tool_${tool.name.lowercase()}")
                        ) {
                            Row(
                                modifier = Modifier.padding(
                                    horizontal = if (isSelected) 9.dp else 7.dp,
                                    vertical = 6.dp
                                ),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = iconForAnnotationTool(tool),
                                    contentDescription = tool.titleAr,
                                    tint = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(16.dp)
                                )
                                if (isSelected) {
                                    Text(
                                        text = tool.titleAr,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        maxLines = 1
                                    )
                                }
                                if (tool.isDrawingTool) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(toolColor)
                                    )
                                }
                            }
                        }
                    }
                } else if (interactionMode == PdfInteractionMode.MARKUP) {
                    MarkupSubTool.entries.forEach { subTool ->
                        val selected = markupSubTool == subTool
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectMarkupSubTool(subTool) },
                            label = {
                                Text(
                                    text = subTool.titleAr,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (subTool == MarkupSubTool.TEXT_HIGHLIGHT) {
                                        Icons.Default.Highlight
                                    } else {
                                        Icons.Default.FormatUnderlined
                                    },
                                    contentDescription = subTool.titleAr,
                                    modifier = Modifier.size(15.dp)
                                )
                            },
                            modifier = Modifier.testTag("pdf_markup_${subTool.name.lowercase()}")
                        )
                    }
                }

                Spacer(modifier = Modifier.width(2.dp))

                // Undo / Redo
                IconButton(
                    onClick = onUndo,
                    enabled = canUndo,
                    modifier = Modifier
                        .size(34.dp)
                        .testTag("pdf_annotation_undo")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Undo,
                        contentDescription = "تراجع (Undo)",
                        modifier = Modifier.size(18.dp)
                    )
                }

                IconButton(
                    onClick = onRedo,
                    enabled = canRedo,
                    modifier = Modifier
                        .size(34.dp)
                        .testTag("pdf_annotation_redo")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Redo,
                        contentDescription = "إعادة (Redo)",
                        modifier = Modifier.size(18.dp)
                    )
                }

                // Tool Settings Drawer Toggle
                IconButton(
                    onClick = { showSettingsPanel = !showSettingsPanel },
                    modifier = Modifier
                        .size(34.dp)
                        .testTag("pdf_tool_settings_toggle")
                ) {
                    Icon(
                        imageVector = Icons.Default.Tune,
                        contentDescription = "إعدادات القلم والحساسية",
                        tint = if (showSettingsPanel) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(18.dp)
                    )
                }

                // Direct Stylus Shortcut Settings Button
                IconButton(
                    onClick = onOpenStylusSettings,
                    modifier = Modifier
                        .size(34.dp)
                        .testTag("pdf_open_stylus_settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Gesture,
                        contentDescription = "إعدادات الستيلس (Stylus Settings)",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Contextual Lasso Action Bar when annotations are selected
            AnimatedVisibility(visible = hasActiveLassoSelection) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "اسحب لتحريك العناصر أو من الزاوية لتغيير الحجم",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(
                            onClick = onDeleteLassoSelection,
                            modifier = Modifier.testTag("pdf_lasso_delete_button")
                        ) {
                            Text("حذف", color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
                        }
                        TextButton(
                            onClick = onClearLassoSelection,
                            modifier = Modifier.testTag("pdf_lasso_clear_button")
                        ) {
                            Text("إلغاء", fontSize = 11.sp)
                        }
                    }
                }
            }

            // Expandable Settings Drawer (Colors, Width, Opacity, Pen Sensitivity, Eraser Sensitivity, Stylus)
            AnimatedVisibility(visible = showSettingsPanel) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp)
                        .testTag("pdf_pen_settings_panel")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (activeTool == PdfAnnotationTool.ERASER && interactionMode == PdfInteractionMode.PEN) {
                            // Eraser Mode + Clear Page
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    EraserBehaviorMode.entries.forEach { mode ->
                                        FilterChip(
                                            selected = eraserBehaviorMode == mode,
                                            onClick = { onSelectEraserBehavior(mode) },
                                            label = {
                                                Text(mode.titleAr, style = MaterialTheme.typography.labelSmall)
                                            },
                                            modifier = Modifier.testTag("pdf_eraser_mode_${mode.name.lowercase()}")
                                        )
                                    }
                                }

                                AssistChip(
                                    onClick = onClearCurrentPageAnnotations,
                                    label = {
                                        Text("مسح الصفحة", style = MaterialTheme.typography.labelSmall)
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.DeleteSweep,
                                            contentDescription = "مسح كل شروح الصفحة",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    },
                                    colors = AssistChipDefaults.assistChipColors(
                                        labelColor = MaterialTheme.colorScheme.error
                                    ),
                                    modifier = Modifier.testTag("pdf_clear_page_annotations_button")
                                )
                            }

                            // Live Eraser Sensitivity Slider
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "حساسية الممحاة (Eraser Sensitivity): ${(handwritingSettings.eraserSensitivity * 100f).roundToInt()}%",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    val dotDp = (10f + handwritingSettings.eraserSensitivity * 7f).coerceIn(11f, 24.dp.value).dp
                                    Box(
                                        modifier = Modifier
                                            .size(dotDp)
                                            .clip(CircleShape)
                                            .background(Color(0xFFE53935).copy(alpha = 0.25f))
                                    )
                                }
                                Slider(
                                    value = handwritingSettings.eraserSensitivity,
                                    onValueChange = { next ->
                                        onUpdateHandwritingSettings(
                                            handwritingSettings.copy(eraserSensitivity = next)
                                        )
                                    },
                                    valueRange = HandwritingToolSettings.MIN_ERASER_SENSITIVITY..HandwritingToolSettings.MAX_ERASER_SENSITIVITY,
                                    modifier = Modifier
                                        .height(28.dp)
                                        .testTag("toolbar_eraser_sensitivity_slider")
                                )
                            }
                        } else if (activeTool.isDrawingTool || interactionMode == PdfInteractionMode.MARKUP) {
                            // Color Picker Row
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "اللون:",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                colorPresets.forEach { argb ->
                                    val isSelectedColor = activeToolSettings.colorArgb == argb
                                    Box(
                                        modifier = Modifier
                                            .size(if (isSelectedColor) 26.dp else 22.dp)
                                            .clip(CircleShape)
                                            .background(Color(argb))
                                            .border(
                                                width = if (isSelectedColor) 2.5.dp else 1.dp,
                                                color = if (isSelectedColor) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.outlineVariant
                                                },
                                                shape = CircleShape
                                            )
                                            .clickable {
                                                onUpdateToolSettings(
                                                    activeToolSettings.copy(colorArgb = argb)
                                                )
                                            }
                                            .semantics {
                                                contentDescription = "Color swatch $argb"
                                            }
                                    )
                                }
                            }

                            // Stroke Width & Opacity Sliders
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "السُمك: ${String.format("%.1f", activeToolSettings.strokeWidthDp)} pt",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                    Slider(
                                        value = activeToolSettings.strokeWidthDp,
                                        onValueChange = { newW ->
                                            onUpdateToolSettings(
                                                activeToolSettings.copy(
                                                    strokeWidthDp = newW.coerceIn(
                                                        activeTool.minWidthDp,
                                                        activeTool.maxWidthDp
                                                    )
                                                )
                                            )
                                        },
                                        valueRange = activeTool.minWidthDp..activeTool.maxWidthDp,
                                        modifier = Modifier
                                            .height(28.dp)
                                            .testTag("pdf_pen_width_slider")
                                    )
                                }

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "الشفافية: ${(activeToolSettings.opacity * 100).toInt()}%",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                    Slider(
                                        value = activeToolSettings.opacity,
                                        onValueChange = { newOpacity ->
                                            onUpdateToolSettings(
                                                activeToolSettings.copy(
                                                    opacity = newOpacity.coerceIn(0.12f, 1f)
                                                )
                                            )
                                        },
                                        valueRange = 0.12f..1f,
                                        modifier = Modifier
                                            .height(28.dp)
                                            .testTag("pdf_pen_opacity_slider")
                                    )
                                }
                            }

                            // Live Pen Sensitivity Slider
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "حساسية القلم (Pen Sensitivity): ${(handwritingSettings.penSensitivity * 100f).roundToInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Slider(
                                    value = handwritingSettings.penSensitivity,
                                    onValueChange = { next ->
                                        onUpdateHandwritingSettings(
                                            handwritingSettings.copy(penSensitivity = next)
                                        )
                                    },
                                    valueRange = HandwritingToolSettings.MIN_PEN_SENSITIVITY..HandwritingToolSettings.MAX_PEN_SENSITIVITY,
                                    modifier = Modifier
                                        .height(28.dp)
                                        .testTag("toolbar_pen_sensitivity_slider")
                                )
                            }

                            // Pressure Sensitivity Toggle
                            if (activeTool.supportsPressure) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "حساسية ضغط القلم (Pressure)",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                    Switch(
                                        checked = activeToolSettings.pressureSensitive,
                                        onCheckedChange = { enabled ->
                                            onUpdateToolSettings(
                                                activeToolSettings.copy(pressureSensitive = enabled)
                                            )
                                        },
                                        modifier = Modifier.testTag("pdf_pen_pressure_switch")
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                        // Quick link to full Handwriting & Stylus Settings Dialog
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "النقر المزدوج بالقلم: ${handwritingSettings.stylusDoubleTapAction.shortBadgeAr}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            TextButton(
                                onClick = onOpenStylusSettings,
                                modifier = Modifier.testTag("toolbar_open_full_stylus_settings")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Gesture,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("إعدادات الستيلس", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun iconForAnnotationTool(tool: PdfAnnotationTool): ImageVector {
    return when (tool) {
        PdfAnnotationTool.FOUNTAIN_PEN -> Icons.Default.Create
        PdfAnnotationTool.STANDARD_PEN -> Icons.Default.Edit
        PdfAnnotationTool.BALLPOINT_PEN -> Icons.Default.Draw
        PdfAnnotationTool.TECHNICAL_PEN -> Icons.Default.AutoFixHigh
        PdfAnnotationTool.PENCIL -> Icons.Default.Brush
        PdfAnnotationTool.HIGHLIGHTER -> Icons.Default.Highlight
        PdfAnnotationTool.ERASER -> Icons.Default.CleaningServices
        PdfAnnotationTool.LASSO -> Icons.Default.SelectAll
        PdfAnnotationTool.LASER_POINTER -> Icons.Default.RadioButtonChecked
    }
}
