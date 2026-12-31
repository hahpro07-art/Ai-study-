package com.example.ui.components

import androidx.compose.material.icons.rounded.Settings
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.*
import com.example.core.AppLanguage
import com.example.domain.pdf.*
import kotlin.math.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PdfPenSettingsPopover(
    interactionMode: PdfInteractionMode,
    activeTool: PdfAnnotationTool,
    activeToolSettings: PenToolSettings,
    activeShapeKind: ShapeToolKind,
    handwritingSettings: HandwritingToolSettings,
    eraserBehaviorMode: EraserBehaviorMode,
    customPenPresets: List<CustomPenPreset>,
    favoritePenColors: List<Long>,
    onSelectShapeKind: (ShapeToolKind) -> Unit,
    onUpdateToolSettings: (PenToolSettings) -> Unit,
    onUpdateHandwritingSettings: (HandwritingToolSettings) -> Unit,
    onSelectEraserBehavior: (EraserBehaviorMode) -> Unit,
    onApplyCustomPenPreset: (CustomPenPreset) -> Unit,
    onSaveCustomPenPreset: (CustomPenPreset) -> Unit,
    onDeleteCustomPenPreset: (String) -> Unit,
    onToggleFavoriteColor: (Long) -> Unit,
    onClearCurrentPageAnnotations: () -> Unit,
    onOpenStylusSettings: () -> Unit,
    onDismiss: () -> Unit,
    language: AppLanguage = AppLanguage.AR,
    onSelectInk: (PdfAnnotationTool) -> Unit = {},
    maxHeightDp: Dp = 320.dp,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    Surface(modifier = Modifier.widthIn(max = 400.dp), color = readerSurface, shape = MaterialTheme.shapes.large) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            Column(modifier.fillMaxWidth().heightIn(max = maxHeightDp).testTag("pdf_pen_settings_panel")
                .verticalScroll(rememberScrollState()).padding(horizontal = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (isAr) activeTool.titleAr else com.example.core.uiLabel(activeTool.titleEn), Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                    IconButton(onClick = onOpenStylusSettings) {
                        Icon(Icons.Rounded.Settings, if (isAr) "إعدادات الكتابة" else com.example.core.uiLabel("Writing settings"))
                    }
                    IconButton(onClick = onDismiss) { Icon(ReaderIcons.X, if (isAr) "إغلاق" else com.example.core.uiLabel("Close")) }
                }
                if (activeTool == PdfAnnotationTool.ERASER) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        EraserBehaviorMode.entries.forEach { mode ->
                            FilterChip(eraserBehaviorMode == mode, { onSelectEraserBehavior(mode) },
                                { Text(if (isAr) mode.titleAr else com.example.core.uiLabel(mode.titleEn)) },
                                Modifier.testTag("pdf_eraser_mode_${mode.name.lowercase()}"))
                        }
                    }
                    PenSlider(if (isAr) "حجم الممحاة" else com.example.core.uiLabel("Eraser"), handwritingSettings.eraserSensitivity,
                        HandwritingToolSettings.MIN_ERASER_SENSITIVITY..HandwritingToolSettings.MAX_ERASER_SENSITIVITY,
                        "toolbar_eraser_sensitivity_slider") {
                        onUpdateHandwritingSettings(handwritingSettings.copy(eraserSensitivity = it))
                    }
                    TextButton(onClick = onClearCurrentPageAnnotations) {
                        Text(if (isAr) "مسح حبر الصفحة" else com.example.core.uiLabel("Clear page ink"))
                    }
                } else if (activeTool != PdfAnnotationTool.LASSO) {
                    if (activeTool in PdfAnnotationTool.INK_STYLES) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            PdfAnnotationTool.INK_STYLES.forEach { ink ->
                                FilterChip(activeTool == ink, { onSelectInk(ink) },
                                    { Text(if (isAr) ink.titleAr else com.example.core.uiLabel(ink.titleEn)) })
                            }
                        }
                    }
                    if (activeTool == PdfAnnotationTool.SHAPE_TOOL) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            ShapeToolKind.entries.forEach { kind ->
                                FilterChip(activeShapeKind == kind, { onSelectShapeKind(kind) },
                                    { Text(if (isAr) kind.titleAr else com.example.core.uiLabel(kind.titleEn)) },
                                    Modifier.testTag("pdf_shape_kind_${kind.name.lowercase()}"))
                            }
                        }
                    }
                    key(activeTool) {
                        InkColors(activeToolSettings.colorArgb, isAr) {
                            onUpdateToolSettings(activeToolSettings.copy(colorArgb = it))
                        }
                    }
                    PenSlider(if (isAr) "السمك" else com.example.core.uiLabel("Width"), activeToolSettings.strokeWidthDp,
                        activeTool.minWidthDp..activeTool.maxWidthDp, "pdf_pen_width_slider") {
                        onUpdateToolSettings(activeToolSettings.copy(strokeWidthDp = it))
                    }
                    PenSlider(if (isAr) "العتامة" else com.example.core.uiLabel("Opacity"), activeToolSettings.opacity, 0.12f..1f, "pdf_pen_opacity_slider") {
                        onUpdateToolSettings(activeToolSettings.copy(opacity = it))
                    }
                    if (activeTool in PdfAnnotationTool.PEN_FAMILY) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(if (isAr) "تصحيح الشكل عند تثبيت القلم" else "Draw and hold to snap")
                                Text(if (isAr) "ارسم شكلاً ثم ثبّت رأس القلم لحظة" else "Draw a shape and hold the tip briefly",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(activeToolSettings.autoShapeEnabled,
                                { onUpdateToolSettings(activeToolSettings.copy(autoShapeEnabled = it)) },
                                modifier = Modifier.testTag("pdf_draw_hold_shape_switch"))
                        }
                        val correction = handwritingSettings.beautification
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(if (isAr) "تثبيت الخط ومحاذاته" else com.example.core.uiLabel("Steady & align"), Modifier.weight(1f))
                            Switch(correction.enabled, { onUpdateHandwritingSettings(handwritingSettings.copy(
                                beautification = correction.copy(enabled = it, unifySizeAndSpacing = it))) })
                        }
                        if (correction.enabled) {
                            PenSlider(if (isAr) "الثبات" else com.example.core.uiLabel("Stability"), correction.clampedIntensity,
                                0.15f..0.95f, "pdf_pen_stabilization_slider") {
                                onUpdateHandwritingSettings(handwritingSettings.copy(
                                    beautification = correction.copy(snappingIntensity = it, unifySizeAndSpacing = true)))
                            }
                        }
                        if (activeTool.supportsPressure) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(if (isAr) "ضغط القلم" else com.example.core.uiLabel("Pressure"), Modifier.weight(1f))
                                Switch(activeToolSettings.pressureSensitive, {
                                    onUpdateToolSettings(activeToolSettings.copy(pressureSensitive = it))
                                })
                            }
                            if (activeToolSettings.pressureSensitive) PenSlider(if (isAr) "الحساسية" else com.example.core.uiLabel("Sensitivity"),
                                handwritingSettings.penSensitivity,
                                HandwritingToolSettings.MIN_PEN_SENSITIVITY..HandwritingToolSettings.MAX_PEN_SENSITIVITY,
                                "toolbar_pen_sensitivity_slider") {
                                onUpdateHandwritingSettings(handwritingSettings.copy(penSensitivity = it))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PenSlider(title: String, value: Float, range: ClosedFloatingPointRange<Float>, tag: String, update: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.widthIn(max = 84.dp), fontSize = 13.sp)
        com.example.ui.components.KnowraSlider(value.coerceIn(range), update, Modifier.weight(1f).testTag(tag), valueRange = range)
        Text("%.2f".format(value), fontSize = 12.sp)
    }
}

