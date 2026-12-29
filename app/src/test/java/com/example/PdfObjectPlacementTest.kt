package com.example

import com.example.domain.pdf.*
import com.example.ui.components.*
import org.junit.Assert.*
import org.junit.Test

class PdfObjectPlacementTest {
    private val page = PageViewportRect(7, -240f, -100f, 1200f, 1600f)
    private fun photo(x: Float, y: Float) = PdfPageAnnotation(
        subjectId = "subject", pdfFileId = "doc", pageNumber = page.pageNumber,
        noteTitle = IMAGE_NOTE_MARKER, anchoredText = "jpeg",
        points = placeImage(page, NormalizedStrokePoint(x, y), 2f)
    )

    @Test fun tapAtVisiblePointUsesPannedPageAndPreservesAspect() {
        val point = page.toNormalizedPoint(360f, 700f)
        val b = photo(point.x, point.y).boundingBox
        assertEquals(.5f, b.centerX, .0001f)
        assertEquals(.5f, b.centerY, .0001f)
        assertEquals(2f, b.width * page.widthPx / (b.height * page.heightPx), .0001f)
    }

    @Test fun resizeThenMoveToEdgePreservesSizeAndIdentity() {
        val image = photo(.5f, .5f)
        val smaller = transformImage(image, -.2f, 0f, true)
        assertEquals(.2f, smaller.boundingBox.width, .0001f)
        val moved = transformImage(smaller, -1f, 1f, false)
        assertEquals(0f, moved.boundingBox.x, .0001f)
        assertEquals(1f, moved.boundingBox.bottom, .0001f)
        assertEquals(smaller.boundingBox.width, moved.boundingBox.width, .0001f)
        assertEquals(image.id, moved.id)
        assertEquals(image.anchoredText, moved.anchoredText)
        val expanded = transformImage(moved, 3f, 3f, true)
        assertTrue(expanded.points.all { it.x in 0f..1f && it.y in 0f..1f })
    }

    @Test fun placementAtCornerRemainsVisibleAndCancelDiscardsDraft() {
        val image = photo(1f, 1f)
        assertEquals(.4f, image.boundingBox.width, .0001f)
        assertEquals(1f, image.boundingBox.right, .0001f)
        val state = ObjectPlacement()
        state.edit(image)
        assertTrue(state.active)
        state.reset()
        assertFalse(state.active)
        assertNull(state.original)
    }

    @Test fun allCornersKeepOppositeCornerFixed() {
        val original = photo(.5f, .5f)
        val b = original.boundingBox
        for (left in listOf(true, false)) for (top in listOf(true, false)) {
            val scaled = transformImage(original, if (left) .1f else -.1f, 0f, true, left, top).boundingBox
            assertEquals(.3f, scaled.width, .0001f)
            assertEquals(b.height * .75f, scaled.height, .0001f)
            assertEquals(if (left) b.right else b.x, if (left) scaled.right else scaled.x, .0001f)
            assertEquals(if (top) b.bottom else b.y, if (top) scaled.bottom else scaled.y, .0001f)
        }
    }
}
