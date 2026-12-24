package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.BorderColor
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatStrikethrough
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.Highlight
import androidx.compose.material.icons.filled.ModeEdit
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.StickyNote2
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.AppLanguage
import com.example.domain.pdf.CustomPenPreset
import com.example.domain.pdf.EraserBehaviorMode
import com.example.domain.pdf.HandwritingToolSettings
import com.example.domain.pdf.MarkupSubTool
import com.example.domain.pdf.PdfAnnotationTool
import com.example.domain.pdf.PdfInteractionMode
import com.example.domain.pdf.PenToolSettings
import com.example.domain.pdf.ShapeToolKind
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.studioHairlineBorder

/**
 * Minimalist Goodnotes / Samsung Notes-inspired single-row PDF Annotation Toolbar.
 * Shown ONLY in `PEN` or `MARKUP` mode; completely hidden in `READ` mode.
 *
 * Features:
 * - All 11 professional tools (Fountain, Ballpoint, Fineliner, Brush, Pencil, Highlighter,
 *   Marker, Shape Tool, Eraser, Lasso, Laser Pointer)
 * - 1-tap Pen ⇄ Eraser quick toggle button (ideal for Huawei MatePad M-Pencil workflow)
 * - Quick Favorite Pen Presets pills
 * - Auto-closing contextual settings popover ([PdfPenSettingsPopover])
 * - Lasso action bar with Copy, Paste, Delete, and Clear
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
    activeShapeKind: ShapeToolKind = ShapeToolKind.AUTO,
    onSelectShapeKind: (ShapeToolKind) -> Unit = {},
    customPenPresets: List<CustomPenPreset> = CustomPenPreset.defaultPresets(),
    favoritePenColors: List<Long> = emptyList(),
    onApplyCustomPenPreset: (CustomPenPreset) -> Unit = { preset ->
        onSelectTool(preset.settings.tool)
        onUpdateToolSettings(preset.settings)
    },
    onSaveCustomPenPreset: (CustomPenPreset) -> Unit = {},
    onDeleteCustomPenPreset: (String) -> Unit = {},
    onToggleFavoriteColor: (Long) -> Unit = {},
    hasLassoClipboard: Boolean = false,
    onCopyLassoSelection: () -> Unit = {},
    onPasteLassoSelection: () -> Unit = {},
    onQuickSwapPenEraser: () -> Unit = {},
    language: AppLanguage = AppLanguage.AR,
    showSettingsPanel: Boolean? = null,
    onToggleSettingsPanel: ((Boolean) -> Unit)? = null,
    showBeautifyPanel: Boolean? = null,
    onToggleBeautifyPanel: ((Boolean) -> Unit)? = null,
    onAddTextNote: (() -> Unit)? = null,
    onMinimizeToolbar: (() -> Unit)? = null,
    dragHandleModifier: Modifier = Modifier,
    resizeHandleModifier: Modifier = Modifier,
    dockScale: Float = 1f,
    onCycleDockSize: (() -> Unit)? = null,
    preferExpandUpward: Boolean = false,
    maxPopoverHeightDp: Dp = 320.dp,
    modifier: Modifier = Modifier
) {
    if (interactionMode == PdfInteractionMode.READ) return
    val isAr = language == AppLanguage.AR

    var internalShowSettings by remember { mutableStateOf(false) }
    var internalShowBeautify by remember { mutableStateOf(false) }
    val isSettingsExpanded = showSettingsPanel ?: internalShowSettings
    val isBeautifyExpanded = showBeautifyPanel ?: internalShowBeautify
    val setSettingsExpanded: (Boolean) -> Unit = { next ->
        if (onToggleSettingsPanel != null) onToggleSettingsPanel(next) else internalShowSettings = next
        if (next) {
            if (onToggleBeautifyPanel != null) onToggleBeautifyPanel(false) else internalShowBeautify = false
        }
    }
    val setBeautifyExpanded: (Boolean) -> Unit = { next ->
        if (onToggleBeautifyPanel != null) onToggleBeautifyPanel(next) else internalShowBeautify = next
        if (next) {
            if (onToggleSettingsPanel != null) onToggleSettingsPanel(false) else internalShowSettings = false
        }
    }

    val capsuleRadius = (26f * dockScale).coerceIn(20f, 32f).dp
    val anyPopoverOpen = isSettingsExpanded || isBeautifyExpanded

    val contextualPanels: @Composable () -> Unit = {
        // Contextual Lasso Action Bar (Move, Resize, Copy, Paste, Delete)
        AnimatedVisibility(visible = hasActiveLassoSelection || (activeTool == PdfAnnotationTool.LASSO && hasLassoClipboard)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(ScholarRadius.sm))
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (hasActiveLassoSelection) {
                        if (isAr) "اسحب للتحريك أو من الزاوية لتغيير الحجم" else "Drag to move or pull corner to resize"
                    } else {
                        if (isAr) "جاهز للصق النسخة في الصفحة الحالية" else "Ready to paste copy on current page"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.weight(1f)
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (hasActiveLassoSelection) {
                        TextButton(
                            onClick = onCopyLassoSelection,
                            modifier = Modifier.testTag("pdf_lasso_copy_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = if (isAr) "نسخ" else "Copy",
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(3.dp))
                            Text(if (isAr) "نسخ" else "Copy", fontSize = 11.sp)
                        }
                    }
                    if (hasLassoClipboard) {
                        TextButton(
                            onClick = onPasteLassoSelection,
                            modifier = Modifier.testTag("pdf_lasso_paste_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentPaste,
                                contentDescription = if (isAr) "لصق" else "Paste",
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(3.dp))
                            Text(if (isAr) "لصق" else "Paste", fontSize = 11.sp)
                        }
                    }
                    if (hasActiveLassoSelection) {
                        TextButton(
                            onClick = onDeleteLassoSelection,
                            modifier = Modifier.testTag("pdf_lasso_delete_button")
                        ) {
                            Text(if (isAr) "حذف" else "Delete", color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
                        }
                        TextButton(
                            onClick = onClearLassoSelection,
                            modifier = Modifier.testTag("pdf_lasso_clear_button")
                        ) {
                            Text(if (isAr) "إلغاء" else "Cancel", fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        // Expandable Auto-Closing Contextual Pen Settings Popover
        AnimatedVisibility(visible = isSettingsExpanded) {
            PdfPenSettingsPopover(
                interactionMode = interactionMode,
                activeTool = activeTool,
                activeToolSettings = activeToolSettings,
                activeShapeKind = activeShapeKind,
                handwritingSettings = handwritingSettings,
                eraserBehaviorMode = eraserBehaviorMode,
                customPenPresets = customPenPresets,
                favoritePenColors = favoritePenColors,
                onSelectShapeKind = onSelectShapeKind,
                onUpdateToolSettings = onUpdateToolSettings,
                onUpdateHandwritingSettings = onUpdateHandwritingSettings,
                onSelectEraserBehavior = onSelectEraserBehavior,
                onApplyCustomPenPreset = { preset ->
                    onApplyCustomPenPreset(preset)
                    setSettingsExpanded(false)
                },
                onSaveCustomPenPreset = onSaveCustomPenPreset,
                onDeleteCustomPenPreset = onDeleteCustomPenPreset,
                onToggleFavoriteColor = onToggleFavoriteColor,
                onClearCurrentPageAnnotations = onClearCurrentPageAnnotations,
                onOpenStylusSettings = {
                    setSettingsExpanded(false)
                    onOpenStylusSettings()
                },
                onDismiss = { setSettingsExpanded(false) },
                language = language,
                maxHeightDp = maxPopoverHeightDp
            )
        }

        // Expandable Real-time Handwriting Beautification Popover
        AnimatedVisibility(visible = isBeautifyExpanded) {
            HandwritingBeautificationPopover(
                settings = handwritingSettings.beautification,
                language = language,
                onUpdateSettings = { updatedBeautify ->
                    onUpdateHandwritingSettings(
                        handwritingSettings.copy(beautification = updatedBeautify)
                    )
                },
                onDismiss = { setBeautifyExpanded(false) },
                modifier = Modifier.heightIn(max = maxPopoverHeightDp)
            )
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("pdf_annotation_toolbar"),
        shape = RoundedCornerShape(capsuleRadius),
        color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.97f),
        border = BorderStroke(
            width = if (anyPopoverOpen) 1.25.dp else 1.dp,
            color = if (anyPopoverOpen) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f)
            }
        ),
        tonalElevation = 6.dp,
        shadowElevation = 14.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = (6f * dockScale).coerceIn(5f, 9f).dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (preferExpandUpward) {
                contextualPanels()
            }

            // Sleek modern studio capsule dock
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Draggable grip handle (stationary root-coordinate drag in PdfViewerPane)
                Box(
                    modifier = dragHandleModifier
                        .height((44f * dockScale).coerceIn(38f, 52f).dp)
                        .width(30.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                        .testTag("pdf_toolbar_drag_handle"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DragIndicator,
                        contentDescription = if (isAr) "اسحب لتحريك حاملة الأقلام" else "Drag to move pen dock",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size((18f * dockScale).coerceIn(16f, 22f).dp)
                    )
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                if (interactionMode == PdfInteractionMode.PEN) {
                    // Instant 1-tap Pen <-> Eraser swap pill
                    Surface(
                        onClick = {
                            setSettingsExpanded(false)
                            onQuickSwapPenEraser()
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = if (activeTool == PdfAnnotationTool.ERASER) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer
                        },
                        modifier = Modifier.testTag("pdf_quick_swap_pen_eraser")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.SwapHoriz,
                                contentDescription = if (isAr) "تبديل سريع بين القلم والممحاة" else "Quick swap pen and eraser",
                                tint = if (activeTool == PdfAnnotationTool.ERASER) {
                                    MaterialTheme.colorScheme.onErrorContainer
                                } else {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                },
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    // Real-time Handwriting Beautification Toggle Pill
                    val isBeautifyOn = handwritingSettings.beautification.enabled
                    Surface(
                        onClick = { setBeautifyExpanded(!isBeautifyExpanded) },
                        shape = RoundedCornerShape(12.dp),
                        color = when {
                            isBeautifyExpanded -> MaterialTheme.colorScheme.primaryContainer
                            isBeautifyOn -> MaterialTheme.colorScheme.tertiaryContainer
                            else -> MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        border = if (isBeautifyOn || isBeautifyExpanded) {
                            BorderStroke(
                                1.2.dp,
                                if (isBeautifyOn) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
                            )
                        } else null,
                        modifier = Modifier.testTag("pdf_beautify_toggle_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoFixHigh,
                                contentDescription = if (isAr) "تحسين الخط الفوري" else "Real-time handwriting beautification",
                                tint = if (isBeautifyOn) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            if (isBeautifyOn) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.tertiary
                                ) {
                                    Text(
                                        text = if (isAr) "مفعّل" else "ON",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MaterialTheme.colorScheme.onTertiary,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                    }

                    ToolbarClusterDivider()

                    // Modern icon-first pen dock tray
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.85f),
                        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            PdfAnnotationTool.ALL_NINE_TOOLS.forEach { tool ->
                                val isSelected = activeTool == tool
                                val toolColor = if (tool.isDrawingTool) {
                                    Color(activeToolSettings.colorArgb.takeIf { isSelected } ?: tool.defaultColorArgb)
                                } else {
                                    MaterialTheme.colorScheme.primary
                                }
                                Surface(
                                    onClick = {
                                        if (activeTool == tool) {
                                            setSettingsExpanded(!isSettingsExpanded)
                                        } else {
                                            onSelectTool(tool)
                                            setSettingsExpanded(false)
                                        }
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        Color.Transparent
                                    },
                                    border = if (isSelected) {
                                        BorderStroke(1.3.dp, toolColor.copy(alpha = 0.85f))
                                    } else {
                                        null
                                    },
                                    shadowElevation = if (isSelected) 2.dp else 0.dp,
                                    modifier = Modifier.testTag("pdf_tool_${tool.name.lowercase()}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(
                                            horizontal = if (isSelected) 9.dp else 7.dp,
                                            vertical = 6.dp
                                        ),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            imageVector = iconForAnnotationTool(tool),
                                            contentDescription = if (isAr) tool.titleAr else tool.titleEn,
                                            tint = if (isSelected) {
                                                toolColor
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.size((18f * dockScale).coerceIn(16f, 23f).dp)
                                        )
                                        if (isSelected) {
                                            Text(
                                                text = if (isAr) tool.titleAr else tool.titleEn,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                maxLines = 1
                                            )
                                        }
                                        if (tool.isDrawingTool) {
                                            Box(
                                                modifier = Modifier
                                                    .size((9f * dockScale).coerceIn(7f, 11f).dp)
                                                    .clip(CircleShape)
                                                    .background(toolColor)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Compact live ink & stroke width pill for drawing tools
                    if (activeTool.isDrawingTool) {
                        val activeColor = Color(activeToolSettings.colorArgb)
                        val strokePt = String.format(java.util.Locale.US, "%.1f", activeToolSettings.strokeWidthDp)
                        Surface(
                            onClick = { setSettingsExpanded(!isSettingsExpanded) },
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(1.dp, activeColor.copy(alpha = 0.5f)),
                            modifier = Modifier.testTag("pdf_active_ink_badge")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size((11f * dockScale).coerceIn(9f, 14f).dp)
                                        .clip(CircleShape)
                                        .background(activeColor)
                                )
                                Text(
                                    text = "${strokePt}pt",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    // Compact quick favorite preset dots (top 3)
                    if (customPenPresets.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 2.dp)
                                .width(1.dp)
                                .size(width = 1.dp, height = 20.dp)
                                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        )
                        customPenPresets.take(3).forEach { preset ->
                            val isActivePreset = activeTool == preset.settings.tool &&
                                activeToolSettings.colorArgb == preset.settings.colorArgb &&
                                kotlin.math.abs(activeToolSettings.strokeWidthDp - preset.settings.strokeWidthDp) < 0.35f
                            Surface(
                                onClick = {
                                    setSettingsExpanded(false)
                                    onApplyCustomPenPreset(preset)
                                },
                                shape = CircleShape,
                                color = if (isActivePreset) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surface,
                                border = BorderStroke(
                                    width = if (isActivePreset) 1.5.dp else 1.dp,
                                    color = Color(preset.settings.colorArgb)
                                ),
                                modifier = Modifier.size(28.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Box(
                                        modifier = Modifier
                                            .size(11.dp)
                                            .clip(CircleShape)
                                            .background(Color(preset.settings.colorArgb))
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
                                    text = if (isAr) subTool.titleAr else subTool.titleEn,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = when (subTool) {
                                        MarkupSubTool.TEXT_HIGHLIGHT -> Icons.Default.Highlight
                                        MarkupSubTool.TEXT_UNDERLINE -> Icons.Default.FormatUnderlined
                                        MarkupSubTool.TEXT_STRIKETHROUGH -> Icons.Default.FormatStrikethrough
                                        MarkupSubTool.STICKY_NOTE -> Icons.Default.StickyNote2
                                    },
                                    contentDescription = if (language == AppLanguage.AR) subTool.titleAr else subTool.titleEn,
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
                    modifier = Modifier.testTag("pdf_annotation_undo")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Undo,
                        contentDescription = if (language == AppLanguage.AR) "تراجع" else "Undo",
                        modifier = Modifier.size(18.dp)
                    )
                }

                IconButton(
                    onClick = onRedo,
                    enabled = canRedo,
                    modifier = Modifier.testTag("pdf_annotation_redo")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Redo,
                        contentDescription = if (language == AppLanguage.AR) "إعادة" else "Redo",
                        modifier = Modifier.size(18.dp)
                    )
                }

                // Quick Sticky Text Note button
                if (onAddTextNote != null) {
                    IconButton(
                        onClick = {
                            setSettingsExpanded(false)
                            setBeautifyExpanded(false)
                            onAddTextNote()
                        },
                        modifier = Modifier.testTag("pdf_add_text_note_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.StickyNote2,
                            contentDescription = if (language == AppLanguage.AR) "إضافة ملاحظة نصية على الصفحة" else "Add Text Note",
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Tool Settings & Live Smoothing Popover Toggle
                IconButton(
                    onClick = { setSettingsExpanded(!isSettingsExpanded) },
                    modifier = Modifier.testTag("pdf_tool_settings_toggle")
                ) {
                    Icon(
                        imageVector = Icons.Default.Tune,
                        contentDescription = if (language == AppLanguage.AR) "إعدادات القلم والتنعيم" else "Pen & smoothing settings",
                        tint = if (isSettingsExpanded) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(18.dp)
                    )
                }

                // Direct Stylus Settings Launcher
                IconButton(
                    onClick = {
                        setSettingsExpanded(false)
                        onOpenStylusSettings()
                    },
                    modifier = Modifier.testTag("pdf_open_stylus_settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Gesture,
                        contentDescription = if (language == AppLanguage.AR) "إعدادات الستيلس" else "Stylus Settings",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                }

                // Quick Size Cycle Button (Compact / Regular / Large) with live size tier badge
                if (onCycleDockSize != null) {
                    val sizeBadge = when {
                        dockScale > 1.1f -> if (isAr) "ك" else "L"
                        dockScale < 0.95f -> if (isAr) "ص" else "S"
                        else -> if (isAr) "م" else "M"
                    }
                    IconButton(
                        onClick = onCycleDockSize,
                        modifier = Modifier.testTag("pdf_toolbar_size_cycle_button")
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.UnfoldMore,
                                contentDescription = if (isAr) "تكبير أو تصغير حجم حاملة الأقلام ($sizeBadge)" else "Cycle pen dock size ($sizeBadge)",
                                tint = if (dockScale > 1.05f) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = sizeBadge,
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (dockScale > 1.05f) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // 1-tap Minimize Floating Toolbar so it never obstructs the page
                if (onMinimizeToolbar != null) {
                    IconButton(
                        onClick = {
                            setSettingsExpanded(false)
                            setBeautifyExpanded(false)
                            onMinimizeToolbar()
                        },
                        modifier = Modifier.testTag("pdf_toolbar_minimize_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CloseFullscreen,
                            contentDescription = if (isAr) "تصغير شريط الأدوات" else "Minimize toolbar",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Interactive Resize Grip Handle (stationary root-coordinate width & scale drag)
                Box(
                    modifier = resizeHandleModifier
                        .height((44f * dockScale).coerceIn(38f, 52f).dp)
                        .width(30.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f))
                        .testTag("pdf_toolbar_resize_handle"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.OpenInFull,
                        contentDescription = if (isAr) "اسحب لتغيير عرض وحجم حاملة الأقلام" else "Drag to resize pen dock",
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size((16f * dockScale).coerceIn(14f, 20f).dp)
                    )
                }
            }

            if (!preferExpandUpward) {
                contextualPanels()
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
        PdfAnnotationTool.BRUSH_PEN -> Icons.Default.Brush
        PdfAnnotationTool.PENCIL -> Icons.Default.ModeEdit
        PdfAnnotationTool.HIGHLIGHTER -> Icons.Default.Highlight
        PdfAnnotationTool.MARKER -> Icons.Default.BorderColor
        PdfAnnotationTool.SHAPE_TOOL -> Icons.Default.Category
        PdfAnnotationTool.ERASER -> Icons.Default.CleaningServices
        PdfAnnotationTool.LASSO -> Icons.Default.SelectAll
        PdfAnnotationTool.LASER_POINTER -> Icons.Default.RadioButtonChecked
    }
}

@Composable
private fun ToolbarClusterDivider() {
    Box(
        modifier = Modifier
            .padding(horizontal = 3.dp)
            .width(1.dp)
            .height(22.dp)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
    )
}

