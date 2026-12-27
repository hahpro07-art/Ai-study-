package com.example.data.ai

import com.example.data.local.PdfChunkEntity
import org.junit.Assert.*
import org.junit.Test

class TutorEvidenceTest {
    private fun block(text: String, page: Int = 1) =
        PdfChunkEntity(subjectId = "Bio", pdfFileId = "chapter8", fileName = "Chapter-8.pdf",
            pageNumber = page, chunkIndex = 0, text = text, normalizedText = text.lowercase())

    @Test fun repeatedPageHasOneHeaderAndNoOcrMarkers() {
        val phrase = "Transport Across the Membrane"
        val prompt = tutorEvidence(listOf(block(phrase), block("[NATIVE_TEXT_SUPPLEMENT]"),
            block("Transport Across   the Membrane"), block("Na⁺/K⁺ ↑ ↓"),
            block("[Visual diagram/figure present on page 1 (OCR analyzed)]")))
        assertEquals("[SOURCE: Chapter-8.pdf | PAGE: 1]\n$phrase\n\nNa⁺/K⁺ ↑ ↓", prompt)
    }

    @Test fun distinctPagesKeepIdenticalEvidenceAndAllBlocks() {
        val rows = (1..41).map { block("unique scientific detail $it") }
        val prompt = tutorEvidence(rows + block(rows.first().text, 2))
        assertEquals(2, Regex("SOURCE:").findAll(prompt).count())
        assertEquals(42, Regex("unique scientific detail").findAll(prompt).count())
    }

    @Test fun selectionIsMarkedInPlaceButNewTextIsKept() {
        val source = "A\n\nB + C"
        assertEquals("<selection>A\n\nB</selection> + C", focusTutorSelection(source, "A B", "explain"))
        assertTrue(focusTutorSelection(source, "x + y", "explain").contains("x + y"))
        assertEquals(source, focusTutorSelection(source, null, "explain"))
    }
}
