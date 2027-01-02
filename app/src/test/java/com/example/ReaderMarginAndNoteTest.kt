package com.example

import com.example.data.local.PdfAnnotationRepository
import com.example.domain.pdf.*
import com.example.ui.components.PdfGestureState
import com.example.ui.components.PdfLiveDrawingState
import com.example.ui.components.StylusPointerMemory
import com.example.ui.components.StylusStrokeTracker
import com.example.ui.components.canContinuePdfStrokeAcrossPages
import com.example.ui.components.dispatchStylusSample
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

    @Test fun oneEraserGestureCrossesAdjacentPagesInBothDirectionsAndPreservesNotes() {
        for (mode in EraserBehaviorMode.entries) for (hardware in listOf(false, true)) for (down in listOf(false, true)) {
            val rects = listOf(PageViewportRect(1, 100f, 0f, 800f, 1000f, true),
                PageViewportRect(2, 100f, 1000f, 800f, 1000f, true))
            val ink = (1..2).associateWith { page ->
                val y = if (page == 1) .99f else .01f
                PdfPageAnnotation(subjectId = "s", pdfFileId = "f", pageNumber = page,
                    points = listOf(NormalizedStrokePoint(.495f, y), NormalizedStrokePoint(.505f, y)))
            }
            val notes = ink.mapValues { (_, ann) -> ann.copy(id = "note_${ann.pageNumber}", isStickyNote = true, textOverlay = "Keep") }
            val live = PdfLiveDrawingState()
            val tracker = StylusStrokeTracker(PdfGestureState(), StylusPointerMemory(), StylusPressureEraserController())
            val completed = mutableListOf<Int>()
            val start: (Int, NormalizedStrokePoint) -> Unit = { page, point ->
                live.beginEraserSession(page, listOf(ink.getValue(page), notes.getValue(page)))
                live.applyLiveEraseAt(point, .025f, mode)
            }
            val move: (Int, NormalizedStrokePoint) -> Unit = { page, point ->
                assertTrue(live.isErasingPage(page))
                live.applyLiveEraseAt(point, .025f, mode)
            }
            val end: (Int, Boolean) -> Unit = { page, continuing ->
                assertEquals(completed.isEmpty(), continuing)
                val diff = checkNotNull(live.commitEraserSession())
                assertEquals(page, diff.pageNumber)
                assertEquals(listOf(ink.getValue(page)), diff.deletedOriginals)
                assertTrue(diff.createdRemainders.isEmpty())
                completed.add(page)
                assertEquals(listOf(notes.getValue(page)), live.resolveEffectivePageAnnotations(page,
                    listOf(ink.getValue(page), notes.getValue(page))))
            }
            val allow = canContinuePdfStrokeAcrossPages(PdfAnnotationTool.ERASER, areaErase = false)
            for (y in if (down) listOf(980f, 1020f) else listOf(1020f, 980f)) {
                dispatchStylusSample(500f, y, 1f, 0f, true, PdfInteractionMode.PEN,
                    hardware, rects, tracker, allow, end, {}, {}, start, move, { _, _ -> }, { _, _ -> })
            }
            end(checkNotNull(tracker.currentPageNumber), false)
            assertEquals(if (down) listOf(1, 2) else listOf(2, 1), completed)
        }
        assertFalse(canContinuePdfStrokeAcrossPages(PdfAnnotationTool.ERASER, areaErase = true))
        assertFalse(canContinuePdfStrokeAcrossPages(PdfAnnotationTool.LASSO, areaErase = false))
        assertTrue(canContinuePdfStrokeAcrossPages(PdfAnnotationTool.FOUNTAIN_PEN, areaErase = false))
    }

    @Test fun documentEraserFootprintTouchesBothSheetsBeforeCenterCrossesSeam() {
        for (mode in EraserBehaviorMode.entries) for (zoom in listOf(.8f, 1f, 2f)) {
            val pages = listOf(PageViewportRect(1, -80f, -420f * zoom, 800f * zoom, 1000f * zoom, true),
                PageViewportRect(2, -80f, 580f * zoom, 800f * zoom, 1000f * zoom, true))
            val ink = (1..2).associateWith { page ->
                val y = if (page == 1) .995f else .005f
                PdfPageAnnotation(subjectId = "s", pdfFileId = "f", pageNumber = page,
                    points = listOf(NormalizedStrokePoint(.498f, y), NormalizedStrokePoint(.502f, y)))
            }
            val notes = ink.mapValues { (_, ann) -> ann.copy(id = "note_${ann.pageNumber}", isStickyNote = true, textOverlay = "Keep") }
            val distant = ink.getValue(2).copy(id = "distant", points = listOf(NormalizedStrokePoint(.5f,.2f)))
            val annotations = { p: Int -> listOf(ink.getValue(p), notes.getValue(p)) + listOf(distant).filter { it.pageNumber == p } }
            val live = PdfLiveDrawingState()
            live.beginDocumentEraserSession(false)
            // The pointer never enters page 2; the radius itself extends into it.
            live.applyDocumentEraseAt(1, NormalizedStrokePoint(.5f,.995f), pages, annotations, .025f, mode)
            assertTrue(live.isErasingPage(1))
            assertTrue(live.isErasingPage(2))
            assertEquals(listOf(notes.getValue(1)), live.resolveEffectivePageAnnotations(1, annotations(1)))
            assertEquals(setOf(notes.getValue(2), distant), live.resolveEffectivePageAnnotations(2, annotations(2)).toSet())
            assertTrue(checkNotNull(live.eraserCursorForPage(2)).y < 0f)
            val diff = live.commitDocumentEraserSession()
            assertEquals(ink.values.toSet(), diff.flatMap { it.deletedOriginals }.toSet())
            assertTrue(diff.flatMap { it.createdRemainders }.isEmpty())
            assertFalse(live.isDocumentErasing)
            assertFalse(live.resolveEffectivePageAnnotations(2, annotations(2)).contains(ink.getValue(2)))
            assertNull(live.eraserCursorForPage(2))
        }
    }

    @Test fun documentEraserCancellationRestoresEveryTouchedPage() {
        val pages = listOf(PageViewportRect(1, 0f, 0f, 800f, 1000f, true),
            PageViewportRect(2, 0f, 1000f, 800f, 1000f, true))
        val ink = (1..2).map { page -> PdfPageAnnotation(subjectId = "s", pdfFileId = "f", pageNumber = page,
            points = listOf(NormalizedStrokePoint(.5f, if (page == 1) .998f else .002f))) }
        val saved = { p: Int -> ink.filter { it.pageNumber == p } }
        val live = PdfLiveDrawingState()
        live.beginDocumentEraserSession(false)
        live.applyDocumentEraseAt(2, NormalizedStrokePoint(.5f,.001f), pages, saved, .025f, EraserBehaviorMode.WHOLE_STROKE)
        assertTrue(live.resolveEffectivePageAnnotations(1, saved(1)).isEmpty())
        live.cancelAllActive()
        for (page in 1..2) assertEquals(saved(page), live.resolveEffectivePageAnnotations(page, saved(page)))
        assertTrue(live.commitDocumentEraserSession().isEmpty())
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
