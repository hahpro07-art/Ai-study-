package com.example

import com.example.data.local.PdfAnnotationRepository
import com.example.domain.pdf.*
import com.example.ui.components.PdfGestureState
import com.example.ui.components.PdfLiveDrawingState
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReaderMarginAndNoteTest {
    @Test fun sideInkUsesPhysicalCoordinatesOnEitherPageAtTabletZoom() {
        for (width in listOf(1200f, 1920f)) {
            for (zoom in listOf(.65f, 1f, 2f)) {
                val w = width * zoom
                val left = (width - w) / 2
                val pages = listOf(PageViewportRect(1, left, -500f, w, 800f, true),
                    PageViewportRect(2, left, 302f, w, 800f, true))
                for (x in listOf(-.22f, .4f, 1.22f)) {
                    for (page in pages) {
                        val mapped = ContinuousPdfStylusMapper.mapViewportToPage(left + x * w,
                            page.topPx + 700f, pages)!!
                        assertEquals(page.pageNumber, mapped.pageNumber)
                        assertEquals(x, mapped.point.x, .0001f)
                    }
                }
            }
        }
        val office = PageViewportRect(1, 100f, 0f, 800f, 1000f)
        assertNull(ContinuousPdfStylusMapper.mapViewportToPage(0f, 250f, listOf(office)))
        assertEquals(0f, office.toNormalizedPoint(0f, 250f).x, 0f)
    }

    @Test fun panReachesBothMarginsWithoutUnboundedEmptySpace() {
        val state = PdfGestureState()
        state.writableMargins = true
        state.updateViewportSize(1200f, 820f)
        assertEquals(600f, state.computeMaxPanX(), .001f)
        state.applyHorizontalPan(5000f)
        assertEquals(600f, state.panOffsetX, .001f)
        state.applyHorizontalPan(-5000f)
        assertEquals(-600f, state.panOffsetX, .001f)
        state.writableMargins = false
        state.clampPanOffsets()
        assertEquals(0f, state.panOffsetX, 0f)
    }

    @Test fun signedInkSurvivesSmoothingSavingReopeningAndPageIsolation() {
        val points = (0..5).map { NormalizedStrokePoint(-.24f + it*.019f, .3f + it*.01f) }
        val live = PdfLiveDrawingState()
        val annotation = PdfPageAnnotation(subjectId = "s", pdfFileId = "f", pageNumber = 2,
            tool = PdfAnnotationTool.FOUNTAIN_PEN, points = points)
        live.startStroke(annotation, points.first(), nowMs = 100)
        points.drop(1).forEachIndexed { i, p -> live.appendStrokePoint(p, stabilization = .8f, nowMs = 130L + i * 30) }
        val finished = live.finishStroke(nowMs = 400)!!
        assertTrue(finished.points.all { it.x < 0f })
        assertEquals(2, finished.pageNumber)
        assertTrue(live.resolveEffectivePageAnnotations(1, emptyList()).isEmpty())
        assertEquals(1, live.resolveEffectivePageAnnotations(2, emptyList()).size)
        val decoded = PdfAnnotationRepository.decodePointsFromJson(finished.encodePointsJson())
        assertEquals(finished.points.size, decoded.size)
        decoded.zip(finished.points).forEach { (a,b) -> assertEquals(b.x, a.x, .0002f) }
        assertTrue(PdfAnnotationGeometry.unionAnnotationBounds(listOf(finished))!!.x < 0f)
    }

    @Test fun stickyNoteSurvivesBothEraserModes() {
        val note = PdfPageAnnotation(subjectId = "s", pdfFileId = "f", pageNumber = 2,
            isStickyNote = true, textOverlay = "Note", points = listOf(
                NormalizedStrokePoint(.2f,.2f), NormalizedStrokePoint(.5f,.5f)))
        for (mode in EraserBehaviorMode.entries) {
            val live = PdfLiveDrawingState()
            live.beginEraserSession(2, listOf(note))
            assertFalse(live.applyLiveEraseAt(NormalizedStrokePoint(.35f,.35f), .01f, mode))
            assertNull(live.commitEraserSession())
            assertEquals(listOf(note), live.resolveEffectivePageAnnotations(2, listOf(note)))
            assertEquals(listOf(note), PdfAnnotationGeometry.erasePartially(note, .35f, .35f, .01f))
        }
    }

    @Test fun noteTextFitsNarrowAndWideCardsInBothWritingDirections() {
        for (text in listOf("A long note with several lines. ".repeat(12), "ملاحظة طويلة للدراسة والتجربة ".repeat(12))) {
            for ((w,h) in listOf(90 to 65, 180 to 65, 260 to 180, 520 to 360)) {
                val layout = fitStickyNoteLayout(text, 0xff222222.toInt(), w, h.toFloat(), minOf(w,h)*.13f)
                assertTrue(layout.height <= h)
                assertEquals(text.length, layout.getLineEnd(layout.lineCount - 1))
                assertTrue((0 until layout.lineCount).all { layout.getEllipsisCount(it) == 0 })
            }
        }
    }
}
