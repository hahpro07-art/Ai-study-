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
    fun arabicLettersFollowPageCoordinatesRegardlessOfStreamOrder() {
        val points = listOf(30f to "ا", 20f to "ه", 10f to "ل", 0f to "ا")
        for (order in listOf(points, points.reversed())) {
            assertEquals("اهلا", PdfTextSelectionEngine.arabicByPosition("الها", order))
        }
        assertEquals("اهلا ATP 123 أهلاً", PdfTextSelectionEngine.toggleArabicOrder("الها ATP 123 اًلهأ"))
        assertEquals("اهلا", PdfTextSelectionEngine.arabicByPosition("اهلا", listOf(1f to "اهلا")))
    }

    @Test
    fun zoomOutRetainsFocalPageAndOffset() {
        val anchor = com.example.domain.pdf.PdfZoomPinchAnchor(5, .6f, 1000f, 1000f, 1f)
        val math = com.example.domain.pdf.PdfZoomAnchorMath
        val pos = math.computeAnchoredScrollPosition(anchor, .65f, 200f)
        assertEquals(5, pos.firstVisibleItemIndex)
        assertEquals(190, pos.firstVisibleItemScrollOffset)
        val previous = math.computeAnchoredScrollPosition(anchor, .65f, 1100f, 0f)
        assertEquals(3, previous.firstVisibleItemIndex)
        assertEquals(590, previous.firstVisibleItemScrollOffset)
    }

    @Test
    fun nativeLogicalArabicWordDoesNotUseVisualGlyphOrder() {
        assertEquals("اهلا", PdfTextSelectionEngine.nativeLogicalWord("اهلا"))
        assertEquals("ATP123", PdfTextSelectionEngine.nativeLogicalWord("ATP123"))
        assertEquals(null, PdfTextSelectionEngine.nativeLogicalWord("اهلا وسهلا"))
    }

    @Test
    fun nativeArabicSelectionUsesPdfBoxLogicalText() = runTest {
        val pdfFile = File(tempDir, "arabic.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            val font = requireNotNull(javaClass.getResourceAsStream("/fonts/DejaVuSans-Arabic-subset.ttf")).use {
                com.tom_roush.pdfbox.pdmodel.font.PDType0Font.load(doc, it)
            }
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(font, 18f)
                cs.newLineAtOffset(100f, 700f)
                // PDF glyph order is visual; PDFBox delivers logical Unicode in writeString.
                cs.showText("الها")
                cs.endText()
            }
            doc.save(pdfFile)
        }
        val layout = PdfTextSelectionEngine.extractPageTextLayout(pdfFile, "arabic_native", 1)
        val word = layout.words.single()
        val selection = PdfTextSelectionEngine.expandSelection(layout, word.indexInPage, PdfSelectionScope.WORD)!!
        assertEquals("اهلا", PdfTextSelectionEngine.extractSelectedText(layout, selection))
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

    @Test
    fun exactHitTesting_returnsNullInBlankMarginsAndLocksHandleToCurrentLine() = runTest {
        val pdfFile = File(tempDir, "margins_and_lines.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 12f)
                cs.newLineAtOffset(72f, 700f)
                cs.showText("Alpha beta gamma delta epsilon")
                cs.newLineAtOffset(0f, -22f)
                cs.showText("First second third fourth fifth")
                cs.endText()
            }
            doc.save(pdfFile)
        }

        val layout = PdfTextSelectionEngine.extractPageTextLayout(pdfFile, "doc_strict_1", 1)
        // Tapping far empty bottom margin must NEVER accidentally snap to distant words
        val blankBottomHit = PdfTextSelectionEngine.findWordAt(layout, normX = 0.50f, normY = 0.85f)
        org.junit.Assert.assertNull(blankBottomHit)
        // Tapping blank top header must return null
        val blankTopHit = PdfTextSelectionEngine.findWordAt(layout, normX = 0.10f, normY = 0.02f)
        org.junit.Assert.assertNull(blankTopHit)

        // Handle tracking near line 1 horizontal edge must remain locked to line 1 instead of jumping to line 2
        val line1 = layout.lines[0]
        val line1MidY = line1.bounds.y + line1.bounds.height * 0.5f
        val endOfLine1WordIdx = PdfTextSelectionEngine.findNearestWordIndex(
            layout = layout,
            normX = (line1.bounds.right + 0.06f).coerceAtMost(0.98f),
            normY = line1MidY
        )
        assertNotNull(endOfLine1WordIdx)
        assertEquals(line1.wordIndices.last, endOfLine1WordIdx)

        // Dragging vertically down to line 2 tracks cleanly to line 2
        val line2 = layout.lines[1]
        val line2MidY = line2.bounds.y + line2.bounds.height * 0.5f
        val line2FirstWord = layout.words[line2.wordIndices.first]
        val line2HitIdx = PdfTextSelectionEngine.findNearestWordIndex(
            layout = layout,
            normX = line2FirstWord.bounds.x + line2FirstWord.bounds.width * 0.5f,
            normY = line2MidY
        )
        assertEquals(line2FirstWord.indexInPage, line2HitIdx)
    }

    @Test
    fun pageJumpParser_handlesAsciiArabicIndicClampingAndInvalidInputs() {
        val valid = com.example.ui.components.PdfPageJumpParser.parse("25", totalPages = 120)
        assertEquals(com.example.ui.components.PdfPageJumpParser.Result.Jump(25, wasClamped = false), valid)

        // Arabic-Indic numerals ٢٥ -> 25
        val arabicIndic = com.example.ui.components.PdfPageJumpParser.parse("٢٥", totalPages = 120)
        assertEquals(com.example.ui.components.PdfPageJumpParser.Result.Jump(25, wasClamped = false), arabicIndic)

        // Out-of-range page clamps cleanly to totalPages
        val clamped = com.example.ui.components.PdfPageJumpParser.parse("999", totalPages = 120)
        assertEquals(com.example.ui.components.PdfPageJumpParser.Result.Jump(120, wasClamped = true), clamped)

        // Blank, zero, negative, and non-numeric inputs are cleanly rejected
        assertEquals(com.example.ui.components.PdfPageJumpParser.Result.Invalid, com.example.ui.components.PdfPageJumpParser.parse("", 120))
        assertEquals(com.example.ui.components.PdfPageJumpParser.Result.Invalid, com.example.ui.components.PdfPageJumpParser.parse("0", 120))
        assertEquals(com.example.ui.components.PdfPageJumpParser.Result.Invalid, com.example.ui.components.PdfPageJumpParser.parse("-5", 120))
        assertEquals(com.example.ui.components.PdfPageJumpParser.Result.Invalid, com.example.ui.components.PdfPageJumpParser.parse("12abc", 120))

        // Live input filter strips non-digits and converts Arabic-Indic digits
        assertEquals("48", com.example.ui.components.PdfPageJumpParser.filterDigits("p.٤٨!"))
    }

    @Test
    fun floatingCornerSnapAndGeometry_dockToAllFourCornersAndClampOnResize() {
        assertEquals(
            com.example.domain.pdf.PdfFloatingCorner.TOP_LEFT,
            com.example.domain.pdf.PdfFloatingCorner.snapToNearest(100f, 100f, 1000f, 1600f)
        )
        assertEquals(
            com.example.domain.pdf.PdfFloatingCorner.TOP_RIGHT,
            com.example.domain.pdf.PdfFloatingCorner.snapToNearest(850f, 120f, 1000f, 1600f)
        )
        assertEquals(
            com.example.domain.pdf.PdfFloatingCorner.BOTTOM_LEFT,
            com.example.domain.pdf.PdfFloatingCorner.snapToNearest(120f, 1400f, 1000f, 1600f)
        )
        assertEquals(
            com.example.domain.pdf.PdfFloatingCorner.BOTTOM_RIGHT,
            com.example.domain.pdf.PdfFloatingCorner.snapToNearest(900f, 1400f, 1000f, 1600f)
        )

        // Same-corner vertical auto-stacking keeps both pills visible and non-overlapping inside viewport
        val (penX, penY) = com.example.ui.components.FloatingCornerGeometry.computeCornerOffsetPx(
            corner = com.example.domain.pdf.PdfFloatingCorner.BOTTOM_RIGHT,
            viewportWidthPx = 800f,
            viewportHeightPx = 1200f,
            itemWidthPx = 160f,
            itemHeightPx = 44f,
            edgeMarginPx = 16f,
            extraVerticalStackOffsetPx = 0f
        )
        val (undoX, undoY) = com.example.ui.components.FloatingCornerGeometry.computeCornerOffsetPx(
            corner = com.example.domain.pdf.PdfFloatingCorner.BOTTOM_RIGHT,
            viewportWidthPx = 800f,
            viewportHeightPx = 1200f,
            itemWidthPx = 140f,
            itemHeightPx = 44f,
            edgeMarginPx = 16f,
            extraVerticalStackOffsetPx = 56f
        )
        assertEquals(800f - 160f - 16f, penX, 0.5f)
        assertEquals(1200f - 44f - 16f, penY, 0.5f)
        assertTrue(undoY < penY - 44f)
        assertTrue(undoX >= 0f && undoY >= 0f)

        // Split-screen compact viewport clamping never leaves negative or off-screen coordinates
        val (clampedX, clampedY) = com.example.ui.components.FloatingCornerGeometry.computeCornerOffsetPx(
            corner = com.example.domain.pdf.PdfFloatingCorner.BOTTOM_RIGHT,
            viewportWidthPx = 220f,
            viewportHeightPx = 180f,
            itemWidthPx = 160f,
            itemHeightPx = 44f,
            edgeMarginPx = 16f,
            extraVerticalStackOffsetPx = 56f
        )
        assertTrue(clampedX in 0f..(220f - 160f))
        assertTrue(clampedY in 0f..(180f - 44f))
    }
}
