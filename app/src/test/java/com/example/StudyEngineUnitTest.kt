package com.example

import com.example.data.local.PdfChunkEntity
import com.example.domain.pdf.NativePdfTextExtractor
import com.example.domain.rag.PdfCitation
import com.example.domain.rag.RagRetriever
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
    fun ragDoesNotReturnUnrelatedRepresentativeChunksWhenNothingMatches() {
        val chunk = PdfChunkEntity(
            id = 77, subjectId = "s1", pdfFileId = "f1", fileName = "biology.pdf",
            pageNumber = 3, chunkIndex = 0,
            text = "Mitochondria produce ATP during cellular respiration",
            normalizedText = RagRetriever.normalizeForSearch("Mitochondria produce ATP during cellular respiration")
        )
        assertTrue(RagRetriever.retrieveRelevantChunks(listOf(chunk), "تاريخ الدولة العباسية").isEmpty())
    }

    @Test
    fun citationsAreKeptOnlyWhenFileAndPageExistInRetrievedEvidence() {
        val evidence = listOf(
            PdfChunkEntity(
                id = 88, subjectId = "s1", pdfFileId = "f1", fileName = "biology.pdf",
                pageNumber = 3, chunkIndex = 0, text = "Cellular respiration", normalizedText = "cellular respiration"
            )
        )
        val requested = listOf(PdfCitation("biology.pdf", 3), PdfCitation("biology.pdf", 9))
        assertEquals(listOf(PdfCitation("biology.pdf", 3)), RagRetriever.validateCitations(requested, evidence))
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

    @Test
    fun educationalTextFormatterSanitizesLeaksIsolatesRtlAndExtractsEquations() {
        val dirtyAiText = """
            ```json
            [TOOL: draw_diagram]
            "action": "EXPLAIN",
            <internal>do not reveal this</internal>
            ## ما هي الميتوكوندريا؟
            تقوم الميتوكوندريا (Mitochondria) بإنتاج الطاقة عبر جزيء ATP داخل الخلية.

            ${'$'}${'$'}C6H12O6 + 6O2 -> 6CO2 + 6H2O${'$'}${'$'}

            مثال تطبيقي: تحتاج خلايا عضلة القلب إلى عدد كبير من الميتوكوندريا لأنها تنقبض باستمرار.
            - خطوة أولى: تحلل الجلوكوز.
            الخلاصة: الميتوكوندريا هي محطة الطاقة الأساسية في الخلية.
            ```
        """.trimIndent()

        val sanitized = com.example.domain.text.EducationalTextFormatter.sanitizeStudentText(dirtyAiText)
        assertFalse(sanitized.contains("TOOL:"))
        assertFalse(sanitized.contains("\"action\""))
        assertFalse(sanitized.contains("do not reveal"))
        assertFalse(sanitized.contains("```"))

        val blocks = com.example.domain.text.EducationalTextFormatter.parseEducationalBlocks(
            raw = dirtyAiText,
            primaryLanguage = com.example.core.AppLanguage.AR
        )
        assertTrue(blocks.any { it is com.example.domain.text.EducationalBlock.Heading })
        val paragraph = blocks.filterIsInstance<com.example.domain.text.EducationalBlock.Paragraph>().first()
        // English scientific term inside Arabic RTL must be isolated with LRI (\u2066) and PDI (\u2069)
        assertTrue(paragraph.text.contains("\u2066(Mitochondria)\u2069"))
        assertTrue(paragraph.text.contains("\u2066ATP\u2069"))

        val eq = blocks.filterIsInstance<com.example.domain.text.EducationalBlock.EquationBlock>().first()
        assertTrue(eq.formula.contains("→"))
        assertTrue(eq.formula.contains("CO₂"))
        assertTrue(eq.formula.contains("H₂O"))

        val callouts = blocks.filterIsInstance<com.example.domain.text.EducationalBlock.CalloutBlock>()
        assertTrue(callouts.any { it.kind == com.example.domain.text.CalloutKind.EXAMPLE })
        assertTrue(callouts.any { it.kind == com.example.domain.text.CalloutKind.SUMMARY })
        assertTrue(blocks.any { it is com.example.domain.text.EducationalBlock.BulletItem })
    }

    @Test
    fun adaptive3DShapeAndDomainMappingsSupportAllScientificDomainsAndLegacyAliases() {
        // Biology, Anatomy, Chemistry, Physics, Geometry mappings
        assertEquals(com.example.data.ai.Domain3D.BIOLOGY, com.example.data.ai.Domain3D.fromRaw("BIOLOGY"))
        assertEquals(com.example.data.ai.Domain3D.ANATOMY, com.example.data.ai.Domain3D.fromRaw("MEDICAL"))
        assertEquals(com.example.data.ai.Domain3D.CHEMISTRY, com.example.data.ai.Domain3D.fromRaw("MOLECULAR"))
        assertEquals(com.example.data.ai.Domain3D.PHYSICS, com.example.data.ai.Domain3D.fromRaw("ELECTROMAGNETISM"))
        assertEquals(com.example.data.ai.Domain3D.ENGINEERING_GEOMETRY, com.example.data.ai.Domain3D.fromRaw("GEOMETRY"))

        assertEquals(com.example.data.ai.Shape3D.CELL_MEMBRANE, com.example.data.ai.Shape3D.fromRaw("LIPID_BILAYER"))
        assertEquals(com.example.data.ai.Shape3D.MITOCHONDRION, com.example.data.ai.Shape3D.fromRaw("MITOCHONDRIA"))
        assertEquals(com.example.data.ai.Shape3D.HELIX, com.example.data.ai.Shape3D.fromRaw("DOUBLE_HELIX"))
        assertEquals(com.example.data.ai.Shape3D.ORGAN_CHAMBER, com.example.data.ai.Shape3D.fromRaw("HEART"))
        assertEquals(com.example.data.ai.Shape3D.VESSEL_TUBE, com.example.data.ai.Shape3D.fromRaw("ARTERY"))
        assertEquals(com.example.data.ai.Shape3D.ATOM_SPHERE, com.example.data.ai.Shape3D.fromRaw("ATOM"))
        assertEquals(com.example.data.ai.Shape3D.VECTOR_ARROW, com.example.data.ai.Shape3D.fromRaw("FORCE"))
        assertEquals(com.example.data.ai.Shape3D.FIELD_LINES, com.example.data.ai.Shape3D.fromRaw("MAGNETIC_FIELD"))
        assertEquals(com.example.data.ai.Shape3D.WAVE_SURFACE, com.example.data.ai.Shape3D.fromRaw("SINE_WAVE"))

        // Backward compatibility with legacy 4-primitive saved artifacts
        assertEquals(com.example.data.ai.Shape3D.CUBOID, com.example.data.ai.Shape3D.fromRaw("BOX"))
        assertEquals(com.example.data.ai.Shape3D.TORUS, com.example.data.ai.Shape3D.fromRaw("RING"))
        assertEquals(com.example.data.ai.ModalityRecommendation.DIAGRAM_2D, com.example.data.ai.ModalityRecommendation.fromRaw("2D_DIAGRAM"))
        assertEquals(com.example.data.ai.FidelityLevel.SCIENTIFIC_STRUCTURAL, com.example.data.ai.FidelityLevel.fromRaw("SCIENTIFIC_STRUCTURAL"))
        assertEquals(com.example.data.ai.FidelityLevel.SCHEMATIC_APPROXIMATION, com.example.data.ai.FidelityLevel.fromRaw("unknown"))
        assertEquals(com.example.data.ai.Layer3D.OUTER_SHELL, com.example.data.ai.Layer3D.fromRaw("SHELL"))
        assertEquals(com.example.data.ai.ConnectionStyle3D.CHEMICAL_BOND, com.example.data.ai.ConnectionStyle3D.fromRaw("BOND"))
    }

    @Test
    fun studyErrorFormatterSeparatesAppCheckFromCustomKeyAndStripsRawQuotaWalls() {
        val wrappedAppCheck = RuntimeException(
            "generateContent failed",
            IllegalStateException("Unable to obtain valid Firebase token from AppCheck")
        )
        assertEquals(
            com.example.core.StudyErrorCategory.APP_CHECK_OR_FIREBASE_TOKEN,
            com.example.core.StudyErrorFormatter.classifyError(wrappedAppCheck, hasCustomApiKey = false)
        )
        assertTrue(com.example.core.StudyErrorFormatter.isAppCheckError(wrappedAppCheck))
        val arAppCheckMsg = com.example.core.StudyErrorFormatter.formatDetailedError(
            error = wrappedAppCheck,
            isArabic = true,
            hasCustomApiKey = false,
            fallbackAr = "فشل الطلب",
            fallbackEn = "Request failed"
        )
        assertTrue(arAppCheckMsg.contains("App Check"))
        assertFalse(arAppCheckMsg.contains("https://"))

        val http403Error = RuntimeException("HTTP 403 Forbidden")
        assertEquals(
            com.example.core.StudyErrorCategory.CLOUD_ACCESS_DENIED,
            com.example.core.StudyErrorFormatter.classifyError(http403Error, hasCustomApiKey = false)
        )
        assertEquals(
            com.example.core.StudyErrorCategory.INVALID_CUSTOM_API_KEY,
            com.example.core.StudyErrorFormatter.classifyError(http403Error, hasCustomApiKey = true)
        )

        val quotaWall = RuntimeException(
            """
            You exceeded your current quota, please check your plan and billing details.
            For more information on this error, head to: https://aistudio.google.com/docs/rate-limits
            Quota exceeded for metric: generativelanguage.googleapis.com/generate_content_free_tier_input_token_count, limit: 0, model: gemini-4-argon
            Please retry in 18h36m55s.
            """.trimIndent()
        )
        assertEquals(
            com.example.core.StudyErrorCategory.QUOTA_LIMIT,
            com.example.core.StudyErrorFormatter.classifyError(quotaWall, hasCustomApiKey = false)
        )
        val quotaFormatted = com.example.core.StudyErrorFormatter.formatDetailedError(
            error = quotaWall,
            isArabic = true,
            hasCustomApiKey = false,
            fallbackAr = "فشل بناء خريطة المنهج من المادة.",
            fallbackEn = "Course syllabus build failed"
        )
        assertFalse(quotaFormatted.contains("https://"))
        assertFalse(quotaFormatted.contains("generativelanguage.googleapis.com"))
        assertTrue(quotaFormatted.contains("Gemini 3.8 Flash"))
    }

    @Test
    fun fileNameUtilsPreservesMultiFormatExtensionsOnRename() {
        assertEquals(
            "Chapter_1_Summary.docx",
            com.example.core.FileNameUtils.preserveExtensionOnRename("lecture1.docx", "Chapter_1_Summary")
        )
        assertEquals(
            "Slides_Week2.pptx",
            com.example.core.FileNameUtils.preserveExtensionOnRename("week2.pptx", "Slides_Week2.")
        )
        assertEquals(
            "StudyNotes.txt",
            com.example.core.FileNameUtils.preserveExtensionOnRename("raw.txt", "StudyNotes.txt")
        )
        assertEquals(
            "Diagram.jpg",
            com.example.core.FileNameUtils.preserveExtensionOnRename("scan.jpg", "Diagram")
        )
        assertEquals(
            "original.pdf",
            com.example.core.FileNameUtils.preserveExtensionOnRename("original.pdf", "   ")
        )
    }

    @Test
    fun aiFallbackPolicyCascadesAcrossAllActiveGeminiModelsAndRoutesAroundExhaustedQuotas() {
        com.example.core.AiFallbackPolicy.clearExhaustedModels()
        val now = 1_750_000_000_000L

        val hydrogenCascade = com.example.core.AiFallbackPolicy.buildCandidateModelIds(
            selectedModel = com.example.data.ai.GeminiModelOption.GEMINI_4_HYDROGEN,
            nowMs = now
        )
        assertEquals(
            listOf(
                "gemini-4-hydrogen",
                "gemini-3.8-flash",
                "gemini-3.6-flash",
                "gemini-3.5-flash",
                "gemini-3.5-flash-lite"
            ),
            hydrogenCascade
        )

        val flashCascade = com.example.core.AiFallbackPolicy.buildCandidateModelIds(
            selectedModel = com.example.data.ai.GeminiModelOption.GEMINI_3_8_FLASH,
            nowMs = now
        )
        assertEquals(5, flashCascade.size)
        assertEquals("gemini-3.8-flash", flashCascade.first())
        assertEquals("gemini-3.5-flash-lite", flashCascade.last())

        // Simulate token/quota exhaustion on Hydrogen & 3.8 Flash -> 3.6 Flash must become #1 automatically
        com.example.core.AiFallbackPolicy.markModelExhausted(
            modelId = "gemini-4-hydrogen",
            errorMessage = "Quota exceeded. limit: 0",
            nowMs = now
        )
        com.example.core.AiFallbackPolicy.markModelExhausted(
            modelId = "gemini-3.8-flash",
            errorMessage = "HTTP 429 Too Many Requests. Please retry in 45s",
            nowMs = now
        )
        val afterQuotaFailover = com.example.core.AiFallbackPolicy.buildCandidateModelIds(
            selectedModel = com.example.data.ai.GeminiModelOption.GEMINI_4_HYDROGEN,
            nowMs = now + 1_000L
        )
        assertEquals("gemini-3.6-flash", afterQuotaFailover.first())
        assertEquals("gemini-3.5-flash", afterQuotaFailover[1])
        assertEquals("gemini-3.5-flash-lite", afterQuotaFailover[2])

        // After 50 seconds, 3.8 Flash's 45s cooldown expires and it becomes available ahead of daily-exhausted Hydrogen
        val afterCooldownReset = com.example.core.AiFallbackPolicy.buildCandidateModelIds(
            selectedModel = com.example.data.ai.GeminiModelOption.GEMINI_4_HYDROGEN,
            nowMs = now + 50_000L
        )
        assertEquals("gemini-3.8-flash", afterCooldownReset.first())

        com.example.core.AiFallbackPolicy.clearExhaustedModels()
        assertTrue(hydrogenCascade.none { it.contains("carbon") || it.contains("argon") || it.contains("neon") })
        assertTrue(hydrogenCascade.none { it.startsWith("gemini-1.") || it.startsWith("gemini-2.") || it.startsWith("gemini-3.1-") })
    }

    @Test
    fun studyErrorFormatterClassifiesHttp503HighDemandAsServerOverload() {
        val highDemand503 = RuntimeException(
            "HTTP 503: This model is currently experiencing high demand. Spikes in demand are usually temporary. Please try again later."
        )
        assertEquals(
            com.example.core.StudyErrorCategory.SERVER_OVERLOAD,
            com.example.core.StudyErrorFormatter.classifyError(highDemand503, hasCustomApiKey = true)
        )
        assertTrue(com.example.core.StudyErrorFormatter.isTransientOverloadOrRateLimit(highDemand503))

        val formattedAr = com.example.core.StudyErrorFormatter.formatDetailedError(
            error = highDemand503,
            isArabic = true,
            hasCustomApiKey = true,
            fallbackAr = "تعذّر حل المسألة عبر Gemini.",
            fallbackEn = "Could not solve problem."
        )
        assertTrue(formattedAr.contains("503"))
        assertTrue(formattedAr.contains("إعادة المحاولة"))
        assertTrue(formattedAr.contains("Flash-Lite"))
    }

    @Test
    fun homeworkSolutionParserAcceptsBothDetectedSubjectAndSubjectTagAndDiagramScene() {
        val rawWithSchemaKeys = """
            ```json
            {
              "recognizedProblem": "2x + 1 = 0",
              "subjectTag": "Mathematics",
              "conceptSummary": "Linear equation in one variable",
              "keyFormula": "ax + b = 0 => x = -b/a",
              "steps": [
                {
                  "stepNumber": 1,
                  "title": "Isolate 2x",
                  "equation": "2x = -1",
                  "reasoning": "Subtract 1 from both sides"
                },
                {
                  "stepNumber": 2,
                  "title": "Divide by 2",
                  "equation": "x = -1/2",
                  "explanation": "Divide both sides by 2"
                }
              ],
              "finalAnswer": "x = -0.5",
              "alternativeMethod": "Substitute x = -0.5 back into 2x + 1",
              "diagramScene": {
                "sceneKind": "GRAPH",
                "caption": "Root at x = -0.5",
                "primitives": [
                  {
                    "type": "LINE",
                    "points": [{"x": 0.2, "y": 0.8}, {"x": 0.8, "y": 0.2}],
                    "label": "y = 2x + 1",
                    "colorRole": "CHALK_CYAN"
                  }
                ]
              }
            }
            ```
        """.trimIndent()

        val parsed = com.example.data.ai.HomeworkSolutionData.fromJson(rawWithSchemaKeys)
        org.junit.Assert.assertNotNull(parsed)
        assertEquals("Mathematics", parsed!!.detectedSubject)
        assertEquals("2x + 1 = 0", parsed.recognizedProblem)
        assertEquals(2, parsed.steps.size)
        assertEquals("Subtract 1 from both sides", parsed.steps[0].explanation)
        assertEquals("x = -0.5", parsed.finalAnswer)
        assertEquals(1, parsed.visualPrimitives.size)
        assertEquals(0.2f, parsed.visualPrimitives[0].x1, 0.01f)
        assertEquals(0.8f, parsed.visualPrimitives[0].x2, 0.01f)
    }

    @Test
    fun restClientResolvesLiveModelCandidatesAndExcludesDeprecatedAndNonTextModels() {
        com.example.core.AiFallbackPolicy.clearExhaustedModels()
        val liveFromApi = listOf(
            "gemini-2.5-flash-lite",
            "gemini-3.1-flash-tts-preview",
            "gemini-3.5-flash-lite",
            "gemini-3.8-flash",
            "gemini-4-hydrogen",
            "gemini-4-neon",
            "gemini-4-argon",
            "gemini-4-carbon",
            "gemini-3.8-flash-tts",
            "gemini-nano-banana-2.1",
            "text-embedding-004"
        )
        val resolvedText = com.example.data.ai.GeminiDirectRestClient.resolveTextModelCandidates(
            cleanKey = "dummy",
            primaryCandidates = listOf("gemini-3.8-flash"),
            liveModelsOverride = liveFromApi
        )
        // Paid Blaze Gemini 4 models (carbon/argon/neon) MUST be excluded; only free-tier text models remain, with Flash-Lite LAST
        assertEquals(
            listOf(
                "gemini-3.8-flash",
                "gemini-4-hydrogen",
                "gemini-3.5-flash-lite"
            ),
            resolvedText
        )

        val resolvedTts = com.example.data.ai.GeminiDirectRestClient.resolveTtsModelCandidates(
            cleanKey = "dummy",
            primaryCandidates = listOf("gemini-3.8-flash-tts", "gemini-3.8-flash-lite-tts"),
            liveModelsOverride = liveFromApi
        )
        assertEquals(listOf("gemini-3.8-flash-tts", "gemini-3.8-flash-lite-tts"), resolvedTts)
    }

    @Test
    fun mathExpressionParserConvertsVerbalMathLatexFractionsRadicalsMatricesAndChemistry() {
        val verbal = com.example.domain.text.MathExpressionParser.normalizeForMathAst("x equals 2 plus 3 times 4")
        assertEquals("x = 2 + 3 × 4", verbal)

        val quadraticLines = com.example.domain.text.MathExpressionParser.parseEquationLines(
            "x = \\frac{-b \\pm \\sqrt{b^{2} - 4ac}}{2a}"
        )
        assertEquals(1, quadraticLines.size)
        val hasFraction = quadraticLines[0].any { it is com.example.domain.text.MathAstNode.FractionNode }
        assertTrue(hasFraction)
        val fractionNode = quadraticLines[0].filterIsInstance<com.example.domain.text.MathAstNode.FractionNode>().first()
        assertTrue(fractionNode.numerator.any { it is com.example.domain.text.MathAstNode.RadicalNode })

        val matrixLines = com.example.domain.text.MathExpressionParser.parseEquationLines(
            "\\begin{pmatrix} a & b \\\\ c & d \\end{pmatrix}"
        )
        assertEquals(1, matrixLines.size)
        val matrixNode = matrixLines[0].filterIsInstance<com.example.domain.text.MathAstNode.MatrixNode>().first()
        assertEquals(2, matrixNode.rows.size)
        assertEquals(2, matrixNode.rows[0].size)

        val chem = com.example.domain.text.MathExpressionParser.toPlainReadableUnicode("H2SO4 + 2NaOH -> Na2SO4 + 2H2O")
        assertTrue(chem.contains("H₂SO₄"))
        assertTrue(chem.contains("Na₂SO₄"))
        assertTrue(chem.contains("→"))
    }

    @Test
    fun materialPipelineStagesAnd3DTapHitTestingBehaveDeterministically() {
        assertEquals(11, com.example.domain.pdf.MaterialPipelineStage.TOTAL_STAGES)
        assertEquals(1, com.example.domain.pdf.MaterialPipelineStage.PDF_IMPORT.stepNumber)
        assertEquals(10, com.example.domain.pdf.MaterialPipelineStage.LESSON_GENERATION.stepNumber)
        assertEquals(11, com.example.domain.pdf.MaterialPipelineStage.PROFESSOR_TEACHING_MODE.stepNumber)

        val failedPipeline = com.example.domain.pdf.MaterialPipelineState(
            isRunning = false,
            failedStage = com.example.domain.pdf.MaterialPipelineStage.LESSON_GENERATION,
            failureReason = "Temporary network error"
        )
        assertTrue(failedPipeline.canResumeFromFailedStage)

        assertEquals(com.example.data.ai.TutorExpression.IDLE, com.example.data.ai.TutorExpression.fromKey("IDLE"))
        assertEquals(com.example.data.ai.TutorExpression.ANSWERING, com.example.data.ai.TutorExpression.fromKey("ANSWERING"))

        val backNode = com.example.ui.components.Projected3DNode(
            node = com.example.data.ai.Node3D(
                id = "membrane",
                label = "Membrane",
                x = 0f,
                y = 0f,
                z = -0.3f,
                radius = 0.4f,
                shape = com.example.data.ai.Shape3D.CELL_MEMBRANE,
                colorRole = "PRIMARY",
                explanation = "Outer cell membrane",
                fileName = "bio.pdf",
                pageNumber = 1
            ),
            screenX = 150f,
            screenY = 150f,
            depth = -0.3f,
            screenRadius = 40f,
            perspectiveScale = 1f
        )
        val frontNode = com.example.ui.components.Projected3DNode(
            node = com.example.data.ai.Node3D(
                id = "nucleus",
                label = "Nucleus",
                x = 0f,
                y = 0f,
                z = 0.4f,
                radius = 0.25f,
                shape = com.example.data.ai.Shape3D.NUCLEUS,
                colorRole = "ACCENT",
                explanation = "Cell nucleus",
                fileName = "bio.pdf",
                pageNumber = 1
            ),
            screenX = 155f,
            screenY = 152f,
            depth = 0.4f,
            screenRadius = 25f,
            perspectiveScale = 1.1f
        )
        val tapped = com.example.ui.components.findTappedNodeId(
            tapOffset = androidx.compose.ui.geometry.Offset(154f, 150f),
            projectedNodes = listOf(backNode, frontNode)
        )
        assertEquals("nucleus", tapped)
    }

    @Test
    fun aiRequestRetryPolicyClassifiesErrorsHonorsRetryAfterAndSkipsAuthRetries() = runTest {
        val rateLimitErr = com.example.data.ai.GeminiApiHttpException(429, "Quota exceeded. Please retry in 2.5s.")
        assertEquals(
            com.example.data.ai.AiErrorCategory.RATE_LIMIT,
            com.example.data.ai.AiRequestRetryPolicy.classifyError(rateLimitErr)
        )
        assertTrue(com.example.data.ai.AiRequestRetryPolicy.isRetryable(com.example.data.ai.AiErrorCategory.RATE_LIMIT))
        assertEquals(
            2_500L,
            com.example.data.ai.AiRequestRetryPolicy.extractRetryAfterMs(rateLimitErr.message)
        )

        val authErr = com.example.data.ai.GeminiApiHttpException(401, "API key invalid")
        assertEquals(
            com.example.data.ai.AiErrorCategory.AUTHENTICATION_ERROR,
            com.example.data.ai.AiRequestRetryPolicy.classifyError(authErr)
        )
        assertFalse(com.example.data.ai.AiRequestRetryPolicy.isRetryable(com.example.data.ai.AiErrorCategory.AUTHENTICATION_ERROR))

        val appCheckErr = IllegalStateException("Unable to obtain valid Firebase token from AppCheck")
        assertEquals(
            com.example.data.ai.AiErrorCategory.APP_CHECK_ERROR,
            com.example.data.ai.AiRequestRetryPolicy.classifyError(appCheckErr)
        )
        assertFalse(com.example.data.ai.AiRequestRetryPolicy.isRetryable(com.example.data.ai.AiErrorCategory.APP_CHECK_ERROR))

        // Transient timeout retries and succeeds on attempt 2
        var transientAttempts = 0
        val recovered = com.example.data.ai.AiRequestRetryPolicy.executeWithRetry(maxAttempts = 3) {
            transientAttempts++
            if (transientAttempts < 2) throw java.net.SocketTimeoutException("read timed out")
            "ok"
        }
        assertEquals("ok", recovered)
        assertEquals(2, transientAttempts)

        // Auth error must never retry
        var authAttempts = 0
        var caughtAuth = false
        try {
            com.example.data.ai.AiRequestRetryPolicy.executeWithRetry(maxAttempts = 3) {
                authAttempts++
                throw authErr
            }
        } catch (_: com.example.data.ai.GeminiApiHttpException) {
            caughtAuth = true
        }
        assertTrue(caughtAuth)
        assertEquals(1, authAttempts)
    }

    @Test
    fun smartboardEnrichmentSynthesizesEvaluationDefinitionAndCheckpointCumulatively() {
        val eval = com.example.data.ai.StudentAnswerEvaluation(
            questionAsked = "Where is most ATP produced in the cell?",
            studentAnswer = "ATP is made in the mitochondria",
            verdict = com.example.data.ai.AnswerEvaluationVerdict.PARTIALLY_CORRECT,
            correctPart = "Identified mitochondria correctly",
            misconceptionPart = "Omitted oxidative phosphorylation",
            explanation = "Correct organelle, but remember oxidative phosphorylation produces most ATP.",
            correctModelAnswer = "Mitochondria produce most ATP via oxidative phosphorylation.",
            conceptEvaluated = "Oxidative Phosphorylation"
        )
        val turn = com.example.data.ai.AutonomousTutorTurn(
            action = com.example.data.ai.TutorPedagogicalAction.EXPLAIN,
            chosenStyle = com.example.data.ai.AutonomousTeachingStyle.SOCRATIC_QA,
            turnHeadline = "Cellular Respiration ATP Yield",
            segments = listOf(
                com.example.data.ai.SpokenBoardSegment(
                    segmentId = "s1",
                    spokenText = "Great start! Mitochondria generate ATP through oxidative phosphorylation.",
                    displayCaption = "Mitochondria generate most ATP via oxidative phosphorylation.",
                    isFromSource = true,
                    sourceCitation = "bio.pdf - p. 9"
                )
            ),
            boardOperations = emptyList(),
            checkpointQuestion = "Which inner membrane structure increases surface area for ATP synthesis?",
            checkpointHint = "Think of the folded inner membrane.",
            questionType = com.example.data.ai.TutorQuestionType.EXPLANATION,
            answerEvaluation = eval,
            currentSubConcept = "Oxidative Phosphorylation",
            sourceCitations = listOf("bio.pdf - p. 9")
        )

        val enrichedOps = com.example.domain.tutor.SmartboardValidator.enrichBoardOperationsForTurn(
            turn = turn,
            turnNumber = 2,
            language = com.example.core.AppLanguage.EN
        )
        val board = com.example.domain.tutor.SmartboardValidator.applyOperations(
            currentBoard = emptyList(),
            operations = enrichedOps
        )

        assertTrue(board.any { it.type == com.example.data.ai.BoardElementType.ANSWER_EVALUATION })
        assertTrue(board.any { it.type == com.example.data.ai.BoardElementType.DEFINITION })
        assertTrue(board.any { it.type == com.example.data.ai.BoardElementType.CHECKPOINT_QUESTION })
        assertEquals(3, board.size)
    }

    @Test
    fun autonomousTeachingStateMachineEnforcesAutopilotAndAntiInfiniteReteachCap() {
        // Checkpoint always triggers listening
        assertEquals(
            com.example.domain.tutor.PostPresentationDecision.START_LISTENING_FOR_ANSWER,
            com.example.domain.tutor.AutonomousTeachingStateMachine.decideAfterPresentation(
                isLessonPaused = false,
                isGeneratingTurn = false,
                isAutopilotEnabled = true,
                checkpointQuestion = "What is the unit of force?",
                isTopicCompleted = false,
                hasActiveInterrupt = false
            )
        )
        // Autopilot auto-advances when no checkpoint and not paused
        assertEquals(
            com.example.domain.tutor.PostPresentationDecision.AUTO_ADVANCE_NEXT_STEP,
            com.example.domain.tutor.AutonomousTeachingStateMachine.decideAfterPresentation(
                isLessonPaused = false,
                isGeneratingTurn = false,
                isAutopilotEnabled = true,
                checkpointQuestion = "",
                isTopicCompleted = false,
                hasActiveInterrupt = false
            )
        )
        // Paused never auto-advances
        assertEquals(
            com.example.domain.tutor.PostPresentationDecision.PAUSE_OR_IDLE,
            com.example.domain.tutor.AutonomousTeachingStateMachine.decideAfterPresentation(
                isLessonPaused = true,
                isGeneratingTurn = false,
                isAutopilotEnabled = true,
                checkpointQuestion = "",
                isTopicCompleted = false,
                hasActiveInterrupt = false
            )
        )
        // Completed topic stops cleanly
        assertEquals(
            com.example.domain.tutor.PostPresentationDecision.COMPLETE_TOPIC,
            com.example.domain.tutor.AutonomousTeachingStateMachine.decideAfterPresentation(
                isLessonPaused = false,
                isGeneratingTurn = false,
                isAutopilotEnabled = true,
                checkpointQuestion = "",
                isTopicCompleted = true,
                hasActiveInterrupt = false
            )
        )

        val objectives = listOf("Define Newton's Second Law", "Apply F = ma")
        val reteachTurn = com.example.data.ai.AutonomousTutorTurn(
            action = com.example.data.ai.TutorPedagogicalAction.RETEACH_ALT_STYLE,
            chosenStyle = com.example.data.ai.AutonomousTeachingStyle.ANALOGIES_EXAMPLES,
            turnHeadline = "Reteaching F = ma",
            segments = emptyList(),
            boardOperations = emptyList(),
            weakConceptDetected = "Force vs Mass",
            coveredObjectives = listOf("Apply F = ma"),
            answerEvaluation = com.example.data.ai.StudentAnswerEvaluation(
                verdict = com.example.data.ai.AnswerEvaluationVerdict.INCORRECT,
                explanation = "Force is mass times acceleration, not mass divided by acceleration."
            )
        )
        val afterFirstMiss = com.example.domain.tutor.AutonomousTeachingStateMachine.computePostTurnProgression(
            allTopicObjectives = objectives,
            priorCompletedObjectives = listOf("Define Newton's Second Law"),
            priorReteachAttempts = emptyMap(),
            turn = reteachTurn,
            hadStudentAnswer = true
        )
        assertEquals(com.example.data.ai.AutonomousTeachingState.RETEACHING, afterFirstMiss.nextTeachingState)
        assertEquals(1, afterFirstMiss.updatedReteachAttempts["force vs mass"])
        assertFalse(afterFirstMiss.shouldForceAdvanceNextReteach)
        // Weak concept must NOT mark objective completed during reteach
        assertEquals(listOf("Define Newton's Second Law"), afterFirstMiss.completedObjectives)

        val afterSecondMiss = com.example.domain.tutor.AutonomousTeachingStateMachine.computePostTurnProgression(
            allTopicObjectives = objectives,
            priorCompletedObjectives = afterFirstMiss.completedObjectives,
            priorReteachAttempts = afterFirstMiss.updatedReteachAttempts,
            turn = reteachTurn,
            hadStudentAnswer = true
        )
        assertEquals(2, afterSecondMiss.updatedReteachAttempts["force vs mass"])
        assertTrue(afterSecondMiss.shouldForceAdvanceNextReteach)

        val masteredTurn = com.example.data.ai.AutonomousTutorTurn(
            action = com.example.data.ai.TutorPedagogicalAction.COMPLETE_TOPIC,
            chosenStyle = com.example.data.ai.AutonomousTeachingStyle.STEP_BY_STEP_SOLVING,
            turnHeadline = "Topic Mastered",
            segments = emptyList(),
            boardOperations = emptyList(),
            currentSubConcept = "Force vs Mass",
            coveredObjectives = listOf("Apply F = ma"),
            answerEvaluation = com.example.data.ai.StudentAnswerEvaluation(
                verdict = com.example.data.ai.AnswerEvaluationVerdict.CORRECT,
                explanation = "Spot on!"
            )
        )
        val afterCorrect = com.example.domain.tutor.AutonomousTeachingStateMachine.computePostTurnProgression(
            allTopicObjectives = objectives,
            priorCompletedObjectives = afterSecondMiss.completedObjectives,
            priorReteachAttempts = afterSecondMiss.updatedReteachAttempts,
            turn = masteredTurn,
            hadStudentAnswer = true
        )
        assertTrue(afterCorrect.isTopicCompleted)
        assertEquals(com.example.data.ai.AutonomousTeachingState.COMPLETING, afterCorrect.nextTeachingState)
        assertTrue(afterCorrect.remainingObjectives.isEmpty())
        assertFalse(afterCorrect.updatedReteachAttempts.containsKey("force vs mass"))
    }

    @Test
    fun autonomousProfessorModelsAndSmartboardValidationHandleNewInteractiveTypes() {
        // New enum parsing & defaults
        assertEquals(
            com.example.data.ai.AutonomousTeachingState.RETEACHING,
            com.example.data.ai.AutonomousTeachingState.fromKey("RETEACHING")
        )
        assertEquals(
            com.example.data.ai.AutonomousTeachingState.IDLE,
            com.example.data.ai.AutonomousTeachingState.fromKey("unknown_state")
        )
        assertEquals(
            com.example.data.ai.TutorQuestionType.APPLICATION,
            com.example.data.ai.TutorQuestionType.fromKey("APPLICATION")
        )
        assertEquals(
            com.example.data.ai.AnswerEvaluationVerdict.PARTIALLY_CORRECT,
            com.example.data.ai.AnswerEvaluationVerdict.fromKey("PARTIALLY_CORRECT")
        )
        assertEquals(
            com.example.data.ai.BoardElementType.CHECKPOINT_QUESTION,
            com.example.data.ai.BoardElementType.fromKey("CHECKPOINT_QUESTION")
        )
        assertEquals(
            com.example.data.ai.BoardElementType.ANSWER_EVALUATION,
            com.example.data.ai.BoardElementType.fromKey("ANSWER_EVALUATION")
        )
        assertEquals(
            com.example.data.ai.BoardElementType.DEFINITION,
            com.example.data.ai.BoardElementType.fromKey("DEFINITION")
        )

        // StudentAnswerEvaluation.isEvaluated semantics
        val emptyEval = com.example.data.ai.StudentAnswerEvaluation()
        assertFalse(emptyEval.isEvaluated)
        val validEval = com.example.data.ai.StudentAnswerEvaluation(
            studentAnswer = "Energy is conserved",
            verdict = com.example.data.ai.AnswerEvaluationVerdict.CORRECT,
            explanation = "Exact statement of the First Law."
        )
        assertTrue(validEval.isEvaluated)

        // SmartboardValidator accepts valid new types and rejects blank ones
        val validDef = com.example.data.ai.SmartboardElement(
            id = "def_1",
            type = com.example.data.ai.BoardElementType.DEFINITION,
            title = "Entropy",
            content = "A measure of microscopic disorder in a thermodynamic system."
        )
        val blankDef = com.example.data.ai.SmartboardElement(
            id = "def_blank",
            type = com.example.data.ai.BoardElementType.DEFINITION
        )
        org.junit.Assert.assertNotNull(com.example.domain.tutor.SmartboardValidator.validateElement(validDef))
        org.junit.Assert.assertNull(com.example.domain.tutor.SmartboardValidator.validateElement(blankDef))

        val validEvalEl = com.example.data.ai.SmartboardElement(
            id = "eval_1",
            type = com.example.data.ai.BoardElementType.ANSWER_EVALUATION,
            title = "Correct Answer",
            answerEvaluation = validEval
        )
        val blankEvalEl = com.example.data.ai.SmartboardElement(
            id = "eval_blank",
            type = com.example.data.ai.BoardElementType.ANSWER_EVALUATION
        )
        org.junit.Assert.assertNotNull(com.example.domain.tutor.SmartboardValidator.validateElement(validEvalEl))
        org.junit.Assert.assertNull(com.example.domain.tutor.SmartboardValidator.validateElement(blankEvalEl))

        // Backoff delay honors Retry-After and bounds exponential backoff
        val retryAfterDelay = com.example.data.ai.AiRequestRetryPolicy.computeBackoffDelayMs(
            attemptIndex = 0,
            category = com.example.data.ai.AiErrorCategory.RATE_LIMIT,
            errorMessage = "Please retry in 3s",
            jitterSeed = 0.0
        )
        assertEquals(3_000L, retryAfterDelay)

        val cappedDelay = com.example.data.ai.AiRequestRetryPolicy.computeBackoffDelayMs(
            attemptIndex = 5,
            category = com.example.data.ai.AiErrorCategory.NETWORK_ERROR,
            jitterSeed = 1.0
        )
        assertTrue(cappedDelay <= 5_500L)
    }

    @Test
    fun aqAndAizaKeysDefaultToGoogleAiStudioAndOnlyUseVertexWhenResolved() {
        val aqStudioKey = "AQ.studio-test"
        val aqVertexKey = "AQ.vertex-test"
        val aizaKey = "studio-test"

        com.example.data.ai.GeminiDirectRestClient.setResolvedEndpointModeForTesting(aqStudioKey, null)
        com.example.data.ai.GeminiDirectRestClient.setResolvedEndpointModeForTesting(aqVertexKey, null)

        assertTrue(com.example.data.ai.GeminiDirectRestClient.hasAqKeyPrefix(aqStudioKey))
        assertFalse(com.example.data.ai.GeminiDirectRestClient.hasAqKeyPrefix(aizaKey))

        // Untested AQ. key ALWAYS tries Google AI Studio (generativelanguage.googleapis.com) FIRST
        val untestedAqUrls = com.example.data.ai.GeminiDirectRestClient.buildModelEndpointUrls(
            cleanKey = aqStudioKey,
            modelId = "gemini-4-neon",
            action = "generateContent"
        )
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-4-neon:generateContent",
            untestedAqUrls.first()
        )

        // Confirmed Google AI Studio AQ. key ONLY hits generativelanguage.googleapis.com
        com.example.data.ai.GeminiDirectRestClient.setResolvedEndpointModeForTesting(
            aqStudioKey,
            com.example.data.ai.GeminiDirectRestClient.ApiEndpointMode.GOOGLE_AI_STUDIO
        )
        assertEquals(
            listOf("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent"),
            com.example.data.ai.GeminiDirectRestClient.buildModelEndpointUrls(
                cleanKey = aqStudioKey,
                modelId = "gemini-3.8-flash",
                action = "generateContent"
            )
        )

        // Confirmed Vertex AI Express AQ. key routes to aiplatform.googleapis.com (v1beta1 first for TTS)
        com.example.data.ai.GeminiDirectRestClient.setResolvedEndpointModeForTesting(
            aqVertexKey,
            com.example.data.ai.GeminiDirectRestClient.ApiEndpointMode.VERTEX_EXPRESS
        )
        val vertexTtsUrls = com.example.data.ai.GeminiDirectRestClient.buildModelEndpointUrls(
            cleanKey = aqVertexKey,
            modelId = "gemini-3.8-flash-tts",
            action = "generateContent",
            preferBetaForVertex = true
        )
        assertEquals(
            listOf(
                "https://aiplatform.googleapis.com/v1beta1/publishers/google/models/gemini-3.8-flash-tts:generateContent",
                "https://aiplatform.googleapis.com/v1/publishers/google/models/gemini-3.8-flash-tts:generateContent"
            ),
            vertexTtsUrls
        )

        // Standard AIza Google AI Studio key routes directly to generativelanguage.googleapis.com
        val studioUrls = com.example.data.ai.GeminiDirectRestClient.buildModelEndpointUrls(
            cleanKey = aizaKey,
            modelId = "gemini-3.8-flash",
            action = "generateContent"
        )
        assertEquals(
            listOf("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent"),
            studioUrls
        )

        com.example.data.ai.GeminiDirectRestClient.setResolvedEndpointModeForTesting(aqStudioKey, null)
        com.example.data.ai.GeminiDirectRestClient.setResolvedEndpointModeForTesting(aqVertexKey, null)
    }

    @Test
    fun lessonPreparationEngineBuildsMultiBoardsMergesPrefetchAndGeneratesGroundedActivities() {
        val plan = com.example.data.ai.LessonPreparationPlan(
            topicId = "topic_cell",
            lessonTitle = "تركيب الخلية",
            analysisSummary = "دراسة مكونات الخلية الحيوانية والنباتية ووظائفها.",
            mainIdeas = listOf(
                com.example.data.ai.PreparedIdeaNode(
                    ideaIndex = 0,
                    title = "الغشاء البلازمي",
                    subPoints = listOf("النفاذية الاختيارية", "الطبقة الدهنية المزدوجة"),
                    isPrepared = true,
                    isExplained = true
                ),
                com.example.data.ai.PreparedIdeaNode(
                    ideaIndex = 1,
                    title = "الميتوكوندريا وإنتاج الطاقة",
                    subPoints = listOf("التنفس الخلوي", "الأعراف الداخلية"),
                    definitions = listOf(
                        com.example.data.ai.ConceptDefinition("ATP", "عملة الطاقة في الخلية الحية")
                    ),
                    relationsNote = "بعد دخول المغذيات عبر الغشاء البلازمي، تحولها الميتوكوندريا إلى طاقة.",
                    isPrepared = false,
                    isExplained = false
                )
            )
        )

        val starterQ = com.example.data.ai.InBoardQuestion(
            id = "q_1",
            type = com.example.data.ai.InBoardQuestionType.TRUE_FALSE,
            conceptIndex = 0,
            prompt = "ينظم الغشاء البلازمي مرور المواد بخاصية النفاذية الاختيارية.",
            options = listOf("صحيح", "خطأ"),
            correctAnswer = "صحيح",
            explanation = "نعم، هذه الوظيفة الأساسية للغشاء البلازمي."
        )

        val initialBoards = com.example.domain.tutor.LessonPreparationEngine.buildInitialBoardsFromPlan(
            plan = plan,
            language = com.example.core.AppLanguage.AR,
            starterQuestions = listOf(starterQ)
        )
        // Expect INTRO + 2 CONCEPT + COMPARISON + PRACTICE_QA + QUIZ = 6 boards
        assertEquals(6, initialBoards.size)
        assertTrue(initialBoards.any { it.kind == com.example.data.ai.ClassroomBoardKind.INTRO })
        assertTrue(initialBoards.any { it.kind == com.example.data.ai.ClassroomBoardKind.COMPARISON })
        assertTrue(initialBoards.any { it.kind == com.example.data.ai.ClassroomBoardKind.PRACTICE_QA })
        assertTrue(initialBoards.any { it.kind == com.example.data.ai.ClassroomBoardKind.QUIZ })

        // Mark starterQ as submitted in practice board, then merge background-prepared Idea #2
        val answeredBoards = initialBoards.map { b ->
            if (b.kind == com.example.data.ai.ClassroomBoardKind.PRACTICE_QA) {
                b.copy(questions = b.questions.map { it.copy(studentAnswer = "صحيح", isSubmitted = true, isCorrect = true) })
            } else b
        }
        val preparedIdea2 = com.example.data.ai.ClassroomBoard(
            id = com.example.domain.tutor.LessonPreparationEngine.conceptBoardId(1),
            kind = com.example.data.ai.ClassroomBoardKind.CONCEPT,
            conceptIndex = 1,
            title = "الميتوكوندريا وإنتاج الطاقة",
            keyPoints = listOf("تنتج ATP", "تحتوي على DNA خاص"),
            questions = listOf(
                com.example.data.ai.InBoardQuestion(
                    id = "q_2",
                    type = com.example.data.ai.InBoardQuestionType.MCQ,
                    conceptIndex = 1,
                    prompt = "ما الجزيء المسؤول عن الطاقة في الميتوكوندريا؟",
                    options = listOf("ATP", "DNA", "RNA", "H2O"),
                    correctAnswer = "ATP"
                )
            ),
            isPrepared = true,
            isExplained = false
        )

        val mergedBoards = com.example.domain.tutor.LessonPreparationEngine.mergePreparedIdeaBoard(answeredBoards, preparedIdea2)
        val qaBoard = mergedBoards.first { it.kind == com.example.data.ai.ClassroomBoardKind.PRACTICE_QA }
        assertEquals(2, qaBoard.questions.size)
        // Must preserve student's previous answer on q_1!
        assertTrue(qaBoard.questions.first { it.id == "q_1" }.isSubmitted)

        // Grounded busy-time learning activities must come strictly from real lesson definitions/questions/points
        val busyActivities = com.example.domain.tutor.LessonPreparationEngine.buildGroundedBusyActivities(
            boards = mergedBoards,
            plan = plan,
            language = com.example.core.AppLanguage.AR
        )
        assertTrue(busyActivities.isNotEmpty())
        assertTrue(busyActivities.any { it.frontPrompt.contains("ATP") || it.backAnswer.contains("ATP") })

        // Local objective answer grading (Arabic True/False + MCQ + open-ended delegation)
        assertEquals(true, com.example.domain.tutor.LessonPreparationEngine.evaluateObjectiveAnswerLocally(starterQ, "صح"))
        assertEquals(false, com.example.domain.tutor.LessonPreparationEngine.evaluateObjectiveAnswerLocally(starterQ, "خطأ"))
        assertEquals(true, com.example.domain.tutor.LessonPreparationEngine.evaluateObjectiveAnswerLocally(preparedIdea2.questions.first(), "atp"))
        val openQ = com.example.data.ai.InBoardQuestion(
            id = "q_open",
            type = com.example.data.ai.InBoardQuestionType.COMPREHENSION,
            prompt = "اشرح العلاقة بين الغشاء والميتوكوندريا.",
            correctAnswer = "يدخل الغشاء المغذيات وتنتج الميتوكوندريا الطاقة."
        )
        assertEquals(null, com.example.domain.tutor.LessonPreparationEngine.evaluateObjectiveAnswerLocally(openQ, "إجابة الطالب"))

        // Real progress calculation (> 0% since Idea 0 is explained and q_1 is solved, < 100% since Idea 1 not yet explained)
        val progress = com.example.domain.tutor.LessonPreparationEngine.computeLessonProgressPercent(mergedBoards, plan)
        assertTrue("Expected progress between 1 and 99, got $progress", progress in 1..99)
    }

    @Test
    fun classroomAiPromptsSynthesizesStructuredVectorDiagramFromLessonIdea() {
        val diagram = com.example.data.ai.ClassroomAiPrompts.synthesizeConceptVectorDiagram(
            elementId = "el_heart_0",
            title = "حجرات القلب الأربعة",
            keyPoints = listOf("الأذين الأيمن يستقبل الدم", "البطين الأيمن يضخ للرئتين", "الصمامات تنظم الاتجاه"),
            definitions = listOf(com.example.data.ai.ConceptDefinition("الصمام التاجي", "يفصل الأذين الأيسر عن البطين الأيسر"))
        )
        assertEquals(com.example.data.ai.BoardElementType.VECTOR_PRIMITIVE, diagram.type)
        assertTrue("Expected >= 5 primitives (header + arrows + nodes)", diagram.primitives.size >= 5)
        assertTrue(diagram.primitives.any { it.type == com.example.data.ai.DrawingPrimitiveType.ARROW })
        assertTrue(diagram.primitives.any { it.label.contains("الأذين الأيمن") })
    }

    @Test
    fun classroomTimelineEngineSynchronizesProgressiveDrawingHighlightMoveEraseAndCompletenessGuard() {
        val board = com.example.data.ai.ClassroomBoard(
            id = "concept_0",
            kind = com.example.data.ai.ClassroomBoardKind.CONCEPT,
            conceptIndex = 0,
            title = "الانقسام المتساوي",
            keyPoints = listOf("تضاعف الكروموسومات", "اصطفاف الكروموسومات", "انفصال الخليتين"),
            boardElements = listOf(
                com.example.data.ai.SmartboardElement(
                    id = "el_mitosis",
                    type = com.example.data.ai.BoardElementType.VECTOR_PRIMITIVE,
                    title = "مراحل الانقسام",
                    primitives = listOf(
                        com.example.data.ai.WhiteboardDrawingPrimitive(com.example.data.ai.DrawingPrimitiveType.CIRCLE, x1 = 0.25f, y1 = 0.5f, radius = 0.14f, label = "خلية أم"),
                        com.example.data.ai.WhiteboardDrawingPrimitive(com.example.data.ai.DrawingPrimitiveType.ARROW, x1 = 0.40f, y1 = 0.5f, x2 = 0.58f, y2 = 0.5f, label = "انقسام"),
                        com.example.data.ai.WhiteboardDrawingPrimitive(com.example.data.ai.DrawingPrimitiveType.CIRCLE, x1 = 0.74f, y1 = 0.5f, radius = 0.14f, label = "خليتان")
                    )
                )
            ),
            segments = listOf(
                com.example.data.ai.SpokenBoardSegment("s0", "أولاً تبدأ الخلية الأم بتضاعف الكروموسومات.", "تضاعف الكروموسومات", linkedElementIds = listOf("el_mitosis")),
                com.example.data.ai.SpokenBoardSegment("s1", "ثانياً تصطف الكروموسومات وتنتقل عبر السهم.", "اصطفاف الكروموسومات", linkedElementIds = listOf("el_mitosis")),
                com.example.data.ai.SpokenBoardSegment("s2", "أخيراً تنفصل الخليتان وتكتمل الفكرة.", "انفصال الخليتين", linkedElementIds = listOf("el_mitosis"))
            ),
            timelineCues = listOf(
                com.example.data.ai.ClassroomTimelineCue("c0", segmentIndex = 0, startFraction = 0.0f, endFraction = 1.0f, action = com.example.data.ai.VisualCueAction.DRAW_STEP, targetElementId = "el_mitosis", primitiveIndices = listOf(0)),
                com.example.data.ai.ClassroomTimelineCue("c1", segmentIndex = 1, startFraction = 0.0f, endFraction = 0.8f, action = com.example.data.ai.VisualCueAction.DRAW_STEP, targetElementId = "el_mitosis", primitiveIndices = listOf(1)),
                com.example.data.ai.ClassroomTimelineCue("c2", segmentIndex = 1, startFraction = 0.5f, endFraction = 1.0f, action = com.example.data.ai.VisualCueAction.MOVE, targetElementId = "el_mitosis", primitiveIndices = listOf(0), moveDx = 0.05f, moveDy = -0.02f),
                com.example.data.ai.ClassroomTimelineCue("c3", segmentIndex = 2, startFraction = 0.0f, endFraction = 0.7f, action = com.example.data.ai.VisualCueAction.DRAW_STEP, targetElementId = "el_mitosis", primitiveIndices = listOf(2)),
                com.example.data.ai.ClassroomTimelineCue("c4", segmentIndex = 2, startFraction = 0.7f, endFraction = 1.0f, action = com.example.data.ai.VisualCueAction.HIGHLIGHT, targetElementId = "el_mitosis", primitiveIndices = listOf(2))
            ),
            isPrepared = true,
            teachingStatus = com.example.data.ai.IdeaTeachingStatus.READY
        )

        // At segment 0 halfway: ONLY primitive 0 is partially drawn; primitives 1 & 2 MUST remain hidden (0f)!
        val t0 = com.example.domain.tutor.ClassroomTimelineEngine.computeTimelineState(board, activeSegmentIndex = 0, segmentProgress = 0.5f)
        val elState0 = t0.elementStates["el_mitosis"]!!
        assertEquals(0.5f, elState0.primitiveProgress[0] ?: -1f, 0.02f)
        assertEquals(0f, elState0.primitiveProgress[1] ?: -1f, 0.001f)
        assertEquals(0f, elState0.primitiveProgress[2] ?: -1f, 0.001f)
        assertEquals(1, t0.drawnPrimitiveCount)

        // At segment 1 end: primitive 0 moved, primitive 1 drawn, primitive 2 still hidden!
        val t1 = com.example.domain.tutor.ClassroomTimelineEngine.computeTimelineState(board, activeSegmentIndex = 1, segmentProgress = 1.0f)
        val elState1 = t1.elementStates["el_mitosis"]!!
        assertEquals(1f, elState1.primitiveProgress[0] ?: 0f, 0.001f)
        assertEquals(1f, elState1.primitiveProgress[1] ?: 0f, 0.001f)
        assertEquals(0f, elState1.primitiveProgress[2] ?: -1f, 0.001f)
        assertEquals(0.05f, elState1.primitiveOffsets[0]?.first ?: 0f, 0.005f)

        // At segment 2 at 0.85: all 3 primitives drawn and primitive 2 highlighted!
        val t2 = com.example.domain.tutor.ClassroomTimelineEngine.computeTimelineState(board, activeSegmentIndex = 2, segmentProgress = 0.85f)
        val elState2 = t2.elementStates["el_mitosis"]!!
        assertEquals(3, t2.drawnPrimitiveCount)
        assertTrue(2 in elState2.highlightedPrimitives)

        // Strict 5-state Completeness Guard:
        // Before speaking -> READY, cannot auto-advance
        val auditBefore = com.example.domain.tutor.ClassroomTimelineEngine.evaluateIdeaCompleteness(board)
        assertEquals(com.example.data.ai.IdeaTeachingStatus.READY, auditBefore.status)
        assertFalse(auditBefore.canAutoAdvance)

        // After only segment 0 completes -> TEACHING, STILL cannot auto-advance!
        val afterSeg0 = com.example.domain.tutor.ClassroomTimelineEngine.applySegmentCompleted(board, 0)
        assertEquals(com.example.data.ai.IdeaTeachingStatus.TEACHING, afterSeg0.teachingStatus)
        assertFalse(afterSeg0.isExplained)
        assertFalse(com.example.domain.tutor.ClassroomTimelineEngine.evaluateIdeaCompleteness(afterSeg0).canAutoAdvance)

        // After segments 1 and 2 also complete -> COMPLETED, canAutoAdvance == true!
        val afterSeg1 = com.example.domain.tutor.ClassroomTimelineEngine.applySegmentCompleted(afterSeg0, 1)
        val afterSeg2 = com.example.domain.tutor.ClassroomTimelineEngine.applySegmentCompleted(afterSeg1, 2)
        assertEquals(com.example.data.ai.IdeaTeachingStatus.COMPLETED, afterSeg2.teachingStatus)
        assertTrue(afterSeg2.isExplained)
        assertTrue(com.example.domain.tutor.ClassroomTimelineEngine.evaluateIdeaCompleteness(afterSeg2).canAutoAdvance)
    }

    @Test
    fun synthesizeLiveBoardFromTurnStatePreventsEmptyFullscreenChalkboard() {
        // Completely empty state returns null so auto-prepare triggers
        val empty = com.example.domain.tutor.ClassroomTimelineEngine.synthesizeLiveBoardFromTurnState(
            headline = "",
            subConcept = "",
            topicTitle = "المعادلات الخطية",
            boardElements = emptyList(),
            segments = emptyList(),
            checkpointQuestion = "",
            isAr = true
        )
        assertNull(empty)

        // Single-turn equation & spoken explanation immediately produces a live board for fullscreen
        val eqElement = com.example.data.ai.SmartboardElement(
            id = "eq_1",
            type = com.example.data.ai.BoardElementType.EQUATION,
            title = "المعادلة الخطية",
            content = "2x + 1 = 5"
        )
        val seg = com.example.data.ai.SpokenBoardSegment(
            segmentId = "s_0",
            spokenText = "نطرح 1 من الطرفين فنحصل على 2x = 4 ثم نقسم على 2 فيكون x = 2.",
            displayCaption = "2x + 1 = 5  ←  2x = 4  ←  x = 2",
            linkedElementIds = listOf("eq_1")
        )
        val liveBoard = com.example.domain.tutor.ClassroomTimelineEngine.synthesizeLiveBoardFromTurnState(
            headline = "حل المعادلة الخطية",
            subConcept = "عزل المتغير x خطوة بخطوة",
            topicTitle = "الجبر",
            boardElements = listOf(eqElement),
            segments = listOf(seg),
            checkpointQuestion = "ما قيمة x في المعادلة 2x + 1 = 5؟",
            isAr = true
        )
        assertNotNull(liveBoard)
        assertEquals("live_turn_board", liveBoard!!.id)
        assertEquals("حل المعادلة الخطية", liveBoard.title)
        assertEquals(1, liveBoard.boardElements.size)
        assertEquals("2x + 1 = 5", liveBoard.boardElements.first().content)
        assertEquals(1, liveBoard.segments.size)
        assertTrue(liveBoard.isPrepared)
    }

    @Test
    fun nativePdfTextExtractorDecodesArabicUtf16HexDetectsGarbledCidAndAlignsPages() = runTest {
        assertTrue(NativePdfTextExtractor.isLowQualityOrGarbledText(""))
        assertTrue(NativePdfTextExtractor.isLowQualityOrGarbledText("Image document: IMG_20261124_long_scan_name.jpg"))
        assertTrue(NativePdfTextExtractor.isLowQualityOrGarbledText("A 1 B 2 C 3 D 4 E 5 F 6 G 7 H 8 I 9 J 0 K 1 L 2 M 3 N 4 O 5 P 6"))
        assertFalse(NativePdfTextExtractor.isLowQualityOrGarbledText("الميتوكوندريا هي عضية أساسية مسؤولة عن إنتاج الطاقة داخل الخلية الحية."))

        val tempPdf = File.createTempFile("arabic_ocr_detect_", ".pdf")
        try {
            // /Pages -> Kids [2 0 R, 3 0 R, 4 0 R], with content streams 12 0 obj defined BEFORE 10 0 obj
            // "علم الأحياء الخلوي" in UTF-16BE hex (no 0x00 high byte): 0639 0644 0645 0020 0627 0644 0623 062D 064A 0627 0621 0020 0627 0644 062E 0644 0648 064A
            val arabicHex = "0639064406450020062706440623062D064A06270621002006270644062E06440648064A"
            val samplePdf = """
                %PDF-1.5
                1 0 obj
                << /Type /Pages /Kids [2 0 R 3 0 R 4 0 R] /Count 3 >>
                endobj
                2 0 obj
                << /Type /Page /Parent 1 0 R /Contents 10 0 R >>
                endobj
                3 0 obj
                << /Type /Page /Parent 1 0 R /Contents 11 0 R >>
                endobj
                4 0 obj
                << /Type /Page /Parent 1 0 R /Resources << /XObject << /ObjStm 99 0 R >> >> >>
                endobj
                11 0 obj
                << /Length 90 >>
                stream
                BT
                (A 1 B 2 C 3 D 4 E 5 F 6 G 7 H 8 I 9 J 0 K 1 L 2 M 3 N 4 O 5) Tj
                ET
                endstream
                endobj
                10 0 obj
                << /Length 140 >>
                stream
                BT
                <$arabicHex> Tj
                ( - Cellular Biology and Mitochondria Structure) Tj
                ET
                endstream
                endobj
                %%EOF
            """.trimIndent()
            tempPdf.writeText(samplePdf)

            val extractor = NativePdfTextExtractor()
            val pages = extractor.extractPages(tempPdf, pageCount = 3)

            assertEquals(3, pages.size)
            // Page 1 must align with 10 0 obj (even though 11 0 obj appeared earlier in file) and decode Arabic UTF-16BE!
            assertTrue(pages[0].text.contains("علم الأحياء الخلوي"))
            assertTrue(pages[0].text.contains("Cellular Biology"))
            assertFalse(pages[0].needsVisionOcr)

            // Page 2 has >45 chars of disconnected CID/glyph gibberish -> MUST flag needsVisionOcr = true!
            assertTrue(pages[1].needsVisionOcr)

            // Page 3 is scanned (/XObject /ObjStm, empty text) -> MUST flag needsVisionOcr = true!
            assertTrue(pages[2].needsVisionOcr)
        } finally {
            tempPdf.delete()
        }
    }

    @Test
    fun ragRetrieverMatchesArabicProcliticsAndPrioritizesHeadings() {
        val prefixedChunk = PdfChunkEntity(
            id = 10,
            subjectId = "s_ar",
            pdfFileId = "f_ar",
            fileName = "cell.pdf",
            pageNumber = 3,
            chunkIndex = 0,
            text = "توجد بالميتوكوندريا إنزيمات التنفس الهوائي",
            normalizedText = RagRetriever.normalizeForSearch("توجد بالميتوكوندريا إنزيمات التنفس الهوائي")
        )
        val unrelatedChunk = PdfChunkEntity(
            id = 11,
            subjectId = "s_ar",
            pdfFileId = "f_ar",
            fileName = "cell.pdf",
            pageNumber = 1,
            chunkIndex = 0,
            text = "## الغشاء البلازمي\nيحمي الغشاء البلازمي محتويات الخلية",
            normalizedText = RagRetriever.normalizeForSearch("## الغشاء البلازمي يحمي الغشاء البلازمي محتويات الخلية")
        )
        val headingChunk = PdfChunkEntity(
            id = 12,
            subjectId = "s_ar",
            pdfFileId = "f_ar",
            fileName = "cell.pdf",
            pageNumber = 4,
            chunkIndex = 0,
            text = "## الفصل الثاني: وظيفة الميتوكوندريا\nتنتج الميتوكوندريا الطاقة في الخلية",
            normalizedText = RagRetriever.normalizeForSearch("## الفصل الثاني: وظيفة الميتوكوندريا تنتج الميتوكوندريا الطاقة في الخلية")
        )

        val matchedPrefixed = RagRetriever.retrieveRelevantChunks(
            allChunks = listOf(unrelatedChunk, prefixedChunk),
            query = "ما دور الميتوكوندريا؟",
            topK = 1
        )
        assertEquals(1, matchedPrefixed.size)
        assertEquals(10L, matchedPrefixed.first().id)

        val representative = RagRetriever.selectRepresentativeChunks(
            allChunks = listOf(prefixedChunk, headingChunk),
            maxTotalChars = 120
        )
        assertTrue(representative.any { it.id == 12L })
    }

    @Test
    fun aiFallbackPolicyEnforces24HourDailyCooldownAndPersistenceRoundTrip() {
        com.example.core.AiFallbackPolicy.setExhaustedPersistenceListener(null)
        com.example.core.AiFallbackPolicy.clearExhaustedModels()
        var savedSnapshot: Map<String, Pair<Long, String>> = emptyMap()
        try {
            assertEquals(24L * 60L * 60_000L, com.example.core.AiFallbackPolicy.DAILY_OR_UNAVAILABLE_COOLDOWN_MS)
            com.example.core.AiFallbackPolicy.setExhaustedPersistenceListener { snapshot ->
                savedSnapshot = snapshot
            }
            val now = 1_800_000_000_000L
            com.example.core.AiFallbackPolicy.markModelExhausted(
                modelId = "gemini-4-carbon",
                errorMessage = "Quota exceeded per_day limit: 0",
                nowMs = now
            )
            assertTrue(savedSnapshot.containsKey("gemini-4-carbon"))
            assertTrue(com.example.core.AiFallbackPolicy.isModelExhausted("gemini-4-carbon", now + 12L * 60L * 60_000L))
            assertFalse(com.example.core.AiFallbackPolicy.isModelExhausted("gemini-4-carbon", now + 24L * 60L * 60_000L + 1_000L))

            com.example.core.AiFallbackPolicy.clearExhaustedModels()
            assertFalse(com.example.core.AiFallbackPolicy.isModelExhausted("gemini-4-carbon", now + 1_000L))

            com.example.core.AiFallbackPolicy.restoreExhaustedModels(savedSnapshot, nowMs = now + 1_000L)
            assertTrue(com.example.core.AiFallbackPolicy.isModelExhausted("gemini-4-carbon", now + 60_000L))
        } finally {
            com.example.core.AiFallbackPolicy.setExhaustedPersistenceListener(null)
            com.example.core.AiFallbackPolicy.clearExhaustedModels()
        }
    }

    @Test
    fun studyErrorFormatterDetectsVertexExpress403AgentPlatformError() {
        val vertexErr = RuntimeException(
            "HTTP 403: Agent Platform API has not been used in project 511809409834 before or it is disabled. Enable it by visiting https://console.developers.google.com/apis/api/aiplatform.googleapis.com/overview?project=511809409834 then retry."
        )
        assertTrue(com.example.core.StudyErrorFormatter.isVertexApiDisabledError(vertexErr))
        assertEquals(
            com.example.core.StudyErrorCategory.INVALID_CUSTOM_API_KEY,
            com.example.core.StudyErrorFormatter.classifyError(vertexErr, hasCustomApiKey = true)
        )
        val formattedAr = com.example.core.StudyErrorFormatter.formatDetailedError(
            error = vertexErr,
            isArabic = true,
            hasCustomApiKey = true,
            fallbackAr = "فشل التحقق من المفتاح.",
            fallbackEn = "Verification failed."
        )
        assertTrue(formattedAr.contains("aiplatform.googleapis.com"))
        assertTrue(formattedAr.contains("AIza"))
        assertFalse(formattedAr.contains("https://"))
    }

    @Test
    fun nativePdfTextExtractorHandlesNonExistentAndOversizedFilesSafely() = runTest {
        val extractor = NativePdfTextExtractor()
        val missing = File("/tmp/non_existent_pdf_for_test_${System.nanoTime()}.pdf")
        assertTrue(extractor.extractPages(missing, pageCount = 3).isEmpty())

        assertEquals(28L * 1024L * 1024L, NativePdfTextExtractor.MAX_IN_MEMORY_PDF_BYTES)
    }

    @Test
    fun collectWithStallTimeoutAllowsActiveLongStreamsAndFailsWhenStalled() = kotlinx.coroutines.test.runTest {
        // Schedule the producer and its first/idle deadlines on the same virtual clock.
        // Active stream sending 4 chunks spaced 50ms apart (total 200ms > 90ms idle limit) MUST succeed
        val activeFlow = kotlinx.coroutines.flow.flow {
            for (i in 1..4) {
                kotlinx.coroutines.delay(50L)
                emit("chunk-$i")
            }
        }
        val received = mutableListOf<String>()
        com.example.data.ai.collectWithStallTimeout(
            source = activeFlow,
            firstItemTimeoutMs = 120L,
            idleItemTimeoutMs = 90L,
            maxTotalDurationMs = 2_000L
        ) { item ->
            received.add(item)
        }
        assertEquals(listOf("chunk-1", "chunk-2", "chunk-3", "chunk-4"), received)

        // Stalled stream that emits 1 line then freezes MUST throw TimeoutCancellationException
        val stalledFlow = kotlinx.coroutines.flow.flow {
            emit("only-one-line")
            kotlinx.coroutines.delay(500L)
            emit("never-reached")
        }
        val partial = mutableListOf<String>()
        var timedOut = false
        try {
            com.example.data.ai.collectWithStallTimeout(
                source = stalledFlow,
                firstItemTimeoutMs = 150L,
                idleItemTimeoutMs = 80L,
                maxTotalDurationMs = 2_000L
            ) { partial.add(it) }
        } catch (_: kotlinx.coroutines.TimeoutCancellationException) {
            timedOut = true
        }
        assertTrue(timedOut)
        assertEquals(listOf("only-one-line"), partial)
    }

    @Test
    fun smartPdfPageFilterSkipsHeavyMultimodalWhenChunksAlreadyHaveRichExtractedText() {
        val pdfFile = com.example.data.local.PdfFileEntity(
            id = "f_rich",
            subjectId = "s_rich",
            displayName = "lecture.pdf",
            localPath = "/tmp/lecture.pdf",
            pageCount = 10,
            fileSizeBytes = 3_500_000L,
            sortOrder = 0,
            contentHash = "h_rich"
        )
        val longBody = "Oxidative phosphorylation couples electron transport along complexes I to IV with ATP synthase proton gradient. ".repeat(6)
        val pages = (1..10).map { idx ->
            com.example.data.local.PdfPageEntity(
                id = idx.toLong(),
                subjectId = "s_rich",
                pdfFileId = "f_rich",
                fileName = "lecture.pdf",
                pageNumber = idx,
                extractedText = if (idx <= 5) longBody else "",
                hasDiagramOrImage = idx > 5,
                pageHash = "p$idx"
            )
        }
        val chunks = (1..5).map { idx ->
            PdfChunkEntity(
                id = idx.toLong(),
                subjectId = "s_rich",
                pdfFileId = "f_rich",
                fileName = "lecture.pdf",
                pageNumber = idx,
                chunkIndex = 0,
                text = longBody,
                normalizedText = longBody.lowercase()
            )
        }
        // 50% page coverage (>= 45%) with 5 chunks (>= 4) and > 2,500 extracted chars should NOT upload raw 3.5MB PDF
        assertFalse(
            com.example.domain.ai.SmartPdfPageFilter.shouldAttachMultimodalFallback(
                files = listOf(pdfFile),
                pages = pages,
                chunks = chunks,
                scopeFileId = "f_rich"
            )
        )
    }

    @Test
    fun aiCompletenessValidatorFlagsScreenshotTruncationsAndAcceptsCompleteOutputs() {
        // 1. Screenshot 1: Mid-sentence dangling word ("تقديم")
        val shot1 = "أهلاً بك يا بطل! يسعدني دائماً تقديم"
        assertEquals(
            "TruncatedWord",
            com.example.data.ai.AiCompletenessValidator.detectTruncationReason(shot1, finishReason = "STOP")
        )
        assertTrue(com.example.data.ai.AiCompletenessValidator.isStreamOutputIncomplete(shot1, finishReason = "STOP"))

        // 2. Screenshot 2: Unclosed bold markdown ("**")
        val shot2 = "أهلاً بك يا بطل! يسعدني جداً حرصك على الفهم المستمر. بعد أن تعرفنا في الصفحة الأولى على الكربوهيدرات (السكريات)، سننتقل اليوم بمعية الله إلى عائلة حيوية جديدة ومهمة جداً في جسم الإنسان والكائنات الحية، وهي عائلة **"
        assertEquals(
            "UnclosedMarkdown",
            com.example.data.ai.AiCompletenessValidator.detectTruncationReason(shot2, finishReason = "STOP")
        )

        // 3. Screenshot 4 & 5: Truncated Arabic stem ("للك" / "للح") in prose mode
        val shot4 = "## الجزيئات الحيوية\nتعمل الكربوهيدرات والدهون والبروتينات بتكامل دقيق داخل الخلية الحية، وتنظم المستويات التركيبية للك"
        assertEquals(
            "TruncatedWord",
            com.example.data.ai.AiCompletenessValidator.detectTruncationReason(
                text = shot4,
                finishReason = "STOP",
                isStream = true,
                requireSubstantiveProse = true,
                sourceChars = 1200
            )
        )
        val shot5 = "## تنظيم التفاعلات الأيضية\nأولاً: التسلسل الهرمي للح"
        assertEquals(
            "TruncatedWord",
            com.example.data.ai.AiCompletenessValidator.detectTruncationReason(
                text = shot5,
                finishReason = "STOP",
                isStream = true,
                requireSubstantiveProse = true,
                sourceChars = 1200
            )
        )

        // 4. Early EOF without explicit STOP
        val earlyEof = "الإجابة باختصار!"
        assertEquals(
            "EarlyEOF",
            com.example.data.ai.AiCompletenessValidator.detectTruncationReason(
                text = earlyEof,
                finishReason = "",
                isStream = true
            )
        )

        // 5. MAX_TOKENS or SAFETY must always fail even with long clean prose
        val cleanProse = """
            ## الفكرة الجوهرية للسكريات (Carbohydrates)
            تُعدّ الكربوهيدرات المصدر الأساسي والأسرع للطاقة في الخلية الحية، وتتكون كيميائياً من الكربون والهيدروجين والأكسجين بنسبة نموذجية تقريبية (1:2:1). وتنقسم إلى سكريات أحادية مثل الجلوكوز، وسكريات ثنائية مثل السكروز والمالتوز، وسكريات متعددة مثل النشا والجليكوجين والسليلوز.

            ## الدور البنائي والحيوي والربط العلمي
            إلى جانب دورها في إنتاج جزيئات الطاقة داخل الميتوكوندريا عبر التنفس الخلوي، تدخل السكريات المتعددة مثل السليلوز والكيتين في بناء الجدران الخلوية الصلبة للنباتات والفطريات. ومن هنا نلاحظ التكامل بين التركيب الكيميائي والوظيفة الفسيولوجية لكل جزيء داخل الكائن الحي.
        """.trimIndent()
        assertEquals(
            "MAX_TOKENS",
            com.example.data.ai.AiCompletenessValidator.detectTruncationReason(
                text = cleanProse,
                finishReason = "MAX_TOKENS",
                isStream = true,
                requireSubstantiveProse = true,
                sourceChars = 1200
            )
        )

        // 6. Valid completed short tutor reply ending cleanly with STOP passes
        assertNull(
            com.example.data.ai.AiCompletenessValidator.detectTruncationReason(
                text = "تُعدّ الميتوكوندريا مركز إنتاج الطاقة (ATP) في الخلية عبر التنفس الخلوي الهوائي.",
                finishReason = "STOP",
                isStream = true
            )
        )

        // 7. Valid substantive multi-section prose passes
        assertNull(
            com.example.data.ai.AiCompletenessValidator.detectTruncationReason(
                text = cleanProse,
                finishReason = "STOP",
                isStream = true,
                requireSubstantiveProse = true,
                sourceChars = 1200
            )
        )
    }

    @Test
    fun pdfSourceAnchorSerializationAndLegacyCitationBackwardCompatibility() {
        val bbox = com.example.domain.rag.NormalizedPdfRect(
            x = 0.08f,
            y = 0.24f,
            width = 0.84f,
            height = 0.12f
        )
        val anchor = com.example.domain.rag.PdfSourceAnchor(
            anchorId = "anc_1",
            documentId = "doc_bio_1",
            documentName = "Biochemistry_Lecture_1.pdf",
            pageNumber = 4,
            extractedText = "Unsaturated fatty acids contain at least one double bond.",
            exactQuote = "contain at least one double bond",
            normalizedBoundingBox = bbox,
            boundingBoxes = listOf(bbox),
            anchorType = com.example.domain.rag.SourceAnchorType.QUOTE_RESOLVED,
            sourceConfidence = 0.92f
        )

        val storageJson = anchor.toStorageString()
        val parsedFromJson = com.example.domain.rag.PdfSourceAnchor.fromStorageString(storageJson)
        assertNotNull(parsedFromJson)
        assertEquals("doc_bio_1", parsedFromJson!!.documentId)
        assertEquals("Biochemistry_Lecture_1.pdf", parsedFromJson.documentName)
        assertEquals(4, parsedFromJson.pageNumber)
        assertEquals("contain at least one double bond", parsedFromJson.exactQuote)
        assertNotNull(parsedFromJson.normalizedBoundingBox)
        assertEquals(0.24f, parsedFromJson.normalizedBoundingBox!!.y, 0.001f)
        assertEquals(com.example.domain.rag.SourceAnchorType.QUOTE_RESOLVED, parsedFromJson.anchorType)

        // Legacy pipe format ("fileName|pageNumber") backward compatibility
        val legacyParsed = com.example.domain.rag.PdfSourceAnchor.fromStorageString("Biochemistry_Lecture_1.pdf|3")
        assertNotNull(legacyParsed)
        assertEquals("Biochemistry_Lecture_1.pdf", legacyParsed!!.documentName)
        assertEquals(3, legacyParsed.pageNumber)
        assertEquals(com.example.domain.rag.SourceAnchorType.PAGE_APPROXIMATE, legacyParsed.anchorType)
    }

    @Test
    fun pdfSourceNavigatorResolvesDocumentIdBeforeSimilarFileNamesAndLocalizesQuotesWithoutInventingCoordinates() {
        val fileA = com.example.data.local.PdfFileEntity(
            id = "doc_A",
            subjectId = "subj_1",
            displayName = "lecture_1.pdf",
            localPath = "/tmp/lecture_1_a.pdf",
            pageCount = 6,
            fileSizeBytes = 100_000L,
            sortOrder = 0
        )
        val fileB = com.example.data.local.PdfFileEntity(
            id = "doc_B",
            subjectId = "subj_1",
            displayName = "lecture_1.pdf", // Identical display name to test strict documentId disambiguation
            localPath = "/tmp/lecture_1_b.pdf",
            pageCount = 8,
            fileSizeBytes = 120_000L,
            sortOrder = 1
        )
        val files = listOf(fileA, fileB)

        // 1. Disambiguate by documentId even when filenames are identical
        val resolvedB = com.example.domain.pdf.PdfSourceNavigator.resolveDocument(
            documentId = "doc_B",
            documentName = "lecture_1.pdf",
            files = files
        )
        assertNotNull(resolvedB)
        assertEquals("doc_B", resolvedB!!.id)

        // 2. Localize an exact quote inside page extracted text to compute real normalized line bounding boxes
        val page3Text = """
            Chapter 2: Lipids and Membranes
            Saturated fatty acids have only single bonds and are solid at room temperature.
            Unsaturated fatty acids contain at least one double bond in the hydrocarbon chain.
            Phospholipids form amphipathic bilayers in aqueous environments.
        """.trimIndent()
        val pageEntity = com.example.data.local.PdfPageEntity(
            id = 30L,
            subjectId = "subj_1",
            pdfFileId = "doc_B",
            fileName = "lecture_1.pdf",
            pageNumber = 3,
            extractedText = page3Text,
            hasDiagramOrImage = false,
            pageHash = "h3"
        )

        val rawQuoteAnchor = com.example.domain.rag.PdfSourceAnchor(
            documentId = "doc_B",
            documentName = "lecture_1.pdf",
            pageNumber = 3,
            exactQuote = "Unsaturated fatty acids contain at least one double bond"
        )

        val resolvedQuoteAnchor = com.example.domain.pdf.PdfSourceNavigator.resolveAnchorAgainstMaterial(
            anchor = rawQuoteAnchor,
            files = files,
            pages = listOf(pageEntity),
            chunks = emptyList()
        )
        assertEquals("doc_B", resolvedQuoteAnchor.documentId)
        assertEquals(3, resolvedQuoteAnchor.pageNumber)
        assertEquals(com.example.domain.rag.SourceAnchorType.QUOTE_RESOLVED, resolvedQuoteAnchor.anchorType)
        assertNotNull(resolvedQuoteAnchor.normalizedBoundingBox)
        assertTrue(resolvedQuoteAnchor.boundingBoxes.isNotEmpty())
        // Line 3 of 4 should have y between 0.35 and 0.75
        val rect = resolvedQuoteAnchor.normalizedBoundingBox!!
        assertTrue(rect.y in 0.30f..0.80f)

        // 3. Honest fallback rule: if quote is NOT found on the page, never invent fake coordinates
        val unverifiedAnchor = com.example.domain.rag.PdfSourceAnchor(
            documentId = "doc_B",
            documentName = "lecture_1.pdf",
            pageNumber = 3,
            exactQuote = "Quantum tunneling in photosystem II reaction centers"
        )
        val fallbackAnchor = com.example.domain.pdf.PdfSourceNavigator.resolveAnchorAgainstMaterial(
            anchor = unverifiedAnchor,
            files = files,
            pages = listOf(pageEntity),
            chunks = emptyList()
        )
        assertEquals(com.example.domain.rag.SourceAnchorType.PAGE_APPROXIMATE, fallbackAnchor.anchorType)
        assertNull(fallbackAnchor.normalizedBoundingBox)
        assertTrue(fallbackAnchor.boundingBoxes.isEmpty())

        // 4. Viewport transform centers the target normalized bounding box across screen dimensions
        val transform = com.example.domain.pdf.PdfSourceNavigator.computeTargetViewportTransform(
            anchor = resolvedQuoteAnchor,
            viewportWidthPx = 1200f,
            viewportHeightPx = 900f,
            currentZoomScale = 1.0f
        )
        assertTrue(transform.targetZoomScale >= 1.35f)
        // Target center Y is lower than 0.5, so offset should pan correctly
        assertEquals(0f, transform.targetPanOffsetX, 450f)
    }

    @Test
    fun pdfAnnotationGeometrySupportsAllNineToolsPartialEraserSplittingAndFreeformLassoTransform() {
        // 1. Verify all 12 professional tools exist (original 9 + Brush Pen, Marker, Shape Tool)
        val tools = com.example.domain.pdf.PdfAnnotationTool.entries
        assertEquals(12, tools.size)
        assertTrue(tools.contains(com.example.domain.pdf.PdfAnnotationTool.FOUNTAIN_PEN))
        assertTrue(tools.contains(com.example.domain.pdf.PdfAnnotationTool.STANDARD_PEN))
        assertTrue(tools.contains(com.example.domain.pdf.PdfAnnotationTool.BALLPOINT_PEN))
        assertTrue(tools.contains(com.example.domain.pdf.PdfAnnotationTool.TECHNICAL_PEN))
        assertTrue(tools.contains(com.example.domain.pdf.PdfAnnotationTool.BRUSH_PEN))
        assertTrue(tools.contains(com.example.domain.pdf.PdfAnnotationTool.PENCIL))
        assertTrue(tools.contains(com.example.domain.pdf.PdfAnnotationTool.HIGHLIGHTER))
        assertTrue(tools.contains(com.example.domain.pdf.PdfAnnotationTool.MARKER))
        assertTrue(tools.contains(com.example.domain.pdf.PdfAnnotationTool.SHAPE_TOOL))
        assertTrue(tools.contains(com.example.domain.pdf.PdfAnnotationTool.ERASER))
        assertTrue(tools.contains(com.example.domain.pdf.PdfAnnotationTool.LASSO))
        assertTrue(tools.contains(com.example.domain.pdf.PdfAnnotationTool.LASER_POINTER))

        // 2. Test partial stroke erasing splits a horizontal stroke across the middle
        val horizontalPoints = (0..10).map { i ->
            com.example.domain.pdf.NormalizedStrokePoint(
                x = 0.1f + i * 0.08f, // 0.10 to 0.90
                y = 0.5f,
                pressure = 0.7f
            )
        }
        val stroke = com.example.domain.pdf.PdfPageAnnotation(
            id = "stroke_horiz",
            subjectId = "s1",
            pdfFileId = "f1",
            pageNumber = 1,
            toolType = com.example.domain.pdf.PdfAnnotationTool.FOUNTAIN_PEN,
            colorArgb = 0xFF1E3A8A,
            strokeWidthNorm = 0.004f,
            opacity = 1.0f,
            points = horizontalPoints
        )

        // Erase near the center (x = 0.50, y = 0.50) with radius 0.09
        val splitStrokes = com.example.domain.pdf.PdfAnnotationGeometry.erasePartially(
            annotation = stroke,
            eraserPoints = listOf(com.example.domain.pdf.NormalizedStrokePoint(0.50f, 0.50f)),
            eraserRadiusNorm = 0.09f
        )
        assertEquals(2, splitStrokes.size)
        assertTrue(splitStrokes[0].points.all { it.x < 0.45f })
        assertTrue(splitStrokes[1].points.all { it.x > 0.55f })

        // 3. Test Lasso polygon selection, translation, and scaling
        val lassoPolygon = listOf(
            com.example.domain.pdf.NormalizedStrokePoint(0.05f, 0.40f),
            com.example.domain.pdf.NormalizedStrokePoint(0.95f, 0.40f),
            com.example.domain.pdf.NormalizedStrokePoint(0.95f, 0.60f),
            com.example.domain.pdf.NormalizedStrokePoint(0.05f, 0.60f)
        )
        assertTrue(
            com.example.domain.pdf.PdfAnnotationGeometry.isAnnotationSelectedByLasso(
                annotation = stroke,
                lassoPolygon = lassoPolygon
            )
        )
        val moved = stroke.translated(dx = 0.05f, dy = 0.10f)
        assertEquals(0.60f, moved.points.first().y, 0.001f)
    }

    @Test
    fun pdfRenderCacheQuantizesZoomBucketsStably() {
        assertEquals(720, com.example.domain.pdf.PdfRenderCache.quantizeTargetWidthPx(680, 1.0f))
        assertEquals(1080, com.example.domain.pdf.PdfRenderCache.quantizeTargetWidthPx(1080, 1.0f))
        assertEquals(1440, com.example.domain.pdf.PdfRenderCache.quantizeTargetWidthPx(1000, 1.30f))
        assertEquals(2880, com.example.domain.pdf.PdfRenderCache.quantizeTargetWidthPx(1000, 3.0f))
    }

    @Test
    fun motionExplainerSceneParsingAndBackwardCompatibleWhiteboardLesson() {
        val sampleJson = """
            {
              "lessonTitle": "Thyroid Endocrine Regulation",
              "professorIntro": "Welcome to the endocrine physiology board.",
              "slides": [
                {
                  "slideNumber": 1,
                  "title": "Thyroid Axis",
                  "spokenScript": "The pituitary gland releases TSH which stimulates the thyroid gland to produce T3 and T4.",
                  "boardItems": [
                    {"kind": "HEADING", "text": "Hypothalamic-Pituitary-Thyroid Axis", "subtext": "HPT", "colorRole": "CHALK_YELLOW"}
                  ],
                  "motionScenes": [
                    {
                      "id": "scene_1",
                      "title": "Thyroid Regulation",
                      "caption": "The pituitary gland releases TSH.",
                      "narration": "The pituitary gland releases thyroid stimulating hormone.",
                      "visualKind": "THYROID",
                      "highlightText": "TSH",
                      "startFraction": 0.0,
                      "endFraction": 0.5,
                      "callouts": [
                        {"text": "TSH", "x": 0.14, "y": 0.60, "color": "YELLOW"}
                      ]
                    },
                    {
                      "id": "scene_2",
                      "title": "Thyroid Response",
                      "caption": "The thyroid produces T3 and T4.",
                      "narration": "The thyroid gland responds by producing T3 and T4.",
                      "visualKind": "THYROID",
                      "highlightText": "T3 + T4",
                      "startFraction": 0.5,
                      "endFraction": 1.0,
                      "callouts": [
                        {"text": "T3", "x": 0.16, "y": 0.65, "color": "CYAN"},
                        {"text": "T4", "x": 0.70, "y": 0.65, "color": "YELLOW"}
                      ]
                    }
                  ],
                  "fileName": "endocrine.pdf",
                  "pageNumber": 2
                }
              ],
              "summaryTakeaway": "TSH drives T3/T4 synthesis with negative feedback."
            }
        """.trimIndent()

        val parsed = com.example.data.ai.WhiteboardLesson.fromJson(sampleJson)
        assertNotNull(parsed)
        assertEquals(1, parsed!!.slides.size)
        val slide = parsed.slides.first()
        assertEquals(2, slide.motionScenes.size)
        assertEquals(com.example.data.ai.MotionVisualKind.THYROID, slide.motionScenes[0].visualKind)
        assertEquals("TSH", slide.motionScenes[0].highlightText)
        assertEquals(1, slide.motionScenes[0].callouts.size)
        assertEquals(2, slide.motionScenes[1].callouts.size)
    }

    @Test
    fun bilingualArabicExplanationLocalizesExactLineOnEnglishPdfPage() {
        val bioFile = com.example.data.local.PdfFileEntity(
            id = "pdf_bio_1",
            subjectId = "sub_bio",
            displayName = "jpg6d images total.pdf.(1) 5.1",
            localPath = "/tmp/bio.pdf",
            pageCount = 6,
            fileSizeBytes = 1024L,
            sortOrder = 0
        )
        val bioPage3 = com.example.data.local.PdfPageEntity(
            pdfFileId = "pdf_bio_1",
            subjectId = "sub_bio",
            fileName = bioFile.displayName,
            pageNumber = 3,
            extractedText = """
                Lipids Overview
                Hydrophobic organic molecules
                Saturated fatty acids: All single bonds (Solid at room temp)
                Unsaturated fatty acids: Double bond present (Liquid oils)
                Phospholipids form cell membranes
            """.trimIndent()
        )

        val aiText = """
            دهون مشبعة (Saturated): تحتوي على روابط أحادية فقط [jpg6d images total.pdf.(1) 5.1 - صفحة [3]].
            دهون غير مشبعة (Unsaturated): تحتوي على رابطة مزدوجة واحدة على الأقل (Double bond) [jpg6d images total.pdf.(1) 5.1 - صفحة ٣].
        """.trimIndent()

        val parsed = com.example.domain.pdf.PdfSourceNavigator.parseTextWithInlineSourceAnchors(
            rawText = aiText,
            files = listOf(bioFile),
            pages = listOf(bioPage3)
        )

        assertEquals(2, parsed.anchors.size)
        val saturatedAnchor = parsed.anchors[0]
        val unsaturatedAnchor = parsed.anchors[1]

        assertEquals(3, saturatedAnchor.pageNumber)
        assertEquals(com.example.domain.rag.SourceAnchorType.QUOTE_RESOLVED, saturatedAnchor.anchorType)
        assertTrue(saturatedAnchor.exactQuote.contains("Saturated", ignoreCase = true))
        assertNotNull(saturatedAnchor.primaryBoundingBox)

        assertEquals(3, unsaturatedAnchor.pageNumber)
        assertEquals(com.example.domain.rag.SourceAnchorType.QUOTE_RESOLVED, unsaturatedAnchor.anchorType)
        assertTrue(unsaturatedAnchor.exactQuote.contains("Unsaturated", ignoreCase = true))
        assertNotNull(unsaturatedAnchor.primaryBoundingBox)
        // Unsaturated line is BELOW Saturated line on the page
        assertTrue(unsaturatedAnchor.primaryBoundingBox!!.centerY > saturatedAnchor.primaryBoundingBox!!.centerY)

        // Verify EducationalTextFormatter preserves inline dot tokens without Unicode LRI corruption
        val blocks = com.example.domain.text.EducationalTextFormatter.parseEducationalBlocks(
            parsed.textWithInlineTokens,
            com.example.core.AppLanguage.AR
        )
        val joinedBlocks = blocks.joinToString("\n") {
            when (it) {
                is com.example.domain.text.EducationalBlock.Paragraph -> it.text
                is com.example.domain.text.EducationalBlock.BulletItem -> it.text
                is com.example.domain.text.EducationalBlock.Heading -> it.text
                else -> ""
            }
        }
        assertTrue(joinedBlocks.contains("⟪SRC_DOT:0⟫"))
        assertTrue(joinedBlocks.contains("⟪SRC_DOT:1⟫"))
    }

    @Test
    fun nonClippingPdfZoomPanBoundsAndVerticalAnchorScrollOffset() {
        val gesture = com.example.ui.components.PdfGestureState()
        gesture.updateViewportSize(widthPx = 800f, heightPx = 1000f, pageBaseWidthPx = 768f)
        assertEquals(0f, gesture.computeMaxPanX(1.0f), 0.01f)

        // At 2.0x zoom, zoomedWidth = 1536px vs viewport 800px -> overflow half = 368px + 16px margin = 384px
        val maxPanAt2x = gesture.computeMaxPanX(2.0f)
        assertTrue(maxPanAt2x >= 368f)

        gesture.applyFocalZoomAndPanX(zoomMultiplier = 2.0f, panDeltaX = 1200f, focalViewportX = 400f)
        assertEquals(2.0f, gesture.zoomScale, 0.01f)
        assertEquals(maxPanAt2x, gesture.panOffsetX, 0.01f)

        // Vertical anchor scroll centers lower-page bounding boxes cleanly without clipping
        val lowerAnchor = com.example.domain.rag.PdfSourceAnchor(
            documentId = "doc_1",
            documentName = "bio.pdf",
            pageNumber = 2,
            normalizedBoundingBox = com.example.domain.rag.NormalizedPdfRect(0.1f, 0.72f, 0.7f, 0.06f),
            anchorType = com.example.domain.rag.SourceAnchorType.QUOTE_RESOLVED
        )
        val scrollOffset = com.example.domain.pdf.PdfSourceNavigator.computeVerticalScrollOffsetForAnchor(
            anchor = lowerAnchor,
            zoomedPageHeightPx = 2200f,
            viewportHeightPx = 1000f
        )
        // centerY = 0.75 * 2200 = 1650; desiredTop = 1650 - 420 = 1230px
        assertTrue(scrollOffset in 1150..1300)

        // Repeated ActiveSourceHighlight creations produce strictly increasing eventIds
        val h1 = com.example.domain.pdf.ActiveSourceHighlight(anchor = lowerAnchor)
        val h2 = com.example.domain.pdf.ActiveSourceHighlight(anchor = lowerAnchor)
        assertTrue(h2.eventId > h1.eventId)
    }

    @Test
    fun handwritingToolSettingsSensitivityAndStylusShortcutMapping() {
        val balanced = com.example.domain.pdf.HandwritingToolSettings()
        val highPen = balanced.copy(penSensitivity = 1.8f)
        val lowPen = balanced.copy(penSensitivity = 0.4f)

        // Higher pen sensitivity records finer strokes (smaller min distance) and amplifies light stylus pressure
        assertTrue(highPen.effectiveStrokeMinDistanceNorm < balanced.effectiveStrokeMinDistanceNorm)
        assertTrue(lowPen.effectiveStrokeMinDistanceNorm > balanced.effectiveStrokeMinDistanceNorm)
        assertTrue(highPen.applyPenPressureSensitivity(0.45f) > balanced.applyPenPressureSensitivity(0.45f))
        assertTrue(lowPen.applyPenPressureSensitivity(0.45f) < balanced.applyPenPressureSensitivity(0.45f))

        // Higher eraser sensitivity expands effective hit radius; lower sensitivity tightens it for precision
        val highEraser = balanced.copy(eraserSensitivity = 2.0f)
        val lowEraser = balanced.copy(eraserSensitivity = 0.5f)
        assertTrue(highEraser.effectiveEraserRadiusNorm > balanced.effectiveEraserRadiusNorm)
        assertTrue(lowEraser.effectiveEraserRadiusNorm < balanced.effectiveEraserRadiusNorm)

        // Stylus trigger mapping & key parsing
        assertEquals(
            com.example.domain.pdf.StylusShortcutAction.TOGGLE_ERASER,
            balanced.actionForTrigger(com.example.domain.pdf.StylusHardwareTrigger.DOUBLE_TAP)
        )
        assertEquals(
            com.example.domain.pdf.StylusShortcutAction.TOGGLE_ERASER,
            balanced.actionForTrigger(com.example.domain.pdf.StylusHardwareTrigger.MAIN_BUTTON_SINGLE_CLICK)
        )
        val custom = balanced.copy(
            stylusDoubleTapAction = com.example.domain.pdf.StylusShortcutAction.SWITCH_HIGHLIGHTER,
            stylusSwipeAction = com.example.domain.pdf.StylusShortcutAction.REDO
        )
        assertEquals(
            com.example.domain.pdf.StylusShortcutAction.SWITCH_HIGHLIGHTER,
            custom.actionForTrigger(com.example.domain.pdf.StylusHardwareTrigger.DOUBLE_TAP)
        )
        assertEquals(
            com.example.domain.pdf.StylusShortcutAction.REDO,
            custom.actionForTrigger(com.example.domain.pdf.StylusHardwareTrigger.SWIPE_UP_DOWN)
        )
        assertEquals(
            com.example.domain.pdf.StylusShortcutAction.TOGGLE_READ_PEN,
            com.example.domain.pdf.StylusShortcutAction.fromKey("TOGGLE_READ_PEN")
        )
        assertEquals(
            com.example.domain.pdf.StylusShortcutAction.UNDO,
            com.example.domain.pdf.StylusShortcutAction.fromKey("invalid_key", com.example.domain.pdf.StylusShortcutAction.UNDO)
        )
        // Canvas screen double-tap must default to false (hardware stylus barrel button double-tap is default)
        assertFalse(balanced.enableCanvasStylusDoubleTap)
    }

    @Test
    fun stylusHardwareButtonControllerDetectsBarrelDoubleTapLongPressAndDeduplicates() {
        val emitted = mutableListOf<com.example.domain.pdf.StylusHardwareTrigger>()
        val scheduled = mutableListOf<Pair<Long, () -> Unit>>()
        val controller = com.example.domain.pdf.StylusHardwareButtonController(
            onEmitTrigger = { emitted.add(it) },
            scheduleDelayed = { delayMs, runnable ->
                val entry = delayMs to runnable
                scheduled.add(entry)
                val cancel: () -> Unit = { scheduled.remove(entry) }
                cancel
            }
        )

        // 1. Primary barrel button double-tap (two quick presses within 380ms)
        // Also simulate duplicate KeyEvent + MotionEvent firing 10ms apart — must NOT falsely trigger double-tap!
        controller.onPrimaryButtonDown(1_000L)
        controller.onPrimaryButtonDown(1_010L) // deduped
        controller.onPrimaryButtonUp(1_050L, doubleTapEnabled = true)
        controller.onPrimaryButtonUp(1_060L, doubleTapEnabled = true) // deduped
        assertTrue(emitted.isEmpty()) // waiting for double-tap window
        assertEquals(1, scheduled.size)

        // Second real barrel button press 150ms later -> DOUBLE_TAP, pending single click cancelled!
        controller.onPrimaryButtonDown(1_200L)
        controller.onPrimaryButtonUp(1_240L, doubleTapEnabled = true)
        assertEquals(listOf(com.example.domain.pdf.StylusHardwareTrigger.DOUBLE_TAP), emitted)
        assertTrue(scheduled.isEmpty())

        // 2. Primary barrel single click fires after debounce completes
        emitted.clear()
        controller.onPrimaryButtonDown(2_000L)
        controller.onPrimaryButtonUp(2_040L, doubleTapEnabled = true)
        assertEquals(1, scheduled.size)
        scheduled.removeAt(0).second.invoke()
        assertEquals(listOf(com.example.domain.pdf.StylusHardwareTrigger.MAIN_BUTTON_SINGLE_CLICK), emitted)

        // 3. Primary barrel long press (>= 450ms) emits BUTTON_LONG_PRESS immediately
        emitted.clear()
        controller.onPrimaryButtonDown(3_000L)
        controller.onPrimaryButtonUp(3_520L, doubleTapEnabled = true)
        assertEquals(listOf(com.example.domain.pdf.StylusHardwareTrigger.BUTTON_LONG_PRESS), emitted)

        // 4. Direct capacitive barrel double-tap (e.g., Huawei/Xiaomi/OPPO tail/F20)
        emitted.clear()
        controller.onDirectBarrelDoubleTap(4_000L)
        controller.onDirectBarrelDoubleTap(4_020L) // deduped
        assertEquals(listOf(com.example.domain.pdf.StylusHardwareTrigger.DOUBLE_TAP), emitted)

        // 5. Secondary button double-tap fallback when secondary button is unbound
        emitted.clear()
        controller.onSecondaryButtonDown(5_000L)
        controller.onSecondaryButtonUp(5_030L, doubleTapFallbackWhenSecondaryUnbound = true)
        controller.onSecondaryButtonDown(5_150L)
        controller.onSecondaryButtonUp(5_180L, doubleTapFallbackWhenSecondaryUnbound = true)
        assertEquals(
            listOf(
                com.example.domain.pdf.StylusHardwareTrigger.SECONDARY_BUTTON_SINGLE_CLICK,
                com.example.domain.pdf.StylusHardwareTrigger.DOUBLE_TAP
            ),
            emitted
        )
    }

    @Test
    fun pdfLiveDrawingStateBatchedEraserComputesAtomicDiffOnlyOnCommit() {
        val liveState = com.example.ui.components.PdfLiveDrawingState()

        val strokeA = com.example.domain.pdf.PdfPageAnnotation(
            id = "stroke_a",
            pdfFileId = "pdf_1",
            subjectId = "sub_1",
            pageNumber = 1,
            tool = com.example.domain.pdf.PdfAnnotationTool.FOUNTAIN_PEN,
            colorArgb = 0xFF1E3A8A,
            strokeWidthNormalized = 0.004f,
            opacity = 1f,
            points = (1..10).map { i ->
                com.example.domain.pdf.NormalizedStrokePoint(x = i * 0.08f, y = 0.20f)
            }
        )
        val strokeB = com.example.domain.pdf.PdfPageAnnotation(
            id = "stroke_b",
            pdfFileId = "pdf_1",
            subjectId = "sub_1",
            pageNumber = 1,
            tool = com.example.domain.pdf.PdfAnnotationTool.STANDARD_PEN,
            colorArgb = 0xFFDC2626,
            strokeWidthNormalized = 0.004f,
            opacity = 1f,
            points = (1..10).map { i ->
                com.example.domain.pdf.NormalizedStrokePoint(x = i * 0.08f, y = 0.70f)
            }
        )

        // 1. Whole-stroke batched erase
        liveState.beginEraserSession(pageNumber = 1, savedPageAnnotations = listOf(strokeA, strokeB))
        assertTrue(liveState.isErasingPage(1))
        val erasedWhole = liveState.applyLiveEraseAt(
            point = com.example.domain.pdf.NormalizedStrokePoint(0.40f, 0.20f),
            eraserRadiusNorm = 0.03f,
            eraserMode = com.example.domain.pdf.EraserBehaviorMode.WHOLE_STROKE
        )
        assertTrue(erasedWhole)
        assertEquals(1, liveState.currentErasingAnnotationsForPage(1)?.size)
        val wholeDiff = liveState.commitEraserSession()
        assertNotNull(wholeDiff)
        assertEquals(1, wholeDiff!!.deletedOriginals.size)
        assertEquals("stroke_a", wholeDiff.deletedOriginals.first().id)
        assertTrue(wholeDiff.createdRemainders.isEmpty())
        assertFalse(liveState.isErasingPage(1))

        // 2. Partial-split batched erase splits strokeB into 2 remainders atomically
        liveState.beginEraserSession(pageNumber = 1, savedPageAnnotations = listOf(strokeB))
        val erasedPartial = liveState.applyLiveEraseAt(
            point = com.example.domain.pdf.NormalizedStrokePoint(0.44f, 0.70f),
            eraserRadiusNorm = 0.08f,
            eraserMode = com.example.domain.pdf.EraserBehaviorMode.PARTIAL_SPLIT
        )
        assertTrue(erasedPartial)
        assertEquals(2, liveState.currentErasingAnnotationsForPage(1)?.size)
        val partialDiff = liveState.commitEraserSession()
        assertNotNull(partialDiff)
        assertEquals(listOf("stroke_b"), partialDiff!!.deletedOriginals.map { it.id })
        assertEquals(2, partialDiff.createdRemainders.size)
    }

    @Test
    fun aiMemoryPromptComposerEnforcesStrictPerPdfIsolationAndToggles() {
        val global = com.example.domain.ai.GlobalAiMemoryConfig(
            globalInstructions = "Explain simply with English scientific terms.",
            globalMemoryEnabled = true,
            documentMemoryEnabled = true,
            sessionContextEnabled = true,
            customNotesEnabled = true
        )
        val docAMemory = com.example.domain.ai.DocumentAiMemory(
            pdfFileId = "pdf_bio_1",
            subjectId = "sub_bio",
            documentInstructions = "Focus on glycolysis enzymes in Week 2.",
            customNotes = listOf(
                com.example.domain.ai.CustomMemoryNote(
                    id = "n1",
                    title = "Prof Exam Tip",
                    content = "PFK-1 is the rate-limiting step",
                    pageHint = 4
                )
            ),
            isEnabled = true
        )

        // 1. Active PDF matches Doc A -> includes Global + Doc A + Note
        val promptA = com.example.domain.ai.AiMemoryPromptComposer.composeMemoryPromptBlock(
            globalConfig = global,
            documentMemory = docAMemory,
            activePdfFileId = "pdf_bio_1",
            activePdfFileName = "Biochemistry_Ch2.pdf",
            language = com.example.core.AppLanguage.EN
        )
        assertTrue(promptA.contains("English scientific terms"))
        assertTrue(promptA.contains("glycolysis enzymes"))
        assertTrue(promptA.contains("PFK-1 is the rate-limiting step"))
        assertTrue(promptA.contains("(p. 4)"))

        // 2. Active PDF is Doc B -> Doc A memory & notes MUST NEVER leak into Doc B!
        val promptB = com.example.domain.ai.AiMemoryPromptComposer.composeMemoryPromptBlock(
            globalConfig = global,
            documentMemory = docAMemory,
            activePdfFileId = "pdf_anatomy_9",
            activePdfFileName = "Anatomy_Heart.pdf",
            language = com.example.core.AppLanguage.EN
        )
        assertTrue(promptB.contains("English scientific terms"))
        assertFalse(promptB.contains("glycolysis enzymes"))
        assertFalse(promptB.contains("PFK-1"))

        // 3. Disabling all tiers produces empty block
        val disabledPrompt = com.example.domain.ai.AiMemoryPromptComposer.composeMemoryPromptBlock(
            globalConfig = global.copy(
                globalMemoryEnabled = false,
                documentMemoryEnabled = false,
                customNotesEnabled = false
            ),
            documentMemory = docAMemory,
            activePdfFileId = "pdf_bio_1",
            activePdfFileName = "Biochemistry_Ch2.pdf",
            language = com.example.core.AppLanguage.AR
        )
        assertTrue(disabledPrompt.isBlank())
    }

    @Test
    fun shapeRecognitionAndStrokeStabilizerSnapGeometryAndPreserveDots() {
        val start = com.example.domain.pdf.NormalizedStrokePoint(0.10f, 0.20f)
        val end = com.example.domain.pdf.NormalizedStrokePoint(0.60f, 0.22f)

        // 1. Explicit geometric shapes generate valid closed/structured polylines
        val rectPts = com.example.domain.pdf.ShapeRecognitionEngine.generateShapePoints(
            com.example.domain.pdf.ShapeToolKind.RECTANGLE,
            start,
            com.example.domain.pdf.NormalizedStrokePoint(0.50f, 0.60f)
        )
        assertTrue(rectPts.size >= 5)
        assertEquals(rectPts.first().x, rectPts.last().x, 0.001f)
        assertEquals(rectPts.first().y, rectPts.last().y, 0.001f)

        val arrowPts = com.example.domain.pdf.ShapeRecognitionEngine.generateShapePoints(
            com.example.domain.pdf.ShapeToolKind.ARROW,
            start,
            end
        )
        assertTrue(arrowPts.size >= 4)

        val ellipsePts = com.example.domain.pdf.ShapeRecognitionEngine.generateShapePoints(
            com.example.domain.pdf.ShapeToolKind.ELLIPSE,
            start,
            com.example.domain.pdf.NormalizedStrokePoint(0.50f, 0.60f)
        )
        assertTrue(ellipsePts.size >= 24)

        // 2. Nearly straight freehand line snaps cleanly to a 2-point straight line
        val nearlyStraight = (0..12).map { i ->
            val t = i / 12f
            com.example.domain.pdf.NormalizedStrokePoint(
                x = 0.10f + t * 0.50f,
                y = 0.30f + if (i % 2 == 0) 0.002f else -0.002f
            )
        }
        val snappedLine = com.example.domain.pdf.ShapeRecognitionEngine.trySnapFreehandToShape(nearlyStraight)
        assertNotNull(snappedLine)
        assertTrue(snappedLine!!.size >= 2)
        assertEquals(nearlyStraight.first().x, snappedLine.first().x, 0.001f)
        assertEquals(nearlyStraight.last().x, snappedLine.last().x, 0.001f)
        // All snapped points sit cleanly on the line connecting start to end (y ~ 0.302f)
        assertTrue(snappedLine.all { kotlin.math.abs(it.y - snappedLine.first().y) < 0.001f })

        // 3. Stabilizer preserves single-tap dots untouched and anchors endpoints
        val singleDot = listOf(com.example.domain.pdf.NormalizedStrokePoint(0.42f, 0.51f))
        assertEquals(singleDot, com.example.domain.pdf.StrokeStabilizer.stabilizeCompletedStroke(singleDot, 0.9f))
    }

    @Test
    fun pdfLiveDrawingStateOptimisticCommitEliminatesFlickerAndSnapsExactDot() {
        val liveState = com.example.ui.components.PdfLiveDrawingState()
        val meta = com.example.domain.pdf.PdfPageAnnotation(
            id = "dot_ann_1",
            subjectId = "sub_1",
            pdfFileId = "pdf_1",
            pageNumber = 1,
            tool = com.example.domain.pdf.PdfAnnotationTool.FOUNTAIN_PEN,
            colorArgb = 0xFF1E3A8AL,
            strokeWidthNormalized = 0.005f,
            opacity = 1f,
            points = emptyList()
        )
        val exactTap = com.example.domain.pdf.NormalizedStrokePoint(0.333f, 0.444f, pressure = 0.9f)
        liveState.startStroke(meta, exactTap)
        // Simulate accidental micro-jitter on nib lift-off
        liveState.appendStrokePoint(
            com.example.domain.pdf.NormalizedStrokePoint(0.339f, 0.449f, pressure = 0.4f),
            minDistanceNorm = 0.0005f
        )
        // Single-tap dot snap collapses jitter back to exact initial nib coordinate!
        liveState.collapseActiveStrokeToDot(exactTap)
        val finished = liveState.finishStroke(stabilization = 0.5f, autoShapeEnabled = true, commitOptimistically = true)
        assertNotNull(finished)
        assertEquals(1, finished!!.points.size)
        assertEquals(0.333f, finished.points.first().x, 0.0001f)
        assertEquals(0.444f, finished.points.first().y, 0.0001f)

        // Before Room emits savedAnnotations, optimistic buffer keeps stroke visible (ZERO flicker!)
        val effectiveBeforeRoom = liveState.resolveEffectivePageAnnotations(1, emptyList())
        assertEquals(1, effectiveBeforeRoom.size)
        assertEquals("dot_ann_1", effectiveBeforeRoom.first().id)

        // Once Room emits the saved stroke, reconciliation deduplicates cleanly
        liveState.reconcileSavedAnnotations(1, listOf(finished))
        val effectiveAfterRoom = liveState.resolveEffectivePageAnnotations(1, listOf(finished))
        assertEquals(1, effectiveAfterRoom.size)
        assertFalse(liveState.hasOptimisticChangesForPage(1))
    }

    @Test
    fun embeddedImageErasesAsSingleObjectEvenAwayFromDiagonal() {
        val image = com.example.domain.pdf.PdfPageAnnotation(subjectId = "s", pdfFileId = "d", pageNumber = 1,
            noteTitle = com.example.domain.pdf.IMAGE_NOTE_MARKER, anchoredText = "image",
            points = listOf(com.example.domain.pdf.NormalizedStrokePoint(.1f, .1f),
                com.example.domain.pdf.NormalizedStrokePoint(.6f, .6f)))
        assertTrue(image.isInlineImage)
        assertTrue(com.example.domain.pdf.PdfAnnotationGeometry.hitTestStroke(image, .12f, .56f))
        assertTrue(com.example.domain.pdf.PdfAnnotationGeometry.erasePartially(image, .12f, .56f).isEmpty())
        assertEquals(listOf(image), com.example.domain.pdf.PdfAnnotationGeometry.erasePartially(image, .9f, .9f))
    }

    @Test
    fun pdfReadingPositionRetainsHighZoomWithoutChangingKnowledgeBaseLimit() {
        val position = com.example.data.local.PdfReadingPositionEntity("pdf", "subject", zoomScale = 14f)
        val validator = com.example.data.local.ReadingPositionValidator
        assertEquals(14f, validator.clampPdfPosition(position, 8).zoomScale, 0.01f)
        assertEquals(15f, validator.clampPdfPosition(position.copy(zoomScale = 30f), 8).zoomScale, 0.01f)
        assertEquals(4f, validator.MAX_ZOOM, 0.01f)
    }

    @Test
    fun pdfGestureStateSupportsFifteenXZoomFocalAnchoringAndBoundsClamping() {
        val gestureState = com.example.ui.components.PdfGestureState()
        gestureState.updateViewportSize(widthPx = 1000f, heightPx = 1400f, pageBaseWidthPx = 960f)

        // Zoom in up to 15.0x
        gestureState.applyFocalZoomAndPanX(
            zoomMultiplier = 16f,
            panDeltaX = 0f,
            focalViewportX = 700f
        )
        assertEquals(15.0f, gestureState.zoomScale, 0.01f)
        // Focal point right of center shifts page left (negative panOffsetX) to keep focal point anchored
        assertTrue(gestureState.panOffsetX < 0f)

        // Reset restores 1.0x and 0 pan cleanly
        gestureState.resetZoomAndPan()
        assertEquals(1.0f, gestureState.zoomScale, 0.001f)
        assertEquals(0f, gestureState.panOffsetX, 0.001f)
    }

    @Test
    fun extremePdfZoomStaysMeasurableAfterPinchRestoreAndResize() {
        val gesture = com.example.ui.components.PdfGestureState()
        for (width in listOf(720f, 960f, 1440f, 2560f, 4096f)) {
            gesture.updateViewportSize(width, 1200f, width)
            gesture.setViewportTransform(15f, 100000f)
            repeat(60) { gesture.applyFocalZoomAndPanX(1.18f, 4f, width / 2) }
            val w = (width * gesture.zoomScale).toInt()
            val h = (width * gesture.zoomScale / .45f).toInt()
            val bounds = androidx.compose.ui.unit.Constraints.fixed(w, h)
            assertEquals(w, bounds.maxWidth)
            assertEquals(h, bounds.maxHeight)
            assertTrue(w <= 14400 && h <= 32001)
            assertTrue(gesture.panOffsetX <= gesture.computeMaxPanX())
            gesture.updateViewportSize(3840f, 2160f)
            assertTrue(gesture.zoomScale <= 3.75f)
        }
    }

    @Test
    fun pdfZoomAnchorMathPreventsPageJumpWhenZoomingOnLaterPageAndFindsDominantPage() {
        // Scenario: User already zoomed to 1.8x on Page 1, then scrolled down to Page 5 (index 4).
        // Now Page 4 (index 3) has a tiny bottom sliver visible at the top, and Page 5 fills the viewport.
        val visibleAtPage5 = listOf(
            com.example.domain.pdf.VisiblePageSnapshot(index = 3, offsetPx = -1700, sizePx = 1800),
            com.example.domain.pdf.VisiblePageSnapshot(index = 4, offsetPx = 104, sizePx = 1800)
        )

        // 1. Dominant page MUST be Page 5 (1-based), NOT Page 4 (tiny 100px sliver at top)
        val dominant = com.example.domain.pdf.PdfZoomAnchorMath.findDominantVisiblePage(
            visibleItems = visibleAtPage5,
            viewportHeightPx = 1200f
        )
        assertEquals(5, dominant)

        // 2. Capture anchor when user pinches at center of viewport (y = 600px, inside Page 5)
        val anchor = com.example.domain.pdf.PdfZoomAnchorMath.captureAnchor(
            visibleItems = visibleAtPage5,
            centroidY = 600f,
            currentZoom = 1.8f
        )
        assertNotNull(anchor)
        assertEquals(4, anchor!!.pageIndex)
        assertEquals((600f - 104f) / 1800f, anchor.pointFractionY, 0.001f)

        // 3. Zoom in FURTHER from 1.8x to 3.0x on Page 5 -> MUST stay pinned on Page 5 (index 4), NEVER jump back to Page 1!
        val anchoredPos = com.example.domain.pdf.PdfZoomAnchorMath.computeAnchoredScrollPosition(
            anchor = anchor,
            newZoom = 3.0f,
            targetViewportY = 600f,
            itemSpacingPx = 4f
        )
        assertEquals(4, anchoredPos.firstVisibleItemIndex)
        val expectedPointInPage5At3x = anchor.pointFractionY * (anchor.pageHeightAt1xPx * 3.0f)
        val expectedScrollOffset = kotlin.math.round(expectedPointInPage5At3x - 600f).toInt()
        assertEquals(expectedScrollOffset, anchoredPos.firstVisibleItemScrollOffset)
    }

    @Test
    fun stylusHardwareEventBusTracksHuaweiBroadcastConnectedDevicesAndCustomKeyCode() {
        val bus = com.example.domain.pdf.StylusHardwareEventBus
        bus.initDeviceInfo("HUAWEI", "HUAWEI", "MatePad 11.5")
        bus.reportConnectedStylusDevices(listOf("HUAWEI M-Pencil (3rd gen)"))
        bus.reportHuaweiBroadcastStatus(registered = true, systemDoubleClickMode = 1)
        bus.reportHuaweiBroadcastReceived("com.huawei.stylus.action.BUTTON_DOUBLE_PRESSED")

        val caps = bus.capabilities.value
        assertTrue(caps.isHuaweiDevice)
        assertTrue(caps.stylusDetected)
        assertTrue(caps.hardwareButtonDetected)
        assertTrue(caps.huaweiBroadcastRegistered)
        assertEquals(1, caps.huaweiSystemDoubleClickMode)
        assertTrue(caps.huaweiBroadcastReceivedCount >= 1)
        assertTrue(caps.connectedStylusDeviceNames.contains("HUAWEI M-Pencil (3rd gen)"))

        val settings = com.example.domain.pdf.HandwritingToolSettings(
            customDoubleTapKeyCode = 308
        )
        assertEquals(308, settings.customDoubleTapKeyCode)
    }

    @Test
    fun pdfStorageManagerSanitizesUnsafeFileIdsAgainstPathTraversal() {
        assertEquals("etcpasswd", com.example.data.local.PdfStorageManager.sanitizeFileId("../../etc/passwd"))
        assertEquals("doc_123-abc", com.example.data.local.PdfStorageManager.sanitizeFileId("doc_123-abc"))
        assertNull(com.example.data.local.PdfStorageManager.sanitizeFileId("../../../"))
        assertNull(com.example.data.local.PdfStorageManager.sanitizeFileId("   "))
        assertNull(com.example.data.local.PdfStorageManager.sanitizeFileId(null))
    }

    @Test
    fun stylusHardwareEventBusTracksPalmAndFullTouchCancellationSeparately() {
        val bus = com.example.domain.pdf.StylusHardwareEventBus
        bus.resetTouchCancelTimestampsForTest()
        assertEquals(0L, bus.lastPalmCancelTimeMs)
        assertEquals(0L, bus.lastFullCancelTimeMs)

        // API 33+ palm-only cancel updates lastPalmCancelTimeMs without canceling an active stylus stroke
        bus.reportTouchCanceled(isFullCancel = false, timestampMs = 5_000L)
        assertEquals(5_000L, bus.lastPalmCancelTimeMs)
        assertEquals(0L, bus.lastFullCancelTimeMs)

        // ACTION_CANCEL updates both timestamps
        bus.reportTouchCanceled(isFullCancel = true, timestampMs = 8_000L)
        assertEquals(8_000L, bus.lastPalmCancelTimeMs)
        assertEquals(8_000L, bus.lastFullCancelTimeMs)
        bus.resetTouchCancelTimestampsForTest()
    }

    @Test
    fun pdfLiveDrawingStateBatchesLassoMoveSessionAndReconcilesUpdatedAnnotations() {
        val live = com.example.ui.components.PdfLiveDrawingState()
        val original = com.example.domain.pdf.PdfPageAnnotation(
            id = "ann_lasso_1",
            subjectId = "s1",
            pdfFileId = "f1",
            pageNumber = 2,
            tool = com.example.domain.pdf.PdfAnnotationTool.FOUNTAIN_PEN,
            points = listOf(
                com.example.domain.pdf.NormalizedStrokePoint(0.2f, 0.2f),
                com.example.domain.pdf.NormalizedStrokePoint(0.4f, 0.4f)
            ),
            createdAtMillis = 1_000L,
            updatedAtMillis = 1_000L
        )

        // Begin in-memory Lasso drag session and apply 2 incremental moves
        live.beginLassoDragSession(pageNumber = 2, selectedOriginals = listOf(original))
        val step1 = original.translated(0.05f, 0.05f).copy(updatedAtMillis = 2_000L)
        val step2 = step1.translated(0.05f, 0.05f).copy(updatedAtMillis = 3_000L)
        live.updateLassoDragPreview(listOf(step1))
        live.updateLassoDragPreview(listOf(step2))

        val duringDrag = live.resolveEffectivePageAnnotations(2, listOf(original))
        assertEquals(1, duringDrag.size)
        assertEquals(0.30f, duringDrag.first().points.first().x, 0.001f)

        // Commit produces ONE atomic (originals -> finals) diff and preserves optimistic position until Room catches up
        val diff = live.commitLassoDragSession(nowMs = 3_000L)
        assertNotNull(diff)
        assertEquals(0.20f, diff!!.first.first().points.first().x, 0.001f)
        assertEquals(0.30f, diff.second.first().points.first().x, 0.001f)

        // While Room still emits old `original` (updatedAtMillis = 1_000L), optimistic override prevents snap-back flicker!
        live.reconcileSavedAnnotations(pageNumber = 2, savedAnnotations = listOf(original), nowMs = 3_050L)
        val beforeRoomWrite = live.resolveEffectivePageAnnotations(2, listOf(original))
        assertEquals(0.30f, beforeRoomWrite.first().points.first().x, 0.001f)

        // Once Room emits updated `step2` (updatedAtMillis = 3_000L), pending entry reconciles cleanly
        live.reconcileSavedAnnotations(pageNumber = 2, savedAnnotations = listOf(step2), nowMs = 3_100L)
        assertFalse(live.hasOptimisticChangesForPage(2))
    }

    @Test
    fun handwritingBeautifierPreservesArabicDotsAndSmoothsTremorWithDynamicBold() {
        val disabled = com.example.domain.pdf.HandwritingBeautificationSettings(enabled = false)
        val rawJitteryLine = (0..12).map { i ->
            val x = 0.15f + i * 0.03f
            val y = 0.40f + if (i % 2 == 0) 0.004f else -0.004f
            com.example.domain.pdf.NormalizedStrokePoint(x, y, pressure = 0.8f)
        }
        assertEquals(rawJitteryLine, com.example.domain.pdf.HandwritingBeautifier.beautifyStroke(rawJitteryLine, disabled))

        // Tiny Arabic dot (النقطة) must be preserved without geometric distortion
        val arabicDot = listOf(
            com.example.domain.pdf.NormalizedStrokePoint(0.500f, 0.300f, 1.0f),
            com.example.domain.pdf.NormalizedStrokePoint(0.502f, 0.301f, 1.0f)
        )
        assertTrue(com.example.domain.pdf.HandwritingBeautifier.isTinyDotOrDiacritic(arabicDot))
        val beautifyArabic = com.example.domain.pdf.HandwritingBeautificationSettings(
            enabled = true,
            writingFont = com.example.domain.pdf.HandwritingStylePreset.CALLIGRAPHIC_NASKH,
            dynamicBold = false,
            writingLanguage = com.example.domain.pdf.HandwritingLanguageMode.ARABIC,
            snappingIntensity = com.example.domain.pdf.HandwritingBeautificationSettings.SNAP_STRONG
        )
        assertEquals(arabicDot, com.example.domain.pdf.HandwritingBeautifier.beautifyStroke(arabicDot, beautifyArabic))

        // Strong snapping + Neat Print reduces vertical wobble on a near-horizontal stroke
        val neatSettings = com.example.domain.pdf.HandwritingBeautificationSettings(
            enabled = true,
            writingFont = com.example.domain.pdf.HandwritingStylePreset.NEAT_PRINT,
            dynamicBold = true,
            writingLanguage = com.example.domain.pdf.HandwritingLanguageMode.AUTO,
            snappingIntensity = com.example.domain.pdf.HandwritingBeautificationSettings.SNAP_STRONG
        )
        val smoothed = com.example.domain.pdf.HandwritingBeautifier.beautifyStroke(rawJitteryLine, neatSettings)
        assertTrue(smoothed.size >= 3)
        val rawSpreadY = rawJitteryLine.maxOf { it.y } - rawJitteryLine.minOf { it.y }
        val smoothSpreadY = smoothed.maxOf { it.y } - smoothed.minOf { it.y }
        assertTrue("Expected beautifier to flatten wobble ($smoothSpreadY < $rawSpreadY)", smoothSpreadY < rawSpreadY)
        // Dynamic bold modulates pressure along the stroke
        assertTrue(smoothed.any { kotlin.math.abs(it.pressure - 0.8f) > 0.03f })
    }

    @Test
    fun handwritingBeautifierUnifiesBaselineAcrossStrokesOnSameLine() {
        val existingLineStroke = com.example.domain.pdf.PdfPageAnnotation(
            id = "line_prev_1",
            subjectId = "s1",
            pdfFileId = "f1",
            pageNumber = 1,
            tool = com.example.domain.pdf.PdfAnnotationTool.FOUNTAIN_PEN,
            points = listOf(
                com.example.domain.pdf.NormalizedStrokePoint(0.20f, 0.36f),
                com.example.domain.pdf.NormalizedStrokePoint(0.23f, 0.40f),
                com.example.domain.pdf.NormalizedStrokePoint(0.26f, 0.37f)
            )
        )
        val driftedNextStroke = listOf(
            com.example.domain.pdf.NormalizedStrokePoint(0.30f, 0.375f),
            com.example.domain.pdf.NormalizedStrokePoint(0.33f, 0.418f),
            com.example.domain.pdf.NormalizedStrokePoint(0.36f, 0.382f)
        )
        val unifySettings = com.example.domain.pdf.HandwritingBeautificationSettings(
            enabled = true,
            unifySizeAndSpacing = true,
            snappingIntensity = 0.85f
        )
        val unified = com.example.domain.pdf.HandwritingBeautifier.beautifyStroke(
            points = driftedNextStroke,
            settings = unifySettings,
            recentPageAnnotations = listOf(existingLineStroke)
        )
        val prevBaseline = existingLineStroke.boundingBox.y + existingLineStroke.boundingBox.height
        val rawBaseline = driftedNextStroke.maxOf { it.y }
        val newBaseline = unified.maxOf { it.y }
        assertTrue(
            "Expected unified baseline ($newBaseline) to move closer to line baseline ($prevBaseline) than raw ($rawBaseline)",
            kotlin.math.abs(newBaseline - prevBaseline) < kotlin.math.abs(rawBaseline - prevBaseline)
        )
    }

    @Test
    fun multiFormatDocumentExtractorDetectsAndParsesEpubXhtmlCleanly() {
        assertEquals(
            com.example.domain.pdf.DocumentFormat.EPUB,
            com.example.domain.pdf.DocumentFormat.detect("Biology_Textbook.epub", "application/epub+zip")
        )
        val sampleXhtml = """
            <html>
              <head><title>Ignored Header</title><style>body { color: black; }</style></head>
              <body>
                <h1>Chapter 1: Cell Membrane</h1>
                <p>Phospholipids form a bilayer &amp; regulate transport.</p>
                <p>Osmosis moves water across a selectively permeable membrane.</p>
              </body>
            </html>
        """.trimIndent()
        val paragraphs = com.example.domain.pdf.MultiFormatDocumentExtractor.parseXhtmlToParagraphs(sampleXhtml)
        assertEquals(3, paragraphs.size)
        assertEquals("Chapter 1: Cell Membrane", paragraphs[0])
        assertTrue(paragraphs[1].contains("bilayer & regulate"))
        assertTrue(paragraphs[2].contains("Osmosis"))
    }

    @Test
    fun freehandInkEngineProducesSmoothTaperedOutlinesAndRespectsSmoothingLevels() {
        // 1. Verify 4 selectable smoothing levels (OFF, LOW, MEDIUM, HIGH) are monotonic & parse cleanly
        val levels = listOf(
            com.example.domain.pdf.InkSmoothingLevel.OFF,
            com.example.domain.pdf.InkSmoothingLevel.LOW,
            com.example.domain.pdf.InkSmoothingLevel.MEDIUM,
            com.example.domain.pdf.InkSmoothingLevel.HIGH
        )
        for (i in 0 until levels.lastIndex) {
            assertTrue(levels[i].streamline < levels[i + 1].streamline)
            assertTrue(levels[i].smoothing < levels[i + 1].smoothing)
        }
        assertEquals(
            com.example.domain.pdf.InkSmoothingLevel.HIGH,
            com.example.domain.pdf.InkSmoothingLevel.fromKey("high")
        )
        assertEquals(
            com.example.domain.pdf.InkSmoothingLevel.MEDIUM,
            com.example.domain.pdf.InkSmoothingLevel.fromKey("unknown_key")
        )

        // 2. Single-dot / Arabic diacritic (`النقطة`) produces a crisp circular polygon centered on the tap
        val dot = listOf(com.example.domain.pdf.NormalizedStrokePoint(0.5f, 0.5f, pressure = 0.9f))
        val dotOpts = com.example.domain.pdf.FreehandInkEngine.optionsForTool(
            tool = com.example.domain.pdf.PdfAnnotationTool.FOUNTAIN_PEN,
            baseWidthPx = 8f,
            pressureSensitive = true,
            smoothingLevel = com.example.domain.pdf.InkSmoothingLevel.MEDIUM,
            hasRealHardwarePressure = false
        )
        val dotOutline = com.example.domain.pdf.FreehandInkEngine.getStrokeOutline(dot, 1000f, 1400f, dotOpts)
        assertEquals(16, dotOutline.size)
        assertTrue(dotOutline.all { it.x.isFinite() && it.y.isFinite() })
        val avgDotX = dotOutline.map { it.x }.average()
        val avgDotY = dotOutline.map { it.y }.average()
        assertTrue(kotlin.math.abs(avgDotX - 500.0) < 2.0)
        assertTrue(kotlin.math.abs(avgDotY - 700.0) < 2.0)

        // 3. Hardware pressure variation detection (flat finger touch vs real stylus pressure)
        val flatTouch = (0..10).map { i ->
            com.example.domain.pdf.NormalizedStrokePoint(0.1f + i * 0.04f, 0.2f + i * 0.02f, pressure = 1.0f)
        }
        assertFalse(com.example.domain.pdf.FreehandInkEngine.hasRealPressureVariation(flatTouch))

        val lightStylus = (0..12).map { i ->
            com.example.domain.pdf.NormalizedStrokePoint(0.1f + i * 0.04f, 0.3f, pressure = 0.25f)
        }
        val heavyStylus = (0..12).map { i ->
            com.example.domain.pdf.NormalizedStrokePoint(0.1f + i * 0.04f, 0.3f, pressure = 1.25f)
        }
        val variedStylus = (0..12).map { i ->
            com.example.domain.pdf.NormalizedStrokePoint(0.1f + i * 0.04f, 0.3f, pressure = 0.25f + i * 0.08f)
        }
        assertTrue(com.example.domain.pdf.FreehandInkEngine.hasRealPressureVariation(variedStylus))

        val lightOpts = com.example.domain.pdf.FreehandInkEngine.optionsForTool(
            tool = com.example.domain.pdf.PdfAnnotationTool.BRUSH_PEN,
            baseWidthPx = 12f,
            pressureSensitive = true,
            smoothingLevel = com.example.domain.pdf.InkSmoothingLevel.MEDIUM,
            hasRealHardwarePressure = true
        )
        val lightOutline = com.example.domain.pdf.FreehandInkEngine.getStrokeOutline(lightStylus, 1000f, 1000f, lightOpts)
        val heavyOutline = com.example.domain.pdf.FreehandInkEngine.getStrokeOutline(heavyStylus, 1000f, 1000f, lightOpts)
        assertTrue(lightOutline.size >= 8)
        assertTrue(heavyOutline.size >= 8)
        val lightHeight = lightOutline.maxOf { it.y } - lightOutline.minOf { it.y }
        val heavyHeight = heavyOutline.maxOf { it.y } - heavyOutline.minOf { it.y }
        assertTrue("Expected heavy pressure ($heavyHeight) to be wider than light ($lightHeight)", heavyHeight > lightHeight * 1.4f)

        // 4. Sharp corner & small circle produce clean finite closed polygons without NaN
        val sharpV = listOf(
            com.example.domain.pdf.NormalizedStrokePoint(0.2f, 0.2f, 0.8f),
            com.example.domain.pdf.NormalizedStrokePoint(0.3f, 0.35f, 0.9f),
            com.example.domain.pdf.NormalizedStrokePoint(0.4f, 0.5f, 1.0f),
            com.example.domain.pdf.NormalizedStrokePoint(0.5f, 0.35f, 0.9f),
            com.example.domain.pdf.NormalizedStrokePoint(0.6f, 0.2f, 0.7f)
        )
        val sharpOutline = com.example.domain.pdf.FreehandInkEngine.getStrokeOutline(sharpV, 1000f, 1000f, dotOpts)
        assertTrue(sharpOutline.size >= 10)
        assertTrue(sharpOutline.all { it.x.isFinite() && it.y.isFinite() })

        // 5. Default preferences persist sensible workspace layout and Medium smoothing
        val defaultPrefs = com.example.core.AppPreferences()
        assertEquals(com.example.domain.pdf.InkSmoothingLevel.MEDIUM, defaultPrefs.handwritingSettings.smoothingLevel)
        assertEquals("SPLIT", defaultPrefs.workspaceSplitDisplayMode)
        assertEquals(0.64f, defaultPrefs.workspaceSplitRatio, 0.001f)
    }

    @Test
    fun educationalTextFormatterSanitizesAiInternalTagsLatexAndMarkdownForStudents() {
        val rawAiExplanation = """
            ### 1. جهد الغشاء (Membrane Potential) [MAIN_TOPIC] [B:p2_1|P2|P|COMPLETED]
            ينشأ فرق الجهد عبر الغشاء بسبب توزيع الأيونات مثل Na^+ و K^+ و Ca^{2+} و Cl^- في وجود H_2O (B:p2_2) [SUBTOPIC] | P:2,3.
            يتحرك الأيون عبر المضخة: ATP \rightarrow ADP + P_i بمعدل \frac{3 Na^+}{2 K^+} وفولتية -70 \text{ mV} تقريباً \approx -70mV.
            ---
            | الأيون | التركيز داخل الخلية |
            | :--- | :---: |
            | K^+ | مرتفع جداً |
            **[توضيح الأستاذ]** هذا المفهوم أساسي لفهم جهد الفعل p2_1 doc_123_p2_b1.
        """.trimIndent()

        val sanitized = com.example.domain.text.EducationalTextFormatter.sanitizeStudentText(rawAiExplanation)
        // Must NEVER contain internal machine tags or raw LaTeX backslashes
        assertFalse(sanitized.contains("[B:p2_1"))
        assertFalse(sanitized.contains("[MAIN_TOPIC]"))
        assertFalse(sanitized.contains("[SUBTOPIC]"))
        assertFalse(sanitized.contains("(B:p2_2)"))
        assertFalse(sanitized.contains("| P:2,3"))
        assertFalse(sanitized.contains("p2_1"))
        assertFalse(sanitized.contains("doc_123_p2_b1"))
        assertFalse(sanitized.contains("\\rightarrow"))
        assertFalse(sanitized.contains("\\frac"))
        assertFalse(sanitized.contains("\\text"))
        assertFalse(sanitized.contains("\\approx"))
        assertFalse(sanitized.contains("**[توضيح الأستاذ]**"))

        // Must contain clean human-readable Unicode scientific symbols
        assertTrue(sanitized.contains("Na⁺"))
        assertTrue(sanitized.contains("K⁺"))
        assertTrue(sanitized.contains("Ca²⁺"))
        assertTrue(sanitized.contains("Cl⁻"))
        assertTrue(sanitized.contains("H₂O"))
        assertTrue(sanitized.contains("→"))
        assertTrue(sanitized.contains("≈"))

        val blocks = com.example.domain.text.EducationalTextFormatter.parseEducationalBlocks(
            rawAiExplanation,
            com.example.core.AppLanguage.AR
        )
        // Horizontal rule `---` and table separator `| :--- | :---: |` must be skipped, not rendered as raw paragraphs
        assertFalse(blocks.any { it is com.example.domain.text.EducationalBlock.Paragraph && it.text.contains("---") })
        assertFalse(blocks.any { it is com.example.domain.text.EducationalBlock.Paragraph && it.text.contains(":---") })
        // Markdown table rows are converted into clean structured BulletItems
        assertTrue(blocks.any { it is com.example.domain.text.EducationalBlock.BulletItem && it.text.contains("K⁺") })
        // Professor explanation callout is detected cleanly
        assertTrue(blocks.any { it is com.example.domain.text.EducationalBlock.CalloutBlock })
    }
}


