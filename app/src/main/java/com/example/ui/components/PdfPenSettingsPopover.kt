package com.example.ui.components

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
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.*
import com.example.core.AppLanguage
import com.example.domain.pdf.*
import com.example.ui.theme.ScholarSpacing
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.ScholarElevation
import com.example.ui.theme.ScholarSurfaces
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
    onDismiss: () -> Unit,
    language: AppLanguage = AppLanguage.AR,
    onSelectInk: (PdfAnnotationTool) -> Unit = {},
    maxHeightDp: Dp = 320.dp,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    Surface(modifier = Modifier.widthIn(max = ScholarSizes.maxPopoverWidth).fillMaxWidth(), color = ScholarSurfaces.overlay, shape = MaterialTheme.shapes.large, shadowElevation = ScholarElevation.floating, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            Column(modifier.fillMaxWidth().heightIn(max = maxHeightDp).testTag("pdf_pen_settings_panel")
                .verticalScroll(rememberScrollState()).padding(horizontal = ScholarSpacing.lg, vertical = ScholarSpacing.md),
                verticalArrangement = Arrangement.spacedBy(ScholarSpacing.xs)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (isAr) activeTool.titleAr else com.example.core.uiLabel(activeTool.titleEn), Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                    IconButton(onClick = onDismiss) { Icon(ReaderIcons.X, if (isAr) "إغلاق" else com.example.core.uiLabel("Close")) }
                }
                if (activeTool == PdfAnnotationTool.ERASER) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.xs)) {
                        EraserBehaviorMode.entries.forEach { mode ->
                            FilterChip(!activeToolSettings.areaErase && eraserBehaviorMode == mode, {
                                onUpdateToolSettings(activeToolSettings.copy(areaErase = false))
                                onSelectEraserBehavior(mode)
                            },
                                { Text(if (isAr) mode.titleAr else com.example.core.uiLabel(mode.titleEn)) },
                                Modifier.testTag("pdf_eraser_mode_${mode.name.lowercase()}"))
                        }
                        FilterChip(activeToolSettings.areaErase, { onUpdateToolSettings(activeToolSettings.copy(areaErase = true)) },
                            { Text(if (isAr) "مسح بالتحديد" else "Area erase") })
                    }
                    if (!activeToolSettings.areaErase) PenSlider(if (isAr) "حجم الممحاة" else com.example.core.uiLabel("Eraser"), handwritingSettings.eraserSensitivity,
                        HandwritingToolSettings.MIN_ERASER_SENSITIVITY..HandwritingToolSettings.MAX_ERASER_SENSITIVITY,
                        "toolbar_eraser_sensitivity_slider") {
                        onUpdateHandwritingSettings(handwritingSettings.copy(eraserSensitivity = it))
                    }
                    PenSwitch(if (isAr) "مسح التظليل فقط" else "Highlights only", activeToolSettings.eraseHighlightsOnly) {
                        onUpdateToolSettings(activeToolSettings.copy(eraseHighlightsOnly = it))
                    }
                    PenSwitch(if (isAr) "عودة للقلم بعد المسح" else "Return after erasing", activeToolSettings.returnAfterErase) {
                        onUpdateToolSettings(activeToolSettings.copy(returnAfterErase = it))
                    }
                    PenSwitch(if (isAr) "المسح بالضغط" else "Pressure eraser", handwritingSettings.pressureEraserEnabled) {
                        onUpdateHandwritingSettings(handwritingSettings.copy(pressureEraserEnabled = it))
                    }
                    TextButton(onClick = onClearCurrentPageAnnotations) {
                        Text(if (isAr) "مسح حبر الصفحة" else com.example.core.uiLabel("Clear page ink"))
                    }
                } else if (activeTool == PdfAnnotationTool.LASSO) {
                    PenSwitch(if (isAr) "تحديد مستطيل" else "Rectangular selection", activeToolSettings.rectangularLasso) {
                        onUpdateToolSettings(activeToolSettings.copy(rectangularLasso = it))
                    }
                    PdfInkLayer.entries.forEach { layer ->
                        val mask = 1 shl layer.ordinal
                        PenSwitch(if (isAr) layer.ar else layer.en, (activeToolSettings.lassoMask and mask) != 0) {
                            onUpdateToolSettings(activeToolSettings.copy(lassoMask = activeToolSettings.lassoMask xor mask))
                        }
                    }
                } else {
                    if (activeTool in PdfAnnotationTool.INK_STYLES) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.xs)) {
                            PdfAnnotationTool.INK_STYLES.forEach { ink ->
                                FilterChip(activeTool == ink, { onSelectInk(ink) },
                                    { Text(if (isAr) ink.titleAr else com.example.core.uiLabel(ink.titleEn)) })
                            }
                        }
                    }
                    if (activeTool == PdfAnnotationTool.SHAPE_TOOL) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.xs)) {
                            ShapeToolKind.entries.forEach { kind ->
                                FilterChip(activeShapeKind == kind, { onSelectShapeKind(kind) },
                                    { Text(if (isAr) kind.titleAr else com.example.core.uiLabel(kind.titleEn)) },
                                    Modifier.testTag("pdf_shape_kind_${kind.name.lowercase()}"))
                            }
                        }
                    }
                    val ink = activeToolSettings
                    val example = remember(ink) {
                        val path = mutableListOf(NormalizedStrokePoint(.06f, .5f))
                        for (i in 1..90) {
                            val x = i/90f
                            val point = NormalizedStrokePoint(.06f+.88f*x, .5f+.24f*sin(x*6.28f)+.028f*sin(i*2f), .68f+.31f*sin(x*6.28f))
                            path.add(StrokeStabilizer.smoothLivePoint(path.last(), ink.sample(point, path.last(), 5f), ink.stabilization))
                        }
                        PdfPageAnnotation(subjectId = "", pdfFileId = "", pageNumber = 1,
                            tool = ink.tool, points = if (ink.autoShapeEnabled && ink.tool in PdfAnnotationTool.HIGHLIGHT_FAMILY)
                                listOf(path.first(), path.last()) else path,
                            colorArgb = ink.colorArgb, opacity = ink.opacity*ink.inkFlow, pressureSensitive = ink.pressureSensitive || ink.nibContrast > 0f,
                            strokeWidthNormalized = ink.strokeWidthDp/56f, pattern = ink.pattern, dashLength = ink.dashLength, dashGap = ink.dashGap)
                    }
                    Canvas(Modifier.fillMaxWidth().height(56.dp).background(Color(0xfff4f5f8), androidx.compose.foundation.shape.RoundedCornerShape(14.dp))) {
                        if (ink.tool == PdfAnnotationTool.LASER_POINTER) {
                            val points = if (ink.laserTrail) example.points else example.points.takeLast(1)
                            drawLaserTrail(points, ink, 1f, size.width, size.height, Path())
                        } else drawIntoCanvas { canvas ->
                            drawAnnotationToAndroidCanvas(canvas.nativeCanvas, example, size.width, size.height, android.graphics.Paint(), android.graphics.Path())
                        }
                    }
                    if (activeTool in PdfAnnotationTool.PEN_FAMILY || activeTool in PdfAnnotationTool.HIGHLIGHT_FAMILY) {
                        PenSlider(if (isAr) "تثبيت الخط" else "Stability", ink.stabilization, 0f..1f, "pdf_pen_stabilization_slider") {
                            onUpdateToolSettings(ink.copy(stabilization = it))
                        }
                    }
                    if (activeTool in listOf(PdfAnnotationTool.TECHNICAL_PEN, PdfAnnotationTool.BALLPOINT_PEN,
                            PdfAnnotationTool.HIGHLIGHTER, PdfAnnotationTool.MARKER, PdfAnnotationTool.SHAPE_TOOL)) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            InkPattern.entries.forEach { pattern ->
                                FilterChip(ink.pattern == pattern, { onUpdateToolSettings(ink.copy(pattern = pattern)) },
                                    { Text(if (isAr) pattern.ar else pattern.en) })
                            }
                        }
                        if (ink.pattern == InkPattern.DASH) PenSlider(if (isAr) "طول الشرطة" else "Dash", ink.dashLength, 1f..12f, "pen_dash") {
                            onUpdateToolSettings(ink.copy(dashLength = it))
                        }
                        if (ink.pattern != InkPattern.SOLID) PenSlider(if (isAr) "التباعد" else "Spacing", ink.dashGap, 1f..12f, "pen_gap") {
                            onUpdateToolSettings(ink.copy(dashGap = it))
                        }
                    }
                    if (activeTool in PdfAnnotationTool.HIGHLIGHT_FAMILY) {
                        PenSwitch(if (isAr) "تظليل مستقيم" else "Straight highlight", ink.autoShapeEnabled) {
                            onUpdateToolSettings(ink.copy(autoShapeEnabled = it))
                        }
                    }
                    if (activeTool == PdfAnnotationTool.LASER_POINTER) {
                        PenSwitch(if (isAr) "ذيل الليزر" else "Laser trail", ink.laserTrail) {
                            onUpdateToolSettings(ink.copy(laserTrail = it))
                        }
                        PenSlider(if (isAr) "التلاشي (ث)" else "Fade (s)", ink.fadeMillis / 1000f, .25f..5f, "laser_fade") {
                            onUpdateToolSettings(ink.copy(fadeMillis = (it * 1000).toLong()))
                        }
                    }
                    key(activeTool) {
                        InkColors(activeToolSettings.colorArgb, isAr, favoritePenColors) {
                            onUpdateToolSettings(activeToolSettings.copy(colorArgb = it))
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val favorite = ink.colorArgb in favoritePenColors
                        IconButton(onClick = { onToggleFavoriteColor(ink.colorArgb) }) {
                            Icon(if (favorite) Icons.Default.Star else Icons.Default.StarBorder,
                                if (isAr) "لون مفضّل" else "Favorite color")
                        }
                        TextButton(onClick = {
                            val title = if (isAr) activeTool.titleAr else activeTool.titleEn
                            onSaveCustomPenPreset(CustomPenPreset(name = "$title ${customPenPresets.size+1}", settings = ink))
                        }) { Text(if (isAr) "حفظ القلم" else "Save preset") }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        customPenPresets.filter { it.settings.tool == activeTool }.forEach { preset ->
                            InputChip(selected = preset.settings == ink, onClick = { onApplyCustomPenPreset(preset) },
                                label = { Text(preset.name) }, trailingIcon = {
                                    IconButton(onClick = { onDeleteCustomPenPreset(preset.id) }, modifier = Modifier.size(24.dp)) {
                                        Icon(Icons.Default.Close, if (isAr) "حذف" else "Delete")
                                    }
                                })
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
                        PenSwitch(if (isAr) "تصحيح الأشكال تلقائيًا عند رفع القلم" else "Snap shapes on release", ink.snapOnRelease) {
                            onUpdateToolSettings(ink.copy(snapOnRelease = it))
                        }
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
                        PenSwitch(if (isAr) "توقّع حركة القلم" else "Predict pen motion", activeToolSettings.predictInk) {
                            onUpdateToolSettings(activeToolSettings.copy(predictInk = it))
                        }
                        if (activeTool == PdfAnnotationTool.BRUSH_PEN || activeTool == PdfAnnotationTool.FOUNTAIN_PEN) {
                            PenSlider(if (isAr) "تفاوت السماكة" else "Nib contrast", ink.nibContrast, 0f..1f, "nib_contrast") {
                                onUpdateToolSettings(ink.copy(nibContrast = it))
                            }
                            if (ink.nibContrast > 0f) PenSlider(if (isAr) "زاوية الرأس" else "Nib angle", ink.nibAngle, 0f..180f, "nib_angle") {
                                onUpdateToolSettings(ink.copy(nibAngle = it))
                            }
                            PenSlider(if (isAr) "تدفق الحبر" else "Ink flow", ink.inkFlow, .25f..1f, "ink_flow") {
                                onUpdateToolSettings(ink.copy(inkFlow = it))
                            }
                        }
                        if (activeTool.supportsTilt) PenSwitch(if (isAr) "ميل القلم" else "Stylus tilt", ink.tiltSensitive) {
                            onUpdateToolSettings(ink.copy(tiltSensitive = it))
                        }
                        if (activeTool.supportsPressure) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(if (isAr) "ضغط القلم" else com.example.core.uiLabel("Pressure"), Modifier.weight(1f))
                                Switch(activeToolSettings.pressureSensitive, {
                                    onUpdateToolSettings(activeToolSettings.copy(pressureSensitive = it))
                                })
                            }
                            if (activeToolSettings.pressureSensitive) PenSlider(if (isAr) "الحساسية" else com.example.core.uiLabel("Sensitivity"),
                                ink.pressureGain,
                                .5f..2f,
                                "toolbar_pen_sensitivity_slider") {
                                onUpdateToolSettings(ink.copy(pressureGain = it))
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun InkCorrectionDialog(ar: Boolean, settings: HandwritingToolSettings,
    update: (HandwritingToolSettings) -> Unit, close: () -> Unit) {
    val current = settings.beautification
    fun set(value: HandwritingBeautificationSettings) = update(settings.copy(beautification = value))
    DockPanel(onDismissRequest = close, maxWidth = ScholarSizes.maxPopoverWidth, title = { Text(if (ar) "تحسين الخط" else com.example.core.uiLabel("Handwriting")) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(ScholarSpacing.sm)) {
                PenSwitch(if (ar) "تحسين الخط أثناء الكتابة" else "Improve handwriting while writing", current.enabled,
                    Modifier.testTag("pdf_handwriting_beautification_switch")) { set(current.copy(enabled = it)) }
                if (current.enabled) {
                    HorizontalDivider()
                    Text(if (ar) "نمط الكتابة" else com.example.core.readerCopy(com.example.core.ReaderCopy.WRITING_STYLE), style = MaterialTheme.typography.titleMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.xs)) {
                        HandwritingStylePreset.entries.forEach { font ->
                            FilterChip(current.writingFont == font, { set(current.copy(writingFont = font)) },
                                { Text(if (ar) font.titleAr else font.titleEn) })
                        }
                    }
                    PenSwitch(if (ar) "سماكة متغيرة" else "Dynamic weight", current.dynamicBold) { set(current.copy(dynamicBold = it)) }
                    HorizontalDivider()
                    Text(if (ar) "لغة الكتابة" else com.example.core.readerCopy(com.example.core.ReaderCopy.WRITING_LANGUAGE), style = MaterialTheme.typography.titleMedium)
                    Text(if (ar) "التعرّف محلي. يُنزّل نموذج اللغة عبر Wi-Fi مرة واحدة، ويحافظ التحسين على خطك." else
                        "Recognition stays on this device. A language model downloads once over Wi-Fi; your original writing style is retained.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.xs)) {
                        HandwritingLanguageMode.entries.forEach { language ->
                            FilterChip(current.writingLanguage == language, { set(current.copy(writingLanguage = language)) },
                                { Text(if (ar) language.titleAr else language.titleEn) })
                        }
                    }
                    PenSlider(if (ar) "القوة" else "Strength", current.clampedIntensity, .15f.. .95f, "ink_smoothing_strength") {
                        set(current.copy(snappingIntensity = it))
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = close) { Text(if (ar) "تم" else "Done") } })
}

@Composable
private fun PenSwitch(label: String, value: Boolean, modifier: Modifier = Modifier, update: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(value, update, modifier = modifier)
    }
}

@Composable
private fun PenSlider(title: String, value: Float, range: ClosedFloatingPointRange<Float>, tag: String, update: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        var info by remember(tag) { mutableStateOf(false) }
        val ar = title.any { it.code in 0x0600..0x06ff }
        val description = when (tag) {
            "pdf_pen_stabilization_slider" -> "يخفف اهتزاز اليد. زيادته تجعل الخط أنعم وأبطأ." to "Filters hand tremor. Higher values add smoothing and lag."
            "pdf_pen_opacity_slider" -> "كلما زادت العتامة، ظهر الحبر أوضح وغطّى ما تحته." to "Higher opacity hides more of the page under the ink."
            "nib_contrast" -> "يغيّر عرض الخط حسب اتجاه الحركة." to "Varies line width with stroke direction."
            "nib_angle" -> "يحدد اتجاه الطرف العريض للقلم." to "Rotates the broad edge of the nib."
            "ink_flow" -> "يضبط كثافة الحبر على الورق." to "Controls the ink density on paper."
            "pen_dash" -> "طول كل جزء من الخط المتقطع." to "Length of each dash."
            "pen_gap" -> "المسافة بين الشرطات أو النقاط." to "Space between dashes or dots."
            "laser_fade" -> "زمن اختفاء أثر الليزر بالثواني." to "Seconds before laser marks fade."
            "ink_smoothing_strength" -> "مقدار تنعيم اهتزازات الخط دون محاذاته." to "Strength of tremor smoothing without aligning handwriting."
            else -> when {
                tag.contains("pressure") -> "تأثير ضغط اليد على سمك الخط." to "How strongly pressure affects width."
                tag.contains("eraser") -> "عرض المنطقة التي تمسحها الحركة." to "Width of the erased area."
                else -> "عرض الأثر الذي يتركه القلم." to "Width of the mark on paper."
            }
        }
        Text(title, Modifier.widthIn(max = 112.dp), fontSize = 13.sp)
        Box {
            Text("!", Modifier.padding(5.dp).size(23.dp).border(1.dp, MaterialTheme.colorScheme.primary, CircleShape)
                .clickable { info = true }, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                color = MaterialTheme.colorScheme.primary)
            DropdownMenu(info, { info = false }) {
                Text(if (ar) description.first else description.second, Modifier.widthIn(max = 244.dp).padding(12.dp))
            }
        }
        com.example.ui.components.KnowraSlider(value.coerceIn(range), update, Modifier.weight(1f).testTag(tag), valueRange = range)
        Text("%.2f".format(value), fontSize = 12.sp)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InkColors(selected: Long, ar: Boolean, favorites: List<Long>, pick: (Long) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var hex by remember(selected) { mutableStateOf("%06X".format(selected and 0xffffffL)) }
    val colors = listOf(0xff151922L, 0xff2563ebL, 0xffdc303bL, 0xff16875aL, 0xff8049c5L, 0xffed9824L)
    FlowRow {
        (favorites + colors).distinct().take(18).forEach { color ->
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