@Composable
private fun InkColors(selected: Long, ar: Boolean, pick: (Long) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var hex by remember(selected) { mutableStateOf("%06X".format(selected and 0xffffffL)) }
    val colors = listOf(0xff151922L, 0xff2563ebL, 0xffdc303bL)
    Row(verticalAlignment = Alignment.CenterVertically) {
        colors.forEach { color ->
            IconButton(onClick = { pick(color); open = false }) {
                Box(Modifier.size(26.dp).background(Color(color), CircleShape)
                    .border(if (selected == color) 3.dp else 1.dp, MaterialTheme.colorScheme.onSurface, CircleShape))
            }
        }
        IconButton(onClick = { open = !open }) {
            Icon(Icons.Default.Palette, if (ar) "لون مخصص" else com.example.core.uiLabel("Custom color"),
                tint = if (selected in colors) MaterialTheme.colorScheme.onSurface else Color(selected))
        }
    }
    if (open) {
        val value = hex.toLongOrNull(16)?.takeIf { hex.length == 6 }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(76.dp).pointerInput(Unit) {
                detectTapGestures { pt ->
                    val dx = pt.x - size.width / 2f
                    val dy = pt.y - size.height / 2f
                    val hue = (atan2(dy, dx) * 180f / PI.toFloat() + 360f) % 360f
                    val sat = (hypot(dx, dy) * 2f / size.width).coerceIn(0f, 1f)
                    hex = "%06X".format(android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, 1f)) and 0xffffff)
                }
            }) {
                drawCircle(Brush.sweepGradient((0..6).map { Color.hsv((it * 60f) % 360f, 1f, 1f) }))
                drawCircle(Brush.radialGradient(listOf(Color.White, Color.Transparent), radius = size.minDimension / 2))
            }
            OutlinedTextField(hex, { hex = it.removePrefix("#").filter { c -> c.digitToIntOrNull(16) != null }.take(6) },
                Modifier.weight(1f).padding(horizontal = 4.dp), singleLine = true, label = { Text("#HEX") })
            IconButton(enabled = value != null, onClick = { value?.let { pick(it or 0xff000000L) }; open = false }) {
                Icon(Icons.Default.Check, if (ar) "اختيار" else com.example.core.uiLabel("Apply"))
            }
        }
    }
}
