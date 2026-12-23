package com.example.domain.office

import android.graphics.Color
import com.example.domain.ecosystem.DocxPaperTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OfficeWpsHtmlEngineTest {

    @Test
    fun buildDocxHtml_rendersPaginatedSheetsTblGridSpansRtlAndSanitizesLinks() {
        val doc = DocxDocument(
            headers = listOf("EE301 Circuits"),
            footers = listOf("University Press"),
            pageWidthPt = 595f,
            pageHeightPt = 842f,
            blocks = listOf(
                DocxBlock.Paragraph(
                    runs = listOf(
                        DocxRun(text = "المعادلات ", bold = true),
                        DocxRun(text = "BadLink", hyperlinkUrl = "javascript:alert(1)"),
                        DocxRun(text = " GoodLink", hyperlinkUrl = "https://example.edu/paper"),
                        DocxRun(text = " <injected>")
                    ),
                    headingLevel = 1,
                    isRtl = true
                ),
                DocxBlock.Table(
                    columnWeights = listOf(0.3f, 0.7f),
                    rows = listOf(
                        listOf(
                            DocxTableCell(
                                paragraphs = listOf(DocxBlock.Paragraph(runs = listOf(DocxRun("Merged Header")))),
                                colSpan = 2,
                                isHeader = true
                            )
                        ),
                        listOf(
                            DocxTableCell(
                                paragraphs = listOf(DocxBlock.Paragraph(runs = listOf(DocxRun("A1")))),
                                rowSpan = 2
                            ),
                            DocxTableCell(
                                paragraphs = listOf(DocxBlock.Paragraph(runs = listOf(DocxRun("B1"))))
                            )
                        ),
                        listOf(
                            DocxTableCell(
                                paragraphs = emptyList(),
                                isVerticalMergedContinuation = true
                            ),
                            DocxTableCell(
                                paragraphs = listOf(DocxBlock.Paragraph(runs = listOf(DocxRun("B2"))))
                            )
                        )
                    )
                ),
                DocxBlock.PageBreak(pageIndexAfter = 2),
                DocxBlock.Paragraph(runs = listOf(DocxRun("Page Two Body")))
            )
        )

        val html = OfficeWpsHtmlEngine.buildDocxHtml(
            document = doc,
            paperTheme = DocxPaperTheme.SEPIA,
            isSystemDark = false,
            isAr = true,
            fontScale = 1.2f
        )

        assertEquals(2, """class="wps-page"""".toRegex().findAll(html).count())
        assertTrue(html.contains("""dir="rtl""""))
        assertTrue(html.contains("&lt;injected&gt;"))
        assertFalse(html.contains("""href="javascript:"""))
        assertTrue(html.contains("""href="https://example.edu/paper""""))
        assertTrue(html.contains("<colgroup>"))
        assertTrue(html.contains("30.0%"))
        assertTrue(html.contains("70.0%"))
        assertTrue(html.contains("""colspan="2""""))
        assertTrue(html.contains("""rowspan="2""""))
        // Continuation cell is skipped: total <th>/<td> count is 4 (not 5)
        val cellTagCount = """<(th|td)\b""".toRegex().findAll(html).count()
        assertEquals(4, cellTagCount)
        assertTrue(html.contains("EE301 Circuits"))
        assertTrue(html.contains("University Press"))
        assertTrue(html.contains("function wpsSearch(q)"))
    }

    @Test
    fun buildPptxHtml_isolatesSvgFlipTransformAndRendersMarkersTablesChartsAndNotes() {
        val pres = PptxPresentation(
            slides = listOf(
                PptxSlide(
                    slideNumber = 1,
                    speakerNotes = "Explain Laplace transform & check <values>",
                    elements = listOf(
                        PptxSlideElement.Shape(
                            bounds = PptxRectNorm(0.05f, 0.05f, 0.4f, 0.25f),
                            kind = PptxShapeKind.RIGHT_ARROW,
                            fillColorArgb = Color.rgb(37, 99, 235),
                            gradientEndColorArgb = Color.rgb(14, 165, 233),
                            flipH = true,
                            paragraphs = listOf(
                                PptxParagraph(runs = listOf(PptxTextRun(text = "Readable Text")))
                            )
                        ),
                        PptxSlideElement.Shape(
                            bounds = PptxRectNorm(0.5f, 0.1f, 0.3f, 0.04f),
                            kind = PptxShapeKind.LINE,
                            strokeColorArgb = Color.BLACK,
                            hasHeadArrow = true,
                            hasTailArrow = true
                        ),
                        PptxSlideElement.Table(
                            bounds = PptxRectNorm(0.05f, 0.4f, 0.4f, 0.3f),
                            columnWeights = listOf(0.4f, 0.6f),
                            rows = listOf(
                                listOf(
                                    PptxTableCell(
                                        paragraphs = listOf(PptxParagraph(runs = listOf(PptxTextRun("Col")))),
                                        colSpan = 2
                                    )
                                )
                            )
                        ),
                        PptxSlideElement.Chart(
                            bounds = PptxRectNorm(0.5f, 0.4f, 0.45f, 0.4f),
                            title = "Pass Rate",
                            chartKind = "BAR",
                            categories = listOf("Q1", "Q2"),
                            values = listOf(80f, 95f)
                        )
                    )
                )
            )
        )

        val html = OfficeWpsHtmlEngine.buildPptxHtml(
            presentation = pres,
            isSystemDark = true,
            isAr = false
        )

        assertTrue(html.contains("""id="wps-slide-1""""))
        assertTrue(html.contains("<svg viewBox=\"0 0 100 100\""))
        assertTrue(html.contains("""<g transform="translate(100,0) scale(-1,1)">"""))
        assertTrue(html.contains("Readable Text"))
        assertTrue(html.contains("<marker "))
        assertTrue(html.contains("marker-start=\"url(#"))
        assertTrue(html.contains("marker-end=\"url(#"))
        assertTrue(html.contains("""colspan="2""""))
        assertTrue(html.contains("Pass Rate"))
        assertTrue(html.contains("""<details class="wps-notes">"""))
        assertTrue(html.contains("Explain Laplace transform &amp; check &lt;values&gt;"))
        assertTrue(html.contains("function wpsScrollToSlide(slideNum)"))
    }

    @Test
    fun buildXlsxHtml_rendersFrozenPanesMergedRangesHiddenRowsAndBridgeCallbacks() {
        val cells = mapOf(
            XlsxSheet.cellKey(0, 0) to XlsxCell(row = 0, col = 0, displayText = "ID", isBold = true),
            XlsxSheet.cellKey(0, 1) to XlsxCell(row = 0, col = 1, displayText = "Summary", isBold = true),
            XlsxSheet.cellKey(0, 2) to XlsxCell(row = 0, col = 2, displayText = ""),
            XlsxSheet.cellKey(1, 0) to XlsxCell(row = 1, col = 0, displayText = "101", isNumeric = true),
            XlsxSheet.cellKey(1, 1) to XlsxCell(row = 1, col = 1, displayText = "Hidden row note"),
            XlsxSheet.cellKey(2, 0) to XlsxCell(row = 2, col = 0, displayText = "102", isNumeric = true),
            XlsxSheet.cellKey(2, 1) to XlsxCell(row = 2, col = 1, displayText = "=A3*2", isFormula = true, formulaText = "A3*2")
        )
        val sheet = XlsxSheet(
            name = "Grades",
            rowCount = 3,
            colCount = 3,
            cells = cells,
            mergedRanges = listOf(XlsxMergedRange(startRow = 0, startCol = 1, endRow = 0, endCol = 2)),
            hiddenRows = setOf(1),
            frozenRows = 1,
            frozenCols = 1
        )

        val html = OfficeWpsHtmlEngine.buildXlsxHtml(
            sheet = sheet,
            isSystemDark = false,
            isAr = false,
            zoomScale = 1.0f
        )

        assertTrue(html.contains("""<th class="corner-hdr">"""))
        assertTrue(html.contains("""<th class="col-hdr""""))
        assertTrue(html.contains("""<th class="row-hdr""""))
        assertTrue(html.contains("position:sticky;top:30px;"))
        assertTrue(html.contains("left:44px;"))
        assertTrue(html.contains("""colspan="2""""))
        assertFalse(html.contains("Hidden row note"))
        assertTrue(html.contains("window.OfficeBridge.onCellSelected(row, col)"))
        assertTrue(html.contains("""onclick="selectCell(this, 2, 1)""""))
    }
}
