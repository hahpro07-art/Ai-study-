package com.example.ui.components

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.clickable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Layers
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
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.AppLanguage
import com.example.core.ReaderCopy
import com.example.core.readerCopy
import com.example.domain.pdf.CustomPenPreset
import com.example.domain.pdf.EraserBehaviorMode
import com.example.domain.pdf.HandwritingToolSettings
import com.example.domain.pdf.PdfAnnotationTool
import com.example.domain.pdf.PdfInteractionMode
import com.example.domain.pdf.PenToolSettings
import com.example.domain.pdf.ShapeToolKind
import com.example.ui.components.pdf.StationeryPenItem
import com.example.ui.theme.ScholarSpacing
import com.example.ui.theme.ScholarSurfaces
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.ScholarElevation
import com.example.ui.theme.ScholarRadius

internal class ReaderExtras(val layers: () -> Unit, val video: () -> Unit, val audio: () -> Unit,
    val page: (() -> Unit)?, val pages: () -> Unit, val pagesVisible: Boolean)
internal val LocalExtras = androidx.compose.runtime.staticCompositionLocalOf<ReaderExtras?> { null }
internal val LocalDockSettings = androidx.compose.runtime.staticCompositionLocalOf<(() -> Unit)?> { null }
internal val LocalHiddenDockTools = androidx.compose.runtime.compositionLocalOf { emptySet<String>() }

private val extraPens = listOf(PdfAnnotationTool.BALLPOINT_PEN, PdfAnnotationTool.TECHNICAL_PEN,
    PdfAnnotationTool.BRUSH_PEN, PdfAnnotationTool.STANDARD_PEN)
private val availableTools = PdfAnnotationTool.DOCK_TOOLS + extraPens

