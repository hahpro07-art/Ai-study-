package com.example

import com.example.core.AppLanguage
import com.example.data.local.DocumentBlockEntity
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.domain.intelligence.BlockExtractionStatus
import com.example.domain.intelligence.DocumentBlockType
import com.example.domain.intelligence.DocumentSummaryEngine
import com.example.domain.intelligence.DocumentSummaryPromptBuilder
import com.example.domain.intelligence.DocumentSummaryVerifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExamDocumentSummaryUnitTest {

    @Test
    fun promptBuilder_enforcesExamOrientationPriorityTagsTablesEquationsAndPracticeDisclaimer() {
        val promptAr = DocumentSummaryPromptBuilder.buildMasterExamSummaryPrompt(
            documentName = "Cardiology.pdf",
            totalPages = 14,
            coveredPageNumbers = (1..12).toList(),
            unprocessedPageNumbers = listOf(14),
            ocrPendingPageNumbers = listOf(13),
            hasTables = true,
            hasEquations = true,
            hasFigures = true,
            knowledgeMapBlueprint = "Topic 1: Cardiac Cycle",
            documentSourceMaterial = "--- [PAGE 1] ---\nStroke volume formula",
            language = AppLanguage.AR,
            languagePromptHeader = "Respond in Arabic"
        )

        assertTrue(promptAr.contains("[أساسي]"))
        assertTrue(promptAr.contains("[أولوية عالية]"))
        assertTrue(promptAr.contains("أسئلة تدريبية مقترحة"))
        assertTrue(promptAr.contains("DOCUMENT CONTAINS TABLES"))
        assertTrue(promptAr.contains("DOCUMENT CONTAINS EQUATIONS/FORMULAS"))
        assertTrue(promptAr.contains("13, 14"))
        assertTrue(promptAr.contains("[Cardiology.pdf - صفحة X]"))
    }

    @Test
    fun verifier_stripsOutOfRangeCitationsDeduplicatesAndPreventsDishonest100PercentClaim() {
        val raw = """
            تم تحليل كامل الملف بنسبة 100% بنجاح.
            ## 🧭 المفاهيم الأساسية
            - [أساسي] الناتج القلبي يساوي حجم الضربة مضروباً في معدل النبض [Cardiology.pdf - صفحة 2].
            - [أساسي] الناتج القلبي يساوي حجم الضربة مضروباً في معدل النبض [Cardiology.pdf - صفحة 4].
            - [أولوية عالية] نقطة موثقة من صفحة غير موجودة [Cardiology.pdf - صفحة 99].
            - [مهم] نطاق مختلط متجاوز للحد [Cardiology.pdf - صفحة 5-25].
        """.trimIndent()

        val result = DocumentSummaryVerifier.verifyAndSanitize(
            rawMarkdown = raw,
            documentName = "Cardiology.pdf",
            totalPages = 10,
            coveredPages = (1..8).toList(),
            ocrPendingPages = listOf(9),
            unprocessedPages = listOf(10),
            language = AppLanguage.AR,
            hasTables = false,
            hasEquations = false
        )

        assertFalse(result.sanitizedMarkdown.contains("100%"))
        assertTrue(result.sanitizedMarkdown.contains("⚠️"))
        assertTrue(result.verifiedCoveragePercent < 100)
        assertNotNull(result.incompletePagesWarning)
        assertFalse(result.sanitizedMarkdown.contains("صفحة 99"))
        assertTrue(result.sanitizedMarkdown.contains("[Cardiology.pdf - صفحة 5]"))
        assertEquals(1, result.deduplicatedLinesCount)
        assertEquals(2, result.invalidCitationsRemovedCount)
    }

    @Test
    fun verifier_acceptsCompleteDocumentCleanlyWithoutFalseWarning() {
        val raw = """
            ## 🧭 Core Concepts
            - [Essential] Osmosis moves water down its osmotic gradient [Physio.pdf - p. 1].
            - [High Priority] Fick's law relates diffusion rate to surface area [Physio.pdf - p. 3].
        """.trimIndent()

        val result = DocumentSummaryVerifier.verifyAndSanitize(
            rawMarkdown = raw,
            documentName = "Physio.pdf",
            totalPages = 3,
            coveredPages = listOf(1, 2, 3),
            ocrPendingPages = emptyList(),
            unprocessedPages = emptyList(),
            language = AppLanguage.EN
        )

        assertEquals(100, result.verifiedCoveragePercent)
        assertNull(result.incompletePagesWarning)
        assertEquals(2, result.verifiedCitationsCount)
        assertEquals(0, result.invalidCitationsRemovedCount)
    }

    @Test
    fun summaryEngine_tagsTablesEquationsFiguresAndInvalidatesHashAcrossLanguages() {
        val pdfFile = PdfFileEntity(
            id = "doc_phys",
            subjectId = "s1",
            displayName = "Physics.pdf",
            localPath = "/tmp/Physics.pdf",
            pageCount = 2,
            fileSizeBytes = 1024L,
            sortOrder = 0
        )
        val pages = listOf(
            PdfPageEntity(
                subjectId = "s1",
                pdfFileId = "doc_phys",
                fileName = "Physics.pdf",
                pageNumber = 1,
                extractedText = "Force equation F = ma and table below",
                hasDiagramOrImage = true
            )
        )
        val blocks = listOf(
            DocumentBlockEntity(
                blockId = "b_eq",
                documentId = "doc_phys",
                subjectId = "s1",
                fileName = "Physics.pdf",
                sectionId = "sec_1",
                pageNumber = 1,
                readingOrder = 0,
                blockType = DocumentBlockType.EQUATION,
                content = "F = m * a",
                extractionStatus = BlockExtractionStatus.COMPLETED
            ),
            DocumentBlockEntity(
                blockId = "b_tbl",
                documentId = "doc_phys",
                subjectId = "s1",
                fileName = "Physics.pdf",
                sectionId = "sec_1",
                pageNumber = 1,
                readingOrder = 1,
                blockType = DocumentBlockType.TABLE,
                content = "| Mass | Accel | Force |",
                extractionStatus = BlockExtractionStatus.COMPLETED
            )
        )

        val entries = DocumentSummaryEngine.buildPerPageTextEntries(pages, blocks)
        assertEquals(1, entries.size)
        val text = entries.first().text
        assertTrue(text.contains("[EQUATION] F = m * a"))
        assertTrue(text.contains("[TABLE] | Mass | Accel | Force |"))
        assertTrue(text.contains("[FIGURE]"))

        val hashAr = DocumentSummaryEngine.computeDocumentSummaryHash(pdfFile, pages, emptyList(), AppLanguage.AR)
        val hashEn = DocumentSummaryEngine.computeDocumentSummaryHash(pdfFile, pages, emptyList(), AppLanguage.EN)
        assertNotEquals(hashAr, hashEn)
    }
}
