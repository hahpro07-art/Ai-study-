package com.example

import com.example.domain.pdf.*
import com.example.ui.components.PdfLiveDrawingState
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PdfDrawHoldTest {
    private fun square(): List<NormalizedStrokePoint> {
        val vertices = listOf(.2f to .2f, .5f to .2f, .5f to .5f, .2f to .5f, .2f to .2f)
        return vertices.zipWithNext().flatMap { (a,b) ->
            (0..5).map { n ->
                val f = n / 5f
                NormalizedStrokePoint(a.first + (b.first - a.first) * f, a.second + (b.second - a.second) * f)
            }
        }
    }

    private fun start(enabled: Boolean): Pair<PdfLiveDrawingState, Long> {
        val state = PdfLiveDrawingState()
        val p = square()
        state.startStroke(PdfPageAnnotation(subjectId = "s", pdfFileId = "f", pageNumber = 1,
            tool = PdfAnnotationTool.FOUNTAIN_PEN), p.first(), holdShapeEnabled = enabled,
            pageAspectRatio = 1f, nowMs = 100L)
        var time = 100L
        p.drop(1).forEach { time += 30L; state.appendStrokePoint(it, nowMs = time) }
        return state to time
    }

    @Test fun regularPenSnapsOnlyAfterHoldingAndSavesOneCrispShape() {
        val (state, time) = start(true)
        assertFalse(state.tryHoldShape(time + 100L))
        assertNull(state.heldShapePreview)
        assertTrue(state.tryHoldShape(time + 550L))
        val preview = state.heldShapePreview!!
        assertEquals(preview.first(), preview.last())
        val final = state.finishStroke(autoShapeEnabled = true, nowMs = time + 600L)!!
        assertEquals(PdfAnnotationTool.SHAPE_TOOL, final.tool)
        assertEquals(preview, final.points)
        assertEquals(1, state.resolveEffectivePageAnnotations(1, emptyList()).size)
    }

    @Test fun releaseCanSnapWithoutHoldingTheTip() {
        val (fast, time) = start(false)
        assertEquals(PdfAnnotationTool.SHAPE_TOOL, fast.finishStroke(autoShapeEnabled = true, nowMs = time + 100L)!!.tool)
    }

    @Test fun quickReleaseAndDisabledOptionKeepHandwriting() {
        val (fast, time) = start(true)
        assertEquals(PdfAnnotationTool.FOUNTAIN_PEN, fast.finishStroke(autoShapeEnabled = false, nowMs = time + 100L)!!.tool)
        val (disabled, later) = start(false)
        assertFalse(disabled.tryHoldShape(later + 700))
        assertEquals(PdfAnnotationTool.FOUNTAIN_PEN, disabled.finishStroke(nowMs = later + 750)!!.tool)
    }

    @Test fun imperfectPhysicalSquareSurvivesHeldTipJitterOnPortraitAndLandscape() {
        for (aspect in listOf(.707f, 1.414f)) {
            val left = .25f
            val top = .25f
            val width = .22f / aspect
            val vertices = listOf(
                NormalizedStrokePoint(left, top),
                NormalizedStrokePoint(left + width, top + .006f),
                NormalizedStrokePoint(left + width - .008f, top + .227f),
                NormalizedStrokePoint(left - .006f, top + .22f),
                NormalizedStrokePoint(left + .022f, top + .012f)
            )
            val points = vertices.zipWithNext().flatMap { (a, b) ->
                (0..10).map { n ->
                    val f = n / 10f
                    NormalizedStrokePoint(a.x + (b.x-a.x)*f, a.y + (b.y-a.y)*f)
                }
            }
            val state = PdfLiveDrawingState()
            state.startStroke(PdfPageAnnotation(subjectId = "s", pdfFileId = "f", pageNumber = 1,
                tool = PdfAnnotationTool.FOUNTAIN_PEN), points.first(), true, aspect, 100L)
            var now = 100L
            points.drop(1).forEach { now += 20; state.appendStrokePoint(it, stabilization = .8f, nowMs = now) }
            assertTrue(state.tryHoldShape(now + 500L))
            val preview = state.heldShapePreview!!
            val last = points.last()
            state.appendStrokePoint(last.copy(x = last.x + .004f), nowMs = now + 510)
            assertEquals(preview, state.heldShapePreview)
            val result = state.finishStroke(nowMs = now + 520)!!
            assertEquals(preview, result.points)
            val widthPhysical = (result.points.maxOf { it.x } - result.points.minOf { it.x }) * aspect
            val heightPhysical = result.points.maxOf { it.y } - result.points.minOf { it.y }
            assertEquals(widthPhysical, heightPhysical, .0001f)
        }
    }

    @Test fun stickyNoteColorsUseExistingStorageAndPreserveLegacyTitles() {
        val legacy = "ملاحظتي: Chapter 1"
        assertEquals(legacy, StickyNoteStyle.title(legacy))
        assertEquals(StickyNoteStyle.DEFAULT_TEXT_COLOR, StickyNoteStyle.textColor(legacy))
        val encoded = StickyNoteStyle.encode(legacy, 0xff1e40afL)
        assertEquals(legacy, StickyNoteStyle.title(encoded))
        assertEquals(0xff1e40afL, StickyNoteStyle.textColor(encoded))
        assertEquals(legacy, StickyNoteStyle.encode(legacy, StickyNoteStyle.DEFAULT_TEXT_COLOR))
    }

    @Test fun predictionDoesNotChangeInputAndAvoidsSharpCorners() {
        val p = listOf(NormalizedStrokePoint(.1f,.1f), NormalizedStrokePoint(.12f,.1f), NormalizedStrokePoint(.14f,.1f))
        val tip = InkMotionPrediction.tip(p)!!
        assertTrue(tip.x > p.last().x && tip.x - p.last().x <= .0081f)
        assertEquals(3, p.size)
        assertNull(InkMotionPrediction.tip(p.take(2) + NormalizedStrokePoint(.12f,.15f)))
    }

    @Test fun hiddenLayersAndBookmarksAreNeverRenderedAsInk() {
        val state = PdfLiveDrawingState()
        val ink = PdfPageAnnotation(subjectId = "s", pdfFileId = "f", pageNumber = 1, points = square())
        val highlight = ink.copy(id = "hi", tool = PdfAnnotationTool.HIGHLIGHTER)
        val bookmark = pageBookmark("s", "f", 1)
        val saved = listOf(ink, highlight, bookmark)
        assertTrue(bookmark.isPageBookmark)
        assertEquals(listOf(ink, highlight), state.resolveEffectivePageAnnotations(1, saved))
        state.setVisibleInkLayers(setOf(PdfInkLayer.INK))
        assertEquals(listOf(ink), state.resolveEffectivePageAnnotations(1, saved))
        state.setVisibleInkLayers(PdfInkLayer.entries.toSet())
        assertEquals(listOf(ink, highlight), state.resolveEffectivePageAnnotations(1, saved))
        assertEquals(3, saved.size)
    }

    @Test fun threeDimensionalWireframesStayInsideDragBounds() {
        for (kind in listOf(ShapeToolKind.CUBE, ShapeToolKind.CYLINDER, ShapeToolKind.CONE)) {
            val pts = ShapeRecognitionEngine.generateShapePoints(kind, NormalizedStrokePoint(.2f,.3f), NormalizedStrokePoint(.8f,.9f))
            assertTrue(pts.size >= 10)
            assertTrue(pts.all { it.x in 0.1999f..0.8001f && it.y in 0.2999f..0.9001f })
        }
    }
}
