package com.example

import com.example.domain.pdf.*
import org.junit.Assert.*
import org.junit.Test

class ReaderInkRegressionTest {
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
        assertEquals("الدرس PDF 12", PdfTextSelectionEngine.automaticArabicOrder("سردلا PDF 12"))
        assertEquals("الدرس PDF 12", PdfTextSelectionEngine.automaticArabicOrder("الدرس PDF 12"))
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
