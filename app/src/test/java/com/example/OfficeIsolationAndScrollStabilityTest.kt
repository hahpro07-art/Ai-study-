package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.example.domain.ecosystem.DocxPaperTheme
import com.example.domain.office.DocxBlock
import com.example.domain.office.DocxDocument
import com.example.domain.office.DocxRun
import com.example.domain.office.OfficeTextAlign
import com.example.domain.office.OfficeWpsHtmlEngine
import com.example.domain.office.PptxPresentation
import com.example.domain.office.PptxSlide
import com.example.domain.office.PptxBackground
import com.example.domain.office.XlsxCell
import com.example.domain.office.XlsxSheet
import com.example.ui.components.office.OfficeDocumentViewer
import com.example.ui.theme.StudyCompanionTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OfficeIsolationAndScrollStabilityTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun docxHtmlPreventsBodyScrollTrapAndScrollAnchoring() {
        val doc = DocxDocument(
            blocks = listOf(
                DocxBlock.Paragraph(
                    runs = listOf(DocxRun(text = "Sample paragraph", bold = false, italic = false, underline = false, strike = false, fontSizeSp = 12f, colorArgb = 0xFF000000.toInt())),
                    align = OfficeTextAlign.START,
                    isRtl = false,
                    headingLevel = 0,
                    bulletPrefix = null,
                    spaceBeforeDp = 0f,
                    spaceAfterDp = 4f
                )
            ),
            pageWidthPt = 612f,
            pageHeightPt = 792f,
            marginTopPt = 48f,
            marginRightPt = 48f,
            marginBottomPt = 48f,
            marginLeftPt = 48f
        )
        val html = OfficeWpsHtmlEngine.buildDocxHtml(doc, DocxPaperTheme.LIGHT, isSystemDark = false, isAr = true)
        assertTrue(html.contains("overflow-anchor: none;"))
        assertTrue(html.contains("overscroll-behavior: none;"))
        val htmlBodyBlock = html.substringAfter("html, body {").substringBefore("}")
        assertFalse(htmlBodyBlock.contains("overflow-x: auto"))
        assertFalse(html.contains("calc(100vw - 16px)"))
    }

    @Test
    fun pptxHtmlGuardsScaleSlidesAgainstResizeJitter() {
        val deck = PptxPresentation(
            slides = listOf(
                PptxSlide(
                    slideNumber = 1,
                    background = PptxBackground(solidColor = 0xFFFFFFFF.toInt()),
                    elements = emptyList(),
                    speakerNotes = ""
                )
            ),
            slideWidthEmu = 12_192_000L,
            slideHeightEmu = 6_858_000L
        )
        val html = OfficeWpsHtmlEngine.buildPptxHtml(deck, isSystemDark = false, isAr = true)
        assertTrue(html.contains("overflow-anchor: none;"))
        assertTrue(html.contains("overscroll-behavior: none;"))
        assertTrue(html.contains("__lastSlideDeckWidth"))
        assertTrue(html.contains("Math.abs(probeW - __lastSlideDeckWidth) <= 2"))
    }

    @Test
    fun xlsxHtmlUsesWebViewAsSingleScrollRoot() {
        val sheet = XlsxSheet(
            name = "Sheet1",
            rowCount = 5,
            colCount = 3,
            cells = mapOf(
                XlsxSheet.cellKey(0, 0) to XlsxCell(row = 0, col = 0, displayText = "Hello")
            )
        )
        val html = OfficeWpsHtmlEngine.buildXlsxHtml(sheet, isSystemDark = false, isAr = true)
        assertTrue(html.contains("overflow-anchor: none;"))
        assertTrue(html.contains("overscroll-behavior: none;"))
        val sheetScrollBlock = html.substringAfter(".wps-sheet-scroll {").substringBefore("}")
        assertFalse(sheetScrollBlock.contains("overflow: auto"))
        assertFalse(sheetScrollBlock.contains("height: 100%"))
    }

    @Test
    fun switchingOfficeFormatsImmediatelyReplacesViewerWithoutStaleFlash() {
        var activeFile by mutableStateOf<File?>(File("budget_a.xlsx"))
        var activeFormat by mutableStateOf("XLSX")

        composeTestRule.setContent {
            StudyCompanionTheme(darkTheme = false) {
                OfficeDocumentViewer(
                    file = activeFile,
                    docFormat = activeFormat,
                    currentPageNumber = 1,
                    isAr = true,
                    onSelectPage = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("office_document_viewer_XLSX").assertIsDisplayed()

        composeTestRule.runOnIdle {
            activeFile = File("lecture_a.pptx")
            activeFormat = "PPTX"
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("office_document_viewer_XLSX").assertDoesNotExist()
        composeTestRule.onNodeWithTag("office_document_viewer_PPTX").assertIsDisplayed()

        composeTestRule.runOnIdle {
            activeFile = File("notes_a.docx")
            activeFormat = "DOCX"
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("office_document_viewer_PPTX").assertDoesNotExist()
        composeTestRule.onNodeWithTag("office_document_viewer_DOCX").assertIsDisplayed()
    }
}
