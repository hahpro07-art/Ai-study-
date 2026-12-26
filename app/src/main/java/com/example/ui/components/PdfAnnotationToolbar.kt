package com.example.ui.components

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.automirrored.filled.StickyNote2
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.DragIndicator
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.AppLanguage
import com.example.domain.pdf.CustomPenPreset
import com.example.domain.pdf.EraserBehaviorMode
import com.example.domain.pdf.HandwritingToolSettings
import com.example.domain.pdf.PdfAnnotationTool
import com.example.domain.pdf.PdfInteractionMode
import com.example.domain.pdf.PenToolSettings
import com.example.domain.pdf.ShapeToolKind
import com.example.ui.components.pdf.StationeryPenItem
import com.example.ui.theme.ScholarRadius

/** The dock keeps tools visible and opens detailed settings only on a double tap. */
@Composable
fun PdfAnnotationToolbar(
    interactionMode: PdfInteractionMode,
    activeTool: PdfAnnotationTool,
    activeToolSettings: PenToolSettings,
    handwritingSettings: HandwritingToolSettings,
    eraserBehaviorMode: EraserBehaviorMode,
    hasActiveLassoSelection: Boolean,
    onSelectTool: (PdfAnnotationTool) -> Unit,
    onUpdateToolSettings: (PenToolSettings) -> Unit,
    onUpdateHandwritingSettings: (HandwritingToolSettings) -> Unit,
    onSelectEraserBehavior: (EraserBehaviorMode) -> Unit,
    onClearCurrentPageAnnotations: () -> Unit,
    onDeleteLassoSelection: () -> Unit,
    onClearLassoSelection: () -> Unit,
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
    language: AppLanguage = AppLanguage.AR,
    showSettingsPanel: Boolean? = null,
    onToggleSettingsPanel: ((Boolean) -> Unit)? = null,
    showBeautifyPanel: Boolean? = null,
    onToggleBeautifyPanel: ((Boolean) -> Unit)? = null,
    onAddTextNote: (() -> Unit)? = null,
    onMinimizeToolbar: (() -> Unit)? = null,
    dragHandleModifier: Modifier = Modifier,
    topGripModifier: Modifier = Modifier,
    resizeHandleModifier: Modifier = Modifier,
    dockScale: Float = 1f,
    preferExpandUpward: Boolean = false,
    maxPopoverHeightDp: Dp = 320.dp,
    modifier: Modifier = Modifier
) {
    if (interactionMode == PdfInteractionMode.READ) return
    val isAr = language == AppLanguage.AR

    var quickActions by remember { mutableStateOf(false) }
    var internalShowSettings by remember { mutableStateOf(false) }
    var internalShowBeautify by remember { mutableStateOf(false) }
    val isSettingsExpanded = showSettingsPanel ?: internalShowSettings
    val isBeautifyExpanded = showBeautifyPanel ?: internalShowBeautify
    val setSettingsExpanded: (Boolean) -> Unit = { next ->
        if (onToggleSettingsPanel != null) onToggleSettingsPanel(next) else internalShowSettings = next
        if (next) {
            quickActions = false
            if (onToggleBeautifyPanel != null) onToggleBeautifyPanel(false) else internalShowBeautify = false
        }
    }
    val setBeautifyExpanded: (Boolean) -> Unit = { next ->
        if (onToggleBeautifyPanel != null) onToggleBeautifyPanel(next) else internalShowBeautify = next
        if (next) {
            quickActions = false
            if (onToggleSettingsPanel != null) onToggleSettingsPanel(false) else internalShowSettings = false
        }
    }

    val capsuleRadius = (26f * dockScale).coerceIn(20f, 32f).dp
    val anyPopoverOpen = quickActions || isSettingsExpanded || isBeautifyExpanded

    val obsidianSurface = Color(0xFF17191F).copy(alpha = 0.96f)
    val obsidianRim = if (anyPopoverOpen) {
        Color(0xFF60A5FA).copy(alpha = 0.72f)
    } else {
        Color.White.copy(alpha = 0.14f)
    }
    val iconMutedOnDark = Color(0xFFD1D5DB)
    val iconActiveBlue = Color(0xFF3B82F6)

    val contextualPanels: @Composable () -> Unit = {
        AnimatedVisibility(visible = quickActions) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                    .testTag("pdf_dock_quick_actions_strip"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(onClick = {
                    quickActions = false
                    onOpenStylusSettings()
                }, modifier = Modifier.testTag("pdf_open_stylus_settings_button")) {
                    Icon(Icons.Default.Gesture, if (isAr) "إعدادات الكتابة" else "Handwriting settings", tint = Color.White)
                }
                if (onAddTextNote != null) {
                    IconButton(onClick = {
                        quickActions = false
                        onAddTextNote()
                    }, modifier = Modifier.testTag("pdf_add_text_note_button")) {
                        Icon(Icons.AutoMirrored.Filled.StickyNote2, if (isAr) "ملاحظة" else "Note", tint = Color.White)
                    }
                }
                customPenPresets.take(3).forEach { preset ->
                    val isActivePreset = activeTool == preset.settings.tool &&
                        activeToolSettings.colorArgb == preset.settings.colorArgb &&
                        kotlin.math.abs(activeToolSettings.strokeWidthDp - preset.settings.strokeWidthDp) < 0.35f
                    IconButton(
                        onClick = {
                            setSettingsExpanded(false)
                            quickActions = false
                            onApplyCustomPenPreset(preset)
                        }
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = if (isActivePreset) Color.White.copy(alpha = 0.2f) else Color.Transparent,
                            border = BorderStroke(
                                width = if (isActivePreset) 1.6.dp else 1.dp,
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
            }
        }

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

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("pdf_annotation_toolbar"),
            shape = RoundedCornerShape(capsuleRadius),
            color = obsidianSurface,
            border = BorderStroke(
                width = if (anyPopoverOpen) 1.5.dp else 1.dp,
                color = obsidianRim
            ),
            tonalElevation = 10.dp,
            shadowElevation = 22.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = (4f * dockScale).coerceIn(3f, 7f).dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                if (preferExpandUpward) {
                    contextualPanels()
                }

                // Full-width subtle top grabber bar (iPadOS / PencilKit floating palette drag zone)
                Box(
                    modifier = topGripModifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .testTag("pdf_toolbar_top_grip"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(42.dp)
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.28f))
                    )
                }

                // Sleek dark obsidian Pin Floating capsule dock (reference screenshot layout)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    // Draggable grip handle (stationary root-coordinate drag in PdfViewerPane)
                    Box(
                        modifier = dragHandleModifier
                            .height((44f * dockScale).coerceIn(40f, 48f).dp)
                            .width(24.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .testTag("pdf_toolbar_drag_handle"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DragIndicator,
                            contentDescription = if (isAr) "اسحب لتحريك حاملة الأقلام" else "Drag to move pen dock",
                            tint = iconMutedOnDark,
                            modifier = Modifier.size((17f * dockScale).coerceIn(15f, 21f).dp)
                        )
                    }

                    // Scrollable left utility + right vertical illustrated stationery pen tray
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        PdfAnnotationTool.ALL_NINE_TOOLS.forEach { tool ->
                            val isSelected = activeTool == tool
                            val toolInk = if (tool.isDrawingTool) {
                                Color(activeToolSettings.colorArgb.takeIf { isSelected } ?: tool.defaultColorArgb)
                            } else {
                                iconActiveBlue
                            }
                            StationeryPenItem(
                                tool = tool,
                                inkColor = toolInk,
                                isSelected = isSelected,
                                contentDescription = if (isAr) tool.titleAr else tool.titleEn,
                                dockScale = dockScale,
                                onClick = {
                                    quickActions = false
                                    setBeautifyExpanded(false)
                                    setSettingsExpanded(false)
                                    onSelectTool(tool)
                                },
                                onDoubleClick = {
                                    onSelectTool(tool)
                                    setSettingsExpanded(true)
                                }
                            )
                        }
                    }

                    IconButton(
                        onClick = { setBeautifyExpanded(!isBeautifyExpanded) },
                        modifier = Modifier.size(40.dp).testTag("pdf_beautify_toggle_button")
                    ) {
                        Icon(
                            Icons.Default.AutoFixHigh,
                            if (isAr) "تحسين الخط" else "Enhance writing",
                            tint = if (handwritingSettings.beautification.enabled || isBeautifyExpanded)
                                Color(0xFF71E2CE) else iconMutedOnDark,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = {
                            setSettingsExpanded(false)
                            setBeautifyExpanded(false)
                            quickActions = !quickActions
                        },
                        modifier = Modifier.size(40.dp).testTag("pdf_quick_actions_toggle")
                    ) {
                        Icon(Icons.Rounded.Apps, if (isAr) "أدوات سريعة" else "Quick tools",
                            tint = if (quickActions) Color(0xFF93C5FD) else iconMutedOnDark,
                            modifier = Modifier.size(20.dp))
                    }
                    Box(
                        modifier = resizeHandleModifier.size(32.dp, 44.dp).testTag("pdf_toolbar_resize_handle"),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            Modifier.fillMaxSize().clip(CircleShape)
                                .clickable(onClickLabel = if (isAr) "تصغير" else "Minimize") {
                                    setSettingsExpanded(false)
                                    setBeautifyExpanded(false)
                                    quickActions = false
                                    onMinimizeToolbar?.invoke()
                                }.semantics {
                                    contentDescription = if (isAr) "تصغير، اضغط مطولًا واسحب لتغيير الحجم"
                                        else "Minimize, or hold and drag to resize"
                                }.testTag("pdf_toolbar_minimize_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(Modifier.size(8.dp).background(Color(0xFF9CC5FF), CircleShape))
                        }
                    }
                }
                if (!preferExpandUpward) contextualPanels()
            }
        }
    }
}
