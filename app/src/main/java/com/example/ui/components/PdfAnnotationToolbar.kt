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
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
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
import androidx.compose.material.icons.automirrored.filled.StickyNote2
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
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
import com.example.ui.components.pdf.StationeryPenItem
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
    onToggleMarkupMode: (() -> Unit)? = null,
    onBackClick: (() -> Unit)? = null,
    onOpenPageNavigator: (() -> Unit)? = null,
    onToggleTextOverlay: (() -> Unit)? = null,
    showTextOverlay: Boolean = false,
    onOpenSearch: (() -> Unit)? = null,
    onExplainCurrentPage: (() -> Unit)? = null,
    isFullscreen: Boolean = false,
    onToggleFullscreen: (() -> Unit)? = null,
    dragHandleModifier: Modifier = Modifier,
    topGripModifier: Modifier = Modifier,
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
    var isQuickActionsExpanded by remember { mutableStateOf(false) }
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

    val obsidianSurface = Color(0xFF17191F).copy(alpha = 0.96f)
    val obsidianRim = if (anyPopoverOpen) {
        Color(0xFF60A5FA).copy(alpha = 0.72f)
    } else {
        Color.White.copy(alpha = 0.14f)
    }
    val iconMutedOnDark = Color(0xFFD1D5DB)
    val iconActiveBlue = Color(0xFF3B82F6)

    val quickActionsStrip: @Composable () -> Unit = {
        AnimatedVisibility(visible = isQuickActionsExpanded) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pdf_dock_quick_actions_strip"),
                shape = RoundedCornerShape(24.dp),
                color = obsidianSurface,
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                tonalElevation = 8.dp,
                shadowElevation = 14.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (onBackClick != null) {
                        IconButton(
                            onClick = onBackClick,
                            modifier = Modifier.testTag("pdf_quick_action_back")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                contentDescription = if (isAr) "رجوع" else "Back",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    if (onOpenPageNavigator != null) {
                        IconButton(
                            onClick = onOpenPageNavigator,
                            modifier = Modifier.testTag("pdf_quick_action_pages")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GridView,
                                contentDescription = if (isAr) "شبكة الصفحات" else "Pages grid",
                                tint = Color.White,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = onUndo,
                        enabled = canUndo,
                        modifier = Modifier.testTag("pdf_quick_action_undo")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Undo,
                            contentDescription = if (isAr) "تراجع" else "Undo",
                            tint = if (canUndo) Color.White else Color.White.copy(alpha = 0.34f),
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    IconButton(
                        onClick = onRedo,
                        enabled = canRedo,
                        modifier = Modifier.testTag("pdf_quick_action_redo")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Redo,
                            contentDescription = if (isAr) "إعادة" else "Redo",
                            tint = if (canRedo) Color.White else Color.White.copy(alpha = 0.34f),
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    if (onAddTextNote != null) {
                        IconButton(
                            onClick = {
                                isQuickActionsExpanded = false
                                onAddTextNote()
                            },
                            modifier = Modifier.testTag("pdf_quick_action_note")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.NoteAdd,
                                contentDescription = if (isAr) "إضافة ملاحظة" else "Add note",
                                tint = Color.White,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                    if (onToggleTextOverlay != null) {
                        IconButton(
                            onClick = onToggleTextOverlay,
                            modifier = Modifier.testTag("pdf_quick_action_layers")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Layers,
                                contentDescription = if (isAr) "طبقة النص" else "Text layer",
                                tint = if (showTextOverlay) Color(0xFF60A5FA) else Color.White,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                    if (onOpenSearch != null) {
                        IconButton(
                            onClick = {
                                isQuickActionsExpanded = false
                                onOpenSearch()
                            },
                            modifier = Modifier.testTag("pdf_quick_action_search")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = if (isAr) "بحث داخل الملف" else "Search document",
                                tint = Color.White,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                    if (onExplainCurrentPage != null) {
                        IconButton(
                            onClick = {
                                isQuickActionsExpanded = false
                                onExplainCurrentPage()
                            },
                            modifier = Modifier.testTag("pdf_quick_action_explain")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Psychology,
                                contentDescription = if (isAr) "اشرح هذه الصفحة" else "Explain page",
                                tint = Color(0xFF93C5FD),
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                    if (onToggleFullscreen != null) {
                        IconButton(
                            onClick = onToggleFullscreen,
                            modifier = Modifier.testTag("pdf_quick_action_fullscreen")
                        ) {
                            Icon(
                                imageVector = if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                contentDescription = if (isAr) "ملء الشاشة" else "Toggle fullscreen",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }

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

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (preferExpandUpward) {
            quickActionsStrip()
        }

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
                    .padding(horizontal = 8.dp, vertical = (4f * dockScale).coerceIn(3f, 7f).dp),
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
                            .width(32.dp)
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
                        // Quick Actions toggle (reveals compact obsidian top strip capsule)
                        IconButton(
                            onClick = { isQuickActionsExpanded = !isQuickActionsExpanded },
                            modifier = Modifier.testTag("pdf_quick_actions_toggle")
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = if (isQuickActionsExpanded) iconActiveBlue.copy(alpha = 0.26f) else Color.White.copy(alpha = 0.10f),
                                border = BorderStroke(
                                    1.dp,
                                    if (isQuickActionsExpanded) Color(0xFF60A5FA) else Color.White.copy(alpha = 0.18f)
                                ),
                                modifier = Modifier.size((34f * dockScale).coerceIn(30f, 40f).dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Apps,
                                        contentDescription = if (isAr) "أدوات سريعة" else "Quick actions",
                                        tint = if (isQuickActionsExpanded) Color(0xFF93C5FD) else Color.White,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                        }

                        // Cobalt-circled [T] Markup mode toggle matching the dark capsule reference
                        if (onToggleMarkupMode != null) {
                            val isMarkup = interactionMode == PdfInteractionMode.MARKUP
                            IconButton(
                                onClick = {
                                    setSettingsExpanded(false)
                                    setBeautifyExpanded(false)
                                    onToggleMarkupMode()
                                },
                                modifier = Modifier.testTag("pdf_dock_markup_toggle")
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = if (isMarkup) Color(0xFF2563EB) else Color(0xFF1E3A8A).copy(alpha = 0.55f),
                                    border = BorderStroke(
                                        1.4.dp,
                                        if (isMarkup) Color(0xFF93C5FD) else Color(0xFF3B82F6).copy(alpha = 0.85f)
                                    ),
                                    modifier = Modifier.size((36f * dockScale).coerceIn(32f, 40f).dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.TextFields,
                                            contentDescription = if (isAr) "وضع التمييز النصي" else "Text markup mode",
                                            tint = Color.White,
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                }
                            }
                        }

                        if (interactionMode == PdfInteractionMode.PEN) {
                            // Circular pen <-> eraser swap toggle (dark obsidian circle matching reference)
                            IconButton(
                                onClick = {
                                    setSettingsExpanded(false)
                                    onQuickSwapPenEraser()
                                },
                                modifier = Modifier.testTag("pdf_quick_swap_pen_eraser")
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = if (activeTool == PdfAnnotationTool.ERASER) {
                                        Color(0xFFEF4444).copy(alpha = 0.28f)
                                    } else {
                                        Color.White.copy(alpha = 0.12f)
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (activeTool == PdfAnnotationTool.ERASER) Color(0xFFF87171) else Color.White.copy(alpha = 0.14f)
                                    ),
                                    modifier = Modifier.size((36f * dockScale).coerceIn(32f, 40f).dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.SwapHoriz,
                                            contentDescription = if (isAr) "تبديل سريع بين القلم والممحاة" else "Quick swap pen and eraser",
                                            tint = if (activeTool == PdfAnnotationTool.ERASER) Color(0xFFFCA5A5) else Color.White,
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                }
                            }

                            // Real-time Handwriting Beautification spark icon
                            val isBeautifyOn = handwritingSettings.beautification.enabled
                            IconButton(
                                onClick = { setBeautifyExpanded(!isBeautifyExpanded) },
                                modifier = Modifier.testTag("pdf_beautify_toggle_button")
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = when {
                                        isBeautifyExpanded -> iconActiveBlue.copy(alpha = 0.28f)
                                        isBeautifyOn -> Color(0xFF38BDF8).copy(alpha = 0.24f)
                                        else -> Color.Transparent
                                    },
                                    border = if (isBeautifyOn || isBeautifyExpanded) {
                                        BorderStroke(1.dp, Color(0xFF60A5FA))
                                    } else null,
                                    modifier = Modifier.size((36f * dockScale).coerceIn(32f, 40f).dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.AutoFixHigh,
                                            contentDescription = if (isAr) "تحسين الخط الفوري" else "Real-time handwriting beautification",
                                            tint = if (isBeautifyOn || isBeautifyExpanded) Color(0xFF93C5FD) else Color.White.copy(alpha = 0.9f),
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                }
                            }

                            // Sticky Text Note button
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
                                        imageVector = Icons.AutoMirrored.Filled.StickyNote2,
                                        contentDescription = if (isAr) "إضافة ملاحظة نصية على الصفحة" else "Add Text Note",
                                        tint = Color.White.copy(alpha = 0.9f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            // Undo / Redo crisp thin outline icons on dark pill
                            IconButton(
                                onClick = onUndo,
                                enabled = canUndo,
                                modifier = Modifier.testTag("pdf_annotation_undo")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Undo,
                                    contentDescription = if (isAr) "تراجع" else "Undo",
                                    tint = if (canUndo) Color.White else Color.White.copy(alpha = 0.34f),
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
                                    contentDescription = if (isAr) "إعادة" else "Redo",
                                    tint = if (canRedo) Color.White else Color.White.copy(alpha = 0.34f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            // Active ink dot + stroke badge (styled like the crisp active blue badge)
                            if (activeTool.isDrawingTool) {
                                val activeColor = Color(activeToolSettings.colorArgb)
                                val strokePt = String.format(java.util.Locale.US, "%.1f", activeToolSettings.strokeWidthDp)
                                Surface(
                                    onClick = { setSettingsExpanded(!isSettingsExpanded) },
                                    shape = RoundedCornerShape(14.dp),
                                    color = iconActiveBlue.copy(alpha = 0.22f),
                                    border = BorderStroke(1.dp, iconActiveBlue.copy(alpha = 0.65f)),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("pdf_active_ink_badge")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size((10f * dockScale).coerceIn(8f, 13f).dp)
                                                .clip(CircleShape)
                                                .background(activeColor)
                                        )
                                        Text(
                                            text = "${strokePt}pt",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFFDBEAFE)
                                        )
                                    }
                                }
                            }

                            // Thin vertical translucent divider separating utilities & stationery pens
                            Box(
                                modifier = Modifier
                                    .padding(horizontal = 6.dp)
                                    .width(1.dp)
                                    .height(26.dp)
                                    .background(Color.White.copy(alpha = 0.18f))
                            )

                            // Vertical illustrated Compose Canvas stationery pens rising from capsule bottom
                            Row(
                                verticalAlignment = Alignment.Bottom,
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
                                            if (activeTool == tool) {
                                                setSettingsExpanded(!isSettingsExpanded)
                                            } else {
                                                onSelectTool(tool)
                                                setSettingsExpanded(false)
                                            }
                                        }
                                    )
                                }
                            }

                            // Quick favorite preset color dots (wrapped in 48dp IconButton touch targets)
                            if (customPenPresets.isNotEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .padding(horizontal = 5.dp)
                                        .width(1.dp)
                                        .height(22.dp)
                                        .background(Color.White.copy(alpha = 0.18f))
                                )
                                customPenPresets.take(3).forEach { preset ->
                                    val isActivePreset = activeTool == preset.settings.tool &&
                                        activeToolSettings.colorArgb == preset.settings.colorArgb &&
                                        kotlin.math.abs(activeToolSettings.strokeWidthDp - preset.settings.strokeWidthDp) < 0.35f
                                    IconButton(
                                        onClick = {
                                            setSettingsExpanded(false)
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
                        } else if (interactionMode == PdfInteractionMode.MARKUP) {
                            MarkupSubTool.entries.forEach { subTool ->
                                val selected = markupSubTool == subTool
                                FilterChip(
                                    selected = selected,
                                    onClick = { onSelectMarkupSubTool(subTool) },
                                    label = {
                                        Text(
                                            text = if (isAr) subTool.titleAr else subTool.titleEn,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (selected) Color(0xFF0F172A) else Color.White
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = when (subTool) {
                                                MarkupSubTool.TEXT_HIGHLIGHT -> Icons.Default.Highlight
                                                MarkupSubTool.TEXT_UNDERLINE -> Icons.Default.FormatUnderlined
                                                MarkupSubTool.TEXT_STRIKETHROUGH -> Icons.Default.FormatStrikethrough
                                                MarkupSubTool.STICKY_NOTE -> Icons.AutoMirrored.Filled.StickyNote2
                                            },
                                            contentDescription = if (isAr) subTool.titleAr else subTool.titleEn,
                                            tint = if (selected) Color(0xFF0F172A) else Color.White,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    },
                                    modifier = Modifier.testTag("pdf_markup_${subTool.name.lowercase()}")
                                )
                            }
                            IconButton(
                                onClick = onUndo,
                                enabled = canUndo,
                                modifier = Modifier.testTag("pdf_annotation_undo")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Undo,
                                    contentDescription = if (isAr) "تراجع" else "Undo",
                                    tint = if (canUndo) Color.White else Color.White.copy(alpha = 0.34f),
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
                                    contentDescription = if (isAr) "إعادة" else "Redo",
                                    tint = if (canRedo) Color.White else Color.White.copy(alpha = 0.34f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    // PINNED RIGHT CLUSTER (OUTSIDE horizontalScroll — ALWAYS visible in landscape & portrait!)
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(24.dp)
                            .background(Color.White.copy(alpha = 0.16f))
                    )

                    // Circular outlined Settings / Tune trigger inside 48dp IconButton
                    IconButton(
                        onClick = { setSettingsExpanded(!isSettingsExpanded) },
                        modifier = Modifier.testTag("pdf_tool_settings_toggle")
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = if (isSettingsExpanded) iconActiveBlue.copy(alpha = 0.30f) else Color.White.copy(alpha = 0.08f),
                            border = BorderStroke(
                                1.1.dp,
                                if (isSettingsExpanded) Color(0xFF60A5FA) else Color.White.copy(alpha = 0.52f)
                            ),
                            modifier = Modifier.size((34f * dockScale).coerceIn(30f, 38f).dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Tune,
                                    contentDescription = if (isAr) "إعدادات القلم والتنعيم" else "Pen & smoothing settings",
                                    tint = Color.White,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                    }

                    // Direct Stylus Settings Launcher (pinned!)
                    IconButton(
                        onClick = {
                            setSettingsExpanded(false)
                            onOpenStylusSettings()
                        },
                        modifier = Modifier.testTag("pdf_open_stylus_settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Gesture,
                            contentDescription = if (isAr) "إعدادات الستيلس" else "Stylus Settings",
                            tint = Color(0xFF93C5FD),
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    // Quick Size Cycle Button (Compact / Regular / Large)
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
                                    tint = if (dockScale > 1.05f) Color(0xFF93C5FD) else iconMutedOnDark,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = sizeBadge,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (dockScale > 1.05f) Color(0xFF93C5FD) else iconMutedOnDark
                                )
                            }
                        }
                    }

                    // 1-tap Minimize Floating Toolbar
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
                                tint = iconMutedOnDark,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }

                    // Interactive Resize Grip Handle (stationary root-coordinate width & scale drag)
                    Box(
                        modifier = resizeHandleModifier
                            .height((44f * dockScale).coerceIn(40f, 48f).dp)
                            .width(30.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .background(Color.White.copy(alpha = 0.12f))
                            .testTag("pdf_toolbar_resize_handle"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.OpenInFull,
                            contentDescription = if (isAr) "اسحب لتغيير عرض وحجم حاملة الأقلام" else "Drag to resize pen dock",
                            tint = Color.White,
                            modifier = Modifier.size((15f * dockScale).coerceIn(13f, 19f).dp)
                        )
                    }
                }

                if (!preferExpandUpward) {
                    contextualPanels()
                }
            }
        }

        if (!preferExpandUpward) {
            quickActionsStrip()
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

