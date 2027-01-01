package com.example

import android.graphics.Bitmap
import com.example.domain.pdf.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReaderWindowAndSquareTest {
    @Test fun readerWarmsSevenFullPagesAndDropsRetiredPages() {
        val first = ReaderPageWindow.around(4, 20)
        val second = ReaderPageWindow.around(5, 20)
        assertEquals((1..7).toSet(), first.fullPages.toSet())
        assertEquals((2..8).toSet(), second.fullPages.toSet())
        assertTrue(first.previewPages.isEmpty())
        assertEquals((1..4).toSet(), ReaderPageWindow.around(1, 20).fullPages.toSet())
        assertEquals((17..20).toSet(), ReaderPageWindow.around(20, 20).fullPages.toSet())
        val cache = PdfRenderCache(32L * 1024 * 1024)
        val file = "reader"
        val bmp = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)
        cache.retainReaderWindow(file, first, 1080)
        first.fullPages.forEach { cache.put(file, it - 1, 1080, bmp) }
        assertEquals(7, cache.cachedEntryCount())
        cache.retainReaderWindow(file, second, 1080)
        cache.put(file, 0, 1080, bmp) // stale render completing after the window moved
        cache.put(file, 7, 1080, bmp)
        assertNull(cache.get(file, 0, 1080))
        assertNotNull(cache.get(file, 7, 1080))
        assertEquals(7, cache.cachedEntryCount())
        assertFalse(bmp.isRecycled)
    }

    @Test fun recommendedVideoDestinationIsCanonicalAndFirstPartyOnly() {
        val canonical = "https://www.youtube-nocookie.com/embed/abcdefghijk"
        assertEquals(canonical, ReaderMediaAttachment.recommendedVideoEmbed("https://www.youtube.com/watch?v=abcdefghijk&feature=related"))
        assertEquals(canonical, ReaderMediaAttachment.recommendedVideoEmbed("https://youtu.be/abcdefghijk"))
        assertEquals(canonical, ReaderMediaAttachment.recommendedVideoEmbed(canonical))
        assertNull(ReaderMediaAttachment.recommendedVideoEmbed("https://www.youtube.com.evil.example/watch?v=abcdefghijk"))
        assertNull(ReaderMediaAttachment.recommendedVideoEmbed("https://www.youtube.com@evil.example/watch?v=abcdefghijk"))
        assertNull(ReaderMediaAttachment.recommendedVideoEmbed("https://t.me/Channel1/25"))
    }

    @Test fun tiltedImperfectSquareHasEqualSidesRightAnglesAndClosureEvenInMargins() {
        for (aspect in listOf(.707f, 1.414f)) for (degrees in listOf(0, 24, 45)) {
            val angle = degrees * PI / 180
            val c = cos(angle).toFloat()
            val s = sin(angle).toFloat()
            val corners = listOf(-.13f to -.11f, .12f to -.12f, .125f to .12f,
                -.12f to .11f, -.13f to -.11f)
            val points = corners.zipWithNext().flatMap { (a,b) ->
                (0..10).map { i ->
                    val t = i / 10f
                    val u = a.first + (b.first-a.first)*t
                    val v = a.second + (b.second-a.second)*t
                    NormalizedStrokePoint(-.1f + (u*c-v*s)/aspect, .5f + u*s+v*c)
                }
            }
            val result = ShapeRecognitionEngine.trySnapFreehandToShape(points, aspect)!!
            assertEquals(21, result.size)
            assertEquals(result.first(), result.last())
            val edges = (0..3).map { i ->
                val a = result[i*5]; val b = result[(i+1)*5]
                (b.x-a.x)*aspect to b.y-a.y
            }
            val lengths = edges.map { hypot(it.first,it.second) }
            lengths.forEach { assertEquals(lengths[0], it, .0001f) }
            assertEquals(0f, edges[0].first*edges[1].first + edges[0].second*edges[1].second, .0001f)
            assertTrue(result.any { it.x < 0f })
        }
    }

    @Test fun circleAndTriangleRemainDistinctFromBox() {
        val circle = (0..80).map {
            val angle = 2*PI*it/80
            NormalizedStrokePoint(.5f+.2f*cos(angle).toFloat(), .5f+.2f*sin(angle).toFloat())
        }
        val circleResult = ShapeRecognitionEngine.trySnapFreehandToShape(circle, 1f)!!
        assertTrue(circleResult.size > 21)
        val triangle = listOf(NormalizedStrokePoint(.5f,.2f), NormalizedStrokePoint(.75f,.7f),
            NormalizedStrokePoint(.25f,.7f), NormalizedStrokePoint(.5f,.2f))
        assertEquals(4, ShapeRecognitionEngine.trySnapFreehandToShape(triangle, 1f)!!.size)
    }
}
