package com.example.ui.components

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.domain.pdf.CustomPenPreset
import com.example.domain.pdf.EraserBehaviorMode
import com.example.domain.pdf.HandwritingToolSettings
import com.example.domain.pdf.InkSmoothingLevel
import com.example.domain.pdf.PdfAnnotationTool
import com.example.domain.pdf.PdfInteractionMode
import com.example.domain.pdf.PenToolSettings
import com.example.domain.pdf.ShapeToolKind
import kotlin.math.roundToInt

/**
 * Compact Goodnotes / Samsung Notes-inspired contextual popover for the active pen/eraser/shape tool.
 * Automatically collapses the moment the user starts writing on the PDF page so it never blocks reading.
 */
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
    maxHeightDp: Dp = 320.dp,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    val fullColorPalette = remember {
        listOf(
            0xFF0F172AL, // Jet Ink
            0xFF1E3A8AL, // Deep Indigo
            0xFF1D4ED8L, // Cobalt Blue
            0xFF00796BL, // Scholar Emerald
            0xFFD32F2FL, // Academic Crimson
            0xFFE65100L, // Deep Amber
            0xFF6A1B9AL, // Royal Violet
            0xFF475569L, // Graphite Pencil
            0xFFFACC15L, // Yellow Highlighter
            0xFF69F0AEL, // Mint Highlighter
            0xFFFF80ABL, // Rose Highlighter
            0xFF38BDF8L  // Sky Highlighter
        )
    }

    val quickThicknessDots = remember(activeTool) {
        val min = activeTool.minWidthDp
        val max = activeTool.maxWidthDp
        val span = (max - min).coerceAtLeast(1f)
        listOf(
            min + span * 0.08f,
            min + span * 0.28f,
            min + span * 0.55f,
            min + span * 0.85f
        )
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 6.dp,
        shadowElevation = 4.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("pdf_pen_settings_panel")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxHeightDp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Compact Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (interactionMode == PdfInteractionMode.MARKUP) {
                        if (isAr) "إعدادات التحديد والتظليل" else "Markup & Highlight Settings"
                    } else {
                        if (isAr) "إعدادات: ${activeTool.titleAr}" else "${activeTool.titleEn} Settings"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                IconButton(
                    onClick = onDismiss
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = if (isAr) "إغلاق الإعدادات" else "Close settings",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (activeTool == PdfAnnotationTool.ERASER && interactionMode == PdfInteractionMode.PEN) {
                // Eraser Mode + Clear Page
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    EraserBehaviorMode.entries.forEach { mode ->
                        FilterChip(
                            selected = eraserBehaviorMode == mode,
                            onClick = { onSelectEraserBehavior(mode) },
                            label = {
                                Text(
                                    if (isAr) mode.titleAr else mode.titleEn,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            modifier = Modifier.testTag("pdf_eraser_mode_${mode.name.lowercase()}")
                        )
                    }

                    AssistChip(
                        onClick = onClearCurrentPageAnnotations,
                        label = {
                            Text(
                                if (isAr) "مسح الصفحة" else "Clear page",
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.DeleteSweep,
                                contentDescription = if (isAr) "مسح كل شروح الصفحة" else "Clear all annotations on page",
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
                            text = if (isAr) {
                                "حجم وحساسية الممحاة: ${(handwritingSettings.eraserSensitivity * 100f).roundToInt()}%"
                            } else {
                                "Eraser size & sensitivity: ${(handwritingSettings.eraserSensitivity * 100f).roundToInt()}%"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        val dotDp = (10f + handwritingSettings.eraserSensitivity * 7f).coerceIn(11f, 24f).dp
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
                            onUpdateHandwritingSettings(handwritingSettings.copy(eraserSensitivity = next))
                        },
                        valueRange = HandwritingToolSettings.MIN_ERASER_SENSITIVITY..HandwritingToolSettings.MAX_ERASER_SENSITIVITY,
                        modifier = Modifier
                            .height(28.dp)
                            .testTag("toolbar_eraser_sensitivity_slider")
                    )
                }
            } else if (activeTool.isDrawingTool || interactionMode == PdfInteractionMode.MARKUP) {
                // Modern Vector-Preview Shape Selector when Shape Tool is active
                if (activeTool == PdfAnnotationTool.SHAPE_TOOL && interactionMode == PdfInteractionMode.PEN) {
                    val isArShape = language == AppLanguage.AR
                    val shapeStrokeColor = Color(activeToolSettings.colorArgb)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ShapeToolKind.entries.forEach { kind ->
                            val isSelectedShape = activeShapeKind == kind
                            Surface(
                                onClick = { onSelectShapeKind(kind) },
                                shape = RoundedCornerShape(14.dp),
                                color = if (isSelectedShape) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                },
                                border = BorderStroke(
                                    width = if (isSelectedShape) 1.5.dp else 0.75.dp,
                                    color = if (isSelectedShape) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                                    }
                                ),
                                modifier = Modifier
                                    .testTag("pdf_shape_kind_${kind.name.lowercase()}")
                            ) {
                                Column(
                                    modifier = Modifier
                                        .padding(horizontal = 10.dp, vertical = 7.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    androidx.compose.foundation.Canvas(
                                        modifier = Modifier.size(26.dp)
                                    ) {
                                        val w = size.width
                                        val h = size.height
                                        val pad = w * 0.14f
                                        val col = if (isSelectedShape) shapeStrokeColor else shapeStrokeColor.copy(alpha = 0.85f)
                                        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(
                                            width = if (isSelectedShape) 3.2f else 2.6f,
                                            cap = androidx.compose.ui.graphics.StrokeCap.Round,
                                            join = androidx.compose.ui.graphics.StrokeJoin.Round
                                        )
                                        when (kind) {
                                            ShapeToolKind.AUTO -> {
                                                val path = androidx.compose.ui.graphics.Path().apply {
                                                    moveTo(pad, h * 0.65f)
                                                    quadraticTo(w * 0.35f, h * 0.18f, w * 0.52f, h * 0.52f)
                                                    quadraticTo(w * 0.7f, h * 0.85f, w - pad, h * 0.28f)
                                                }
                                                drawPath(path, color = col, style = stroke)
                                                drawCircle(color = col, radius = 2.4f, center = androidx.compose.ui.geometry.Offset(w - pad, h * 0.28f))
                                            }
                                            ShapeToolKind.LINE -> drawLine(
                                                color = col,
                                                start = androidx.compose.ui.geometry.Offset(pad, h - pad),
                                                end = androidx.compose.ui.geometry.Offset(w - pad, pad),
                                                strokeWidth = stroke.width,
                                                cap = androidx.compose.ui.graphics.StrokeCap.Round
                                            )
                                            ShapeToolKind.ARROW -> {
                                                drawLine(
                                                    color = col,
                                                    start = androidx.compose.ui.geometry.Offset(pad, h - pad),
                                                    end = androidx.compose.ui.geometry.Offset(w - pad, pad),
                                                    strokeWidth = stroke.width,
                                                    cap = androidx.compose.ui.graphics.StrokeCap.Round
                                                )
                                                val head = androidx.compose.ui.graphics.Path().apply {
                                                    moveTo(w * 0.48f, pad)
                                                    lineTo(w - pad, pad)
                                                    lineTo(w - pad, h * 0.52f)
                                                }
                                                drawPath(head, color = col, style = stroke)
                                            }
                                            ShapeToolKind.DOUBLE_ARROW -> {
                                                drawLine(
                                                    color = col,
                                                    start = androidx.compose.ui.geometry.Offset(pad, h * 0.5f),
                                                    end = androidx.compose.ui.geometry.Offset(w - pad, h * 0.5f),
                                                    strokeWidth = stroke.width,
                                                    cap = androidx.compose.ui.graphics.StrokeCap.Round
                                                )
                                                val leftH = androidx.compose.ui.graphics.Path().apply {
                                                    moveTo(w * 0.32f, h * 0.28f)
                                                    lineTo(pad, h * 0.5f)
                                                    lineTo(w * 0.32f, h * 0.72f)
                                                }
                                                val rightH = androidx.compose.ui.graphics.Path().apply {
                                                    moveTo(w * 0.68f, h * 0.28f)
                                                    lineTo(w - pad, h * 0.5f)
                                                    lineTo(w * 0.68f, h * 0.72f)
                                                }
                                                drawPath(leftH, color = col, style = stroke)
                                                drawPath(rightH, color = col, style = stroke)
                                            }
                                            ShapeToolKind.RECTANGLE -> drawRect(
                                                color = col,
                                                topLeft = androidx.compose.ui.geometry.Offset(pad, pad * 1.4f),
                                                size = androidx.compose.ui.geometry.Size(w - 2 * pad, h - 2.8f * pad),
                                                style = stroke
                                            )
                                            ShapeToolKind.ROUNDED_RECT -> drawRoundRect(
                                                color = col,
                                                topLeft = androidx.compose.ui.geometry.Offset(pad, pad * 1.4f),
                                                size = androidx.compose.ui.geometry.Size(w - 2 * pad, h - 2.8f * pad),
                                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f, 6f),
                                                style = stroke
                                            )
                                            ShapeToolKind.ELLIPSE -> drawOval(
                                                color = col,
                                                topLeft = androidx.compose.ui.geometry.Offset(pad, pad),
                                                size = androidx.compose.ui.geometry.Size(w - 2 * pad, h - 2 * pad),
                                                style = stroke
                                            )
                                            ShapeToolKind.TRIANGLE -> {
                                                val p = androidx.compose.ui.graphics.Path().apply {
                                                    moveTo(w * 0.5f, pad)
                                                    lineTo(w - pad, h - pad)
                                                    lineTo(pad, h - pad)
                                                    close()
                                                }
                                                drawPath(p, color = col, style = stroke)
                                            }
                                            ShapeToolKind.DIAMOND -> {
                                                val p = androidx.compose.ui.graphics.Path().apply {
                                                    moveTo(w * 0.5f, pad)
                                                    lineTo(w - pad, h * 0.5f)
                                                    lineTo(w * 0.5f, h - pad)
                                                    lineTo(pad, h * 0.5f)
                                                    close()
                                                }
                                                drawPath(p, color = col, style = stroke)
                                            }
                                            ShapeToolKind.HEXAGON -> {
                                                val cx = w * 0.5f
                                                val cy = h * 0.5f
                                                val r = (w * 0.5f) - pad
                                                val p = androidx.compose.ui.graphics.Path().apply {
                                                    for (i in 0 until 6) {
                                                        val ang = (2.0 * kotlin.math.PI * i) / 6.0 - kotlin.math.PI / 2.0
                                                        val px = cx + r * kotlin.math.cos(ang).toFloat()
                                                        val py = cy + r * kotlin.math.sin(ang).toFloat()
                                                        if (i == 0) moveTo(px, py) else lineTo(px, py)
                                                    }
                                                    close()
                                                }
                                                drawPath(p, color = col, style = stroke)
                                            }
                                            ShapeToolKind.STAR -> {
                                                val cx = w * 0.5f
                                                val cy = h * 0.5f
                                                val outerR = (w * 0.5f) - pad
                                                val innerR = outerR * 0.46f
                                                val p = androidx.compose.ui.graphics.Path().apply {
                                                    for (i in 0 until 10) {
                                                        val ang = (kotlin.math.PI * i) / 5.0 - kotlin.math.PI / 2.0
                                                        val r = if (i % 2 == 0) outerR else innerR
                                                        val px = cx + r * kotlin.math.cos(ang).toFloat()
                                                        val py = cy + r * kotlin.math.sin(ang).toFloat()
                                                        if (i == 0) moveTo(px, py) else lineTo(px, py)
                                                    }
                                                    close()
                                                }
                                                drawPath(p, color = col, style = stroke)
                                            }
                                        }
                                    }
                                    Text(
                                        text = if (isArShape) kind.titleAr else kind.titleEn,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (isSelectedShape) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSelectedShape) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                // Color Row (Favorites first + pin star toggle)
                val orderedColors = remember(favoritePenColors, fullColorPalette) {
                    (favoritePenColors + fullColorPalette).distinct()
                }
                val isCurrentColorFavorite = favoritePenColors.contains(activeToolSettings.colorArgb)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    IconButton(
                        onClick = { onToggleFavoriteColor(activeToolSettings.colorArgb) },
                        modifier = Modifier.testTag("pdf_toggle_favorite_color_button")
                    ) {
                        Icon(
                            imageVector = if (isCurrentColorFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                            contentDescription = if (isAr) "تثبيت اللون بالمفضلة" else "Pin favorite color",
                            tint = if (isCurrentColorFavorite) Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    orderedColors.forEach { argb ->
                        val isSelectedColor = activeToolSettings.colorArgb == argb
                        val isFav = favoritePenColors.contains(argb)
                        val hexCode = (argb and 0xFFFFFFL).toString(16).uppercase().padStart(6, '0')
                        val swatchDesc = if (isAr) "لون #$hexCode" else "Color #$hexCode"
                        Box(
                            modifier = Modifier
                                .size(if (isSelectedColor) 27.dp else 22.dp)
                                .clip(CircleShape)
                                .background(Color(argb))
                                .border(
                                    width = if (isSelectedColor) 2.5.dp else if (isFav) 1.5.dp else 1.dp,
                                    color = if (isSelectedColor) {
                                        MaterialTheme.colorScheme.primary
                                    } else if (isFav) {
                                        Color(0xFFF59E0B)
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant
                                    },
                                    shape = CircleShape
                                )
                                .clickable {
                                    onUpdateToolSettings(activeToolSettings.copy(colorArgb = argb))
                                }
                                .semantics { contentDescription = swatchDesc }
                        )
                    }
                }

                // Quick Thickness Presets + Width & Opacity Sliders
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        quickThicknessDots.forEachIndexed { idx, presetW ->
                            val isNear = kotlin.math.abs(activeToolSettings.strokeWidthDp - presetW) <= 0.45f
                            val visualDot = (5 + idx * 3).dp
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isNear) MaterialTheme.colorScheme.primaryContainer
                                        else MaterialTheme.colorScheme.surfaceContainerHigh
                                    )
                                    .clickable {
                                        onUpdateToolSettings(
                                            activeToolSettings.copy(
                                                strokeWidthDp = presetW.coerceIn(
                                                    activeTool.minWidthDp,
                                                    activeTool.maxWidthDp
                                                )
                                            )
                                        )
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(visualDot)
                                        .clip(CircleShape)
                                        .background(Color(activeToolSettings.colorArgb))
                                )
                            }
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isAr) {
                                "السُمك: ${String.format(java.util.Locale.US, "%.1f", activeToolSettings.strokeWidthDp)} pt"
                            } else {
                                "Width: ${String.format(java.util.Locale.US, "%.1f", activeToolSettings.strokeWidthDp)} pt"
                            },
                            style = MaterialTheme.typography.labelSmall
                        )
                        Slider(
                            value = activeToolSettings.strokeWidthDp,
                            onValueChange = { newW ->
                                onUpdateToolSettings(
                                    activeToolSettings.copy(
                                        strokeWidthDp = newW.coerceIn(activeTool.minWidthDp, activeTool.maxWidthDp)
                                    )
                                )
                            },
                            valueRange = activeTool.minWidthDp..activeTool.maxWidthDp,
                            modifier = Modifier
                                .height(26.dp)
                                .testTag("pdf_pen_width_slider")
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isAr) {
                                "الشفافية: ${(activeToolSettings.opacity * 100).toInt()}%"
                            } else {
                                "Opacity: ${(activeToolSettings.opacity * 100).toInt()}%"
                            },
                            style = MaterialTheme.typography.labelSmall
                        )
                        Slider(
                            value = activeToolSettings.opacity,
                            onValueChange = { newOpacity ->
                                onUpdateToolSettings(
                                    activeToolSettings.copy(opacity = newOpacity.coerceIn(0.12f, 1f))
                                )
                            },
                            valueRange = 0.12f..1f,
                            modifier = Modifier
                                .height(26.dp)
                                .testTag("pdf_pen_opacity_slider")
                        )
                    }
                }

                // 4-Level Live Handwriting Smoothing Presets (Off / Low / Medium / High — applies instantly!)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isAr) "مستوى تنعيم الخط" else "Stroke Smoothing",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (isAr) handwritingSettings.smoothingLevel.titleAr else handwritingSettings.smoothingLevel.titleEn,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        InkSmoothingLevel.entries.forEach { level ->
                            val isSelected = handwritingSettings.smoothingLevel == level
                            Surface(
                                onClick = {
                                    onUpdateHandwritingSettings(
                                        handwritingSettings.copy(smoothingLevel = level)
                                    )
                                },
                                shape = RoundedCornerShape(9.dp),
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                border = if (isSelected) null else BorderStroke(
                                    0.7.dp,
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("pdf_smoothing_level_${level.name.lowercase()}")
                            ) {
                                Box(
                                    modifier = Modifier.padding(vertical = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (isAr) level.titleAr else level.titleEn,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Stabilization (Fine Tune) & Pen Sensitivity Side-by-Side
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isAr) {
                                "ثبات إضافي: ${(activeToolSettings.stabilization * 100f).roundToInt()}%"
                            } else {
                                "Stabilization: ${(activeToolSettings.stabilization * 100f).roundToInt()}%"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Slider(
                            value = activeToolSettings.stabilization,
                            onValueChange = { stab ->
                                onUpdateToolSettings(activeToolSettings.copy(stabilization = stab.coerceIn(0f, 1f)))
                            },
                            valueRange = 0f..1f,
                            modifier = Modifier
                                .height(26.dp)
                                .testTag("pdf_pen_stabilization_slider")
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isAr) {
                                "حساسية القلم: ${(handwritingSettings.penSensitivity * 100f).roundToInt()}%"
                            } else {
                                "Pen sensitivity: ${(handwritingSettings.penSensitivity * 100f).roundToInt()}%"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Slider(
                            value = handwritingSettings.penSensitivity,
                            onValueChange = { next ->
                                onUpdateHandwritingSettings(handwritingSettings.copy(penSensitivity = next))
                            },
                            valueRange = HandwritingToolSettings.MIN_PEN_SENSITIVITY..HandwritingToolSettings.MAX_PEN_SENSITIVITY,
                            modifier = Modifier
                                .height(26.dp)
                                .testTag("toolbar_pen_sensitivity_slider")
                        )
                    }
                }

                // Compact Toggle Chips Row: Pressure, Tilt, Auto-Shape, Palm Rejection
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (activeTool.supportsPressure) {
                        FilterChip(
                            selected = activeToolSettings.pressureSensitive,
                            onClick = {
                                onUpdateToolSettings(
                                    activeToolSettings.copy(pressureSensitive = !activeToolSettings.pressureSensitive)
                                )
                            },
                            label = {
                                Text(
                                    if (isAr) "حساسية الضغط" else "Pressure",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            modifier = Modifier.testTag("pdf_pen_pressure_switch")
                        )
                    }
                    if (activeTool.supportsTilt) {
                        FilterChip(
                            selected = activeToolSettings.tiltSensitive,
                            onClick = {
                                onUpdateToolSettings(
                                    activeToolSettings.copy(tiltSensitive = !activeToolSettings.tiltSensitive)
                                )
                            },
                            label = {
                                Text(
                                    if (isAr) "تظليل الميل" else "Tilt shading",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            modifier = Modifier.testTag("pdf_pen_tilt_switch")
                        )
                    }
                    if (activeTool != PdfAnnotationTool.SHAPE_TOOL) {
                        FilterChip(
                            selected = activeToolSettings.autoShapeEnabled,
                            onClick = {
                                onUpdateToolSettings(
                                    activeToolSettings.copy(autoShapeEnabled = !activeToolSettings.autoShapeEnabled)
                                )
                            },
                            label = {
                                Text(
                                    if (isAr) "تصحيح الأشكال تلقائياً" else "Auto-shape",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            modifier = Modifier.testTag("pdf_pen_autoshape_switch")
                        )
                    }
                    FilterChip(
                        selected = handwritingSettings.palmRejectionStylusOnly,
                        onClick = {
                            onUpdateHandwritingSettings(
                                handwritingSettings.copy(
                                    palmRejectionStylusOnly = !handwritingSettings.palmRejectionStylusOnly
                                )
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.PanTool,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                        },
                        label = {
                            Text(
                                if (isAr) "الكتابة بالقلم فقط" else "Palm rejection",
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        modifier = Modifier.testTag("pdf_palm_rejection_chip")
                    )
                }

                // Favorite Custom Pen Presets Row (Save / Apply / Delete)
                if (interactionMode == PdfInteractionMode.PEN) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AssistChip(
                            onClick = {
                                val toolTitle = if (isAr) activeTool.titleAr else activeTool.titleEn
                                val label = "$toolTitle ${String.format(java.util.Locale.US, "%.1f", activeToolSettings.strokeWidthDp)}"
                                onSaveCustomPenPreset(
                                    CustomPenPreset(
                                        name = label,
                                        settings = activeToolSettings
                                    )
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.BookmarkAdd,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                            },
                            label = {
                                Text(
                                    if (isAr) "حفظ كمفضل" else "Save preset",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            modifier = Modifier.testTag("pdf_save_custom_preset_button")
                        )
                        customPenPresets.forEach { preset ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(1.dp, Color(preset.settings.colorArgb).copy(alpha = 0.55f)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onApplyCustomPenPreset(preset) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(9.dp)
                                            .clip(CircleShape)
                                            .background(Color(preset.settings.colorArgb))
                                    )
                                    Text(
                                        text = preset.name,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1
                                    )
                                    if (customPenPresets.size > 1) {
                                        Box(
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .clickable(role = Role.Button) {
                                                    onDeleteCustomPenPreset(preset.id)
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = if (isAr) "حذف القالب" else "Delete preset",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

            // Footer: Palm rejection quick status + Pen Settings link
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (handwritingSettings.palmRejectionStylusOnly) {
                        if (isAr) "رفض راحة اليد مفعّل" else "Palm rejection on"
                    } else {
                        if (isAr) {
                            "النقر المزدوج: ${handwritingSettings.stylusDoubleTapAction.shortBadgeAr}"
                        } else {
                            "Double-tap: ${handwritingSettings.stylusDoubleTapAction.shortBadgeEn}"
                        }
                    },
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
                    Text(
                        if (isAr) "إعدادات القلم" else "Pen Settings",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }
    }
}
