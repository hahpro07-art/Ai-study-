package com.example.ui.components

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.clickable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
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
import androidx.compose.ui.layout.onSizeChanged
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
    onToggleFullscreen: (() -> Unit)? = null,
    isFullscreen: Boolean = false,
    onBarMeasured: (Int) -> Unit = {},
    onToggleKeepScreenOn: (() -> Unit)? = null,
    keepScreenOn: Boolean = false,
    night: Boolean = false,
    onNight: (() -> Unit)? = null,
    onAddTextNote: (() -> Unit)? = null,
    onInsertImage: (() -> Unit)? = null,
    onMinimizeToolbar: (() -> Unit)? = null,
    dragHandleModifier: Modifier = Modifier,
    topGripModifier: Modifier = Modifier,
    resizeHandleModifier: Modifier = Modifier,
    dockScale: Float = 1f,
    preferExpandUpward: Boolean = false,
    maxPopoverHeightDp: Dp = 320.dp,
    onTrayMeasured: (Int) -> Unit = {},
    dockActions: @Composable () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR

    var quickActions by remember { mutableStateOf(false) }
    var internalShowSettings by remember { mutableStateOf(false) }
    val isSettingsExpanded = showSettingsPanel ?: internalShowSettings
    val setSettingsExpanded: (Boolean) -> Unit = { next ->
        if (onToggleSettingsPanel != null) onToggleSettingsPanel(next) else internalShowSettings = next
        if (next) quickActions = false
    }
    var inkStyle by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(PdfAnnotationTool.FOUNTAIN_PEN) }
    val currentInk = if (activeTool in PdfAnnotationTool.INK_STYLES) activeTool else inkStyle
    val rulerActive = activeShapeKind == ShapeToolKind.LINE && activeTool == PdfAnnotationTool.SHAPE_TOOL

    val capsuleRadius = (26f * dockScale).coerceIn(20f, 32f).dp
    val anyPopoverOpen = quickActions || isSettingsExpanded

    val obsidianSurface = readerSurface
    val obsidianRim = if (anyPopoverOpen) MaterialTheme.colorScheme.primary.copy(alpha = .48f)
        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = .65f)
    val iconMutedOnDark = MaterialTheme.colorScheme.onSurfaceVariant
    val iconActiveBlue = MaterialTheme.colorScheme.primary

    val contextualPanels: @Composable () -> Unit = {
        // Keep a persistent slot so opening, closing and switching tools share one size animation.
        Column(
            modifier = Modifier.fillMaxWidth().animateContentSize(
                animationSpec = androidx.compose.animation.core.tween(200),
                alignment = if (preferExpandUpward) Alignment.BottomCenter else Alignment.TopCenter
            ),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (quickActions) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                        .testTag("pdf_dock_quick_actions_strip"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    QuickTool(ReaderIcons.InkOptions, if (isAr) "إعدادات الكتابة" else com.example.core.uiLabel("Handwriting settings"),
                        Modifier.testTag("pdf_open_stylus_settings_button")) {
                        quickActions = false
                        onOpenStylusSettings()
                    }
                    if (onToggleFullscreen != null) QuickTool(
                        if (isFullscreen) ReaderIcons.Minimize else ReaderIcons.Maximize,
                        if (isFullscreen) (if (isAr) "إنهاء ملء الشاشة" else com.example.core.uiLabel("Exit fullscreen"))
                        else (if (isAr) "ملء الشاشة" else com.example.core.uiLabel("Fullscreen")),
                        Modifier.testTag("pdf_dock_fullscreen_toggle")) {
                        quickActions = false
                        onToggleFullscreen()
                    }
                    if (onToggleKeepScreenOn != null) QuickTool(ReaderIcons.KeepAwake,
                        if (isAr) "إبقاء الشاشة مضاءة" else com.example.core.uiLabel("Keep screen awake"),
                        active = keepScreenOn, click = onToggleKeepScreenOn)
                    if (onNight != null) QuickTool(ReaderIcons.Night,
                        if (isAr) "القراءة الليلية" else com.example.core.uiLabel("Night reading"),
                        active = night, click = onNight)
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
                            if (isAr) "اسحب للتحريك أو من الزاوية لتغيير الحجم" else com.example.core.uiLabel("Drag to move or pull corner to resize")
                        } else {
                            if (isAr) "جاهز للصق النسخة في الصفحة الحالية" else com.example.core.uiLabel("Ready to paste copy on current page")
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
                                    contentDescription = if (isAr) "نسخ" else com.example.core.uiLabel("Copy"),
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(3.dp))
                                Text(if (isAr) "نسخ" else com.example.core.uiLabel("Copy"), fontSize = 11.sp)
                            }
                        }
                        if (hasLassoClipboard) {
                            TextButton(
                                onClick = onPasteLassoSelection,
                                modifier = Modifier.testTag("pdf_lasso_paste_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ContentPaste,
                                    contentDescription = if (isAr) "لصق" else com.example.core.uiLabel("Paste"),
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(3.dp))
                                Text(if (isAr) "لصق" else com.example.core.uiLabel("Paste"), fontSize = 11.sp)
                            }
                        }
                        if (hasActiveLassoSelection) {
                            TextButton(
                                onClick = onDeleteLassoSelection,
                                modifier = Modifier.testTag("pdf_lasso_delete_button")
                            ) {
                                Text(if (isAr) "حذف" else com.example.core.uiLabel("Delete"), color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
                            }
                            TextButton(
                                onClick = onClearLassoSelection,
                                modifier = Modifier.testTag("pdf_lasso_clear_button")
                            ) {
                                Text(if (isAr) "إلغاء" else com.example.core.uiLabel("Cancel"), fontSize = 11.sp)
                            }
                        }
                    }
                }
            }

            // Expandable Auto-Closing Contextual Pen Settings Popover
            if (isSettingsExpanded) {
                PdfPenSettingsPopover(
                    modifier = Modifier,
                    onSelectInk = { inkStyle = it; onSelectTool(it) },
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
                width = 1.dp,
                color = obsidianRim
            ),
            tonalElevation = 0.dp,
            shadowElevation = 3.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                if (preferExpandUpward) {
                    contextualPanels()
                }

                // Full-width subtle top grabber bar (iPadOS / PencilKit floating palette drag zone)
                Box(
                    modifier = topGripModifier
                        .fillMaxWidth()
                        .height(9.dp)
                        .testTag("pdf_toolbar_top_grip"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(42.dp)
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.28f))
                    )
                }

                // Keep the physical resize dot on the right even when the lesson is RTL.
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(
                        modifier = Modifier.fillMaxWidth().onSizeChanged { onBarMeasured(it.height) },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        // Draggable grip handle (stationary root-coordinate drag in PdfViewerPane)
                        Box(
                            modifier = dragHandleModifier
                                .height((44f * dockScale).coerceIn(40f, 48f).dp)
                                .width(24.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                                .testTag("pdf_toolbar_drag_handle"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DragIndicator,
                                contentDescription = if (isAr) "اسحب لتحريك حاملة الأقلام" else com.example.core.uiLabel("Drag to move pen dock"),
                                tint = iconMutedOnDark,
                                modifier = Modifier.size((17f * dockScale).coerceIn(15f, 21f).dp)
                            )
                        }

                        // Scrollable left utility + right vertical illustrated stationery pen tray
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .horizontalScroll(rememberScrollState())
                                .onSizeChanged { onTrayMeasured(it.width) },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(1.dp)
                        ) {
                            PdfAnnotationTool.DOCK_TOOLS.forEach { slot ->
                                val tool = if (slot == PdfAnnotationTool.FOUNTAIN_PEN) currentInk else slot
                                val selected = interactionMode != PdfInteractionMode.READ && activeTool == tool && !rulerActive
                                fun select(double: Boolean) {
                                    quickActions = false
                                    if (tool == PdfAnnotationTool.SHAPE_TOOL && activeShapeKind == ShapeToolKind.LINE)
                                        onSelectShapeKind(ShapeToolKind.AUTO)
                                    if (!selected) onSelectTool(tool)
                                    setSettingsExpanded(tool != PdfAnnotationTool.LASSO &&
                                        if (selected) !isSettingsExpanded else double)
                                }
                                StationeryPenItem(tool, Color(if (selected) activeToolSettings.colorArgb else tool.defaultColorArgb),
                                    selected, if (isAr) tool.titleAr else com.example.core.uiLabel(tool.titleEn), dockScale,
                                    onClick = { select(false) }, onDoubleClick = { select(true) })
                                if (tool == PdfAnnotationTool.SHAPE_TOOL) {
                                    fun ruler() {
                                        quickActions = false
                                        onSelectTool(PdfAnnotationTool.SHAPE_TOOL)
                                        onSelectShapeKind(ShapeToolKind.LINE)
                                        setSettingsExpanded(rulerActive && !isSettingsExpanded)
                                    }
                                    StationeryPenItem(tool, iconActiveBlue, rulerActive,
                                        if (isAr) "مسطرة" else com.example.core.uiLabel("Ruler"), dockScale, ::ruler, ::ruler, ruler = true)
                                }
                            }
                            Spacer(Modifier.padding(horizontal = 6.dp).size(1.dp, 24.dp)
                                .background(MaterialTheme.colorScheme.outlineVariant))
                            if (onAddTextNote != null) DockAction(ReaderIcons.Type,
                                if (isAr) "إضافة نص" else com.example.core.uiLabel("Add text"), Modifier.testTag("pdf_add_text_note_button"), onClick = onAddTextNote)
                            if (onInsertImage != null) DockAction(ReaderIcons.Image,
                                if (isAr) "إدراج صورة" else com.example.core.uiLabel("Insert image"), Modifier.testTag("pdf_insert_image_button"), onClick = onInsertImage)
                            dockActions()
                        }
                        DockAction(ReaderIcons.Tune, if (isAr) "أدوات سريعة" else com.example.core.uiLabel("Quick tools"),
                            Modifier.size(40.dp).testTag("pdf_quick_actions_toggle"), active = quickActions) {
                            setSettingsExpanded(false)
                            quickActions = !quickActions
                        }
                        Box(
                            modifier = resizeHandleModifier.size(32.dp, 44.dp).testTag("pdf_toolbar_resize_handle"),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                Modifier.fillMaxSize().clip(CircleShape)
                                    .clickable(onClickLabel = if (isAr) "تصغير" else com.example.core.uiLabel("Minimize")) {
                                        setSettingsExpanded(false)
                                        quickActions = false
                                        onMinimizeToolbar?.invoke()
                                    }.semantics {
                                        contentDescription = if (isAr) "اضغط للتصغير أو اسحب لليمين للتكبير"
                                            else com.example.core.uiLabel("Tap to minimize or drag right to widen")
                                    }.testTag("pdf_toolbar_minimize_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(Modifier.size(8.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
                            }
                        }
                    }
                }
                if (!preferExpandUpward) contextualPanels()
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun QuickTool(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String,
                      modifier: Modifier = Modifier, active: Boolean? = null, click: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val enabled = active == true
    Box(modifier.size(48.dp).clip(CircleShape)
        .background(if (enabled) scheme.primary else scheme.surfaceVariant)
        .semantics { if (active != null) selected = active }
        .combinedClickable(onClick = click, onLongClickLabel = label, onLongClick = {
            android.widget.Toast.makeText(context, label, android.widget.Toast.LENGTH_SHORT).show()
        }), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = if (enabled) scheme.onPrimary else scheme.onSurfaceVariant)
        if (enabled) Text("✓", modifier = Modifier.align(Alignment.BottomCenter),
            color = scheme.onPrimary, style = MaterialTheme.typography.labelSmall)
    }
}
