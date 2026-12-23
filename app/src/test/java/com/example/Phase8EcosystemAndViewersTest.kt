package com.example

import android.app.Application
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.example.domain.ecosystem.ExamReminderItem
import com.example.domain.ecosystem.IncomingDocumentIntentHandler
import com.example.domain.ecosystem.NotificationPreferences
import com.example.domain.ecosystem.StudyDeepLinkContract
import com.example.domain.office.DocxBlock
import com.example.domain.office.DocxDocument
import com.example.domain.office.DocxRun
import com.example.domain.office.PptxShapeKind
import com.example.domain.office.PptxSlide
import com.example.domain.office.PptxSlideElement
import com.example.domain.pdf.PdfReadingHistoryTracker
import com.example.domain.pdf.PdfSpreadCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase8EcosystemAndViewersTest {

    @Test
    fun quietHours_supportsOvernightAndSameDayWindows() {
        val overnight = NotificationPreferences(
            quietHoursEnabled = true,
            quietHoursStartHour = 22,
            quietHoursEndHour = 7
        )
        assertTrue(overnight.isInQuietHours(23))
        assertTrue(overnight.isInQuietHours(0))
        assertTrue(overnight.isInQuietHours(6))
        assertFalse(overnight.isInQuietHours(7))
        assertFalse(overnight.isInQuietHours(14))

        val sameDay = NotificationPreferences(
            quietHoursEnabled = true,
            quietHoursStartHour = 13,
            quietHoursEndHour = 16
        )
        assertTrue(sameDay.isInQuietHours(13))
        assertTrue(sameDay.isInQuietHours(15))
        assertFalse(sameDay.isInQuietHours(16))
        assertFalse(sameDay.isInQuietHours(12))

        val disabled = overnight.copy(quietHoursEnabled = false)
        assertFalse(disabled.isInQuietHours(23))
    }

    @Test
    fun examReminders_jsonRoundTripPreservesAndSorts() {
        val later = ExamReminderItem(
            id = "ex_2",
            title = "Physics Final",
            subjectName = "Physics",
            examEpochMillis = 2_000_000_000_000L,
            remindHoursBefore = 48,
            enabled = true
        )
        val sooner = ExamReminderItem(
            id = "ex_1",
            title = "Calculus Midterm",
            subjectName = "Math",
            examEpochMillis = 1_800_000_000_000L,
            remindHoursBefore = 24,
            enabled = false
        )
        val encoded = ExamReminderItem.encodeList(listOf(later, sooner))
        val decoded = ExamReminderItem.decodeList(encoded)
        assertEquals(2, decoded.size)
        assertEquals("ex_1", decoded[0].id)
        assertFalse(decoded[0].enabled)
        assertEquals("ex_2", decoded[1].id)
        assertEquals(48, decoded[1].remindHoursBefore)
    }

    @Test
    fun deepLinkContract_roundTripsDocumentAndToolIntents() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val docDest = StudyDeepLinkContract.DeepLinkDestination(
            target = StudyDeepLinkContract.TARGET_DOCUMENT,
            subjectId = "sub_bio",
            documentId = "doc_42",
            pageNumber = 17,
            scrollFraction = 0.35f,
            origin = "widget_dashboard"
        )
        val intent = StudyDeepLinkContract.createMainActivityIntent(context, docDest)
        val parsed = StudyDeepLinkContract.parse(intent)
        assertNotNull(parsed)
        assertEquals(StudyDeepLinkContract.TARGET_DOCUMENT, parsed?.target)
        assertEquals("sub_bio", parsed?.subjectId)
        assertEquals("doc_42", parsed?.documentId)
        assertEquals(17, parsed?.pageNumber)
        assertEquals(0.35f, parsed?.scrollFraction ?: -1f, 0.001f)
        assertEquals("widget_dashboard", parsed?.origin)

        val plainLauncher = Intent(Intent.ACTION_MAIN)
        assertNull(StudyDeepLinkContract.parse(plainLauncher))
    }

    @Test
    fun incomingIntentHandler_magicBytesAndFilenameSanitization() {
        val pdfMagic = "%PDF-1.7\n...".toByteArray()
        assertEquals(
            "PDF",
            IncomingDocumentIntentHandler.detectFormatFromHeaderAndMeta(
                headerBytes = pdfMagic,
                mimeType = "application/octet-stream",
                displayName = "unknown.bin"
            )
        )
        assertEquals(
            "DOCX",
            IncomingDocumentIntentHandler.detectFormatFromHeaderAndMeta(
                headerBytes = byteArrayOf(0x50, 0x4B, 0x03, 0x04),
                mimeType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                displayName = "notes.docx"
            )
        )
        assertEquals(
            "https://example.edu/lecture.pdf",
            IncomingDocumentIntentHandler.extractFirstUrl("Check this https://example.edu/lecture.pdf now")
        )
        val safeName = IncomingDocumentIntentHandler.sanitizeFileName("../../evil:name?.pdf", "PDF")
        assertFalse(safeName.contains(".."))
        assertFalse(safeName.contains("/"))
        assertTrue(safeName.endsWith(".pdf"))
    }

    @Test
    fun pdfReadingHistoryAndSpreadCalculator_workCorrectly() {
        var history = emptyList<Int>()
        history = PdfReadingHistoryTracker.recordVisit(history, 1, maxSize = 4)
        history = PdfReadingHistoryTracker.recordVisit(history, 5, maxSize = 4)
        history = PdfReadingHistoryTracker.recordVisit(history, 9, maxSize = 4)
        history = PdfReadingHistoryTracker.recordVisit(history, 5, maxSize = 4)
        assertEquals(listOf(5, 9, 1), history)

        val oddSpreads = PdfSpreadCalculator.buildSpreads(5)
        assertEquals(listOf(1 to null, 2 to 3, 4 to 5), oddSpreads)
        assertEquals(0, PdfSpreadCalculator.spreadIndexForPage(1, 5))
        assertEquals(1, PdfSpreadCalculator.spreadIndexForPage(2, 5))
        assertEquals(1, PdfSpreadCalculator.spreadIndexForPage(3, 5))
        assertEquals(2, PdfSpreadCalculator.spreadIndexForPage(5, 5))
    }

    @Test
    fun officeDocumentModels_exposeOutlineAndInferredTitle() {
        val doc = DocxDocument(
            headers = listOf("CS101"),
            footers = listOf("Page 1"),
            blocks = listOf(
                DocxBlock.Paragraph(
                    runs = listOf(DocxRun(text = "Unit 1", hyperlinkUrl = "https://example.edu")),
                    headingLevel = 1
                ),
                DocxBlock.PageBreak(pageIndexAfter = 2)
            )
        )
        assertEquals(1, doc.headers.size)
        assertEquals(1, doc.footers.size)
        assertEquals(1, doc.outline.size)
        assertTrue(doc.blocks.any { it is DocxBlock.PageBreak })

        val slide = PptxSlide(
            slideNumber = 1,
            elements = listOf(
                PptxSlideElement.Shape(
                    bounds = com.example.domain.office.PptxRectNorm(0.1f, 0.1f, 0.8f, 0.2f),
                    kind = PptxShapeKind.RIGHT_ARROW,
                    paragraphs = listOf(
                        com.example.domain.office.PptxParagraph(
                            runs = listOf(com.example.domain.office.PptxTextRun(text = "Introduction"))
                        )
                    )
                )
            )
        )
        assertEquals("Introduction", slide.inferredTitle)
    }
}
