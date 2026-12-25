package com.example.ui.components.office

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.domain.office.DocxBlock
import com.example.domain.office.DocxDocument
import com.example.domain.office.DocxRun
import com.example.domain.office.DocxTableCell
import com.example.domain.office.PptxParagraph
import com.example.domain.office.PptxPresentation
import com.example.domain.office.PptxRectNorm
import com.example.domain.office.PptxShapeKind
import com.example.domain.office.PptxSlide
import com.example.domain.office.PptxSlideElement
import com.example.domain.office.PptxTextRun
import com.example.domain.office.XlsxCell
import com.example.domain.office.XlsxSheet
import com.example.domain.office.XlsxWorkbook
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DocumentViewersRenderingTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun docxStyledViewer_rendersOutlineBlocksHyperlinksAndSearchControls() {
        val doc = DocxDocument(
            headers = listOf("CS201 Syllabus"),
            blocks = listOf(
                DocxBlock.Paragraph(
                    runs = listOf(DocxRun(text = "Chapter 1: Algorithms", bold = true)),
                    headingLevel = 1
                ),
                DocxBlock.Paragraph(
                    runs = listOf(
                        DocxRun(text = "Visit "),
                        DocxRun(text = "Reference", hyperlinkUrl = "https://example.edu")
                    ),
                    hasLeftBorder = true,
                    leftBorderColorArgb = Color.BLUE
                ),
                DocxBlock.PageBreak(pageIndexAfter = 2),
                DocxBlock.Table(
                    rows = listOf(
                        listOf(DocxTableCell(paragraphs = listOf(DocxBlock.Paragraph(runs = listOf(DocxRun("O(n log n)")))), isHeader = true))
                    )
                )
            )
        )

        composeTestRule.setContent {
            MaterialTheme {
                DocxStyledDocumentViewer(document = doc, isAr = false)
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("docx_visual_viewer").assertIsDisplayed()
        composeTestRule.onNodeWithTag("docx_zoom_in_button").assertDoesNotExist()
        composeTestRule.onNodeWithTag("docx_search_toggle_button").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("docx_search_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("docx_outline_toggle_button").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Page 2").assertIsDisplayed()
    }

    @Test
    fun pptxSlideDeckViewer_rendersSlidesNotesAndGridOverview() {
        val pres = PptxPresentation(
            slides = listOf(
                PptxSlide(
                    slideNumber = 1,
                    speakerNotes = "Emphasize complexity proof",
                    elements = listOf(
                        PptxSlideElement.Shape(
                            bounds = PptxRectNorm(0.08f, 0.1f, 0.84f, 0.25f),
                            kind = PptxShapeKind.ROUND_RECT,
                            fillColorArgb = Color.rgb(37, 99, 235),
                            gradientEndColorArgb = Color.rgb(14, 165, 233),
                            paragraphs = listOf(
                                PptxParagraph(runs = listOf(PptxTextRun(text = "Graph Traversal", bold = true, colorArgb = Color.WHITE)))
                            )
                        )
                    )
                )
            )
        )

        composeTestRule.setContent {
            MaterialTheme {
                PptxSlideDeckViewer(presentation = pres, currentPageNumber = 1, isAr = false, onSelectPage = {})
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("pptx_slide_deck_viewer").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pptx_slide_card_1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pptx_wps_mode_toggle_button").assertDoesNotExist()
        composeTestRule.onNodeWithTag("pptx_grid_toggle_button").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("All Slides (1)").assertIsDisplayed()
    }

    @Test
    fun xlsxSpreadsheetViewer_rendersFormulaCellsSearchAndZoom() {
        val cells = mapOf(
            XlsxSheet.cellKey(0, 0) to XlsxCell(0, 0, "Metric", isBold = true),
            XlsxSheet.cellKey(0, 1) to XlsxCell(0, 1, "98.5", rawValue = "98.5", isNumeric = true, isFormula = true, formulaText = "AVERAGE(B2:B5)")
        )
        val wb = XlsxWorkbook(
            sheets = listOf(
                XlsxSheet(name = "Results", rowCount = 2, colCount = 2, cells = cells)
            )
        )

        composeTestRule.setContent {
            MaterialTheme {
                XlsxSpreadsheetViewer(workbook = wb, currentPageNumber = 1, isAr = false, onSelectPage = {})
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("xlsx_spreadsheet_viewer").assertIsDisplayed()
        composeTestRule.onNodeWithTag("xlsx_sheet_tab_0").assertIsDisplayed()
        composeTestRule.onNodeWithTag("xlsx_search_toggle_button").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("xlsx_search_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("xlsx_wps_mode_toggle_button").assertDoesNotExist()
        composeTestRule.onNodeWithTag("xlsx_more_menu_button").performClick()
        composeTestRule.onNodeWithTag("xlsx_wps_mode_toggle_button").assertIsDisplayed()
    }

    @Test
    fun txtViewer_rendersTextAndControls() {
        composeTestRule.setContent {
            MaterialTheme {
                TxtDocumentViewer(
                    rawText = "Line one\nملخص المحاضرة الثانية",
                    fileName = "lecture.txt",
                    isAr = false
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("txt_document_viewer").assertIsDisplayed()
        composeTestRule.onNodeWithTag("txt_line_numbers_button").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
    }

    @Test
    fun imageAndScanViewer_rendersAndSwitchesFilters() {
        val imgFile = File.createTempFile("ui_scan_test", ".png")
        try {
            val bmp = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.WHITE)
            }
            FileOutputStream(imgFile).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle()

            composeTestRule.setContent {
                MaterialTheme {
                    ImageAndScanViewer(file = imgFile, isAr = false)
                }
            }
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("image_and_scan_viewer").assertIsDisplayed()
            composeTestRule.onNodeWithTag("image_filter_clear_scan").assertIsDisplayed().performClick()
            composeTestRule.onNodeWithTag("image_rotate_button").assertIsDisplayed().performClick()
            composeTestRule.waitForIdle()
        } finally {
            imgFile.delete()
        }
    }
}
