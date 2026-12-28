package com.example

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.domain.pdf.PdfPageTextLayout
import com.example.domain.pdf.PdfTextExtractionSource
import com.example.domain.pdf.PdfTextSelectionRange
import com.example.domain.pdf.PdfTextWord
import com.example.domain.rag.NormalizedPdfRect
import com.example.ui.components.PdfGestureState
import com.example.ui.components.PdfPageTextSelectionLayer
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1280dp-h800dp-land-mdpi")
class PdfSelectionHandlesTest {
    @get:Rule val compose = createComposeRule()

    @Test fun arabicInterfaceEnglishWord() = verifyHandles(LayoutDirection.Rtl, false)
    @Test fun englishInterfaceArabicWord() = verifyHandles(LayoutDirection.Ltr, true)
    @Test fun shortArabicWordAtRightEdge() = verifyHandles(LayoutDirection.Rtl, true, true)
    @Test fun shortEnglishWordAtRightEdge() = verifyHandles(LayoutDirection.Ltr, false, true)

    private fun verifyHandles(direction: LayoutDirection, rtl: Boolean, edge: Boolean = false) {
        val bounds = if (edge) NormalizedPdfRect(.995f, .98f, .005f, .02f)
            else NormalizedPdfRect(.1f, .2f, .2f, .04f)
        val word = PdfTextWord(0, 0, if (rtl) "علم" else "science", bounds, bounds.bottom, rtl)
        val layout = PdfPageTextLayout("doc", 1, listOf(word), emptyList(), PdfTextExtractionSource.PDF_NATIVE_COORDINATES)
        val grabs = mutableListOf<Boolean>()
        val drags = mutableListOf<Pair<Boolean, Offset>>()
        val gestures = PdfGestureState()
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                PdfPageTextSelectionLayer(
                    layout, PdfTextSelectionRange("doc", 1, 0, 0), gestures,
                    onDragHandle = { start, x, y -> drags.add(start to Offset(x, y)) },
                    onHandleDragStart = { grabs.add(it) },
                    modifier = Modifier.size(1000.dp, 600.dp).testTag("page")
                )
            }
        }
        val page = compose.onNodeWithTag("page").fetchSemanticsNode().boundsInRoot
        for (start in listOf(true, false)) {
            val tag = if (start) "pdf_selection_handle_start" else "pdf_selection_handle_end"
            val handle = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
            val right = start == rtl
            val expectedX = if (edge) page.width - handle.width * (if (right) .5f else 1.5f)
                else page.width * (if (right) bounds.right else bounds.x)
            assertEquals(expectedX, handle.center.x - page.left, 1f)
            compose.onNodeWithTag("page").performTouchInput {
                down(handle.center - page.topLeft)
                moveBy(Offset(-10f, -5f))
                up()
            }
        }
        compose.runOnIdle {
            assertEquals(listOf(true, false), grabs)
            for (start in grabs) {
                val target = drags.last { it.first == start }.second
                val anchorX = if (start == rtl) bounds.right else bounds.x
                assertEquals(anchorX - 10f / page.width, target.x, .001f)
                assertEquals(bounds.y + bounds.height / 2 - 5f / page.height, target.y, .001f)
            }
        }
    }
}
