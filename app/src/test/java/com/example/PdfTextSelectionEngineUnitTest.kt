package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.domain.pdf.PdfSelectionScope
import com.example.domain.pdf.PdfTextExtractionSource
import com.example.domain.pdf.PdfTextSelectionEngine
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PdfTextSelectionEngineUnitTest {

    private lateinit var tempDir: File

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        PDFBoxResourceLoader.init(context)
        PdfTextSelectionEngine.clearAllCache()
        tempDir = kotlin.io.path.createTempDirectory("pdf_sel_test_").toFile()
    }

    @After
    fun tearDown() {
        PdfTextSelectionEngine.clearAllCache()
        tempDir.deleteRecursively()
    }

    @Test
    fun nativePdfExtraction_selectsWordsSentencesParagraphsAndBuildsMarkupPoints() = runTest {
        val pdfFile = File(tempDir, "lecture.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 12f)
                cs.newLineAtOffset(56f, 760f)
                cs.showText("Mitochondria synthesize ATP during aerobic respiration. Oxidative phosphorylation drives proton flow.")
                cs.newLineAtOffset(0f, -18f)
                cs.showText("NADH donates high-energy electrons to Complex I across the inner membrane.")
                cs.newLineAtOffset(0f, -54f) // Clear paragraph break
                cs.showText("Glycolysis occurs inside the cytosol independently of molecular oxygen.")
                cs.endText()
            }
            doc.save(pdfFile)
        }

        val layout = PdfTextSelectionEngine.extractPageTextLayout(
            pdfFile = pdfFile,
            pdfFileId = "doc_bio_1",
            pageNumber = 1
        )
        assertEquals(PdfTextExtractionSource.PDF_NATIVE_COORDINATES, layout.source)
        assertTrue(layout.words.size >= 20)
        assertTrue(layout.lines.size >= 3)

        val targetWord = layout.words.first { it.text.contains("Oxidative") }
        val hitWord = PdfTextSelectionEngine.findWordAt(
            layout = layout,
            normX = targetWord.bounds.x + targetWord.bounds.width * 0.5f,
            normY = targetWord.bounds.y + targetWord.bounds.height * 0.5f
        )
        assertNotNull(hitWord)
        assertEquals(targetWord.indexInPage, hitWord!!.indexInPage)

        // Word scope
        val wordRange = PdfTextSelectionEngine.expandSelection(layout, targetWord.indexInPage, PdfSelectionScope.WORD)!!
        assertEquals(targetWord.text, PdfTextSelectionEngine.extractSelectedText(layout, wordRange))

        // Sentence scope (should capture second sentence without leaking first sentence ending in period)
        val sentenceRange = PdfTextSelectionEngine.expandSelection(layout, targetWord.indexInPage, PdfSelectionScope.SENTENCE)!!
        val sentenceText = PdfTextSelectionEngine.extractSelectedText(layout, sentenceRange)
        assertTrue(sentenceText.contains("Oxidative"))
        assertTrue(sentenceText.contains("proton flow."))
        assertTrue(!sentenceText.contains("Mitochondria"))

        // Paragraph scope (should stay in paragraph 1 and exclude paragraph 2 "Glycolysis")
        val paraRange = PdfTextSelectionEngine.expandSelection(layout, targetWord.indexInPage, PdfSelectionScope.PARAGRAPH)!!
        val paraText = PdfTextSelectionEngine.extractSelectedText(layout, paraRange)
        assertTrue(paraText.contains("Mitochondria"))
        assertTrue(paraText.contains("Complex I"))
        assertTrue(!paraText.contains("Glycolysis"))

        val lineRects = PdfTextSelectionEngine.computeSelectionLineRects(layout, paraRange)
        assertTrue(lineRects.isNotEmpty())
        val markupPoints = PdfTextSelectionEngine.selectionRectsToMarkupPoints(lineRects, 0.5f)
        assertEquals(lineRects.size * 2, markupPoints.size)
        assertTrue(markupPoints.all { it.x in 0f..1f && it.y in 0f..1f })
    }

    @Test
    fun ocrOverlayFallback_handlesArabicRtlAndScannedPages() = runTest {
        val arabicOcr = """
            التنفس الخلوي ينتج جزيئات الطاقة في الميتوكوندريا.
            هل تستهلك مرحلة تحلل السكر الأكسجين؟ لا تحتاج للأكسجين.
        """.trimIndent()

        val layout = PdfTextSelectionEngine.extractPageTextLayout(
            pdfFile = File(tempDir, "missing_scanned.pdf"),
            pdfFileId = "doc_scanned_ar",
            pageNumber = 1,
            fallbackOcrText = arabicOcr
        )

        assertEquals(PdfTextExtractionSource.OCR_OVERLAY_COORDINATES, layout.source)
        assertEquals(2, layout.lines.size)
        assertTrue(layout.lines.all { it.isRtl })

        val questionWord = layout.words.first { it.text.contains("تحتاج") }
        val sentence = PdfTextSelectionEngine.expandSelection(layout, questionWord.indexInPage, PdfSelectionScope.SENTENCE)!!
        val selected = PdfTextSelectionEngine.extractSelectedText(layout, sentence)
        assertTrue(selected.contains("لا تحتاج للأكسجين"))
        assertTrue(!selected.contains("هل تستهلك"))
    }

    @Test
    fun cacheInvalidation_clearsPerDocumentEntries() = runTest {
        val pdfFile = File(tempDir, "rotated.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            page.rotation = 90
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 14f)
                cs.newLineAtOffset(80f, 500f)
                cs.showText("Rotated biology lecture notes content")
                cs.endText()
            }
            doc.save(pdfFile)
        }

        val first = PdfTextSelectionEngine.extractPageTextLayout(pdfFile, "doc_rot_1", 1)
        assertTrue(first.words.isNotEmpty())
        assertTrue(first.words.all { it.bounds.x in 0f..1f && it.bounds.y in 0f..1f })

        PdfTextSelectionEngine.clearCacheForDocument("doc_rot_1")
        val second = PdfTextSelectionEngine.extractPageTextLayout(pdfFile, "doc_rot_1", 1)
        assertEquals(first.words.size, second.words.size)
    }
}
