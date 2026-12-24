package com.example

import android.graphics.Bitmap
import com.example.core.PerformanceMonitor
import com.example.domain.office.DocxBlock
import com.example.domain.office.DocxDocument
import com.example.domain.office.DocxRun
import com.example.domain.office.DocxVisualParser
import com.example.domain.office.OfficeDocumentCache
import com.example.domain.office.OfficeWpsHtmlEngine
import com.example.domain.office.PptxRectNorm
import com.example.domain.office.PptxPresentation
import com.example.domain.office.PptxSlide
import com.example.domain.office.PptxSlideElement
import com.example.domain.office.PptxVisualParser
import com.example.domain.pdf.PdfPageRenderer
import com.example.domain.pdf.PdfRenderCache
import com.example.domain.pdf.PdfValidationResult
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase3PerformanceAndDocumentEngineTest {

    private lateinit var tempDir: File

    @Before
    fun setUp() {
        PerformanceMonitor.reset()
        OfficeDocumentCache.clear()
        OfficeDocumentCache.setMemoryBudgetBytes(OfficeDocumentCache.defaultBudgetBytes())
        tempDir = Files.createTempDirectory("knowra_phase3_test").toFile()
    }

    @After
    fun tearDown() {
        OfficeDocumentCache.clear()
        tempDir.deleteRecursively()
    }

    @Test
    fun pdfRenderCachePrefersSharperBitmapOverLowResPreview() {
        val cache = PdfRenderCache(maxMemoryBytes = 32L * 1024L * 1024L)
        val fileKey = "/docs/lecture.pdf@1000_2048"
        val lowRes = Bitmap.createBitmap(720, 960, Bitmap.Config.ARGB_8888)
        val sharpRes = Bitmap.createBitmap(1440, 1920, Bitmap.Config.ARGB_8888)

        cache.put(fileKey, pageIndexZeroBased = 0, bucketWidthPx = 720, bitmap = lowRes)
        cache.put(fileKey, pageIndexZeroBased = 0, bucketWidthPx = 1440, bitmap = sharpRes)

        // Preferred width 1080 is equidistant from 720 and 1440; must choose sharper 1440px bitmap!
        val chosen = cache.getBestAvailable(fileKey, pageIndexZeroBased = 0, preferredWidthPx = 1080)
        assertSame(sharpRes, chosen)

        // Exact lookup for 1080 must still return null so viewer knows to render exact bucket
        assertNull(cache.getExact(fileKey, pageIndexZeroBased = 0, bucketWidthPx = 1080, recordStats = false))
        assertSame(sharpRes, cache.getExact(fileKey, pageIndexZeroBased = 0, bucketWidthPx = 1440, recordStats = false))
    }

    @Test
    fun pdfRenderCacheInvalidatesVersionedKeysAndRespectsTrim() {
        val cache = PdfRenderCache(maxMemoryBytes = 16L * 1024L * 1024L)
        val path = "/docs/notes.pdf"
        val v1Key = "$path@100_500"
        val v2Key = "$path@200_600"
        val b1 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)
        val b2 = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)
        val other = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)

        cache.put(v1Key, 0, 720, b1)
        cache.put(v2Key, 0, 720, b2)
        cache.put("/docs/other.pdf@100_500", 0, 720, other)

        // Path-level invalidation clears all versioned entries for that file only
        cache.invalidateFile(path)
        assertNull(cache.getExact(v1Key, 0, 720, recordStats = false))
        assertNull(cache.getExact(v2Key, 0, 720, recordStats = false))
        assertNotNull(cache.getExact("/docs/other.pdf@100_500", 0, 720, recordStats = false))

        cache.trimToFraction(0f)
        assertEquals(0, cache.cachedEntryCount())
        assertEquals(0L, cache.currentUsageBytes())
    }

    @Test
    fun pdfPageRendererVersionKeyChangesWithModifiedTimeAndSizeAndHandlesCorruptFile() = runTest {
        val renderer = PdfPageRenderer()
        val f = File(tempDir, "sample.pdf").apply { writeBytes(ByteArray(32) { 0x41 }) }
        val key1 = renderer.fileVersionKey(f)

        f.writeBytes(ByteArray(64) { 0x42 })
        f.setLastModified(f.lastModified() + 5_000L)
        val key2 = renderer.fileVersionKey(f)
        assertTrue("Version key must change when file length or mtime changes", key1 != key2)

        // Seed cache under stale version, then validate corrupted PDF — must not crash and must invalidate
        val staleBmp = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888)
        renderer.renderCache.put(key1, 0, 720, staleBmp)
        val validation = renderer.validatePdf(f)
        assertTrue(validation is PdfValidationResult.Corrupted)
        assertNull(renderer.renderCache.getExact(key1, 0, 720, recordStats = false))

        // Verify trimMemory updates PerformanceMonitor
        renderer.trimMemory(aggressive = true)
        assertTrue(PerformanceMonitor.snapshot().trimMemoryEventsCount >= 1L)
    }

    @Test
    fun officeDocumentCacheInvalidatesOnModificationAndEvictsHtmlFirst() {
        val file = File(tempDir, "doc.docx").apply { writeText("v1") }
        val doc = DocxDocument(
            blocks = listOf(DocxBlock.Paragraph(runs = listOf(DocxRun("Hello KNOWRA"))))
        )
        OfficeDocumentCache.putDocx(file, doc)
        assertNotNull(OfficeDocumentCache.getDocx(file))
        assertEquals(1L, PerformanceMonitor.snapshot().officeCacheHits)

        // HTML payload is evicted before parsed document when trimming
        val htmlKey = "docx_${OfficeDocumentCache.versionKey(file)}_LIGHT_false_false_100"
        OfficeDocumentCache.putHtml(htmlKey, "<html>" + "x".repeat(4000) + "</html>")
        assertNotNull(OfficeDocumentCache.getHtml(htmlKey))
        OfficeDocumentCache.trimMemory(aggressive = false)
        assertNull(OfficeDocumentCache.getHtml(htmlKey))

        // Modifying file size invalidates cached DOCX automatically
        file.writeText("v2_updated_content_longer")
        file.setLastModified(file.lastModified() + 2_000L)
        assertNull(OfficeDocumentCache.getDocx(file))
        assertEquals(1L, PerformanceMonitor.snapshot().officeCacheMisses)
    }

    @Test
    fun docxParserCachesParsedResultAndFlagsUnsupportedFeaturesHonestly() = runTest {
        val docxFile = createMinimalDocx(
            file = File(tempDir, "equations.docx"),
            bodyXml = """
                <w:p><w:r><w:t>Physics Lecture 1</w:t></w:r></w:p>
                <m:oMathPara><m:oMath><m:r><m:t>E=mc^2</m:t></m:r></m:oMath></m:oMathPara>
            """.trimIndent()
        )

        val t0 = System.nanoTime()
        val first = DocxVisualParser.parse(docxFile, useCache = true)
        val firstMs = (System.nanoTime() - t0) / 1_000_000.0

        val t1 = System.nanoTime()
        val second = DocxVisualParser.parse(docxFile, useCache = true)
        val secondMs = (System.nanoTime() - t1) / 1_000_000.0

        println("Phase3Benchmark DOCX cold=${"%.2f".format(firstMs)}ms cached=${"%.2f".format(secondMs)}ms")

        assertTrue(first.blocks.isNotEmpty())
        assertSame("Second parse should hit OfficeDocumentCache", first, second)
        assertNotNull(first.warningMessage)
        assertTrue(first.warningMessage!!.contains("math equations", ignoreCase = true))

        // Corrupted zip handled gracefully
        val badFile = File(tempDir, "corrupt.docx").apply { writeBytes(ByteArray(128) { 0x13 }) }
        val corruptResult = DocxVisualParser.parse(badFile, useCache = true)
        assertTrue(corruptResult.blocks.isEmpty())
        assertNotNull(corruptResult.warningMessage)
    }

    @Test
    fun pptxParserDetectsUnsupportedMediaAndHtmlEngineRendersLineChartAsPolyline() = runTest {
        val pptxFile = createMinimalPptx(
            file = File(tempDir, "deck.pptx"),
            slideXml = """
                <p:sld xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                       xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
                  <p:cSld>
                    <p:spTree>
                      <p:sp>
                        <p:txBody>
                          <a:p><a:r><a:t>Slide Title</a:t></a:r></a:p>
                        </p:txBody>
                      </p:sp>
                      <p:videoFile/>
                    </p:spTree>
                  </p:cSld>
                </p:sld>
            """.trimIndent()
        )

        val t0 = System.nanoTime()
        val parsed = PptxVisualParser.parse(pptxFile, useCache = true)
        val firstMs = (System.nanoTime() - t0) / 1_000_000.0

        val t1 = System.nanoTime()
        val cached = PptxVisualParser.parse(pptxFile, useCache = true)
        val secondMs = (System.nanoTime() - t1) / 1_000_000.0

        println("Phase3Benchmark PPTX cold=${"%.2f".format(firstMs)}ms cached=${"%.2f".format(secondMs)}ms")

        assertEquals(1, parsed.slides.size)
        assertSame(parsed, cached)
        assertNotNull(parsed.warningMessage)
        assertTrue(parsed.warningMessage!!.contains("audio/video", ignoreCase = true))

        val presentationWithLineChart = PptxPresentation(
            slides = listOf(
                PptxSlide(
                    slideNumber = 1,
                    elements = listOf(
                        PptxSlideElement.Chart(
                            bounds = PptxRectNorm(0.1f, 0.1f, 0.8f, 0.6f),
                            title = "Growth",
                            chartKind = "LINE",
                            values = listOf(10f, 25f, 18f, 40f)
                        )
                    )
                )
            )
        )
        val html = OfficeWpsHtmlEngine.buildPptxHtml(presentationWithLineChart, isSystemDark = false, isAr = false)
        assertTrue("LINE charts should render SVG polyline", html.contains("<polyline"))
        assertTrue("LINE charts should render data point circles", html.contains("<circle"))
    }

    @Test
    fun performanceMonitorRecordsStartupMilestoneAndHitRates() {
        PerformanceMonitor.markAppProcessCreate()
        Thread.sleep(5L)
        PerformanceMonitor.markFirstUsableFrame()
        PerformanceMonitor.recordPdfCacheHit()
        PerformanceMonitor.recordPdfCacheHit()
        PerformanceMonitor.recordPdfCacheMiss()
        PerformanceMonitor.recordOfficeCacheHit()
        PerformanceMonitor.recordThumbnailCacheHit()
        PerformanceMonitor.recordThumbnailCacheMiss()

        val snap = PerformanceMonitor.snapshot()
        assertTrue(snap.coldStartFirstFrameMs >= 0L)
        assertEquals(66, snap.pdfCacheHitRatePercent)
        assertEquals(100, snap.officeCacheHitRatePercent)
        assertEquals(50, snap.thumbnailCacheHitRatePercent)
    }

    private fun createMinimalDocx(file: File, bodyXml: String): File {
        ZipOutputStream(FileOutputStream(file)).use { zos ->
            zos.putNextEntry(ZipEntry("word/document.xml"))
            val xml = buildString {
                appendLine("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
                appendLine("<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"")
                appendLine("""            xmlns:m="http://schemas.openxmlformats.org/officeDocument/2006/math">""")
                appendLine("""  <w:body>""")
                appendLine(bodyXml)
                appendLine("""    <w:sectPr><w:pgSz w:w="12240" w:h="15840"/></w:sectPr>""")
                appendLine("""  </w:body>""")
                append("""</w:document>""")
            }
            zos.write(xml.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
        return file
    }

    private fun createMinimalPptx(file: File, slideXml: String): File {
        ZipOutputStream(FileOutputStream(file)).use { zos ->
            zos.putNextEntry(ZipEntry("ppt/presentation.xml"))
            zos.write(
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <p:presentation xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
                  <p:sldSz cx="12192000" cy="6858000"/>
                </p:presentation>
                """.trimIndent().toByteArray(Charsets.UTF_8)
            )
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("ppt/slides/slide1.xml"))
            zos.write(slideXml.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
        return file
    }
}