@Composable
private fun EditDock(language: AppLanguage, hidden: Set<String>, order: List<PdfAnnotationTool>, save: (Set<String>, List<PdfAnnotationTool>) -> Unit, close: () -> Unit) {
    val ar = language.resolved() == AppLanguage.AR
    var draft by remember { mutableStateOf(hidden) }
    var sorted by remember { mutableStateOf(order) }
    val choices = sorted.map { it.name to if (ar) it.titleAr else com.example.core.uiLabel(it.titleEn) } +
        listOf("record" to if (ar) "تسجيل" else "Record", "sticky" to if (ar) "ملاحظة لاصقة" else "Sticky note",
            "beauty" to if (ar) "تحسين الخط" else "Handwriting", "ruler" to if (ar) "المسطرة" else com.example.core.uiLabel("Ruler", language), "text" to if (ar) "النص" else com.example.core.uiLabel("Text", language),
            "image" to if (ar) "الصورة" else com.example.core.uiLabel("Image", language), "layers" to if (ar) "الطبقات" else com.example.core.uiLabel("Layers", language), "search" to if (ar) "البحث" else com.example.core.uiLabel("Search", language),
            "create" to if (ar) "الإضافة" else com.example.core.uiLabel("Create", language), "fullscreen" to if (ar) "ملء الشاشة" else com.example.core.uiLabel("Fullscreen", language),
            "snapshot" to readerCopy(ReaderCopy.PAGE_SNAPSHOT, language), "settings" to if (ar) "الإعدادات" else com.example.core.uiLabel("Settings", language),
            "pages" to if (ar) "الصفحات" else com.example.core.uiLabel("Pages", language), "awake" to if (ar) "إبقاء الشاشة مضاءة" else com.example.core.uiLabel("Keep screen awake", language), "night" to if (ar) "القراءة الليلية" else com.example.core.uiLabel("Night reading", language))
    DockPanel(
        onDismissRequest = close,
        title = { Text(readerCopy(ReaderCopy.CUSTOMIZE_DOCK, language)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                choices.forEachIndexed { index, (id, label) ->
                    Row(Modifier.fillMaxWidth().clickable {
                        draft = if (id in draft) draft - id else draft + id
                    }, verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.Checkbox(id !in draft, null, Modifier.size(44.dp))
                        if (index < sorted.size) {
                            val pen = sorted[index]
                            StationeryPenItem(pen, Color(pen.defaultColorArgb), false, label, .85f,
                                onClick = { draft = if (id in draft) draft - id else draft + id },
                                onDoubleClick = { draft = if (id in draft) draft - id else draft + id })
                        }
                        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        if (index < sorted.size) {
                            fun move(by: Int) {
                                sorted = sorted.toMutableList().apply { add(index + by, removeAt(index)) }
                            }
                            IconButton({ move(-1) }, enabled = index > 0, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.KeyboardArrowUp, if (ar) "تقديم" else "Earlier")
                            }
                            IconButton({ move(1) }, enabled = index < sorted.lastIndex, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.KeyboardArrowDown, if (ar) "تأخير" else "Later")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { save(draft, sorted); close() }) { Text(if (ar) "حفظ" else com.example.core.uiLabel("Save", language)) } },
        dismissButton = { TextButton(onClick = { draft = extraPens.map { it.name }.toSet(); sorted = availableTools }) { Text(if (ar) "استعادة الافتراضي" else com.example.core.uiLabel("Reset", language)) } }
    )
}

/** The dock keeps tools visible and opens detailed settings only on a double tap. */
@OptIn(ExperimentalLayoutApi::class)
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
    rulerVisible: Boolean = false,
    onToggleRuler: (() -> Unit)? = null,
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
    onPageSnapshot: (() -> Unit)? = null,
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
    onMinimumTrayWidth: (Int) -> Unit = {},
    savedPens: Map<PdfAnnotationTool, PenToolSettings> = emptyMap(),
    dockActions: @Composable () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR

    val context = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val dockPrefs = remember(context) { context.getSharedPreferences("knowra_dock", android.content.Context.MODE_PRIVATE) }
    var hidden by remember(dockPrefs) {
        val prior = dockPrefs.getStringSet("hidden", null).orEmpty().toSet()
        mutableStateOf(if (dockPrefs.contains("order")) prior else prior + extraPens.map { it.name })
    }
    var editDock by remember { mutableStateOf(false) }
    var order by remember(dockPrefs) {
        val ids = dockPrefs.getString("order", "").orEmpty().split(',')
        val tools = availableTools
        mutableStateOf((ids.mapNotNull { id -> tools.find { it.name == id } } + tools).distinct())
    }
    if (editDock) EditDock(language, hidden, order, { updated, arranged ->
        hidden = updated
        order = arranged
        dockPrefs.edit().putStringSet("hidden", updated).putString("order", arranged.joinToString(",") { it.name }).apply()
    }, { editDock = false })
    val openSettings = LocalDockSettings.current ?: onOpenStylusSettings
    var beauty by remember { mutableStateOf(false) }
    var quickActions by remember { mutableStateOf(false) }
    var internalShowSettings by remember { mutableStateOf(false) }
    val isSettingsExpanded = showSettingsPanel ?: internalShowSettings
    val setSettingsExpanded: (Boolean) -> Unit = { next ->
        if (onToggleSettingsPanel != null) onToggleSettingsPanel(next) else internalShowSettings = next
        if (next) { quickActions = false; beauty = false }
    }
    var inkStyle by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(PdfAnnotationTool.FOUNTAIN_PEN) }
    val chosenInk = if (activeTool in PdfAnnotationTool.INK_STYLES) activeTool else inkStyle
    val currentInk = if (chosenInk.name in hidden) chosenInk else PdfAnnotationTool.FOUNTAIN_PEN
    val rulerActive = if (onToggleRuler != null) rulerVisible else activeShapeKind == ShapeToolKind.LINE && activeTool == PdfAnnotationTool.SHAPE_TOOL

    val capsuleRadius = (26f * dockScale).coerceIn(20f, 32f).dp
    val anchor = LocalDockAnchor.current
    val anyPopoverOpen = quickActions || isSettingsExpanded || beauty

    val obsidianSurface = readerSurface
    val obsidianRim = if (anyPopoverOpen) MaterialTheme.colorScheme.primary.copy(alpha = .48f)
        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = .65f)
    val iconMutedOnDark = MaterialTheme.colorScheme.onSurfaceVariant
    val iconActiveBlue = MaterialTheme.colorScheme.primary

    val visiblePenCount = order.count { it.name !in hidden } +
        if (PdfAnnotationTool.SHAPE_TOOL.name !in hidden && "ruler" !in hidden) 1 else 0
    val minimumTrayPx = with(LocalDensity.current) {
        ((36f * dockScale.coerceIn(.84f, 1.25f) + 1f) * visiblePenCount).dp.roundToPx()
    }
    SideEffect { onMinimumTrayWidth(minimumTrayPx) }

    val contextualPanels: @Composable () -> Unit = {
        // Popup surfaces animate independently; do not remeasure the floating tray.
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (quickActions) DockPopup({ quickActions = false }) {
                Surface(
                    modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
                    shape = MaterialTheme.shapes.large, color = readerSurface,
                    shadowElevation = ScholarElevation.floating,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                FlowRow(
                    modifier = Modifier.heightIn(max = maxPopoverHeightDp)
                        .verticalScroll(rememberScrollState()).padding(16.dp)
                        .testTag("pdf_dock_quick_actions_strip"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LocalExtras.current?.let { extra ->
                        QuickTool(ReaderIcons.Video, if (isAr) "فيديو" else "Video") { quickActions = false; extra.video() }
                        QuickTool(ReaderIcons.Recordings, readerCopy(ReaderCopy.RECORDINGS, language)) { quickActions = false; extra.audio() }
                        if ("layers" !in hidden) QuickTool(ReaderIcons.Layers, if (isAr) "الطبقات" else "Layers") { quickActions = false; extra.layers() }
                        if ("pages" !in hidden) QuickTool(ReaderIcons.Pages,
                            if (isAr) "الصفحات" else com.example.core.uiLabel("Pages", language),
                            Modifier.testTag("pdf_quick_pages"), active = extra.pagesVisible) {
                            quickActions = false; extra.pages()
                        }
                        extra.page?.let { add ->
                            QuickTool(ReaderIcons.PageDesign, if (isAr) "تصميم الصفحة" else com.example.core.uiLabel("Page design", language)) { quickActions = false; add() }
                        }
                    }
                    QuickTool(ReaderIcons.PenGesture, if (isAr) "تحسين الخط" else "Handwriting",
                        Modifier.testTag("pdf_quick_handwriting_beautification"),
                        active = handwritingSettings.beautification.enabled) {
                        quickActions = false
                        setSettingsExpanded(false)
                        beauty = true
                    }
                    QuickTool(ReaderIcons.Grid2x2, readerCopy(ReaderCopy.CUSTOMIZE_DOCK, language),
                        Modifier.testTag("pdf_edit_dock")) { quickActions = false; editDock = true }
                    if ("settings" !in hidden) QuickTool(ReaderIcons.Settings2,
                        if (isAr) "الإعدادات" else com.example.core.uiLabel("Settings", language),
                        Modifier.testTag("pdf_open_stylus_settings_button")) {
                        quickActions = false
                        openSettings()
                    }
                    if ("snapshot" !in hidden && onPageSnapshot != null) QuickTool(ReaderIcons.PageCapture,
                        (if (isAr) "تصوير الصفحة" else "Capture page"), Modifier.testTag("pdf_quick_page_snapshot")) {
                        quickActions = false; onPageSnapshot()
                    }
                    if ("fullscreen" !in hidden && onToggleFullscreen != null) QuickTool(
                        if (isFullscreen) ReaderIcons.Minimize else ReaderIcons.Maximize,
                        if (isFullscreen) (if (isAr) "إنهاء ملء الشاشة" else com.example.core.uiLabel("Exit fullscreen"))
                        else (if (isAr) "ملء الشاشة" else com.example.core.uiLabel("Fullscreen")),
                        Modifier.testTag("pdf_dock_fullscreen_toggle")) {
                        quickActions = false
                        onToggleFullscreen()
                    }
                    if ("awake" !in hidden && onToggleKeepScreenOn != null) QuickTool(ReaderIcons.KeepAwake,
                        if (isAr) "إبقاء الشاشة مضاءة" else com.example.core.uiLabel("Keep screen awake"),
                        active = keepScreenOn, click = onToggleKeepScreenOn)
                    if ("night" !in hidden && onNight != null) QuickTool(ReaderIcons.Night,
                        if (isAr) "القراءة الليلية" else com.example.core.uiLabel("Night reading"),
                        active = night, click = onNight)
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

            if (beauty) InkCorrectionDialog(isAr, handwritingSettings, onUpdateHandwritingSettings) { beauty = false }
            // Expandable Auto-Closing Contextual Pen Settings Popover
            if (isSettingsExpanded) DockPopup({ setSettingsExpanded(false) }) {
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
                    onDismiss = { setSettingsExpanded(false) },
                    language = language,
                    maxHeightDp = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * .72f).dp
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
            shadowElevation = ScholarElevation.raised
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
                        modifier = Modifier.fillMaxWidth().onGloballyPositioned { anchor?.bounds = it.boundsInWindow() }.onSizeChanged { onBarMeasured(it.height) },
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
                                .wrapContentWidth(Alignment.Start, unbounded = true)
                                .onSizeChanged { onTrayMeasured(it.width) },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(1.dp)
                        ) {
                            order.filterNot { it.name in hidden }.forEach { slot ->
                                val tool = if (slot == PdfAnnotationTool.FOUNTAIN_PEN) currentInk else slot
                                val selected = interactionMode != PdfInteractionMode.READ && activeTool == tool && (!rulerActive || onToggleRuler != null)
                                fun select(double: Boolean) {
                                    quickActions = false
                                    beauty = false
                                    if (tool == PdfAnnotationTool.SHAPE_TOOL && activeShapeKind == ShapeToolKind.LINE)
                                        onSelectShapeKind(ShapeToolKind.AUTO)
                                    if (!selected) onSelectTool(tool)
                                    setSettingsExpanded(if (selected) !isSettingsExpanded else double)
                                }
                                StationeryPenItem(tool, Color(if (selected) activeToolSettings.colorArgb else savedPens[tool]?.colorArgb ?: tool.defaultColorArgb),
                                    selected, if (isAr) tool.titleAr else com.example.core.uiLabel(tool.titleEn), dockScale,
                                    onClick = { select(false) }, onDoubleClick = { select(true) })
                                if (tool == PdfAnnotationTool.SHAPE_TOOL && "ruler" !in hidden) {
                                    fun ruler() {
                                        quickActions = false
                                        if (onToggleRuler != null) {
                                            setSettingsExpanded(false)
                                            onToggleRuler()
                                        } else {
                                            onSelectTool(PdfAnnotationTool.SHAPE_TOOL)
                                            onSelectShapeKind(ShapeToolKind.LINE)
                                            setSettingsExpanded(rulerActive && !isSettingsExpanded)
                                        }
                                    }
                                    StationeryPenItem(tool, iconActiveBlue, rulerActive,
                                        if (isAr) "مسطرة" else com.example.core.uiLabel("Ruler"), dockScale, ::ruler, ::ruler, ruler = true)
                                }
                            }
                            Spacer(Modifier.padding(horizontal = 6.dp).size(1.dp, 24.dp)
                                .background(MaterialTheme.colorScheme.outlineVariant))
                            if ("beauty" !in hidden) DockAction(ReaderIcons.PenGesture, if (isAr) "تحسين الخط" else "Handwriting",
                                modifier = Modifier.testTag("pdf_handwriting_beautification_button"),
                                active = handwritingSettings.beautification.enabled) { setSettingsExpanded(false); quickActions = false; beauty = !beauty }
                            if ("text" !in hidden && onAddTextNote != null) DockAction(ReaderIcons.Type,
                                if (isAr) "إضافة نص" else com.example.core.uiLabel("Add text"), Modifier.testTag("pdf_add_text_note_button"), onClick = onAddTextNote)
                            if ("image" !in hidden && onInsertImage != null) DockAction(ReaderIcons.Image,
                                if (isAr) "إدراج صورة" else com.example.core.uiLabel("Insert image"), Modifier.testTag("pdf_insert_image_button"), onClick = onInsertImage)
                            CompositionLocalProvider(LocalHiddenDockTools provides hidden) { dockActions() }
                        }
                        DockAction(ReaderIcons.Tune, if (isAr) "أدوات سريعة" else com.example.core.uiLabel("Quick tools"),
                            Modifier.size(40.dp).testTag("pdf_quick_actions_toggle"), active = quickActions) {
                            setSettingsExpanded(false)
                            beauty = false
                            quickActions = !quickActions
                        }
                        Box(
                            modifier = resizeHandleModifier.size(40.dp, 48.dp).testTag("pdf_toolbar_resize_handle"),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                Modifier.fillMaxSize().clip(CircleShape)
                                    .clickable(onClickLabel = if (isAr) "تصغير" else com.example.core.uiLabel("Minimize")) {
                                        setSettingsExpanded(false)
                                        quickActions = false
                                        beauty = false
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

@Composable
private fun QuickTool(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String,
                      modifier: Modifier = Modifier, active: Boolean? = null, click: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val enabled = active == true
    Surface(onClick = click, modifier = modifier.width(96.dp).semantics {
        if (active != null) selected = active
    }, shape = MaterialTheme.shapes.large,
        color = if (enabled) scheme.primaryContainer else scheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(ScholarSpacing.xxs)) {
        Box(Modifier.size(ScholarSizes.iconLg), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = if (enabled) scheme.primary else scheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp))
            if (enabled) Icon(ReaderIcons.Check, null, tint = scheme.primary,
                modifier = Modifier.size(8.dp).align(Alignment.BottomEnd))
        }
        Text(label, style = MaterialTheme.typography.labelSmall,
            color = if (enabled) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            minLines = 2, maxLines = 2,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
    }
}
