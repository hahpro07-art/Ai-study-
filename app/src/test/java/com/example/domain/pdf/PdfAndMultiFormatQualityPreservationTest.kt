package com.example.domain.pdf

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.ExifInterface
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PdfStorageManager
import com.example.domain.ecosystem.IncomingDocumentIntentHandler
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.Charset
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PdfAndMultiFormatQualityPreservationTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(app)
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun createRichVectorAndImagePdf(target: File): Pair<Int, Int> {
        val embeddedW = 1200
        val embeddedH = 900
        val bmp = Bitmap.createBitmap(embeddedW, embeddedH, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(32, 96, 200))
        }
        PDDocument().use { doc ->
            // Page 1: US Letter portrait with vector text, vector rect/line, and 1200x900 lossless image
            val page1 = PDPage(PDRectangle(612f, 792f))
            doc.addPage(page1)
            val imgObj = LosslessFactory.createFromImage(doc, bmp)
            PDPageContentStream(doc, page1).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA_BOLD, 18f)
                cs.newLineAtOffset(48f, 730f)
                cs.showText("ScholarAI Vector Sharpness Check 100%")
                cs.endText()

                // Vector graphics primitives (rectangle + diagonal line)
                cs.setStrokingColor(0.1f, 0.4f, 0.8f)
                cs.setLineWidth(2.5f)
                cs.addRect(48f, 650f, 300f, 45f)
                cs.moveTo(48f, 650f)
                cs.lineTo(348f, 695f)
                cs.stroke()

                cs.drawImage(imgObj, 48f, 200f, 420f, 315f)
            }

            // Page 2: A4 landscape to verify mixed page geometry preservation
            val page2 = PDPage(PDRectangle(842f, 595f))
            doc.addPage(page2)
            PDPageContentStream(doc, page2).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 14f)
                cs.newLineAtOffset(40f, 540f)
                cs.showText("Landscape vector diagram slide")
                cs.endText()
            }
            doc.save(target)
        }
        bmp.recycle()
        return embeddedW to embeddedH
    }

    @Test
    fun pdfImport_preservesExactBytesDimensionsEmbeddedImagesVectorStreamsAndSelectableText(): Unit = runBlocking {
        val originalPdf = File.createTempFile("orig_lecture", ".pdf")
        try {
            val (expectedImgW, expectedImgH) = createRichVectorAndImagePdf(originalPdf)
            val originalBytes = originalPdf.readBytes()
            val originalHash = sha256(originalBytes)

            val storage = PdfStorageManager(app)
            val copied = storage.copyPdfFromUri(Uri.fromFile(originalPdf))
            val importedFile = copied.localFile
            assertTrue(importedFile.exists())

            // 1. Exact byte integrity & original file size (no recompression/modification)
            assertEquals(originalBytes.size.toLong(), importedFile.length())
            val importedBytes = importedFile.readBytes()
            assertEquals(originalHash, sha256(importedBytes))
            assertArrayEquals(originalBytes, importedBytes)

            // 2. Also verify incoming external intent staging preserves exact bytes when PdfRenderer is available
            val renderer = PdfPageRenderer()
            val viewIntent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                setDataAndType(Uri.fromFile(originalPdf), "application/pdf")
            }
            val payload = try {
                IncomingDocumentIntentHandler.parseAndStageIntent(
                    context = app,
                    intent = viewIntent,
                    existingFiles = emptyList(),
                    knownReadingPagesByFileId = emptyMap(),
                    pageRenderer = renderer
                )
            } catch (_: Throwable) {
                // Robolectric API 36 lacks native libpdfium PdfProcessor.create()
                null
            }
            if (payload is com.example.domain.ecosystem.IncomingIntentPayload.OpenExternalPdf) {
                val staged = payload.file
                assertEquals(originalHash, staged.contentHash)
                assertEquals(originalBytes.size.toLong(), staged.sizeBytes)
                staged.stagedTempFile?.let { stagedFile ->
                    assertEquals(originalHash, sha256(stagedFile.readBytes()))
                    stagedFile.delete()
                }
            }

            // 3. Compare original vs imported PDF structure: dimensions, embedded image resolution, vector streams, text
            PDDocument.load(importedFile).use { importedDoc ->
                assertEquals(2, importedDoc.numberOfPages)

                // Exact page dimensions preserved
                val box1 = importedDoc.getPage(0).mediaBox
                assertEquals(612f, box1.width, 0.1f)
                assertEquals(792f, box1.height, 0.1f)
                val box2 = importedDoc.getPage(1).mediaBox
                assertEquals(842f, box2.width, 0.1f)
                assertEquals(595f, box2.height, 0.1f)

                // Embedded image native resolution preserved (not rasterized/downsampled)
                val resources = importedDoc.getPage(0).resources
                val imageObjects = resources.xObjectNames
                    .mapNotNull { resources.getXObject(it) as? PDImageXObject }
                assertTrue("Expected native embedded PDImageXObject", imageObjects.isNotEmpty())
                val firstImg = imageObjects.first()
                assertEquals(expectedImgW, firstImg.width)
                assertEquals(expectedImgH, firstImg.height)

                // Vector graphics stream operators remain vector-based
                val streamBytes = importedDoc.getPage(0).contents.readBytes().toString(Charsets.ISO_8859_1)
                assertTrue("Vector rectangle operator 're' missing", streamBytes.contains(" re"))
                assertTrue("Vector stroke operator 'S' missing", streamBytes.contains("\nS") || streamBytes.contains(" S"))
                assertTrue("Vector text operator 'BT' missing", streamBytes.contains("BT"))

                // Sharp selectable Unicode text preserved cleanly
                val extracted = PDFTextStripper().getText(importedDoc)
                assertTrue(extracted.contains("ScholarAI Vector Sharpness Check 100%"))
                assertTrue(extracted.contains("Landscape vector diagram slide"))
            }

            // 4. Thumbnail call never modifies or overwrites the original imported PDF bytes
            try {
                renderer.renderThumbnailBitmap(importedFile, maxWidthPx = 280)
            } catch (_: Throwable) {
                // Native PdfRenderer unavailable in pure JVM Robolectric
            }
            assertEquals(originalHash, sha256(importedFile.readBytes()))

            importedFile.delete()
        } finally {
            originalPdf.delete()
        }
    }

    @Test
    fun pdfRenderCache_supportsAdaptiveHighResolutionZoomTiersUpTo3600px() {
        val phoneBase = 1080
        val zoom1 = PdfRenderCache.quantizeTargetWidthPx(phoneBase, 1.0f)
        val zoom15 = PdfRenderCache.quantizeTargetWidthPx(phoneBase, 1.45f)
        val zoom2 = PdfRenderCache.quantizeTargetWidthPx(phoneBase, 2.0f)
        val zoom3 = PdfRenderCache.quantizeTargetWidthPx(phoneBase, 3.0f)
        val zoom4 = PdfRenderCache.quantizeTargetWidthPx(phoneBase, 3.8f)

        assertEquals(1080, zoom1)
        assertTrue(zoom15 > zoom1)
        assertTrue(zoom2 >= 2048)
        assertTrue(zoom3 >= 2880)
        assertEquals(3600, zoom4)
    }

    @Test
    fun txtReader_preservesUtf8BomUtf16AndArabicWindows1256ExactLines() {
        val utf8BomFile = File.createTempFile("notes_bom", ".txt")
        val utf16File = File.createTempFile("notes_utf16", ".txt")
        val win1256File = File.createTempFile("notes_ar", ".txt")
        try {
            val content = "Line 1: محاضرة الفيزياء\nLine 2: E = mc^2\n\nLine 4 indented"
            val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
            utf8BomFile.writeBytes(bom + content.toByteArray(Charsets.UTF_8))
            assertEquals(content, MultiFormatDocumentExtractor.readTextPreservingEncoding(utf8BomFile))

            val leBom = byteArrayOf(0xFF.toByte(), 0xFE.toByte())
            utf16File.writeBytes(leBom + "Header\nRow\tValue".toByteArray(Charsets.UTF_16LE))
            assertEquals("Header\nRow\tValue", MultiFormatDocumentExtractor.readTextPreservingEncoding(utf16File))

            val arabicSample = "ملخص الدرس الأول في الكيمياء العضوية"
            val cp1256Bytes = arabicSample.toByteArray(Charset.forName("windows-1256"))
            win1256File.writeBytes(cp1256Bytes)
            assertEquals(arabicSample, MultiFormatDocumentExtractor.readTextPreservingEncoding(win1256File))
        } finally {
            utf8BomFile.delete()
            utf16File.delete()
            win1256File.delete()
        }
    }

    @Test
    fun imageDecodingAndScanToPdf_preserveResolutionAlphaExifAndLosslessImportBytes(): Unit = runBlocking {
        val pngFile = File.createTempFile("diagram_alpha", ".png")
        val exifJpgFile = File.createTempFile("camera_scan", ".jpg")
        val outPdfFile = File.createTempFile("scanned_pack", ".pdf")
        try {
            // Transparent 2200x1100 PNG diagram (>1440px)
            val srcPng = Bitmap.createBitmap(2200, 1100, Bitmap.Config.ARGB_8888).apply {
                setHasAlpha(true)
                eraseColor(Color.TRANSPARENT)
                setPixel(500, 300, Color.argb(180, 20, 110, 240))
            }
            FileOutputStream(pngFile).use { srcPng.compress(Bitmap.CompressFormat.PNG, 100, it) }
            srcPng.recycle()

            val copied = PdfStorageManager(app).copyPdfFromUri(Uri.fromFile(pngFile))
            assertEquals(DocumentFormat.IMAGE, copied.format)
            assertTrue(copied.localFile.name.endsWith(".png"))
            assertArrayEquals(pngFile.readBytes(), copied.localFile.readBytes())
            copied.localFile.delete()

            val viewBmp = MultiFormatDocumentExtractor.decodeImageForViewing(
                file = pngFile,
                maxDimensionPx = 2400,
                preserveTransparency = true
            )
            assertNotNull(viewBmp)
            assertEquals(2200, viewBmp!!.width)
            assertEquals(1100, viewBmp.height)
            assertEquals(Bitmap.Config.ARGB_8888, viewBmp.config)
            assertEquals(0, Color.alpha(viewBmp.getPixel(0, 0)))
            viewBmp.recycle()

            // Landscape bitmap with EXIF ROTATE_90 -> should report portrait dims and orient properly
            val landscapeScan = Bitmap.createBitmap(2100, 1000, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.WHITE)
            }
            FileOutputStream(exifJpgFile).use { landscapeScan.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            landscapeScan.recycle()
            ExifInterface(exifJpgFile.absolutePath).apply {
                setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
                saveAttributes()
            }

            val meta = MultiFormatDocumentExtractor.readImageMetadata(exifJpgFile)
            assertEquals(1000 to 2100, meta)

            val rotatedScan = MultiFormatDocumentExtractor.decodeImageForViewing(exifJpgFile, maxDimensionPx = 2400)
            assertNotNull(rotatedScan)
            assertEquals(1000, rotatedScan!!.width)
            assertEquals(2100, rotatedScan.height)
            rotatedScan.recycle()

            // Direct unit check on NotebookPdfGenerator EXIF matrix rotation + 2560px scan decoding
            val unrotated = Bitmap.createBitmap(800, 400, Bitmap.Config.ARGB_8888)
            val fixed = NotebookPdfGenerator.applyExifOrientation(unrotated, ExifInterface.ORIENTATION_ROTATE_90)
            assertEquals(400, fixed.width)
            assertEquals(800, fixed.height)
            fixed.recycle()

            val decodedPngForPdf = NotebookPdfGenerator.decodeSampledBitmapFromUri(
                context = app,
                uri = Uri.fromFile(pngFile),
                maxDimensionPx = 2560
            )
            assertNotNull(decodedPngForPdf)
            assertEquals(2200, decodedPngForPdf!!.width)
            assertEquals(1100, decodedPngForPdf.height)
            decodedPngForPdf.recycle()

            val decodedExifForPdf = NotebookPdfGenerator.decodeSampledBitmapFromUri(
                context = app,
                uri = Uri.fromFile(exifJpgFile),
                maxDimensionPx = 2560
            )
            assertNotNull(decodedExifForPdf)
            assertEquals(1000, decodedExifForPdf!!.width)
            assertEquals(2100, decodedExifForPdf.height)
            decodedExifForPdf.recycle()

            val pagesWritten = try {
                NotebookPdfGenerator.createPdfFromImageUris(
                    context = app,
                    uris = listOf(Uri.fromFile(pngFile), Uri.fromFile(exifJpgFile)),
                    targetFile = outPdfFile
                )
            } catch (e: IllegalStateException) {
                // Robolectric API 36 lacks native PdfDocument JNI (mNativeDocument == 0)
                if (e.message?.contains("closed") == true) null else throw e
            }
            if (pagesWritten != null) {
                assertEquals(2, pagesWritten)
                assertTrue(outPdfFile.exists() && outPdfFile.length() > 100L)
            }
        } finally {
            pngFile.delete()
            exifJpgFile.delete()
            outPdfFile.delete()
        }
    }
}
