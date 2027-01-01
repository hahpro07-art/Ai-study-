package com.example

import com.example.domain.pdf.*
import com.example.domain.rag.NormalizedPdfRect
import org.junit.Assert.*
import org.junit.Test

class ReaderInkRegressionTest {
    @Test fun inkRasterNeverUpscalesOnTabletOrZoom() {
        val quality = com.example.ui.components.InkRasterQuality
        assertTrue(quality.canBake(720f, 1080f))
        assertFalse(quality.canBake(1080f, 1920f))
        assertFalse(quality.canBake(1920f, 1080f))
        assertFalse(quality.canBake(720f, 1120.1f))
        assertFalse(quality.canBake(Float.NaN, 500f))
    }

    @Test fun videoEdgesResizeWithoutMovingOppositeEdgesOrLeavingViewport() {
        val initial = com.example.ui.components.pdf.ReaderVideoBounds(100f, 80f, 400f, 300f)
        val resized = initial.resize(-1, -1, 1000f, 1000f, 1000f, 700f, 240f, 190f)
        assertEquals(240f, resized.width, .001f)
        assertEquals(190f, resized.height, .001f)
        assertEquals(500f, resized.x + resized.width, .001f)
        assertEquals(380f, resized.y + resized.height, .001f)
        val expanded = initial.resize(1, 1, 1000f, 1000f, 1000f, 700f, 240f, 190f)
        assertEquals(1000f, expanded.x + expanded.width, .001f)
        assertEquals(700f, expanded.y + expanded.height, .001f)
    }


    @Test fun penAngleChangesPressureWithoutMovingTheTip() {
        val pen = PenToolSettings(PdfAnnotationTool.BRUSH_PEN, nibContrast = 1f, nibAngle = 0f)
        val a = NormalizedStrokePoint(.3f,.4f)
        val b = a.copy(x = .5f)
        assertTrue(pen.sample(b,a,.7f).pressure < pen.copy(nibAngle = 90f).sample(b,a,.7f).pressure)
        assertEquals(b.x,pen.sample(b,a,.7f).x,0f)
    }

    @Test fun arrowRequiresTwoWings() {
        val a = NormalizedStrokePoint(.1f,.4f)
        val tip = a.copy(x = .7f)
        val upper = NormalizedStrokePoint(.6f,.34f)
        val lower = upper.copy(y=.46f)
        assertNotNull(ShapeRecognitionEngine.trySnapFreehandToShape(listOf(a,tip,upper,tip,lower),1f))
        assertNull(ShapeRecognitionEngine.trySnapFreehandToShape(listOf(a,tip,upper,tip,upper),1f))
    }

    @Test fun stabilityDampsJitterWithoutDroppingEndpoints() {
        val points = (0..40).map { NormalizedStrokePoint(.2f + it*.003f, if (it%2==0) .502f else .498f) }
        val smooth = StrokeStabilizer.stabilizeCompletedStroke(points, 1f)
        assertEquals(points.first(), smooth.first())
        assertEquals(points.last(), smooth.last())
        assertEquals(points, StrokeStabilizer.stabilizeCompletedStroke(points, 0f))
        assertTrue(smooth[1].y > points[1].y)
        assertEquals(points[1], StrokeStabilizer.smoothLivePoint(points[0], points[1], 0f))
    }

    @Test fun arabicOrderPreservesNumbersAndEnglish() {
        assertEquals("اهلا", PdfTextSelectionEngine.automaticArabicOrder("اهلا"))
        assertEquals("الدرس PDF 12", PdfTextSelectionEngine.automaticArabicOrder("سردلا PDF 12"))
        assertEquals("الدرس PDF 12", PdfTextSelectionEngine.automaticArabicOrder("الدرس PDF 12"))
    }

    @Test fun exactHitOnArabicWordSurvivesReversedNeighbours() {
        val words = listOf("سردلا", "الأرض", "مويلا", "باتكلا").mapIndexed { i, word ->
            PdfTextWord(i, 0, word, NormalizedPdfRect(.1f * i, .1f, .1f, .05f), .15f, true)
        }
        val layout = PdfPageTextLayout("d", 1, words, emptyList(), PdfTextExtractionSource.PDF_NATIVE_COORDINATES)
        val selection = PdfTextSelectionRange("d", 1, 1, 1)
        assertEquals(1, PdfTextSelectionEngine.findWordAt(layout, .101f, .12f)?.indexInPage)
        assertEquals("الأرض", PdfTextSelectionEngine.extractSelectedText(layout, selection))
        assertEquals("الدرس ⟦الأرض⟧ اليوم الكتاب", PdfTextSelectionEngine.selectionContext(layout, selection))
    }

    @Test fun shortArabicSelectionUsesTheWholeLineDirection() {
        val words = listOf("سردلا", "باتك", "مويلا", "PDF").mapIndexed { i, word ->
            PdfTextWord(i, 0, word, NormalizedPdfRect(.1f * i, .1f, .1f, .05f), .15f, true)
        }
        val layout = PdfPageTextLayout("d", 1, words, emptyList(), PdfTextExtractionSource.PDF_NATIVE_COORDINATES)
        assertEquals("كتاب", PdfTextSelectionEngine.extractSelectedText(layout, PdfTextSelectionRange("d", 1, 1, 1)))
        assertEquals("كتاب اليوم", PdfTextSelectionEngine.extractSelectedText(layout, PdfTextSelectionRange("d", 1, 1, 2)))
        assertEquals("الدرس كتاب اليوم", PdfTextSelectionEngine.extractSelectedText(layout, PdfTextSelectionRange("d", 1, 0, 2)))
    }

    @Test fun rejectedLinksAndValidPublicVideos() {
        assertNull(ReaderMediaAttachment.embedUrl("https://youtube.com.example.org/watch?v=abcdefghijk"))
        assertNull(ReaderMediaAttachment.embedUrl("file:///foo"))
        assertNotNull(ReaderMediaAttachment.embedUrl("https://youtu.be/abcdefghijk?t=10"))
        assertNotNull(ReaderMediaAttachment.embedUrl("https://t.me/channel/123"))
    }

    @Test fun loopsAreNotRectanglesAndTriangleRetainsOrientation() {
        val a = NormalizedStrokePoint(.2f,.2f)
        val b = a.copy(x=.6f)
        val c = a.copy(y=.5f)
        assertNull(ShapeRecognitionEngine.trySnapFreehandToShape(listOf(a,b,c,a,b,c,a)))
        assertTrue(ShapeRecognitionEngine.trySnapFreehandToShape(listOf(a,b,c,a))!!.contains(c))
    }
}
