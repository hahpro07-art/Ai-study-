package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.filled.BorderColor
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.Highlight
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import com.example.domain.pdf.MarkupSubTool
import com.example.domain.pdf.PdfAnnotationTool
import com.example.domain.pdf.PdfInteractionMode
import com.example.domain.pdf.PenToolSettings

/**
 * Compact, modern PDF annotation & interaction mode toolbar inspired by Samsung Notes,
 * Flexcil, and GoodNotes.
 *
 * Exposes:
 * - Interaction Mode selector (`READ`, `PEN`, `MARKUP`)
 * - All 9 Annotation Tools (`FOUNTAIN_PEN`, `STANDARD_PEN`, `BALLPOINT_PEN`, `TECHNICAL_PEN`,
 *   `PENCIL`, `HIGHLIGHTER`, `ERASER`, `LASSO`, `LASER_POINTER`)
 * - Expandable per-tool settings drawer (Color swatches, Stroke Width slider, Opacity slider,
 *   Pressure Sensitivity switch, Eraser Behavior switch + Clear Page action)
 * - Undo, Redo, and Export Annotated PDF buttons
 */
@Composable
fun PdfAnnotationToolbar(
    interactionMode: PdfInteractionMode,
    activeTool: PdfAnnotationTool,
    activeToolSettings: PenToolSettings,
    eraserBehaviorMode: EraserBehaviorMode,
    markupSubTool: MarkupSubTool,
    hasActiveLassoSelection: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    isExportingPdf: Boolean,
    onSelectInteractionMode: (PdfInteractionMode) -> Unit,
    onSelectTool: (PdfAnnotationTool) -> Unit,
    onUpdateToolSettings: (PenToolSettings) -> Unit,
    onSelectEraserBehavior: (EraserBehaviorMode) -> Unit,
    onSelectMarkupSubTool: (MarkupSubTool) -> Unit,
    onClearCurrentPageAnnotations: () -> Unit,
    onDeleteLassoSelection: () -> Unit,
    onClearLassoSelection: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onExportAnnotatedPdf: () -> Unit,
    modifier: Modifier = Modifier
) {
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
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 3.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Top Row: Mode Switcher (Read | Pen | Markup) + Undo/Redo + Settings Toggle + Export
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // 1. Mode Chips
                PdfInteractionMode.entries.forEach { mode ->
                    val selected = interactionMode == mode
                    val modeIcon = when (mode) {
                        PdfInteractionMode.READ -> Icons.Default.PanTool
                        PdfInteractionMode.PEN -> Icons.Default.Draw
                        PdfInteractionMode.MARKUP -> Icons.Default.BorderColor
                    }
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectInteractionMode(mode) },
                        label = {
                            Text(
                                text = mode.titleAr,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = modeIcon,
                                contentDescription = mode.titleEn,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier.testTag("pdf_mode_${mode.name.lowercase()}")
                    )
                }

                Spacer(modifier = Modifier.width(4.dp))

                // 2. Undo / Redo
                IconButton(
                    onClick = onUndo,
                    enabled = canUndo,
                    modifier = Modifier
                        .size(36.dp)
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
                        .size(36.dp)
                        .testTag("pdf_annotation_redo")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Redo,
                        contentDescription = "إعادة (Redo)",
                        modifier = Modifier.size(18.dp)
                    )
                }

                // 3. Tool Settings Drawer Toggle (when in PEN or MARKUP mode)
                if (interactionMode != PdfInteractionMode.READ) {
                    IconButton(
                        onClick = { showSettingsPanel = !showSettingsPanel },
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("pdf_tool_settings_toggle")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = "إعدادات القلم (Pen Settings)",
                            tint = if (showSettingsPanel) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // 4. Export Annotated PDF Button
                AssistChip(
                    onClick = onExportAnnotatedPdf,
                    enabled = !isExportingPdf,
                    label = {
                        Text(
                            text = if (isExportingPdf) "جارٍ التصدير..." else "تصدير PDF",
                            style = MaterialTheme.typography.labelSmall
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.IosShare,
                            contentDescription = "تصدير PDF مع الشروح",
                            modifier = Modifier.size(15.dp)
                        )
                    },
                    modifier = Modifier.testTag("pdf_export_annotated_button")
                )
            }

            // Second Row (PEN Mode): All 9 Tools Selector
            AnimatedVisibility(visible = interactionMode == PdfInteractionMode.PEN) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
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
                                androidx.compose.foundation.BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                            } else {
                                null
                            },
                            modifier = Modifier.testTag("pdf_tool_${tool.name.lowercase()}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = iconForAnnotationTool(tool),
                                    contentDescription = tool.titleEn,
                                    tint = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = tool.titleAr,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                                if (tool.isDrawingTool) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(toolColor)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Second Row (MARKUP Mode): Text Highlight vs Text Underline selector
            AnimatedVisibility(visible = interactionMode == PdfInteractionMode.MARKUP) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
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
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            modifier = Modifier.testTag("pdf_markup_${subTool.name.lowercase()}")
                        )
                    }

                    Text(
                        text = "اسحب بإصبع واحد لتحديد النص أو تظليله • إصبعان للتكبير والتحريك",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 11.sp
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
                        text = "تم تحديد العناصر: اسحب لتحريكها أو من الزاوية لتغيير الحجم",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(
                            onClick = onDeleteLassoSelection,
                            modifier = Modifier.testTag("pdf_lasso_delete_button")
                        ) {
                            Text("حذف المحدد", color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
                        }
                        TextButton(
                            onClick = onClearLassoSelection,
                            modifier = Modifier.testTag("pdf_lasso_clear_button")
                        ) {
                            Text("إلغاء التحديد", fontSize = 11.sp)
                        }
                    }
                }
            }

            // Expandable Settings Drawer for Drawing Tools or Eraser
            AnimatedVisibility(
                visible = showSettingsPanel && interactionMode != PdfInteractionMode.READ
            ) {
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
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                                        Text("مسح كل شروح الصفحة", style = MaterialTheme.typography.labelSmall)
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.DeleteSweep,
                                            contentDescription = "مسح كل شروح الصفحة",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    colors = AssistChipDefaults.assistChipColors(
                                        labelColor = MaterialTheme.colorScheme.error
                                    ),
                                    modifier = Modifier.testTag("pdf_clear_page_annotations_button")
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
                                            .size(if (isSelectedColor) 28.dp else 24.dp)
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

                            // Pressure Sensitivity Toggle
                            if (activeTool.supportsPressure) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "حساسية ضغط القلم (Pressure Sensitivity)",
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
