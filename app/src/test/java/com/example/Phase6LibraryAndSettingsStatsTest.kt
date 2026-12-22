package com.example

import com.example.data.local.PdfFileEntity
import com.example.data.remote.StudySubject
import com.example.ui.components.materials.computeLibraryStatsSummary
import com.example.ui.components.materials.formatLibraryStorageBytes
import com.example.ui.components.materials.formatShortDocDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase6LibraryAndSettingsStatsTest {

    @Test
    fun computeLibraryStatsSummaryCountsKindsAndBytesAccurately() {
        val subjects = listOf(
            StudySubject(id = "sub_1", title = "Physics", description = "", colorIndex = 0, iconKey = "science"),
            StudySubject(id = "sub_2", title = "Calculus", description = "", colorIndex = 1, iconKey = "calculate")
        )
        val activeFiles = listOf(
            PdfFileEntity(
                id = "d1", subjectId = "sub_1", displayName = "Optics.pdf", localPath = "/tmp/1.pdf",
                pageCount = 12, fileSizeBytes = 2L * 1024L * 1024L, sortOrder = 0, documentKind = "PDF"
            ),
            PdfFileEntity(
                id = "d2", subjectId = "sub_1", displayName = "Class Board", localPath = "/tmp/2.pdf",
                pageCount = 2, fileSizeBytes = 512L * 1024L, sortOrder = 1, documentKind = "WHITEBOARD"
            ),
            PdfFileEntity(
                id = "d3", subjectId = "sub_2", displayName = "Notes", localPath = "/tmp/3.pdf",
                pageCount = 4, fileSizeBytes = 256L * 1024L, sortOrder = 2, documentKind = "NOTEBOOK"
            ),
            PdfFileEntity(
                id = "d4", subjectId = "sub_2", displayName = "Slides.pptx", localPath = "/tmp/4.pdf",
                pageCount = 20, fileSizeBytes = 1024L * 1024L, sortOrder = 3, documentKind = "OFFICE"
            )
        )
        val trashedFiles = listOf(
            PdfFileEntity(
                id = "t1", subjectId = "sub_1", displayName = "Old.pdf", localPath = "/tmp/t1.pdf",
                pageCount = 5, fileSizeBytes = 100_000L, sortOrder = 0, isTrashed = true
            )
        )

        val stats = computeLibraryStatsSummary(subjects, activeFiles, trashedFiles)
        assertEquals(4, stats.totalActiveCount)
        assertEquals(2, stats.folderCount)
        assertEquals(1, stats.pdfCount)
        assertEquals(2, stats.notesAndBoardsCount)
        assertEquals(1, stats.otherCount)
        assertEquals(1, stats.trashedCount)
        assertEquals((2L + 1L) * 1024L * 1024L + (512L + 256L) * 1024L, stats.totalActiveBytes)
    }

    @Test
    fun formatLibraryStorageBytesFormatsZeroKbAndMbInBothLanguages() {
        assertEquals("0 MB", formatLibraryStorageBytes(0L, isArabic = false))
        assertEquals("0 م.ب", formatLibraryStorageBytes(0L, isArabic = true))
        assertEquals("12 KB", formatLibraryStorageBytes(12L * 1024L, isArabic = false))
        assertEquals("2.5 MB", formatLibraryStorageBytes((2.5 * 1024 * 1024).toLong(), isArabic = false))
        assertTrue(formatLibraryStorageBytes((2.5 * 1024 * 1024).toLong(), isArabic = true).contains("2.5"))
    }

    @Test
    fun formatShortDocDateHandlesZeroAndValidTimestamps() {
        assertEquals("", formatShortDocDate(0L))
        assertTrue(formatShortDocDate(1_700_000_000_000L).isNotBlank())
    }
}
