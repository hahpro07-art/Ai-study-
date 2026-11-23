package com.example

import com.example.data.local.PdfChunkEntity
import com.example.domain.pdf.NativePdfTextExtractor
import com.example.domain.rag.PdfCitation
import com.example.domain.rag.RagRetriever
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class StudyEngineUnitTest {

    @Test
    fun arabicNormalizationUnifiesHamzasAndStripsDiacritics() {
        val norm = RagRetriever.normalizeForSearch("أَحمَد إِبْرَاهِيم آيَة مُدَرِّسَة")
        assertEquals("احمد ابراهيم ايه مدرسه", norm)
    }

    @Test
    fun chunkPageTextPreservesOverlapAndMetadata() {
        val longText = (1..80).joinToString(" ") { "word$it" }
        val chunks = RagRetriever.chunkPageText(
            subjectId = "subj_1",
            pdfFileId = "pdf_1",
            fileName = "physics.pdf",
            pageNumber = 7,
            pageText = longText,
            maxChars = 150,
            overlap = 30
        )
        assertTrue(chunks.size >= 3)
        assertTrue(chunks.all { it.fileName == "physics.pdf" && it.pageNumber == 7 })
    }

    @Test
    fun ragRetrieverRanksRelevantArabicAndEnglishChunksFirst() {
        val chunks = listOf(
            PdfChunkEntity(
                id = 1,
                subjectId = "s1",
                pdfFileId = "f1",
                fileName = "bio1.pdf",
                pageNumber = 2,
                chunkIndex = 0,
                text = "الانقسام المتساوي Mitosis ينتج خليتين متطابقتين وراثياً",
                normalizedText = RagRetriever.normalizeForSearch("الانقسام المتساوي Mitosis ينتج خليتين متطابقتين وراثياً")
            ),
            PdfChunkEntity(
                id = 2,
                subjectId = "s1",
                pdfFileId = "f2",
                fileName = "bio2.pdf",
                pageNumber = 9,
                chunkIndex = 0,
                text = "التنفس الخلوي وإنتاج جزيئات ATP في الميتوكوندريا",
                normalizedText = RagRetriever.normalizeForSearch("التنفس الخلوي وإنتاج جزيئات ATP في الميتوكوندريا")
            )
        )
        val top = RagRetriever.retrieveRelevantChunks(chunks, "ما هو إنتاج ATP في الميتوكوندريا؟", topK = 1)
        assertEquals(1, top.size)
        assertEquals("bio2.pdf", top.first().fileName)
        assertEquals(9, top.first().pageNumber)
    }

    @Test
    fun citationParserExtractsArabicAndEnglishBracketCitations() {
        val text = "بناءً على المحاضرة [lecture_1.pdf - صفحة 12] وأيضاً [notes.pdf - p. 4] يتضح الفرق."
        val citations = RagRetriever.extractCitationsFromText(
            text = text,
            knownFileNames = listOf("lecture_1.pdf", "notes.pdf")
        )
        assertEquals(2, citations.size)
        assertEquals(PdfCitation("lecture_1.pdf", 12), citations[0])
        assertEquals(PdfCitation("notes.pdf", 4), citations[1])
    }

    @Test
    fun nativePdfTextExtractorParsesDigitalTextAndDetectsDiagramPages() = runTest {
        val tempPdf = File.createTempFile("study_sample_", ".pdf")
        try {
            val samplePdfContent = """
                %PDF-1.4
                1 0 obj
                << /Length 130 >>
                stream
                BT
                /F1 12 Tf
                (Newton Second Law states that Force equals Mass times Acceleration F = m a) Tj
                ET
                /Im1 Do
                endstream
                endobj
                2 0 obj
                << /Subtype /Image /Length 10 >>
                stream
                0123456789
                endstream
                endobj
                %%EOF
            """.trimIndent()
            tempPdf.writeText(samplePdfContent)

            val extractor = NativePdfTextExtractor()
            val pages = extractor.extractPages(tempPdf, pageCount = 2)

            assertEquals(2, pages.size)
            assertTrue(pages[0].text.contains("Newton Second Law"))
            assertTrue(pages[0].hasDiagramOrImage)
            assertFalse(pages[0].needsVisionOcr)

            assertTrue(pages[1].needsVisionOcr)
            assertTrue(pages[1].hasDiagramOrImage)
        } finally {
            tempPdf.delete()
        }
    }

    @Test
    fun sm2SchedulerAdvancesIntervalsAndResetsOnAgain() {
        val now = 1_700_000_000_000L
        val firstGood = com.example.domain.study.Sm2Scheduler.schedule(
            currentEaseFactor = 2.5f,
            currentIntervalDays = 0,
            currentRepetitions = 0,
            quality = com.example.domain.study.RecallQuality.GOOD,
            nowMillis = now
        )
        assertEquals(1, firstGood.repetitions)
        assertEquals(1, firstGood.intervalDays)
        assertFalse(com.example.domain.study.Sm2Scheduler.isDue(firstGood.nextReviewAtMillis, now))

        val secondGood = com.example.domain.study.Sm2Scheduler.schedule(
            currentEaseFactor = firstGood.easeFactor,
            currentIntervalDays = firstGood.intervalDays,
            currentRepetitions = firstGood.repetitions,
            quality = com.example.domain.study.RecallQuality.GOOD,
            nowMillis = now
        )
        assertEquals(2, secondGood.repetitions)
        assertEquals(6, secondGood.intervalDays)
        assertTrue(secondGood.mastered)

        val failedAgain = com.example.domain.study.Sm2Scheduler.schedule(
            currentEaseFactor = secondGood.easeFactor,
            currentIntervalDays = secondGood.intervalDays,
            currentRepetitions = secondGood.repetitions,
            quality = com.example.domain.study.RecallQuality.AGAIN,
            nowMillis = now
        )
        assertEquals(0, failedAgain.repetitions)
        assertEquals(0, failedAgain.intervalDays)
        assertFalse(failedAgain.mastered)
    }

    @Test
    fun multiFormatExtractorDetectsAllDocumentTypesAndParsesTxt() = runTest {
        assertEquals(
            com.example.domain.pdf.DocumentFormat.DOCX,
            com.example.domain.pdf.DocumentFormat.detect("lecture_01.docx")
        )
        assertEquals(
            com.example.domain.pdf.DocumentFormat.PPTX,
            com.example.domain.pdf.DocumentFormat.detect("slides.pptx")
        )
        assertEquals(
            com.example.domain.pdf.DocumentFormat.TXT,
            com.example.domain.pdf.DocumentFormat.detect("notes.txt")
        )
        assertEquals(
            com.example.domain.pdf.DocumentFormat.IMAGE,
            com.example.domain.pdf.DocumentFormat.detect("formula_sheet.png")
        )

        val tempTxt = File.createTempFile("notes_", ".txt")
        try {
            tempTxt.writeText("Chapter 1: Thermodynamics\n\nFirst law states energy is conserved.")
            val pages = com.example.domain.pdf.MultiFormatDocumentExtractor.extractTxtPages(tempTxt)
            assertEquals(1, pages.size)
            assertTrue(pages[0].text.contains("Thermodynamics"))
            assertTrue(pages[0].text.contains("energy is conserved"))
        } finally {
            tempTxt.delete()
        }
    }

    @Test
    fun scientificSpeechNormalizerFormatsEquationsAndSplitsSafeChunks() {
        val arSpoken = com.example.domain.voice.ScientificSpeechNormalizer.normalizeForSpeech(
            raw = "**معادلة التفاعل**: 2H₂O → 2H₂ + O₂ و x² >= 0",
            language = com.example.core.AppLanguage.AR
        )
        assertFalse(arSpoken.contains("**"))
        assertTrue(arSpoken.contains("يؤدي إلى"))
        assertTrue(arSpoken.contains("تربيع"))
        assertTrue(arSpoken.contains("أكبر من أو يساوي"))

        val enSpoken = com.example.domain.voice.ScientificSpeechNormalizer.normalizeForSpeech(
            raw = "CO2 + H2O <=> H2CO3, where x^2 != 0",
            language = com.example.core.AppLanguage.EN
        )
        assertTrue(enSpoken.contains("in reversible equilibrium with"))
        assertTrue(enSpoken.contains("squared"))
        assertTrue(enSpoken.contains("not equal to"))

        val longParagraph = (1..40).joinToString(". ") { "هذه جملة علمية طويلة رقم $it تشرح آلية التفاعل الخلوي بوضوح" }
        val chunks = com.example.domain.voice.ScientificSpeechNormalizer.splitIntoSafeSpeechChunks(longParagraph, maxChunkChars = 260)
        assertTrue(chunks.size >= 4)
        assertTrue(chunks.all { it.length <= 260 && it.isNotBlank() })

        assertEquals(
            com.example.core.AppLanguage.AR,
            com.example.domain.voice.ScientificSpeechNormalizer.detectPrimaryLocaleLanguage("الميتوكوندريا تنتج ATP داخل الخلية", com.example.core.AppLanguage.EN)
        )
        assertEquals(
            com.example.core.AppLanguage.EN,
            com.example.domain.voice.ScientificSpeechNormalizer.detectPrimaryLocaleLanguage("Mitochondria produce ATP via oxidative phosphorylation", com.example.core.AppLanguage.AR)
        )
    }

    @Test
    fun smartboardValidatorSanitizesSvgAndAppliesCumulativeOperations() {
        assertTrue(com.example.domain.tutor.SmartboardValidator.isValidSvgPath("M 100 200 Q 400 50 700 200 L 700 420 Z"))
        assertFalse(com.example.domain.tutor.SmartboardValidator.isValidSvgPath("DROP TABLE; <script>alert(1)</script>"))
        assertFalse(com.example.domain.tutor.SmartboardValidator.isValidSvgPath("L 10 20"))

        val ops = com.example.domain.tutor.SmartboardValidator.parseSvgPathOps("M 10 20 L 100 20 Q 150 60 100 100 Z")
        assertEquals(4, ops.size)

        val formula = com.example.domain.tutor.SmartboardValidator.formatScientificFormula("6CO2 + 6H2O -> C6H12O6 + 6O2 and x^2 >= 0")
        assertTrue(formula.contains("CO₂"))
        assertTrue(formula.contains("H₂O"))
        assertTrue(formula.contains("→"))
        assertTrue(formula.contains("x²"))
        assertTrue(formula.contains("≥"))

        val validSvg = com.example.data.ai.SmartboardElement(
            id = "el_cell",
            type = com.example.data.ai.BoardElementType.SVG_PATH,
            title = "Cell Membrane",
            svgStrokes = listOf(com.example.data.ai.SvgPathStroke(d = "M 100 100 L 500 100 L 500 400 Z"))
        )
        val invalidSvg = com.example.data.ai.SmartboardElement(
            id = "el_bad",
            type = com.example.data.ai.BoardElementType.SVG_PATH,
            title = "Broken",
            svgStrokes = listOf(com.example.data.ai.SvgPathStroke(d = "INVALID"))
        )
        val eqElem = com.example.data.ai.SmartboardElement(
            id = "el_eq",
            type = com.example.data.ai.BoardElementType.EQUATION,
            title = "Ohm Law",
            content = "V = I * R"
        )

        val board1 = com.example.domain.tutor.SmartboardValidator.applyOperations(
            currentBoard = emptyList(),
            operations = listOf(
                com.example.data.ai.SmartboardOperation(com.example.data.ai.BoardOpType.ADD, "el_cell", validSvg),
                com.example.data.ai.SmartboardOperation(com.example.data.ai.BoardOpType.ADD, "el_bad", invalidSvg),
                com.example.data.ai.SmartboardOperation(com.example.data.ai.BoardOpType.ADD, "el_eq", eqElem)
            )
        )
        assertEquals(2, board1.size)
        assertTrue(board1.none { it.id == "el_bad" })

        val board2 = com.example.domain.tutor.SmartboardValidator.applyOperations(
            currentBoard = board1,
            operations = listOf(
                com.example.data.ai.SmartboardOperation(com.example.data.ai.BoardOpType.ERASE, "el_eq"),
                com.example.data.ai.SmartboardOperation(com.example.data.ai.BoardOpType.HIGHLIGHT, "el_cell")
            )
        )
        assertEquals(1, board2.size)
        assertTrue(board2.first().highlighted)
    }

    @Test
    fun autonomousRealCoverageReflectsMasteredAndDoesNotInflateSkipped() {
        val topics = listOf(
            com.example.data.local.CourseTopicEntity(
                id = "t1", subjectId = "s1", orderIndex = 0, topicTitle = "Intro",
                coverageStatus = com.example.data.ai.TopicCoverageStatus.MASTERED.key,
                objectivesCoveredCount = 3, objectivesTotalCount = 3
            ),
            com.example.data.local.CourseTopicEntity(
                id = "t2", subjectId = "s1", orderIndex = 1, topicTitle = "Skipped",
                coverageStatus = com.example.data.ai.TopicCoverageStatus.SKIPPED.key,
                objectivesCoveredCount = 0, objectivesTotalCount = 3
            ),
            com.example.data.local.CourseTopicEntity(
                id = "t3", subjectId = "s1", orderIndex = 2, topicTitle = "InProgress",
                coverageStatus = com.example.data.ai.TopicCoverageStatus.IN_PROGRESS.key,
                objectivesCoveredCount = 2, objectivesTotalCount = 4
            ),
            com.example.data.local.CourseTopicEntity(
                id = "t4", subjectId = "s1", orderIndex = 3, topicTitle = "NotStarted",
                coverageStatus = com.example.data.ai.TopicCoverageStatus.NOT_STARTED.key,
                objectivesCoveredCount = 0, objectivesTotalCount = 4
            )
        )
        val state = com.example.ui.viewmodel.AutonomousTutorUiState(syllabusTopics = topics)
        assertEquals(1, state.masteredTopicsCount)
        // t1=100, t2=0, t3=42 (0.5*85), t4=0 => 142 / 400 = 35%
        assertEquals(35, state.realCoveragePercent)
    }
}


