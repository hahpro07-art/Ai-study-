package com.example.data.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class BackupBinaryIntegrityTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun pdfHeaderValidationAcceptsRealPdfAndRejectsPlainText() {
        val validPdf = tempFolder.newFile("lecture.pdf").apply {
            writeBytes("%PDF-1.7\n1 0 obj\n<<>>\nendobj\n".toByteArray())
        }
        val fakePdf = tempFolder.newFile("fake.pdf").apply {
            writeText("Extracted plain text mistakenly saved with .pdf extension")
        }

        assertTrue(BackupVerifier.isValidBinaryDocumentHeader(validPdf, "lecture.pdf"))
        assertFalse(BackupVerifier.isValidBinaryDocumentHeader(fakePdf, "fake.pdf"))
    }

    @Test
    fun officeHeaderValidationAcceptsZipMagicAndRejectsSpoofedText() {
        val zipBytes = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00, 0x00, 0x00)
        val docx = tempFolder.newFile("notes.docx").apply { writeBytes(zipBytes) }
        val pptx = tempFolder.newFile("slides.pptx").apply { writeBytes(zipBytes) }
        val xlsx = tempFolder.newFile("sheet.xlsx").apply { writeBytes(zipBytes) }
        val badPptx = tempFolder.newFile("bad.pptx").apply { writeText("not a real pptx archive") }

        assertTrue(BackupVerifier.isValidBinaryDocumentHeader(docx, "notes.docx"))
        assertTrue(BackupVerifier.isValidBinaryDocumentHeader(pptx, "slides.pptx"))
        assertTrue(BackupVerifier.isValidBinaryDocumentHeader(xlsx, "sheet.xlsx"))
        assertFalse(BackupVerifier.isValidBinaryDocumentHeader(badPptx, "bad.pptx"))
    }

    @Test
    fun resolveRestoredLocalPathPreservesOriginalDocumentExtensions() {
        val root = tempFolder.newFolder("files")
        val docxPath = BackupCollector.resolveRestoredLocalPath("", root, "id_1", "Report.DOCX")
        val pptxPath = BackupCollector.resolveRestoredLocalPath("", root, "id_2", "Deck.pptx")
        val xlsxPath = BackupCollector.resolveRestoredLocalPath("", root, "id_3", "Grades.xlsx")
        val pdfPath = BackupCollector.resolveRestoredLocalPath("", root, "id_4", "Book.pdf")
        val fallbackPath = BackupCollector.resolveRestoredLocalPath("", root, "id_5", "NoExtension")

        assertTrue(docxPath.endsWith(File.separator + "id_1.docx"))
        assertTrue(pptxPath.endsWith(File.separator + "id_2.pptx"))
        assertTrue(xlsxPath.endsWith(File.separator + "id_3.xlsx"))
        assertTrue(pdfPath.endsWith(File.separator + "id_4.pdf"))
        assertTrue(fallbackPath.endsWith(File.separator + "id_5.pdf"))
    }

    @Test
    fun inferDocumentMimeTypeReturnsAccurateMimeTypes() {
        assertEquals("application/pdf", BackupVerifier.inferDocumentMimeType("a.pdf"))
        assertEquals(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            BackupVerifier.inferDocumentMimeType("a.docx")
        )
        assertEquals(
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            BackupVerifier.inferDocumentMimeType("a.pptx")
        )
        assertEquals(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            BackupVerifier.inferDocumentMimeType("a.xlsx")
        )
        assertEquals("application/epub+zip", BackupVerifier.inferDocumentMimeType("book.epub"))
    }
}
