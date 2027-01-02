package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.data.local.PdfFileEntity
import com.example.domain.pdf.EraserBehaviorMode
import com.example.domain.pdf.HandwritingToolSettings
import com.example.domain.pdf.MarkupSubTool
import com.example.domain.pdf.NormalizedStrokePoint
import com.example.domain.pdf.PdfAnnotationTool
import com.example.domain.pdf.PdfInteractionMode
import com.example.domain.pdf.PenToolSettings
import com.example.domain.pdf.ShapeRecognitionEngine
import com.example.domain.pdf.ShapeToolKind
import com.example.ui.components.PdfAnnotationToolbar
import com.example.ui.components.PdfPenSettingsPopover
import com.example.ui.components.materials.DragDropFloatingGhostCard
import com.example.ui.components.materials.MaterialsDragDropState
import com.example.ui.theme.StudyCompanionTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RtlDragAndPenDockTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun tabletHeadersFollowSwappedPanesInBothLanguages() {
        val density = androidx.compose.ui.unit.Density(1f)
        for (direction in listOf(LayoutDirection.Ltr, LayoutDirection.Rtl)) {
            for (reversed in listOf(false, true)) {
                val positions = IntArray(3)
                with(com.example.ui.components.paneArrangement(4.dp, reversed)) {
                    with(density) { arrange(840, intArrayOf(48, 736, 48), direction, positions) }
                }
                val leftFirst = (direction == LayoutDirection.Ltr) != reversed
                assertEquals(if (leftFirst) 0 else 792, positions.first())
                assertEquals(if (leftFirst) 792 else 0, positions.last())
            }
        }
    }

    @Test
    fun resizeStartsAtMeasuredWidthAndKeepsLeftEdgeStable() {
        val dock = com.example.ui.components.FloatingToolbarViewportMath
        for (density in listOf(1f, 2f, 3f)) {
            val right = dock.computeResizeState(
                1f, 1f, 280f * density, 580f * density, 120f * density, 0f,
                1200f * density, 8f * density, false, minFraction = 0f, minWidthPx = 210f * density
            )
            assertEquals(700f * density, right.widthFraction * 1184f * density, 0.1f)
            assertEquals(280f * density, right.offsetX, 0.1f)
        }
    }

    @Test
    fun dockResizeStopsAtPenStripAndLastUtilityOnTablet() {
        val dock = com.example.ui.components.FloatingToolbarViewportMath
        for (rtl in listOf(false, true)) {
            val sign = if (rtl) -1f else 1f
            val maximum = 760f / 1184f
            val smallest = dock.computeResizeState(.55f, 1f, 200f, 600f, -2000f * sign, 0f,
                1200f, 8f, rtl, minFraction = 0f, maxFraction = maximum, minWidthPx = 440f)
            val largest = dock.computeResizeState(.55f, 1f, 200f, 600f, 2000f * sign, 0f,
                1200f, 8f, rtl, minFraction = 0f, maxFraction = maximum, minWidthPx = 440f)
            assertEquals(440f, smallest.widthFraction * 1184f, .1f)
            assertEquals(760f, largest.widthFraction * 1184f, .1f)
        }
    }

    @Test
    fun dragGhostCardMovesRightWhenDraggedRightInArabicRtl() {
        val doc = PdfFileEntity(
            id = "doc_1",
            subjectId = "sub_1",
            displayName = "Physics.pdf",
            localPath = "/tmp/Physics.pdf",
            fileSizeBytes = 2048L,
            pageCount = 5,
            sortOrder = 0
        )
        val dragState = MaterialsDragDropState()
        dragState.rootOriginInRoot = Offset.Zero
        dragState.startDrag(doc, Offset(150f, 300f))

        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                StudyCompanionTheme(darkTheme = false) {
                    Box(modifier = Modifier.size(width = 600.dp, height = 800.dp)) {
                        DragDropFloatingGhostCard(
                            dragState = dragState,
                            subjectsById = emptyMap(),
                            language = AppLanguage.AR
                        )
                    }
                }
            }
        }

        val beforeLeft = composeTestRule.onNodeWithTag("drag_drop_ghost_card")
            .getUnclippedBoundsInRoot().left

        // Drag physically to the RIGHT (+120px) in Arabic RTL
        composeTestRule.runOnUiThread {
            dragState.updateDragBy(Offset(120f, 40f))
        }
        composeTestRule.waitForIdle()

        val afterLeft = composeTestRule.onNodeWithTag("drag_drop_ghost_card")
            .getUnclippedBoundsInRoot().left

        assertTrue(
            "In RTL, dragging right (+X) must move the ghost card RIGHT (after=$afterLeft > before=$beforeLeft)",
            afterLeft > beforeLeft
        )
    }

    @Test
    fun allModernShapeGeneratorsProduceValidNormalizedPoints() {
        val start = NormalizedStrokePoint(0.2f, 0.2f, 1f)
        val end = NormalizedStrokePoint(0.8f, 0.7f, 1f)
        ShapeToolKind.entries.forEach { kind ->
            val pts = ShapeRecognitionEngine.generateShapePoints(kind, start, end, pageAspectRatio = 0.707f)
            assertTrue("Shape $kind should produce points", pts.size >= 4)
            assertTrue(
                "Shape $kind points must remain within [0..1]",
                pts.all { it.x in 0f..1f && it.y in 0f..1f }
            )
        }
        assertEquals(14, ShapeToolKind.entries.size)
    }

    @Test
    fun smallTriangleInTallDocumentKeepsItsApex() {
        val apex = NormalizedStrokePoint(.5f, .201f, 1f)
        val base = (0..30).map { apex.copy(x = .54f - .08f * it / 30f, y = .206f) }
        val snapped = ShapeRecognitionEngine.trySnapFreehandToShape(listOf(apex) + base + apex)
        assertTrue(snapped != null && snapped.count { it.y <= .20101f && kotlin.math.abs(it.x - .50f) < .001f } >= 1)
    }

    @Test
    fun penDockShowsPopupAndKeepsSizeControlsOffTheTray() {
        val active = androidx.compose.runtime.mutableStateOf(PdfAnnotationTool.FOUNTAIN_PEN)
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                StudyCompanionTheme(darkTheme = true) {
                    PdfAnnotationToolbar(
                        interactionMode = PdfInteractionMode.PEN,
                        activeTool = active.value,
                        activeToolSettings = PenToolSettings.defaultFor(active.value),
                        handwritingSettings = HandwritingToolSettings(),
                        eraserBehaviorMode = EraserBehaviorMode.PARTIAL_SPLIT,
                        hasActiveLassoSelection = false,
                        onSelectTool = { active.value = it },
                        onUpdateToolSettings = {},
                        onUpdateHandwritingSettings = {},
                        onSelectEraserBehavior = {},
                        onClearCurrentPageAnnotations = {},
                        onDeleteLassoSelection = {},
                        onClearLassoSelection = {},
                        onOpenStylusSettings = {},
                        language = AppLanguage.AR,
                        dockScale = 1f,
                        onPageSnapshot = {},
                    )
                }
            }
        }

        composeTestRule.onNodeWithTag("pdf_toolbar_drag_handle").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_toolbar_resize_handle").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_toolbar_size_cycle_button").assertDoesNotExist()
        composeTestRule.onNodeWithTag("pdf_dock_markup_toggle").assertDoesNotExist()
        composeTestRule.onNodeWithTag("pdf_annotation_undo").assertDoesNotExist()
        composeTestRule.onNodeWithTag("pdf_quick_actions_toggle").performClick()
        composeTestRule.onNodeWithTag("pdf_dock_quick_actions_strip").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_open_stylus_settings_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_edit_dock").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_gesture_settings").assertDoesNotExist()
        composeTestRule.onNodeWithTag("pdf_quick_page_snapshot").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_quick_actions_toggle").performClick()
        val pen = composeTestRule.onNodeWithTag("pdf_tool_fountain_pen")
        pen.performClick()
        // A single touch is dispatched after combinedClickable's double-tap window.
        composeTestRule.mainClock.advanceTimeBy(600L)
        composeTestRule.onNodeWithTag("pdf_pen_settings_panel").assertIsDisplayed()
        pen.performTouchInput { doubleClick() }
        composeTestRule.onNodeWithTag("pdf_pen_settings_panel").assertDoesNotExist()
        composeTestRule.onNodeWithTag("pdf_tool_pencil").performScrollTo().performClick()
        composeTestRule.mainClock.advanceTimeBy(600L)
        composeTestRule.onNodeWithTag("pdf_pen_settings_panel").assertDoesNotExist()
        assertEquals(PdfAnnotationTool.PENCIL, active.value)
        pen.performScrollTo().performTouchInput { doubleClick() }
        composeTestRule.onNodeWithTag("pdf_pen_settings_panel").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_pen_width_slider").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_pen_stabilization_slider").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun pagesQuickToolDispatchesInTabletLtrAndRtl() {
        val ar = androidx.compose.runtime.mutableStateOf(false)
        val visible = androidx.compose.runtime.mutableStateOf(false)
        composeTestRule.setContent {
            CompositionLocalProvider(
                LocalLayoutDirection provides if (ar.value) LayoutDirection.Rtl else LayoutDirection.Ltr,
                com.example.ui.components.LocalExtras provides com.example.ui.components.ReaderExtras(
                    layers = {}, video = {}, audio = {}, page = null,
                    pages = { visible.value = !visible.value }, pagesVisible = visible.value
                )
            ) {
                StudyCompanionTheme(darkTheme = false) {
                    Box(Modifier.size(720.dp, 600.dp)) {
                        PdfAnnotationToolbar(
                            interactionMode = PdfInteractionMode.PEN,
                            activeTool = PdfAnnotationTool.FOUNTAIN_PEN,
                            activeToolSettings = PenToolSettings.defaultFor(PdfAnnotationTool.FOUNTAIN_PEN),
                            handwritingSettings = HandwritingToolSettings(),
                            eraserBehaviorMode = EraserBehaviorMode.PARTIAL_SPLIT,
                            hasActiveLassoSelection = false,
                            onSelectTool = {}, onUpdateToolSettings = {}, onUpdateHandwritingSettings = {},
                            onSelectEraserBehavior = {}, onClearCurrentPageAnnotations = {},
                            onDeleteLassoSelection = {}, onClearLassoSelection = {}, onOpenStylusSettings = {},
                            language = if (ar.value) AppLanguage.AR else AppLanguage.EN
                        )
                    }
                }
            }
        }
        for (rtl in listOf(false, true)) {
            composeTestRule.runOnIdle { ar.value = rtl }
            composeTestRule.onNodeWithTag("pdf_quick_actions_toggle").performClick()
            composeTestRule.onNodeWithTag("pdf_quick_pages").performScrollTo().assertIsDisplayed().performClick()
            composeTestRule.runOnIdle { assertEquals(!rtl, visible.value) }
        }
    }

    @Test
    fun handwritingImprovementIsReachableInQuickToolsOnNarrowDock() {
        val settings = androidx.compose.runtime.mutableStateOf(HandwritingToolSettings())
        val rtl = androidx.compose.runtime.mutableStateOf(true)
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides if (rtl.value) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                StudyCompanionTheme(darkTheme = false) {
                    Box(Modifier.size(360.dp, 640.dp)) {
                        PdfAnnotationToolbar(interactionMode = PdfInteractionMode.PEN,
                            activeTool = PdfAnnotationTool.FOUNTAIN_PEN,
                            activeToolSettings = PenToolSettings.defaultFor(PdfAnnotationTool.FOUNTAIN_PEN),
                            handwritingSettings = settings.value,
                            eraserBehaviorMode = EraserBehaviorMode.PARTIAL_SPLIT,
                            hasActiveLassoSelection = false, onSelectTool = {}, onUpdateToolSettings = {},
                            onUpdateHandwritingSettings = { settings.value = it }, onSelectEraserBehavior = {},
                            onClearCurrentPageAnnotations = {}, onDeleteLassoSelection = {}, onClearLassoSelection = {},
                            onOpenStylusSettings = {}, language = if (rtl.value) AppLanguage.AR else AppLanguage.EN)
                    }
                }
            }
        }
        for (ar in listOf(true, false)) {
            composeTestRule.runOnIdle { rtl.value = ar; settings.value = HandwritingToolSettings() }
            composeTestRule.onNodeWithTag("pdf_quick_actions_toggle").performClick()
            composeTestRule.onNodeWithTag("pdf_quick_handwriting_beautification").performScrollTo().performClick()
            composeTestRule.onNodeWithTag("pdf_handwriting_beautification_switch").assertIsDisplayed().performClick()
            composeTestRule.runOnIdle { assertTrue(settings.value.beautification.enabled) }
            composeTestRule.onNodeWithText(if(ar) "تم" else "Done").performClick()
        }
    }

    @Test
    fun shapeSettingsPopoverRendersAllModernShapeTiles() {
        var selectedShape: ShapeToolKind? = null
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                StudyCompanionTheme(darkTheme = false) {
                    PdfPenSettingsPopover(
                        interactionMode = PdfInteractionMode.PEN,
                        activeTool = PdfAnnotationTool.SHAPE_TOOL,
                        activeToolSettings = PenToolSettings.defaultFor(PdfAnnotationTool.SHAPE_TOOL),
                        activeShapeKind = ShapeToolKind.RECTANGLE,
                        handwritingSettings = HandwritingToolSettings(),
                        eraserBehaviorMode = EraserBehaviorMode.PARTIAL_SPLIT,
                        customPenPresets = emptyList(),
                        favoritePenColors = emptyList(),
                        onSelectShapeKind = { selectedShape = it },
                        onUpdateToolSettings = {},
                        onUpdateHandwritingSettings = {},
                        onSelectEraserBehavior = {},
                        onApplyCustomPenPreset = {},
                        onSaveCustomPenPreset = {},
                        onDeleteCustomPenPreset = {},
                        onToggleFavoriteColor = {},
                        onClearCurrentPageAnnotations = {},
                        onDismiss = {},
                        language = AppLanguage.AR
                    )
                }
            }
        }

        composeTestRule.onNodeWithTag("pdf_shape_kind_star").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(ShapeToolKind.STAR, selectedShape)
        composeTestRule.onNodeWithTag("pdf_shape_kind_hexagon").assertExists()
        composeTestRule.onNodeWithTag("pdf_shape_kind_double_arrow").assertExists()
        composeTestRule.onNodeWithTag("pdf_shape_kind_rounded_rect").assertExists()
    }

    @Test
    fun floatingToolbarClampsAllFourEdgesAndAnchorsRightEdgeOnRtlResize() {
        val clampedNeg = com.example.ui.components.FloatingToolbarViewportMath.clampOffset(
            offsetX = -150f,
            offsetY = -90f,
            viewportWidthPx = 800f,
            viewportHeightPx = 1000f,
            toolbarWidthPx = 320f,
            toolbarHeightPx = 72f,
            edgeMarginPx = 12f
        )
        assertEquals(12f, clampedNeg.x, 0.01f)
        assertEquals(12f, clampedNeg.y, 0.01f)

        val clampedMax = com.example.ui.components.FloatingToolbarViewportMath.clampOffset(
            offsetX = 950f,
            offsetY = 1200f,
            viewportWidthPx = 800f,
            viewportHeightPx = 1000f,
            toolbarWidthPx = 320f,
            toolbarHeightPx = 72f,
            edgeMarginPx = 12f
        )
        assertEquals(800f - 320f - 12f, clampedMax.x, 0.01f)
        assertEquals(1000f - 72f - 12f, clampedMax.y, 0.01f)

        // In RTL, dragging the left-side resize handle further LEFT (negative X) should WIDEN the dock
        // while keeping its right edge anchored inside the PDF viewport.
        val rtlWiden = com.example.ui.components.FloatingToolbarViewportMath.computeResizeState(
            startFraction = 0.60f,
            startScale = 1.0f,
            startOffsetX = 320f,
            startToolbarWidthPx = 460f,
            dragDeltaX = -120f,
            dragDeltaY = 72f,
            viewportWidthPx = 800f,
            edgeMarginPx = 12f,
            isRtl = true
        )
        assertTrue("RTL leftward drag must increase widthFraction", rtlWiden.widthFraction > 0.60f)
        assertTrue("Downward drag must increase dockScale up to 1.25f", rtlWiden.dockScale in 1.05f..1.25f)
        assertTrue("Clamped X must stay >= edgeMarginPx", rtlWiden.offsetX >= 12f)
    }

    @Test
    fun shortLandscapeNavigationKeepsTheDocumentAccessible() {
        var selected = com.example.ui.screens.workspace.WorkspaceDestination.TUTOR
        composeTestRule.setContent {
            StudyCompanionTheme(darkTheme = false) {
                androidx.compose.foundation.layout.Column(Modifier.size(640.dp, 320.dp)) {
                    com.example.ui.screens.workspace.WorkspaceBottomNavBar(
                        activeDestination = selected, compact = true,
                        onSelectDestination = { selected = it }
                    )
                }
            }
        }
        val document = composeTestRule.onNodeWithTag("workspace_nav_document")
        document.assertIsDisplayed().performClick()
        assertTrue(selected == com.example.ui.screens.workspace.WorkspaceDestination.DOCUMENT)
        val bounds = document.getUnclippedBoundsInRoot()
        assertTrue(bounds.bottom - bounds.top <= 52.dp)
    }

    @Test
    fun workspaceNavigationAndExamsPaneRenderArabicEvenUnderEnglishOsLocale() {
        val originalLocale = java.util.Locale.getDefault()
        try {
            java.util.Locale.setDefault(java.util.Locale.US)
            composeTestRule.setContent {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    StudyCompanionTheme(darkTheme = false) {
                        androidx.compose.foundation.layout.Column {
                            com.example.ui.screens.workspace.WorkspaceAssistantTabs(
                                activeDestination = com.example.ui.screens.workspace.WorkspaceDestination.TUTOR,
                                onSelectDestination = {},
                                language = AppLanguage.AR
                            )
                            com.example.ui.screens.workspace.WorkspaceBottomNavBar(
                                activeDestination = com.example.ui.screens.workspace.WorkspaceDestination.DOCUMENT,
                                language = AppLanguage.AR,
                                onSelectDestination = {}
                            )
                            com.example.ui.screens.workspace.WorkspaceExamsPane(
                                isArabic = true,
                                subjectTitle = "الكيمياء الحيوية",
                                selectedPdf = null,
                                savedSessions = emptyList(),
                                quizResults = emptyList(),
                                onStartExamClick = {},
                                onResumeSavedExam = {},
                                onChangeFileClick = {}
                            )
                        }
                    }
                }
            }

            composeTestRule.onNodeWithTag("workspace_nav_document").assertIsDisplayed()
            composeTestRule.onNodeWithTag("workspace_exams_start_button").assertIsDisplayed()
            // Verify Arabic strings appear without relying on OS res/values-ar locale
            composeTestRule.onNodeWithText("المستند").assertExists()
            composeTestRule.onNodeWithText("بدء اختبار").assertExists()
            composeTestRule.onNodeWithText("لا يوجد ملف محدد").assertExists()
        } finally {
            java.util.Locale.setDefault(originalLocale)
        }
    }

    @Test
    fun scholarAiUniversalEngineAndArabicFlashcardLabelsWork() {
        val arPrompt = com.example.domain.ai.ScholarAiPersonaConfig.buildEducationalSystemPrompt(
            language = AppLanguage.AR,
            documentTitle = "Pathology_L2.pdf",
            includeExternalContext = true,
            forStructuredJson = false
        )
        assertTrue(arPrompt.contains("KNOWRA"))
        assertTrue(arPrompt.contains("Pathology_L2.pdf"))
        assertTrue(arPrompt.contains(com.example.domain.ai.ScholarAiPersonaConfig.EXTERNAL_CONTEXT_TAG_AR))
        assertTrue(arPrompt.contains("السبب"))

        val jsonPrompt = com.example.domain.ai.ScholarAiPersonaConfig.buildEducationalSystemPrompt(
            language = AppLanguage.EN,
            documentTitle = "Physics.pdf",
            includeExternalContext = false,
            forStructuredJson = true
        )
        assertTrue(jsonPrompt.contains("JSON"))
        assertTrue(jsonPrompt.contains("Physics.pdf"))

        assertEquals(
            "Notes.pdf (ص 7)",
            com.example.domain.assistant.SmartTeacherEngine.formatFlashcardSourceLabel(
                citationFileName = "Notes.pdf",
                citationPage = 7,
                activeScopeFileName = null,
                isExplicitAllFiles = false,
                language = AppLanguage.AR
            )
        )
        assertEquals(
            "كل الملفات",
            com.example.domain.assistant.SmartTeacherEngine.formatFlashcardSourceLabel(
                citationFileName = null,
                citationPage = null,
                activeScopeFileName = null,
                isExplicitAllFiles = true,
                language = AppLanguage.AR
            )
        )
    }
}
