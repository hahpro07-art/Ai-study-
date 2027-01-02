package com.example

import androidx.compose.ui.test.performTextInput
import android.os.SystemClock
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import android.view.MotionEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.printToString
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.domain.ecosystem.PdfReadingMode
import com.example.domain.pdf.PdfPageAnnotation
import com.example.domain.pdf.NormalizedStrokePoint
import com.example.domain.pdf.PdfAnnotationTool
import com.example.domain.pdf.PenToolSettings
import com.example.ui.components.PdfSplitWorkspace
import com.example.ui.components.PdfViewerPane
import com.example.ui.components.WorkspaceSplitDisplayMode
import com.example.ui.theme.StudyCompanionTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LandscapePenVisibilityTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val sampleFile = PdfFileEntity(
        id = "doc_land_1",
        subjectId = "sub_1",
        displayName = "Anatomy_Ch1.pdf",
        localPath = "/tmp/Anatomy_Ch1.pdf",
        fileSizeBytes = 4096L,
        pageCount = 5,
        sortOrder = 0
    )

    private val samplePage = PdfPageEntity(
        id = 1L,
        pdfFileId = sampleFile.id,
        subjectId = sampleFile.subjectId,
        fileName = sampleFile.displayName,
        pageNumber = 1,
        extractedText = "Sample anatomy lecture content on page 1"
    )

    private fun verifyPenToolbarVisibleAndBounded(scenario: String) {
        composeTestRule.waitForIdle()
        val paneBounds = composeTestRule.onNodeWithTag("pdf_viewer_pane").getUnclippedBoundsInRoot()
        composeTestRule.onNodeWithTag("pdf_mode_pen").assertDoesNotExist()
        composeTestRule.onNodeWithTag("pdf_annotation_toolbar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_header_title_block").assertDoesNotExist()
        composeTestRule.onNodeWithTag("pdf_tool_lasso").performScrollTo().assertIsDisplayed()
        val penBtn = composeTestRule.onNodeWithTag("pdf_tool_fountain_pen").performScrollTo()
        val penBtnBounds = penBtn.getUnclippedBoundsInRoot()
        println("[$scenario] pane=$paneBounds penBtn=$penBtnBounds")
        penBtn.assertIsDisplayed()
        penBtn.performClick()
        // The pen also supports double-tap to open settings. Let the single tap resolve.
        composeTestRule.mainClock.advanceTimeBy(600L)
        composeTestRule.waitForIdle()
        penBtn.assertIsSelected()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("pdf_floating_undo_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_floating_redo_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_reading_controls_bar").assertDoesNotExist()
        composeTestRule.onNodeWithTag("pdf_page_navigator_button").assertDoesNotExist()
        val toolbarNode = composeTestRule.onNodeWithTag("pdf_annotation_toolbar")
        val toolbarExists = runCatching {
            toolbarNode.assertExists()
            true
        }.getOrElse { false }
        if (!toolbarExists) {
            println("[$scenario] MISSING TOOLBAR! TREE:\n" + composeTestRule.onRoot().printToString())
        }
        toolbarNode.assertIsDisplayed()
        val tbBounds = toolbarNode.getUnclippedBoundsInRoot()
        val dragBounds = composeTestRule.onNodeWithTag("pdf_toolbar_drag_handle").getUnclippedBoundsInRoot()
        val resizeBounds = composeTestRule.onNodeWithTag("pdf_toolbar_resize_handle").getUnclippedBoundsInRoot()
        val gripBounds = composeTestRule.onNodeWithTag("pdf_toolbar_top_grip").getUnclippedBoundsInRoot()
        println("[$scenario] toolbar=$tbBounds drag=$dragBounds resize=$resizeBounds grip=$gripBounds")

        assertTrue("[$scenario] toolbar width > 0 ($tbBounds)", tbBounds.right - tbBounds.left > 50.dp)
        assertTrue("[$scenario] toolbar height > 0 ($tbBounds)", tbBounds.bottom - tbBounds.top > 30.dp)
        assertTrue(
            "[$scenario] toolbar left (${tbBounds.left}) must be >= pane left (${paneBounds.left})",
            tbBounds.left >= paneBounds.left - 1.dp
        )
        assertTrue(
            "[$scenario] toolbar right (${tbBounds.right}) must be <= pane right (${paneBounds.right})",
            tbBounds.right <= paneBounds.right + 1.dp
        )
        assertTrue(
            "[$scenario] toolbar top (${tbBounds.top}) must be >= pane top (${paneBounds.top})",
            tbBounds.top >= paneBounds.top - 1.dp
        )
        assertTrue(
            "[$scenario] toolbar bottom (${tbBounds.bottom}) must be <= pane bottom (${paneBounds.bottom})",
            tbBounds.bottom <= paneBounds.bottom + 1.dp
        )
        composeTestRule.onNodeWithTag("pdf_toolbar_drag_handle").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_toolbar_resize_handle").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_toolbar_top_grip").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-port-xxhdpi")
    fun penToolbarWorksInPhonePortraitRtl() {
        val addedAnnotations = mutableStateListOf<PdfPageAnnotation>()
        val hostViewHolder = arrayOfNulls<android.view.View>(1)
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                StudyCompanionTheme(darkTheme = false) {
                    hostViewHolder[0] = LocalView.current
                    Box(Modifier.size(412.dp, 915.dp)) {
                        PdfViewerPane(
                            selectedFile = sampleFile,
                            currentPageNumber = 1,
                            totalPages = 5,
                            currentPageEntity = samplePage,
                            renderedBitmap = null,
                            isRendering = false,
                            language = AppLanguage.AR,
                            allDocumentPages = listOf(samplePage),
                            fileAnnotations = addedAnnotations.toList(),
                            onAddAnnotation = { addedAnnotations.add(it) },
                            onPreviousPage = {},
                            onNextPage = {},
                            onExplainThisPage = {},
                            onExplainSelectedSnippet = {},
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
        verifyPenToolbarVisibleAndBounded("PhonePortraitRTL_xxhdpi")
        val firstPage = composeTestRule.onNodeWithTag("pdf_continuous_page_1").getUnclippedBoundsInRoot()
        val secondPage = composeTestRule.onNodeWithTag("pdf_continuous_page_2").getUnclippedBoundsInRoot()
        assertTrue("PDF pages must touch without any layout gap",
            kotlin.math.abs(firstPage.bottom.value - secondPage.top.value) <= 0.5f)
        val listBounds = composeTestRule.onNodeWithTag("pdf_continuous_pages_list").getUnclippedBoundsInRoot()
        val tbBounds = composeTestRule.onNodeWithTag("pdf_annotation_toolbar").getUnclippedBoundsInRoot()
        val density = composeTestRule.density.density
        val startX = ((listBounds.left.value + listBounds.right.value) * 0.5f - 40f) * density
        val endX = ((listBounds.left.value + listBounds.right.value) * 0.5f + 40f) * density
        val drawY = (tbBounds.bottom.value + 60f) * density
        val handled = dispatchStylusStroke(hostViewHolder[0]!!, startX, drawY, endX, drawY + 30f * density)
        composeTestRule.waitForIdle()
        println("[PhonePortraitRTL_xxhdpi] handled=$handled addedAnnotations=${addedAnnotations.size} list=$listBounds drawY=$drawY")
    }

    @Test
    @Config(sdk = [36], qualifiers = "w915dp-h412dp-land-xxhdpi")
    fun penToolbarWorksInPhoneLandscapeSplitRtlAndDrawsStylusStroke() {
        val addedAnnotations = mutableStateListOf<PdfPageAnnotation>()
        val hostViewHolder = arrayOfNulls<android.view.View>(1)
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                StudyCompanionTheme(darkTheme = false) {
                    hostViewHolder[0] = LocalView.current
                    var mode by remember { mutableStateOf(WorkspaceSplitDisplayMode.SPLIT) }
                    var ratio by remember { mutableFloatStateOf(0.56f) }
                    val docPanel: @Composable (Modifier) -> Unit = { mod ->
                        PdfViewerPane(
                            selectedFile = sampleFile,
                            currentPageNumber = 1,
                            totalPages = 5,
                            currentPageEntity = samplePage,
                            renderedBitmap = null,
                            isRendering = false,
                            language = AppLanguage.AR,
                            allDocumentPages = listOf(samplePage),
                            fileAnnotations = addedAnnotations.toList(),
                            onAddAnnotation = { addedAnnotations.add(it) },
                            onPreviousPage = {},
                            onNextPage = {},
                            onExplainThisPage = {},
                            onExplainSelectedSnippet = {},
                            subjectTitle = "تشريح",
                            workspaceFiles = listOf(sampleFile),
                            onBack = {},
                            onCreateQuickNote = {},
                            showWorkspaceSplitControls = true,
                            splitDisplayMode = mode,
                            splitRatio = ratio,
                            onSelectSplitMode = { m, r ->
                                mode = m
                                if (r != null) ratio = r
                            },
                            modifier = mod
                        )
                    }
                    val latestDoc by rememberUpdatedState(docPanel)
                    val movableDoc = remember {
                        movableContentOf<Modifier> { mod -> latestDoc(mod) }
                    }
                    Box(Modifier.size(915.dp, 412.dp)) {
                        PdfSplitWorkspace(
                            splitDisplayMode = mode,
                            splitRatio = ratio,
                            onSplitDisplayModeChange = { mode = it },
                            onSplitRatioChange = { ratio = it },
                            pdfPanelContent = movableDoc,
                            aiPanelContent = { m -> Box(m) { Text("AI") } },
                            showTopControlBar = false,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
        verifyPenToolbarVisibleAndBounded("PhoneLandscapeSplitRTL_xxhdpi")

        // Draw a real Android stylus MotionEvent stroke below the toolbar on page 1
        val listBounds = composeTestRule.onNodeWithTag("pdf_continuous_pages_list").getUnclippedBoundsInRoot()
        val pageBounds = composeTestRule.onNodeWithTag("pdf_page_surface_1").getUnclippedBoundsInRoot()
        val tbBounds = composeTestRule.onNodeWithTag("pdf_annotation_toolbar").getUnclippedBoundsInRoot()
        val density = composeTestRule.density.density
        val startX = ((pageBounds.left.value + pageBounds.right.value) * 0.5f - 40f) * density
        val endX = ((pageBounds.left.value + pageBounds.right.value) * 0.5f + 40f) * density
        val drawY = (tbBounds.bottom.value + 40f).coerceAtMost(listBounds.bottom.value - 20f) * density
        val view = hostViewHolder[0]!!
        val handled = dispatchStylusStroke(view, startX, drawY, endX, drawY + 20f * density)
        composeTestRule.waitForIdle()
        println("[PhoneLandscapeSplitRTL_xxhdpi] handled=$handled view=${view.width}x${view.height} page=$pageBounds list=$listBounds addedAnnotations=${addedAnnotations.size} drawY=$drawY startX=$startX endX=$endX")
        assertTrue("Stylus stroke must commit in phone landscape split!", addedAnnotations.isNotEmpty())
    }

    @Test
    @Config(sdk = [36], qualifiers = "w800dp-h1180dp-port-xhdpi")
    fun oneStylusEraserGestureAtSeamCommitsBothPagesAndKeepsNote() {
        val ink = (1..2).map { page ->
            val y = if (page == 1) .996f else .004f
            PdfPageAnnotation(subjectId = sampleFile.subjectId, pdfFileId = sampleFile.id, pageNumber = page,
                points = listOf(NormalizedStrokePoint(.497f, y), NormalizedStrokePoint(.503f, y)))
        }
        val note = ink[1].copy(id = "seam_note", isStickyNote = true, textOverlay = "Keep note")
        val annotations = mutableStateListOf<PdfPageAnnotation>().apply { addAll(ink + note) }
        val batches = mutableListOf<List<PdfPageAnnotation>>()
        val hostViewHolder = arrayOfNulls<android.view.View>(1)
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                StudyCompanionTheme(darkTheme = false) {
                    hostViewHolder[0] = LocalView.current
                    Box(Modifier.size(600.dp, 1050.dp)) {
                        PdfViewerPane(selectedFile = sampleFile, currentPageNumber = 1, totalPages = 5,
                            currentPageEntity = samplePage, renderedBitmap = null, isRendering = false,
                            language = AppLanguage.AR, allDocumentPages = listOf(samplePage),
                            toolSettingsMap = mapOf(PdfAnnotationTool.ERASER to PenToolSettings.defaultFor(PdfAnnotationTool.ERASER)),
                            fileAnnotations = annotations.toList(),
                            onPreviousPage = {}, onNextPage = {}, onExplainThisPage = {}, onExplainSelectedSnippet = {},
                            onDeleteAnnotations = { deleted -> batches.add(deleted); annotations.removeAll(deleted.toSet()) },
                            onReplaceAnnotations = { deleted, added ->
                                batches.add(deleted); annotations.removeAll(deleted.toSet()); annotations.addAll(added)
                            },
                            modifier = Modifier.fillMaxSize())
                    }
                }
            }
        }
        composeTestRule.onNodeWithTag("pdf_tool_eraser").performScrollTo().performClick()
        composeTestRule.mainClock.advanceTimeBy(600L)
        composeTestRule.waitForIdle()
        val first = composeTestRule.onNodeWithTag("pdf_continuous_page_1").getUnclippedBoundsInRoot()
        val second = composeTestRule.onNodeWithTag("pdf_continuous_page_2").getUnclippedBoundsInRoot()
        assertTrue(kotlin.math.abs(first.bottom.value - second.top.value) < 0.5f)
        val density = composeTestRule.density.density
        val x = (first.left.value + first.right.value) / 2f * density
        val y = (first.bottom.value - 3f) * density
        // Stay entirely on the first page while the eraser radius crosses the seam.
        dispatchStylusStroke(hostViewHolder[0]!!, x - 3f*density, y, x + 3f*density, y)
        composeTestRule.waitForIdle()
        assertTrue("Exactly one undoable deletion for both pages", batches.size == 1 && batches.single().toSet() == ink.toSet())
        assertTrue("Sticky note must remain", annotations.toList() == listOf(note))
    }

    private fun dispatchStylusStroke(
        view: android.view.View,
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float
    ): List<Boolean> {
        val results = mutableListOf<Boolean>()
        val props = arrayOf(
            MotionEvent.PointerProperties().apply {
                id = 0
                toolType = MotionEvent.TOOL_TYPE_STYLUS
            }
        )
        fun send(action: Int, x: Float, y: Float, downTime: Long, eventTime: Long) {
            val coords = arrayOf(
                MotionEvent.PointerCoords().apply {
                    this.x = x
                    this.y = y
                    pressure = 0.7f
                    size = 0.1f
                }
            )
            val ev = MotionEvent.obtain(
                downTime, eventTime, action, 1, props, coords,
                0, 0, 1f, 1f, 0, 0, android.view.InputDevice.SOURCE_STYLUS, 0
            )
            composeTestRule.runOnUiThread {
                results.add(view.dispatchTouchEvent(ev))
            }
            ev.recycle()
        }
        val t0 = SystemClock.uptimeMillis()
        send(MotionEvent.ACTION_DOWN, startX, startY, t0, t0)
        send(MotionEvent.ACTION_MOVE, (startX + endX) * 0.5f, (startY + endY) * 0.5f, t0, t0 + 16)
        send(MotionEvent.ACTION_MOVE, endX, endY, t0, t0 + 32)
        send(MotionEvent.ACTION_UP, endX, endY, t0, t0 + 48)
        return results
    }

    @Test
    @Config(sdk = [36], qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun penToolbarWorksInTabletLandscapeSplitRtlAndDrawsStylusStroke() {
        val addedAnnotations = mutableStateListOf<PdfPageAnnotation>()
        val hostViewHolder = arrayOfNulls<android.view.View>(1)
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                StudyCompanionTheme(darkTheme = false) {
                    hostViewHolder[0] = LocalView.current
                    var mode by remember { mutableStateOf(WorkspaceSplitDisplayMode.SPLIT) }
                    var ratio by remember { mutableFloatStateOf(0.56f) }
                    val docPanel: @Composable (Modifier) -> Unit = { mod ->
                        PdfViewerPane(
                            selectedFile = sampleFile,
                            currentPageNumber = 1,
                            totalPages = 5,
                            currentPageEntity = samplePage,
                            renderedBitmap = null,
                            isRendering = false,
                            language = AppLanguage.AR,
                            allDocumentPages = listOf(samplePage),
                            fileAnnotations = addedAnnotations.toList(),
                            onAddAnnotation = { addedAnnotations.add(it) },
                            onPreviousPage = {},
                            onNextPage = {},
                            onExplainThisPage = {},
                            onExplainSelectedSnippet = {},
                            subjectTitle = "تشريح",
                            workspaceFiles = listOf(sampleFile),
                            onBack = {},
                            onCreateQuickNote = {},
                            showWorkspaceSplitControls = true,
                            splitDisplayMode = mode,
                            splitRatio = ratio,
                            onSelectSplitMode = { m, r ->
                                mode = m
                                if (r != null) ratio = r
                            },
                            modifier = mod
                        )
                    }
                    val latestDoc by rememberUpdatedState(docPanel)
                    val movableDoc = remember {
                        movableContentOf<Modifier> { mod -> latestDoc(mod) }
                    }
                    Box(Modifier.size(1280.dp, 800.dp)) {
                        PdfSplitWorkspace(
                            splitDisplayMode = mode,
                            splitRatio = ratio,
                            onSplitDisplayModeChange = { mode = it },
                            onSplitRatioChange = { ratio = it },
                            pdfPanelContent = movableDoc,
                            aiPanelContent = { m -> Box(m) { Text("AI") } },
                            showTopControlBar = false,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
        verifyPenToolbarVisibleAndBounded("TabletLandscapeSplitRTL_xhdpi")

        // Draw a real Android stylus MotionEvent stroke on page 1 in tablet landscape RTL
        val listBounds = composeTestRule.onNodeWithTag("pdf_continuous_pages_list").getUnclippedBoundsInRoot()
        val tbBounds = composeTestRule.onNodeWithTag("pdf_annotation_toolbar").getUnclippedBoundsInRoot()
        val density = composeTestRule.density.density
        val startX = ((listBounds.left.value + listBounds.right.value) * 0.5f - 60f) * density
        val endX = ((listBounds.left.value + listBounds.right.value) * 0.5f + 60f) * density
        val drawY = (tbBounds.bottom.value + 80f).coerceAtMost(listBounds.bottom.value - 40f) * density
        dispatchStylusStroke(hostViewHolder[0]!!, startX, drawY, endX, drawY + 40f * density)
        composeTestRule.waitForIdle()
        println("[TabletLandscapeSplitRTL_xhdpi] addedAnnotations=${addedAnnotations.size} pts=${addedAnnotations.firstOrNull()?.points?.size}")
        assertTrue("Stylus stroke must commit in tablet landscape split!", addedAnnotations.isNotEmpty())
    }

    @Test
    @Config(sdk = [36], qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun penToolbarWorksAcrossAllSplitRatiosAndModesAndReadingModes() {
        var ratio by mutableFloatStateOf(0.25f)
        var mode by mutableStateOf(WorkspaceSplitDisplayMode.SPLIT)
        var readingMode by mutableStateOf(PdfReadingMode.TWO_PAGE_SPREAD)
        val addedAnnotations = mutableStateListOf<PdfPageAnnotation>()
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                StudyCompanionTheme(darkTheme = false) {
                    val docPanel: @Composable (Modifier) -> Unit = { mod ->
                        PdfViewerPane(
                            selectedFile = sampleFile,
                            currentPageNumber = 1,
                            totalPages = 5,
                            currentPageEntity = samplePage,
                            renderedBitmap = null,
                            isRendering = false,
                            language = AppLanguage.AR,
                            allDocumentPages = listOf(samplePage),
                            fileAnnotations = addedAnnotations.toList(),
                            onAddAnnotation = { addedAnnotations.add(it) },
                            initialReadingMode = readingMode,
                            onPreviousPage = {},
                            onNextPage = {},
                            onExplainThisPage = {},
                            onExplainSelectedSnippet = {},
                            subjectTitle = "تشريح",
                            workspaceFiles = listOf(sampleFile),
                            onBack = {},
                            onCreateQuickNote = {},
                            showWorkspaceSplitControls = true,
                            splitDisplayMode = mode,
                            splitRatio = ratio,
                            onSelectSplitMode = { m, r ->
                                mode = m
                                if (r != null) ratio = r
                            },
                            modifier = mod
                        )
                    }
                    val latestDoc by rememberUpdatedState(docPanel)
                    val movableDoc = remember {
                        movableContentOf<Modifier> { mod -> latestDoc(mod) }
                    }
                    Box(Modifier.size(1280.dp, 800.dp)) {
                        PdfSplitWorkspace(
                            splitDisplayMode = mode,
                            splitRatio = ratio,
                            onSplitDisplayModeChange = { mode = it },
                            onSplitRatioChange = { ratio = it },
                            pdfPanelContent = movableDoc,
                            aiPanelContent = { m -> Box(m) { Text("AI") } },
                            showTopControlBar = false,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
        verifyPenToolbarVisibleAndBounded("SpreadMode_Split25")

        // Widen to 75%, then MAXIMIZE_PDF, then back to 50%
        ratio = 0.75f
        composeTestRule.waitForIdle()
        val pane75 = composeTestRule.onNodeWithTag("pdf_viewer_pane").getUnclippedBoundsInRoot()
        val tb75 = composeTestRule.onNodeWithTag("pdf_annotation_toolbar").getUnclippedBoundsInRoot()
        println("[Split75] pane=$pane75 toolbar=$tb75")
        assertTrue(tb75.left >= pane75.left - 1.dp && tb75.right <= pane75.right + 1.dp)

        mode = WorkspaceSplitDisplayMode.MAXIMIZE_PDF
        composeTestRule.waitForIdle()
        val paneMax = composeTestRule.onNodeWithTag("pdf_viewer_pane").getUnclippedBoundsInRoot()
        val tbMax = composeTestRule.onNodeWithTag("pdf_annotation_toolbar").getUnclippedBoundsInRoot()
        println("[MaximizePdf] pane=$paneMax toolbar=$tbMax")
        assertTrue(tbMax.left >= paneMax.left - 1.dp && tbMax.right <= paneMax.right + 1.dp)

        // Go to MAXIMIZE_AI and back to SPLIT
        mode = WorkspaceSplitDisplayMode.MAXIMIZE_AI
        composeTestRule.waitForIdle()
        mode = WorkspaceSplitDisplayMode.SPLIT
        ratio = 0.50f
        composeTestRule.waitForIdle()
        val paneBack = composeTestRule.onNodeWithTag("pdf_viewer_pane").getUnclippedBoundsInRoot()
        val tbBack = composeTestRule.onNodeWithTag("pdf_annotation_toolbar").getUnclippedBoundsInRoot()
        println("[BackToSplit50] pane=$paneBack toolbar=$tbBack")
        composeTestRule.onNodeWithTag("pdf_annotation_toolbar").assertIsDisplayed()
        assertTrue(tbBack.left >= paneBack.left - 1.dp && tbBack.right <= paneBack.right + 1.dp)
    }

    @Test
    @Config(sdk = [36], qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun penToolbarSurvivesPortraitToLandscapeTransitionWithMovableContent() {
        var isWide by mutableStateOf(false)
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                StudyCompanionTheme(darkTheme = false) {
                    var mode by remember { mutableStateOf(WorkspaceSplitDisplayMode.SPLIT) }
                    var ratio by remember { mutableFloatStateOf(0.56f) }
                    val docPanel: @Composable (Modifier) -> Unit = { mod ->
                        PdfViewerPane(
                            selectedFile = sampleFile,
                            currentPageNumber = 1,
                            totalPages = 5,
                            currentPageEntity = samplePage,
                            renderedBitmap = null,
                            isRendering = false,
                            language = AppLanguage.AR,
                            allDocumentPages = listOf(samplePage),
                            onPreviousPage = {},
                            onNextPage = {},
                            onExplainThisPage = {},
                            onExplainSelectedSnippet = {},
                            subjectTitle = "تشريح",
                            workspaceFiles = listOf(sampleFile),
                            onBack = {},
                            onCreateQuickNote = {},
                            showWorkspaceSplitControls = true,
                            splitDisplayMode = mode,
                            splitRatio = ratio,
                            onSelectSplitMode = { m, r ->
                                mode = m
                                if (r != null) ratio = r
                            },
                            modifier = mod
                        )
                    }
                    val latestDoc by rememberUpdatedState(docPanel)
                    val movableDoc = remember {
                        movableContentOf<Modifier> { mod -> latestDoc(mod) }
                    }
                    if (!isWide) {
                        Box(Modifier.size(412.dp, 915.dp)) {
                            movableDoc(Modifier.fillMaxSize())
                        }
                    } else {
                        Box(Modifier.size(1280.dp, 800.dp)) {
                            PdfSplitWorkspace(
                                splitDisplayMode = mode,
                                splitRatio = ratio,
                                onSplitDisplayModeChange = { mode = it },
                                onSplitRatioChange = { ratio = it },
                                pdfPanelContent = movableDoc,
                                aiPanelContent = { m -> Box(m) { Text("AI") } },
                                showTopControlBar = false,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
        }
        verifyPenToolbarVisibleAndBounded("BeforeRotate_Portrait")
        isWide = true
        composeTestRule.waitForIdle()
        val paneBounds = composeTestRule.onNodeWithTag("pdf_viewer_pane").getUnclippedBoundsInRoot()
        val tbNode = composeTestRule.onNodeWithTag("pdf_annotation_toolbar")
        tbNode.assertIsDisplayed()
        val tbBounds = tbNode.getUnclippedBoundsInRoot()
        println("[AfterRotate_Landscape] pane=$paneBounds toolbar=$tbBounds")
        assertTrue(tbBounds.left >= paneBounds.left - 1.dp && tbBounds.right <= paneBounds.right + 1.dp)
        assertTrue(tbBounds.bottom <= paneBounds.bottom + 1.dp)
        composeTestRule.onNodeWithTag("pdf_toolbar_drag_handle").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_toolbar_resize_handle").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun minimizedPenPillAllowsStylusDrawingAndRestoresInLandscapeRtl() {
        val addedAnnotations = mutableStateListOf<PdfPageAnnotation>()
        val hostViewHolder = arrayOfNulls<android.view.View>(1)
        var page by mutableStateOf(1)
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                StudyCompanionTheme(darkTheme = false) {
                    hostViewHolder[0] = LocalView.current
                    var mode by remember { mutableStateOf(WorkspaceSplitDisplayMode.SPLIT) }
                    var ratio by remember { mutableFloatStateOf(0.56f) }
                    Box(Modifier.size(1280.dp, 800.dp)) {
                        PdfSplitWorkspace(
                            splitDisplayMode = mode,
                            splitRatio = ratio,
                            onSplitDisplayModeChange = { mode = it },
                            onSplitRatioChange = { ratio = it },
                            pdfPanelContent = { mod ->
                                PdfViewerPane(
                                    selectedFile = sampleFile,
                                    currentPageNumber = page,
                                    totalPages = 5,
                                    currentPageEntity = samplePage,
                                    renderedBitmap = null,
                                    isRendering = false,
                                    language = AppLanguage.AR,
                                    allDocumentPages = listOf(samplePage),
                                    fileAnnotations = addedAnnotations.toList(),
                                    onAddAnnotation = { addedAnnotations.add(it) },
                                    onPreviousPage = {},
                                    onNextPage = {},
                                    onExplainThisPage = {},
                                    onExplainSelectedSnippet = {},
                                    subjectTitle = "تشريح",
                                    workspaceFiles = listOf(sampleFile),
                                    onBack = {},
                                    onCreateQuickNote = {},
                                    modifier = mod
                                )
                            },
                            aiPanelContent = { m -> Box(m) { Text("AI") } },
                            showTopControlBar = false,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
        verifyPenToolbarVisibleAndBounded("MinimizedPill_Setup")

        // Minimize toolbar -> restore pill appears via FloatingCornerDockableOverlay
        composeTestRule.onNodeWithTag("pdf_toolbar_minimize_button").performClick()
        composeTestRule.waitForIdle()
        val paneBounds = composeTestRule.onNodeWithTag("pdf_viewer_pane").getUnclippedBoundsInRoot()
        val pill = composeTestRule.onNodeWithTag("pdf_toolbar_restore_fab")
        pill.assertIsDisplayed()
        composeTestRule.mainClock.advanceTimeBy(3500)
        composeTestRule.onNodeWithTag("pdf_reading_controls_bar").assertDoesNotExist()
        val pillBounds = pill.getUnclippedBoundsInRoot()
        assertTrue(pillBounds.left >= paneBounds.left - 1.dp && pillBounds.right <= paneBounds.right + 1.dp)
        assertTrue(pillBounds.top >= paneBounds.top - 1.dp && pillBounds.bottom <= paneBounds.bottom + 1.dp)

        // Stylus stroke MUST pass through FloatingCornerDockableOverlay to the PDF page!
        val listBounds = composeTestRule.onNodeWithTag("pdf_continuous_pages_list").getUnclippedBoundsInRoot()
        val density = composeTestRule.density.density
        val startX = ((listBounds.left.value + listBounds.right.value) * 0.5f - 60f) * density
        val endX = ((listBounds.left.value + listBounds.right.value) * 0.5f + 60f) * density
        val drawY = ((listBounds.top.value + listBounds.bottom.value) * 0.5f) * density
        dispatchStylusStroke(hostViewHolder[0]!!, startX, drawY, endX, drawY + 30f * density)
        composeTestRule.waitForIdle()
        assertTrue(
            "Stylus stroke must commit even while minimized pen pill is shown!",
            addedAnnotations.isNotEmpty()
        )

        // Only page changes reveal navigation, including with the dock minimized.
        composeTestRule.runOnIdle { page = 2 }
        composeTestRule.mainClock.advanceTimeBy(500L)
        composeTestRule.onNodeWithTag("pdf_reading_controls_bar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_page_navigator_button").assertIsDisplayed()
        // Restoring the pen must not dismiss navigation or prevent its timeout.
        pill.performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("pdf_annotation_toolbar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_reading_controls_bar").assertIsDisplayed()
        composeTestRule.mainClock.advanceTimeBy(3600L)
        composeTestRule.onNodeWithTag("pdf_reading_controls_bar").assertDoesNotExist()
        composeTestRule.onNodeWithTag("pdf_page_navigator_button").assertDoesNotExist()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun penToolbarDragHandleMovesWithFingerAndClampsInLandscapeRtl() {
        var readerOpen by mutableStateOf(true)
        composeTestRule.setContent {
            if (!readerOpen) return@setContent
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                StudyCompanionTheme(darkTheme = false) {
                    var mode by remember { mutableStateOf(WorkspaceSplitDisplayMode.SPLIT) }
                    var ratio by remember { mutableFloatStateOf(0.56f) }
                    Box(Modifier.size(1280.dp, 800.dp)) {
                        PdfSplitWorkspace(
                            splitDisplayMode = mode,
                            splitRatio = ratio,
                            onSplitDisplayModeChange = { mode = it },
                            onSplitRatioChange = { ratio = it },
                            pdfPanelContent = { mod ->
                                PdfViewerPane(
                                    selectedFile = sampleFile,
                                    currentPageNumber = 1,
                                    totalPages = 5,
                                    currentPageEntity = samplePage,
                                    renderedBitmap = null,
                                    isRendering = false,
                                    language = AppLanguage.AR,
                                    allDocumentPages = listOf(samplePage),
                                    onPreviousPage = {},
                                    onNextPage = {},
                                    onExplainThisPage = {},
                                    onExplainSelectedSnippet = {},
                                    subjectTitle = "تشريح",
                                    workspaceFiles = listOf(sampleFile),
                                    onBack = {},
                                    onCreateQuickNote = {},
                                    modifier = mod
                                )
                            },
                            aiPanelContent = { m -> Box(m) { Text("AI") } },
                            showTopControlBar = false,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
        verifyPenToolbarVisibleAndBounded("DragRTL_Setup")
        val paneBounds = composeTestRule.onNodeWithTag("pdf_viewer_pane").getUnclippedBoundsInRoot()
        val page = composeTestRule.onNodeWithTag("pdf_page_surface_1")
        val beforePage = page.getUnclippedBoundsInRoot()
        val beforeDrag = composeTestRule.onNodeWithTag("pdf_annotation_toolbar").getUnclippedBoundsInRoot()

        // Drag side grip downward by 120px and left by 60px -> toolbar must move down and left (1:1 physical direction)
        composeTestRule.onNodeWithTag("pdf_toolbar_drag_handle").performTouchInput {
            down(center)
            moveBy(Offset(-20f, 40f))
            moveBy(Offset(-20f, 40f))
            moveBy(Offset(-20f, 40f))
            up()
        }
        composeTestRule.waitForIdle()
        val afterPage = page.getUnclippedBoundsInRoot()
        assertTrue("Dock drag must leave the page in place", beforePage == afterPage)
        val afterDrag = composeTestRule.onNodeWithTag("pdf_annotation_toolbar").getUnclippedBoundsInRoot()
        println("[DragRTL] before=$beforeDrag after=$afterDrag pane=$paneBounds")
        assertTrue(
            "Dragging down in RTL landscape must move toolbar down (before=${beforeDrag.top}, after=${afterDrag.top})",
            afterDrag.top > beforeDrag.top + 10.dp
        )
        assertTrue(
            "Dragging left in RTL landscape must move toolbar left or keep clamped left (before=${beforeDrag.left}, after=${afterDrag.left})",
            afterDrag.left <= beforeDrag.left + 1.dp
        )
        assertTrue(afterDrag.left >= paneBounds.left - 1.dp && afterDrag.right <= paneBounds.right + 1.dp)
        assertTrue(afterDrag.top >= paneBounds.top - 1.dp && afterDrag.bottom <= paneBounds.bottom + 1.dp)

        // Dispose the reader completely to ensure placement survives beyond rememberSaveable.
        composeTestRule.runOnIdle { readerOpen = false }
        composeTestRule.onNodeWithTag("pdf_annotation_toolbar").assertDoesNotExist()
        composeTestRule.runOnIdle { readerOpen = true }
        composeTestRule.waitForIdle()
        val reopened = composeTestRule.onNodeWithTag("pdf_annotation_toolbar").getUnclippedBoundsInRoot()
        assertTrue("Dock should reopen at the dragged height", kotlin.math.abs(reopened.top.value - afterDrag.top.value) < 2f)
        assertTrue("Dock should reopen at the dragged horizontal position", kotlin.math.abs(reopened.left.value - afterDrag.left.value) < 2f)
    }

    @Test
    @Config(sdk = [36], qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun penToolbarWorksInTabletLandscapeSplitLtrAndDrawsStylusStroke() {
        val addedAnnotations = mutableStateListOf<PdfPageAnnotation>()
        val hostViewHolder = arrayOfNulls<android.view.View>(1)
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                StudyCompanionTheme(darkTheme = false) {
                    hostViewHolder[0] = LocalView.current
                    var mode by remember { mutableStateOf(WorkspaceSplitDisplayMode.SPLIT) }
                    var ratio by remember { mutableFloatStateOf(0.56f) }
                    Box(Modifier.size(1280.dp, 800.dp)) {
                        PdfSplitWorkspace(
                            splitDisplayMode = mode,
                            splitRatio = ratio,
                            onSplitDisplayModeChange = { mode = it },
                            onSplitRatioChange = { ratio = it },
                            pdfPanelContent = { mod ->
                                PdfViewerPane(
                                    selectedFile = sampleFile,
                                    currentPageNumber = 1,
                                    totalPages = 5,
                                    currentPageEntity = samplePage,
                                    renderedBitmap = null,
                                    isRendering = false,
                                    language = AppLanguage.EN,
                                    allDocumentPages = listOf(samplePage),
                                    fileAnnotations = addedAnnotations.toList(),
                                    onAddAnnotation = { addedAnnotations.add(it) },
                                    onPreviousPage = {},
                                    onNextPage = {},
                                    onExplainThisPage = {},
                                    onExplainSelectedSnippet = {},
                                    subjectTitle = "Anatomy",
                                    workspaceFiles = listOf(sampleFile),
                                    onBack = {},
                                    onCreateQuickNote = {},
                                    modifier = mod
                                )
                            },
                            aiPanelContent = { m -> Box(m) { Text("AI") } },
                            showTopControlBar = false,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
        verifyPenToolbarVisibleAndBounded("TabletLandscapeSplitLTR_xhdpi")
        val listBounds = composeTestRule.onNodeWithTag("pdf_continuous_pages_list").getUnclippedBoundsInRoot()
        val tbBounds = composeTestRule.onNodeWithTag("pdf_annotation_toolbar").getUnclippedBoundsInRoot()
        val density = composeTestRule.density.density
        val startX = ((listBounds.left.value + listBounds.right.value) * 0.5f - 60f) * density
        val endX = ((listBounds.left.value + listBounds.right.value) * 0.5f + 60f) * density
        val drawY = (tbBounds.bottom.value + 80f).coerceAtMost(listBounds.bottom.value - 40f) * density
        dispatchStylusStroke(hostViewHolder[0]!!, startX, drawY, endX, drawY + 40f * density)
        composeTestRule.waitForIdle()
        assertTrue("Stylus stroke must commit in tablet landscape LTR split!", addedAnnotations.isNotEmpty())
    }
    @Test
    @Config(sdk = [36], qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun dividerTapSwapsPanelsAndKeepsTheDocumentShare() {
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                StudyCompanionTheme(darkTheme = false) {
                    PdfSplitWorkspace(
                        splitDisplayMode = WorkspaceSplitDisplayMode.SPLIT, splitRatio = .64f,
                        onSplitDisplayModeChange = {}, onSplitRatioChange = {},
                        pdfPanelContent = { Box(it.testTag("swap_pdf")) },
                        aiPanelContent = { Box(it.testTag("swap_ai")) },
                        showTopControlBar = false
                    )
                }
            }
        }
        val pdf = composeTestRule.onNodeWithTag("swap_pdf")
        val ai = composeTestRule.onNodeWithTag("swap_ai")
        val before = pdf.getUnclippedBoundsInRoot()
        assertTrue(before.left > ai.getUnclippedBoundsInRoot().left)
        composeTestRule.onNodeWithTag("split_workspace_draggable_divider").performTouchInput { click() }
        composeTestRule.mainClock.advanceTimeBy(600)
        composeTestRule.onNodeWithTag("swap_reader_panels").performClick()
        composeTestRule.waitForIdle()
        val after = pdf.getUnclippedBoundsInRoot()
        assertTrue(after.left < ai.getUnclippedBoundsInRoot().left)
        assertTrue(kotlin.math.abs((after.right - after.left).value - (before.right - before.left).value) < 2f)
    }

    @Test
    @Config(sdk = [36], qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun paperSelectionMatchesCreationInLtr() {
        var result = ""
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                StudyCompanionTheme(darkTheme = false) {
                    com.example.ui.components.materials.NewNotebookCreatorDialog(
                        isWhiteboard = false, language = AppLanguage.EN, onDismiss = {},
                        onConfirm = { _, template, paper, count -> result = "${template.name}:${paper.name}:$count" }
                    )
                }
            }
        }
        composeTestRule.onNodeWithTag("notebook_live_preview").assertExists()
        composeTestRule.onNodeWithTag("template_GRID").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("template_GRID").assertIsSelected()
        composeTestRule.onNodeWithTag("paper_color_SOFT_DARK").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("notebook_confirm_create_button").performScrollTo().performClick()
        composeTestRule.runOnIdle { assertTrue(result == "GRID:SOFT_DARK:6") }
    }

    @Test
    @Config(sdk = [36], qualifiers = "w800dp-h1280dp-port-xhdpi")
    fun whiteboardUsesLandscapePreviewInRtl() {
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                StudyCompanionTheme(darkTheme = true) {
                    com.example.ui.components.materials.NewNotebookCreatorDialog(
                        isWhiteboard = true, language = AppLanguage.AR, onDismiss = {},
                        onConfirm = { _, _, _, _ -> }
                    )
                }
            }
        }
        composeTestRule.onNodeWithTag("template_BLANK").assertIsSelected()
        val bounds = composeTestRule.onNodeWithTag("notebook_live_preview").getUnclippedBoundsInRoot()
        assertTrue(bounds.right - bounds.left > bounds.bottom - bounds.top)
    }

    private fun verifyPhysicalPlacement(direction: LayoutDirection) {
        var saved = ""
        val sample = if (direction == LayoutDirection.Rtl) "اختبار" else "Knowra"
        val placement = com.example.ui.components.ObjectPlacement().apply { text = true }
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                StudyCompanionTheme(darkTheme = false) {
                    Box(Modifier.fillMaxSize().testTag("placement_test")) {
                        com.example.ui.components.PlacementOverlay(placement, direction == LayoutDirection.Rtl,
                            pages = { listOf(com.example.domain.pdf.PageViewportRect(4, 50f, 60f, 800f, 600f)) },
                            onCommitText = { saved = it }, save = {}, delete = {})
                    }
                }
            }
        }
        val pane = composeTestRule.onNodeWithTag("placement_test")
        pane.performTouchInput { click(Offset(20f, 320f)) }
        composeTestRule.runOnIdle { assertTrue(placement.active && placement.anchor == null) }
        pane.performTouchInput { click(Offset(250f, 360f)) }
        composeTestRule.runOnIdle {
            val (page, point) = requireNotNull(placement.anchor)
            assertTrue(page == 4 && placement.active)
            assertTrue(kotlin.math.abs(point.x - .25f) < .001f && kotlin.math.abs(point.y - .5f) < .001f)
        }
        composeTestRule.onNodeWithTag("page_inline_text").performTextInput(sample)
        composeTestRule.onNodeWithTag("confirm_add_text_note_button").performClick()
        composeTestRule.runOnIdle { assertTrue(saved == sample && !placement.active) }
    }

    @Test
    @Config(sdk = [36], qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun placeTextOnTabletInLtr() = verifyPhysicalPlacement(LayoutDirection.Ltr)

    @Test
    @Config(sdk = [36], qualifiers = "w800dp-h1280dp-port-xhdpi")
    fun placeTextOnTabletInRtl() = verifyPhysicalPlacement(LayoutDirection.Rtl)

    @Test
    fun subjectLongPressKeepsActionsOnReleaseAndDraggingDoesNotOpenThem() {
        var opened = false
        var drops = 0
        composeTestRule.setContent {
            StudyCompanionTheme(darkTheme = false) {
                com.example.ui.components.materials.SidebarSubjectItemRow(
                    subject = com.example.data.remote.StudySubject(id = "a", title = "Anatomy"),
                    parentFolderId = null, isNestedInFolder = false, isSelected = false,
                    isDocDropHovered = false, isBeingDragged = false, docCount = 4,
                    strings = com.example.core.stringsFor(AppLanguage.AR), isAr = true,
                    canMoveToFolder = false, onSelect = {}, onOpenWorkspace = { opened = true },
                    onMoveToFolder = null, onRemoveFromFolder = null, onEditSubject = {},
                    onRequestDeleteSubject = {}, onRegisterDocDropZone = null,
                    onDragStart = { _, _, _ -> }, onDragMove = {}, onDragEnd = { drops++ }, onDragCancel = {}
                )
            }
        }
        val row = composeTestRule.onNodeWithTag("sidebar_folder_a")
        row.performTouchInput { longClick() }
        composeTestRule.mainClock.advanceTimeBy(500)
        val action = composeTestRule.onNodeWithText("فتح مساحة الدراسة")
        action.assertExists()
        action.assertIsDisplayed()
        action.performClick()
        composeTestRule.waitForIdle()
        assertTrue(opened && drops == 0)
        row.performTouchInput {
            down(center)
            advanceEventTime(800)
            moveBy(Offset(90f, 0f))
            moveBy(Offset(20f, 0f))
            up()
        }
        composeTestRule.waitForIdle()
        action.assertDoesNotExist()
        assertTrue(drops == 1)
    }
}
