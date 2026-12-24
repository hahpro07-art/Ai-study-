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
import androidx.compose.ui.test.performClick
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
        assertEquals(11, ShapeToolKind.entries.size)
    }

    @Test
    fun modernPenDockShowsResizeAndSizeCycleControlsInRtl() {
        var cycled = false
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                StudyCompanionTheme(darkTheme = true) {
                    PdfAnnotationToolbar(
                        interactionMode = PdfInteractionMode.PEN,
                        activeTool = PdfAnnotationTool.SHAPE_TOOL,
                        activeToolSettings = PenToolSettings.defaultFor(PdfAnnotationTool.SHAPE_TOOL),
                        handwritingSettings = HandwritingToolSettings(),
                        eraserBehaviorMode = EraserBehaviorMode.PARTIAL_SPLIT,
                        markupSubTool = MarkupSubTool.TEXT_HIGHLIGHT,
                        hasActiveLassoSelection = false,
                        canUndo = true,
                        canRedo = false,
                        onSelectTool = {},
                        onUpdateToolSettings = {},
                        onUpdateHandwritingSettings = {},
                        onSelectEraserBehavior = {},
                        onSelectMarkupSubTool = {},
                        onClearCurrentPageAnnotations = {},
                        onDeleteLassoSelection = {},
                        onClearLassoSelection = {},
                        onUndo = {},
                        onRedo = {},
                        onOpenStylusSettings = {},
                        language = AppLanguage.AR,
                        dockScale = 1f,
                        onCycleDockSize = { cycled = true }
                    )
                }
            }
        }

        composeTestRule.onNodeWithTag("pdf_toolbar_drag_handle").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_toolbar_resize_handle").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_toolbar_size_cycle_button").assertExists().performClick()
        assertTrue(cycled)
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
                        onOpenStylusSettings = {},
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
}
