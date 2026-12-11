package com.example.domain.intelligence

import com.example.core.AppLanguage
import com.example.data.ai.GeminiModelOption
import com.example.data.ai.StudyAiService
import com.example.data.local.DocumentBlockEntity
import com.example.data.local.DocumentCoverageEntity
import com.example.data.local.DocumentIntelligenceDao
import com.example.data.local.DocumentProcessingJobEntity
import com.example.data.local.KnowledgeMapEntity
import com.example.data.local.KnowledgeTopicEntity
import com.example.data.local.OcrResultCacheEntity
import com.example.data.local.PageProcessingCheckpointEntity
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.data.local.SemanticChunkEntity
import com.example.data.local.TeachingDuplicateInfoEntity
import com.example.data.local.TeachingLearningProgressEntity
import com.example.data.local.TeachingSectionProgressEntity
import com.example.data.local.TopicExplanationEntity
import com.example.data.local.TopicExplanationVersionEntity
import com.example.domain.ai.AiCallAuditContext
import com.example.ui.viewmodel.DocumentIntelligenceUiState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class DocumentSummaryEngineTest {

    @Test
    fun documentSummaryIsStrictlyIsolatedFromExtractedTopicsAndPerTopicExplanations() {
        val docId = "pdf_bio_1"
        val otherDocId = "pdf_chem_2"
        val map = KnowledgeMapEntity(
            mapId = "map_1",
            subjectId = "sub_1",
            documentId = docId,
            documentName = "Bio.pdf",
            materialHash = "h1",
            overview = "Cellular respiration overview",
            updatedAtMillis = 100L
        )
        val topic = KnowledgeTopicEntity(
            topicId = "topic_glycolysis",
            mapId = "map_1",
            subjectId = "sub_1",
            documentId = docId,
            title = "Glycolysis",
            normalizedTitle = "glycolysis",
            orderIndex = 0,
            pageNumbersJson = "[1,2]"
        )
        val docSummary = TopicExplanationEntity(
            explanationId = DocumentSummaryEngine.summaryExplanationId(docId),
            subjectId = "sub_1",
            documentId = docId,
            workflowType = DocumentSummaryEngine.WORKFLOW_DOCUMENT_SUMMARY,
            topicId = DocumentSummaryEngine.summaryTopicId(docId),
            topicQuery = "ملخص الملف",
            materialHash = "h1",
            title = "ملخص الملف",
            fullMarkdown = "## أولاً: خريطة المواضيع المهمة\n- 🔴 Glycolysis [Bio.pdf - صفحة 1]",
            modelUsed = "gemini-2.5-flash",
            updatedAtMillis = 200L
        )
        val topicExplanation = TopicExplanationEntity(
            explanationId = "exp_glycolysis",
            subjectId = "sub_1",
            documentId = docId,
            workflowType = "TOPIC",
            topicId = "topic_glycolysis",
            topicQuery = "Glycolysis",
            materialHash = "h1",
            title = "Glycolysis",
            fullMarkdown = "Deep explanation of Glycolysis",
            modelUsed = "gemini-2.5-flash",
            updatedAtMillis = 250L
        )

        val state = DocumentIntelligenceUiState(
            knowledgeMaps = listOf(map),
            knowledgeTopics = listOf(topic),
            cachedExplanations = listOf(docSummary, topicExplanation)
        )

        val extractedTopics = state.topicsForDocument(docId)
        assertEquals(1, extractedTopics.size)
        assertEquals("topic_glycolysis", extractedTopics.first().topicId)

        assertEquals(docSummary.explanationId, state.documentSummaryForDocument(docId)?.explanationId)
        assertNull(state.documentSummaryForDocument(otherDocId))

        assertEquals(topicExplanation.explanationId, state.savedExplanationForTopic(docId, "topic_glycolysis", "Glycolysis")?.explanationId)
        assertNull(state.savedExplanationForTopic(docId, DocumentSummaryEngine.summaryTopicId(docId), "ملخص الملف"))
    }

    @Test
    fun buildBigPictureSummaryContextBoundsLengthAndRejectsNonSummaryWorkflows() {
        val regularTopicExp = TopicExplanationEntity(
            explanationId = "exp_1",
            subjectId = "s1",
            documentId = "d1",
            workflowType = "TOPIC",
            topicId = "t1",
            materialHash = "h1",
            title = "Topic 1",
            fullMarkdown = "Some topic explanation",
            modelUsed = "gemini"
        )
        assertEquals("", DocumentSummaryEngine.buildBigPictureSummaryContext(regularTopicExp))

        val longSummary = TopicExplanationEntity(
            explanationId = DocumentSummaryEngine.summaryExplanationId("d1"),
            subjectId = "s1",
            documentId = "d1",
            workflowType = DocumentSummaryEngine.WORKFLOW_DOCUMENT_SUMMARY,
            topicId = DocumentSummaryEngine.summaryTopicId("d1"),
            materialHash = "h1",
            title = "ملخص الملف",
            fullMarkdown = (1..200).joinToString("\n") { "Section $it: Core mechanism and formula [file.pdf - صفحة $it]" },
            modelUsed = "gemini"
        )
        val context = DocumentSummaryEngine.buildBigPictureSummaryContext(longSummary, maxChars = 600)
        assertTrue(context.contains("DOCUMENT BIG-PICTURE SUMMARY"))
        assertTrue(context.contains("READ-ONLY CONTEXT"))
        assertTrue(context.length < 1_100)
    }

    @Test
    fun pageEntryBuildingAndWindowPartitioningCoversAllPagesIncludingFinalPages() {
        val pages = (1..25).map { p ->
            PdfPageEntity(
                id = p.toLong(),
                pdfFileId = "doc_1",
                subjectId = "sub_1",
                fileName = "Doc.pdf",
                pageNumber = p,
                extractedText = "Page $p core scientific explanation covering law #$p and definition #$p in detail."
            )
        }
        val blocks = listOf(
            DocumentBlockEntity(
                blockId = "b_3_0",
                subjectId = "sub_1",
                documentId = "doc_1",
                fileName = "Doc.pdf",
                pageNumber = 3,
                sectionId = "sec_1",
                readingOrder = 0,
                blockType = DocumentBlockType.EQUATION,
                content = "E = mc^2 is the central mass-energy relation explained across the chapter with complete derivation.",
                extractionStatus = BlockExtractionStatus.COMPLETED
            )
        )

        val entries = DocumentSummaryEngine.buildPerPageTextEntries(pages, blocks)
        assertEquals(25, entries.size)
        assertEquals((1..25).toList(), entries.map { it.pageNumber })
        assertTrue(entries[2].text.contains("[EQUATION]"))
        assertTrue(entries[2].text.contains("E = mc^2"))

        val windows = DocumentSummaryEngine.partitionPageEntries(
            entries = entries,
            maxCharsPerWindow = 5_000,
            maxPagesPerWindow = 10
        )
        assertEquals(3, windows.size)
        assertEquals(25, windows.sumOf { it.size })

        // Verify formatPageEntriesForPrompt NEVER drops final pages under tight budget
        val formatted = DocumentSummaryEngine.formatPageEntriesForPrompt(entries, maxTotalChars = 8_000)
        assertTrue(formatted.contains("--- [PAGE 1] ---"))
        assertTrue(formatted.contains("--- [PAGE 13] ---"))
        assertTrue(formatted.contains("--- [PAGE 25] ---"))

        // Verify proportional multi-window digest joining preserves final window
        val mergedDigests = DocumentSummaryEngine.joinDigestsProportionally(
            listOf(
                "WINDOW_1 " + "A".repeat(20_000),
                "WINDOW_2 " + "B".repeat(20_000),
                "WINDOW_3_FINAL_EXAM_CONCEPT " + "C".repeat(20_000)
            ),
            maxTotalChars = 12_000
        )
        assertTrue(mergedDigests.contains("WINDOW_1"))
        assertTrue(mergedDigests.contains("WINDOW_2"))
        assertTrue(mergedDigests.contains("WINDOW_3_FINAL_EXAM_CONCEPT"))
    }

    @Test
    fun summaryHashChangesWhenTopicsPageTextOrLanguageChange() {
        val file = PdfFileEntity(
            id = "doc_9",
            subjectId = "sub_1",
            displayName = "Physics.pdf",
            localPath = "/tmp/physics.pdf",
            pageCount = 5,
            fileSizeBytes = 1024L,
            sortOrder = 0,
            contentHash = "abc123"
        )
        val pages = listOf(
            PdfPageEntity(id = 1L, pdfFileId = "doc_9", subjectId = "sub_1", fileName = "Physics.pdf", pageNumber = 1, extractedText = "Newton's second law F = ma")
        )
        val topic1 = KnowledgeTopicEntity(
            topicId = "t1",
            mapId = "m1",
            subjectId = "sub_1",
            documentId = "doc_9",
            title = "Newton's Laws",
            normalizedTitle = "newton s laws",
            summary = "Force equals mass times acceleration",
            pageNumbersJson = "[1]"
        )

        val hashAr = DocumentSummaryEngine.computeDocumentSummaryHash(file, pages, listOf(topic1), AppLanguage.AR)
        val hashEn = DocumentSummaryEngine.computeDocumentSummaryHash(file, pages, listOf(topic1), AppLanguage.EN)
        val hashUpdatedTopics = DocumentSummaryEngine.computeDocumentSummaryHash(
            file,
            pages,
            listOf(topic1.copy(pageNumbersJson = "[1,2]")),
            AppLanguage.AR
        )
        val hashUpdatedText = DocumentSummaryEngine.computeDocumentSummaryHash(
            file,
            listOf(pages.first().copy(extractedText = "Newton's second law F = ma and third law action-reaction")),
            listOf(topic1),
            AppLanguage.AR
        )
        assertNotNull(hashAr)
        assertNotEquals(hashAr, hashEn)
        assertNotEquals(hashAr, hashUpdatedTopics)
        assertNotEquals(hashAr, hashUpdatedText)
    }

    @Test
    fun qualityValidatorRejectsGenericSubjectIntroductionsInArabicAndEnglish() {
        val genericArabicIntro = """
            يتناول هذا الملف مقدمة عامة عن الكيمياء الحيوية وأهميتها في دراسة الخلايا الحية.
            يستعرض الفصل عدة موضوعات مهمة للطلاب وينصح بقراءة الكتاب جيداً ومراجعة الملاحظات بانتظام.
            في النهاية يهدف هذا المستند إلى تزويد الطالب بنظرة شاملة حول المادة.
        """.trimIndent()

        val arReport = DocumentSummaryQualityValidator.validate(
            markdown = genericArabicIntro,
            language = AppLanguage.AR,
            coveredPages = listOf(1, 2, 3, 4, 5)
        )
        assertFalse("Generic Arabic intro must be rejected", arReport.isAcceptable)
        assertTrue(arReport.detectedIntroFluff)
        assertFalse(arReport.hasExamQuestionsWithAnswers)

        val genericEnglishIntro = """
            This document provides an overview of neurophysiology and introduces students to how neurons work.
            In this chapter, we will discuss several interesting concepts related to the nervous system.
            Students should review all sections thoroughly before their midterm examination.
        """.trimIndent()

        val enReport = DocumentSummaryQualityValidator.validate(
            markdown = genericEnglishIntro,
            language = AppLanguage.EN,
            coveredPages = listOf(1, 2, 3, 4)
        )
        assertFalse("Generic English intro must be rejected", enReport.isAcceptable)
        assertTrue(enReport.detectedIntroFluff)
        assertFalse(enReport.hasExamQuestionsWithAnswers)
    }

    @Test
    fun masterPromptEnforcesAll8ExamSectionsPriorityTiersHonestFramingAndAntiFluffRules() {
        val signals = DocumentStructuralSignals(
            totalPagesWithText = 10,
            coveredPageRange = "pp.1–10",
            rankedTopics = listOf(
                DocumentTopicSignal("Glycolysis", listOf(1, 2, 3), 18, "🔴", listOf("spans 3 pages", "3 mechanism(s)")),
                DocumentTopicSignal("Krebs Cycle", listOf(4, 5, 6), 14, "🟡", listOf("2 formula(s)"))
            ),
            pagesWithEquations = listOf(2, 5),
            pagesWithTables = listOf(7),
            pagesWithFigures = listOf(4),
            pagesWithDefinitions = listOf(1, 3),
            unmappedTextPages = listOf(9, 10)
        )

        val arPrompt = DocumentSummaryPromptBuilder.buildMasterExamSummaryPrompt(
            documentName = "Biochem_Ch5.pdf",
            totalPages = 10,
            structuralSignals = signals,
            knowledgeMapBlueprint = "- Glycolysis [pp. 1,2,3]",
            documentSourceMaterial = "--- [PAGE 1] ---\nHexokinase catalyzes glucose phosphorylation...",
            language = AppLanguage.AR,
            languageStandardsBlock = "ARABIC ACADEMIC STANDARDS"
        )
        assertTrue(arPrompt.contains("## أولاً: خريطة المواضيع المهمة"))
        assertTrue(arPrompt.contains("## ثانياً: أهم الأفكار التي يجب فهمها"))
        assertTrue(arPrompt.contains("## ثالثاً: معلومات مهمة للحفظ"))
        assertTrue(arPrompt.contains("## رابعاً: المقارنات والفروقات"))
        assertTrue(arPrompt.contains("## خامساً: الآليات والمراحل والتسلسلات"))
        assertTrue(arPrompt.contains("## سادساً: النقاط عالية الأهمية للامتحان"))
        assertTrue(arPrompt.contains("## سابعاً: أسئلة امتحانية محتملة"))
        assertTrue(arPrompt.contains("## ثامناً: مراجعة سريعة قبل الامتحان"))
        assertTrue(arPrompt.contains("🔴"))
        assertTrue(arPrompt.contains("🟡"))
        assertTrue(arPrompt.contains("🟢"))
        assertTrue(arPrompt.contains("NOT covered by Knowledge Map topics"))
        assertTrue(arPrompt.contains("Never claim you know actual exam questions"))

        val enPrompt = DocumentSummaryPromptBuilder.buildMasterExamSummaryPrompt(
            documentName = "Neuro_Ch2.pdf",
            totalPages = 8,
            structuralSignals = signals,
            knowledgeMapBlueprint = "- Action Potential [pp. 1,2]",
            documentSourceMaterial = "--- [PAGE 1] ---\nResting membrane potential is -70 mV...",
            language = AppLanguage.EN,
            languageStandardsBlock = "ENGLISH ACADEMIC STANDARDS"
        )
        assertTrue(enPrompt.contains("## 1. Priority Topic Map"))
        assertTrue(enPrompt.contains("## 2. Core Concepts to Understand"))
        assertTrue(enPrompt.contains("## 3. High-Yield Facts to Memorize"))
        assertTrue(enPrompt.contains("## 4. Comparisons & Key Distinctions"))
        assertTrue(enPrompt.contains("## 5. Mechanisms, Stages, Processes & Formulas"))
        assertTrue(enPrompt.contains("## 6. High-Yield Exam Focus Points"))
        assertTrue(enPrompt.contains("## 7. Potential Exam Questions (With Model Answers)"))
        assertTrue(enPrompt.contains("## 8. Rapid Pre-Exam Review Sheet"))
    }

    @Test
    fun endToEndEngineTriggersAutoRepairWhenDraftIsGenericIntro_AcrossThreeDistinctScientificSubjects() = runBlocking {
        // Subject 1: Medical Biochemistry (Arabic) — initial draft is generic intro -> auto-repair MUST fire
        val bioDao = InMemoryDocIntelligenceDao()
        val bioFile = PdfFileEntity(
            id = "doc_biochem",
            subjectId = "sub_biochem",
            displayName = "Biochemistry_Metabolism.pdf",
            localPath = "/tmp/biochem.pdf",
            pageCount = 4,
            fileSizeBytes = 2048L,
            sortOrder = 0,
            contentHash = "hash_bio_1"
        )
        val bioPages = listOf(
            PdfPageEntity(
                id = 1L,
                pdfFileId = "doc_biochem",
                subjectId = "sub_biochem",
                fileName = "Biochemistry_Metabolism.pdf",
                pageNumber = 1,
                extractedText = "Glycolysis occurs in the cytosol and converts glucose (6C) into 2 pyruvate (3C) with net 2 ATP and 2 NADH. PFK-1 is the committed rate-limiting enzyme."
            ),
            PdfPageEntity(
                id = 2L,
                pdfFileId = "doc_biochem",
                subjectId = "sub_biochem",
                fileName = "Biochemistry_Metabolism.pdf",
                pageNumber = 2,
                extractedText = "Hexokinase is inhibited by G6P whereas glucokinase in liver has high Km and is induced by insulin."
            ),
            PdfPageEntity(
                id = 3L,
                pdfFileId = "doc_biochem",
                subjectId = "sub_biochem",
                fileName = "Biochemistry_Metabolism.pdf",
                pageNumber = 3,
                extractedText = "Krebs cycle (TCA) takes place in the mitochondrial matrix; isocitrate dehydrogenase is the key regulatory enzyme generating 3 NADH, 1 FADH2, 1 GTP per acetyl-CoA."
            ),
            PdfPageEntity(
                id = 4L,
                pdfFileId = "doc_biochem",
                subjectId = "sub_biochem",
                fileName = "Biochemistry_Metabolism.pdf",
                pageNumber = 4,
                extractedText = "Oxidative phosphorylation along the inner mitochondrial membrane produces ~30-32 ATP per glucose via ATP synthase driven by proton-motive force."
            )
        )
        bioDao.seedStructure(bioFile, bioPages)
        var bioRepairCalls = 0
        val bioAiClient = object : DocumentSummaryAiClient {
            override suspend fun distillDocumentSummaryWindow(documentName: String, windowIndex: Int, totalWindows: Int, pageRangeLabel: String, windowContent: String, language: AppLanguage, userSelectedModel: GeminiModelOption, auditContext: AiCallAuditContext): String = ""
            override suspend fun generateComprehensiveDocumentSummary(documentName: String, totalPages: Int, structuralSignals: DocumentStructuralSignals, knowledgeMapBlueprint: String, documentSourceMaterial: String, language: AppLanguage, userSelectedModel: GeminiModelOption, regenerationReason: String, auditContext: AiCallAuditContext): String {
                // Intentionally return a bad generic intro to test auto-repair
                return "يتناول هذا الملف موضوع الأيض الخلوي ومقدمة في الكيمياء الحيوية للطلاب الجامعيين ويهدف لتعريف الطالب بالمادة."
            }
            override suspend fun repairDocumentSummaryDraft(documentName: String, totalPages: Int, draftMarkdown: String, qualityReport: DocumentSummaryQualityReport, structuralSignals: DocumentStructuralSignals, documentSourceMaterial: String, language: AppLanguage, userSelectedModel: GeminiModelOption, auditContext: AiCallAuditContext): String {
                bioRepairCalls++
                assertTrue(qualityReport.detectedIntroFluff)
                return SAMPLE_BIOCHEM_AR_EXAM_SUMMARY
            }
            override suspend fun updateDocumentSummaryIncrementally(documentName: String, existingSummaryMarkdown: String, affectedPages: List<Int>, affectedPagesContent: String, affectedTopicsContext: String, language: AppLanguage, userSelectedModel: GeminiModelOption, auditContext: AiCallAuditContext): String = existingSummaryMarkdown
        }
        val dummyAiService = StudyAiService(customApiKeyProvider = { "" }, isOnlineProvider = { false })
        val bioEngine = DocumentSummaryEngine(bioDao, DocumentIntelligenceEngine(bioDao, dummyAiService), bioAiClient)

        val bioResult = bioEngine.generateOrRefreshDocumentSummary(
            pdfFile = bioFile,
            pages = bioPages,
            language = AppLanguage.AR,
            userSelectedModel = GeminiModelOption.GEMINI_3_8_FLASH
        )
        assertEquals(1, bioRepairCalls)
        assertEquals(DocumentSummaryEngine.WORKFLOW_DOCUMENT_SUMMARY, bioResult.workflowType)
        val bioValidation = DocumentSummaryQualityValidator.validate(bioResult.fullMarkdown, AppLanguage.AR, listOf(1, 2, 3, 4))
        assertTrue("Biochemistry exam summary must pass validation (score=${bioValidation.score})", bioValidation.isAcceptable)
        assertTrue(bioResult.fullMarkdown.contains("PFK-1"))
        assertTrue(bioResult.fullMarkdown.contains("Glucokinase"))

        // Opening again with identical material must hit cache with 0 AI calls!
        val cachedBio = bioEngine.generateOrRefreshDocumentSummary(
            pdfFile = bioFile,
            pages = bioPages,
            language = AppLanguage.AR,
            userSelectedModel = GeminiModelOption.GEMINI_3_8_FLASH
        )
        assertEquals(bioResult.fullMarkdown, cachedBio.fullMarkdown)
        assertEquals(1, bioRepairCalls)

        // Subject 2: Human Neurophysiology (English) — passes directly without needing repair
        val neuroValidation = DocumentSummaryQualityValidator.validate(
            markdown = SAMPLE_NEURO_EN_EXAM_SUMMARY,
            language = AppLanguage.EN,
            coveredPages = listOf(1, 2, 3, 4, 5)
        )
        assertTrue("Neurophysiology English exam summary must pass validation (score=${neuroValidation.score})", neuroValidation.isAcceptable)
        assertTrue(neuroValidation.hasExamQuestionsWithAnswers)
        assertTrue(neuroValidation.citedPageCount >= 3)

        // Subject 3: Organic Chemistry SN1 vs SN2 (Arabic) — passes directly with comparison table & mechanisms
        val orgChemValidation = DocumentSummaryQualityValidator.validate(
            markdown = SAMPLE_ORGCHEM_AR_EXAM_SUMMARY,
            language = AppLanguage.AR,
            coveredPages = listOf(1, 2, 3, 4, 5, 6)
        )
        assertTrue("Organic Chemistry Arabic exam summary must pass validation (score=${orgChemValidation.score})", orgChemValidation.isAcceptable)
        assertTrue(orgChemValidation.priorityMarkerCount >= 5)
        assertTrue(orgChemValidation.hasExamQuestionsWithAnswers)
    }

    @Test
    fun longDocumentRunsHierarchicalWindowDistillationAcrossAllWindowsWithoutDroppingFinalPages() = runBlocking {
        val dao = InMemoryDocIntelligenceDao()
        val file = PdfFileEntity(
            id = "doc_long_26",
            subjectId = "sub_long",
            displayName = "Pharmacology_Full.pdf",
            localPath = "/tmp/pharm.pdf",
            pageCount = 26,
            fileSizeBytes = 90_000L,
            sortOrder = 0,
            contentHash = "hash_long_26"
        )
        val pages = (1..26).map { p ->
            PdfPageEntity(
                id = p.toLong(),
                pdfFileId = "doc_long_26",
                subjectId = "sub_long",
                fileName = "Pharmacology_Full.pdf",
                pageNumber = p,
                extractedText = "Page $p pharmacology content: DrugClass_$p acts on Receptor_$p with half-life ${p * 2} hours and therapeutic index ${p + 1}. " +
                    "Key clinical distinction and mechanism details for page $p."
            )
        }
        dao.seedStructure(file, pages)
        val distilledRanges = mutableListOf<String>()
        var capturedMasterMaterial = ""
        val aiClient = object : DocumentSummaryAiClient {
            override suspend fun distillDocumentSummaryWindow(documentName: String, windowIndex: Int, totalWindows: Int, pageRangeLabel: String, windowContent: String, language: AppLanguage, userSelectedModel: GeminiModelOption, auditContext: AiCallAuditContext): String {
                distilledRanges += pageRangeLabel
                return "Distilled exam facts for $pageRangeLabel including critical receptor data."
            }
            override suspend fun generateComprehensiveDocumentSummary(documentName: String, totalPages: Int, structuralSignals: DocumentStructuralSignals, knowledgeMapBlueprint: String, documentSourceMaterial: String, language: AppLanguage, userSelectedModel: GeminiModelOption, regenerationReason: String, auditContext: AiCallAuditContext): String {
                capturedMasterMaterial = documentSourceMaterial
                return SAMPLE_NEURO_EN_EXAM_SUMMARY
            }
            override suspend fun repairDocumentSummaryDraft(documentName: String, totalPages: Int, draftMarkdown: String, qualityReport: DocumentSummaryQualityReport, structuralSignals: DocumentStructuralSignals, documentSourceMaterial: String, language: AppLanguage, userSelectedModel: GeminiModelOption, auditContext: AiCallAuditContext): String = SAMPLE_NEURO_EN_EXAM_SUMMARY
            override suspend fun updateDocumentSummaryIncrementally(documentName: String, existingSummaryMarkdown: String, affectedPages: List<Int>, affectedPagesContent: String, affectedTopicsContext: String, language: AppLanguage, userSelectedModel: GeminiModelOption, auditContext: AiCallAuditContext): String = existingSummaryMarkdown
        }
        val dummyAiService = StudyAiService(customApiKeyProvider = { "" }, isOnlineProvider = { false })
        val engine = DocumentSummaryEngine(dao, DocumentIntelligenceEngine(dao, dummyAiService), aiClient)

        val result = engine.generateOrRefreshDocumentSummary(
            pdfFile = file,
            pages = pages,
            language = AppLanguage.EN,
            userSelectedModel = GeminiModelOption.GEMINI_3_8_FLASH
        )

        assertTrue("26-page doc must trigger multi-window distillation (>= 3 windows)", distilledRanges.size >= 3)
        assertTrue("Final page 26 must be distilled", distilledRanges.last().contains("26"))
        assertTrue("Master synthesis material must preserve final window", capturedMasterMaterial.contains("26"))
        assertEquals(26, DocumentStructureExtractor.parseJsonIntList(result.sourcePageNumbersJson).size)
    }

    /** Minimal in-memory DocumentIntelligenceDao for pure JVM unit tests. */
    private class InMemoryDocIntelligenceDao : DocumentIntelligenceDao by createNoOpDaoProxy() {
        private val blocks = mutableListOf<DocumentBlockEntity>()
        private val chunks = mutableListOf<SemanticChunkEntity>()
        private val explanations = linkedMapOf<String, TopicExplanationEntity>()
        private val versions = mutableListOf<TopicExplanationVersionEntity>()
        private val coverages = linkedMapOf<String, DocumentCoverageEntity>()

        fun seedStructure(file: PdfFileEntity, pages: List<PdfPageEntity>) {
            pages.forEach { p ->
                blocks.add(
                    DocumentBlockEntity(
                        blockId = "blk_${file.id}_${p.pageNumber}",
                        subjectId = file.subjectId,
                        documentId = file.id,
                        fileName = file.displayName,
                        pageNumber = p.pageNumber,
                        sectionId = "sec_1",
                        readingOrder = 0,
                        blockType = DocumentBlockType.PARAGRAPH,
                        content = p.extractedText,
                        extractionStatus = BlockExtractionStatus.COMPLETED
                    )
                )
                chunks.add(
                    SemanticChunkEntity(
                        chunkId = "chk_${file.id}_${p.pageNumber}",
                        subjectId = file.subjectId,
                        documentId = file.id,
                        fileName = file.displayName,
                        sectionId = "sec_1",
                        sectionTitle = "Section 1",
                        chunkOrder = p.pageNumber - 1,
                        batchIndex = (p.pageNumber - 1) / 5,
                        pageNumbersCsv = p.pageNumber.toString(),
                        blockIdsJson = "[\"blk_${file.id}_${p.pageNumber}\"]",
                        content = p.extractedText,
                        normalizedText = p.extractedText.lowercase()
                    )
                )
            }
        }

        override suspend fun getBlocksForDocument(documentId: String): List<DocumentBlockEntity> =
            blocks.filter { it.documentId == documentId }

        override suspend fun getSemanticChunksForDocument(documentId: String): List<SemanticChunkEntity> =
            chunks.filter { it.documentId == documentId }

        override suspend fun getPageCheckpointsForDocument(documentId: String): List<PageProcessingCheckpointEntity> = emptyList()
        override suspend fun getKnowledgeMapForDocument(documentId: String): KnowledgeMapEntity? = null
        override suspend fun getTopicsForDocument(documentId: String): List<KnowledgeTopicEntity> = emptyList()
        override suspend fun getTopicsForMap(mapId: String): List<KnowledgeTopicEntity> = emptyList()

        override suspend fun deleteBlocksForDocument(documentId: String) {
            blocks.removeAll { it.documentId == documentId }
        }
        override suspend fun deleteSemanticChunksForDocument(documentId: String) {
            chunks.removeAll { it.documentId == documentId }
        }
        override suspend fun upsertBlocks(blocks: List<DocumentBlockEntity>) {
            this.blocks.addAll(blocks)
        }
        override suspend fun upsertSemanticChunks(chunks: List<SemanticChunkEntity>) {
            this.chunks.addAll(chunks)
        }
        override suspend fun upsertCoverage(coverage: DocumentCoverageEntity) {
            coverages[coverage.documentId] = coverage
        }
        override suspend fun replaceDocumentStructureAtomically(
            documentId: String,
            blocks: List<DocumentBlockEntity>,
            chunks: List<SemanticChunkEntity>,
            coverage: DocumentCoverageEntity
        ) {
            deleteBlocksForDocument(documentId)
            deleteSemanticChunksForDocument(documentId)
            upsertBlocks(blocks)
            upsertSemanticChunks(chunks)
            upsertCoverage(coverage)
        }
        override suspend fun getTopicExplanationById(explanationId: String): TopicExplanationEntity? = explanations[explanationId]
        override suspend fun getLatestExplanationForTopicInDocument(documentId: String, topicId: String, workflowType: String): TopicExplanationEntity? =
            explanations.values.firstOrNull { it.documentId == documentId && it.topicId == topicId && it.workflowType == workflowType }
        override suspend fun getVersionsForExplanation(explanationId: String): List<TopicExplanationVersionEntity> =
            versions.filter { it.explanationId == explanationId }
        override suspend fun getMaxVersionNumberForExplanation(explanationId: String): Int? =
            versions.filter { it.explanationId == explanationId }.maxOfOrNull { it.versionNumber }
        override suspend fun getVersionCountForExplanation(explanationId: String): Int =
            versions.count { it.explanationId == explanationId }
        override suspend fun upsertExplanationVersion(version: TopicExplanationVersionEntity) {
            versions.removeAll { it.versionId == version.versionId }
            versions.add(version)
        }
        override suspend fun upsertTopicExplanation(explanation: TopicExplanationEntity) {
            explanations[explanation.explanationId] = explanation
        }
        override suspend fun saveExplanationWithVersionAtomically(
            explanation: TopicExplanationEntity,
            version: TopicExplanationVersionEntity
        ) {
            upsertExplanationVersion(version)
            upsertTopicExplanation(explanation)
        }
    }

    companion object {
        private fun createNoOpDaoProxy(): DocumentIntelligenceDao {
            return Proxy.newProxyInstance(
                DocumentIntelligenceDao::class.java.classLoader,
                arrayOf(DocumentIntelligenceDao::class.java)
            ) { _, method, _ ->
                when (method.returnType) {
                    Flow::class.java -> emptyFlow<Any>()
                    List::class.java -> emptyList<Any>()
                    Int::class.javaPrimitiveType, Int::class.java -> 0
                    else -> null
                }
            } as DocumentIntelligenceDao
        }

        private val SAMPLE_BIOCHEM_AR_EXAM_SUMMARY = """
            ## أولاً: خريطة المواضيع المهمة
            - 🔴 **التحلل السكري (Glycolysis)** [Biochemistry_Metabolism.pdf - صفحة 1] — المسار الأساسي المحوري لتكسير الجلوكوز وتنظيم إنزيم PFK-1.
            - 🔴 **تنظيم Hexokinase مقابل Glucokinase** [Biochemistry_Metabolism.pdf - صفحة 2] — موضع مقارنة متكرر في الامتحانات.
            - 🟡 **دورة كريبس (Krebs / TCA Cycle)** [Biochemistry_Metabolism.pdf - صفحة 3] — إنتاج النواقل المختزلة NADH و FADH2.
            - 🟢 **الفسفرة التأكسدية (Oxidative Phosphorylation)** [Biochemistry_Metabolism.pdf - صفحة 4] — الحصيلة النهائية للـ ATP.

            ## ثانياً: أهم الأفكار التي يجب فهمها
            - 🔴 **تثبيط PFK-1 كخطوة محدِّدة للسرعة (Rate-Limiting Step):** تحويل F6P إلى F1,6-BP يلتزم بالمسار السكري؛ لذلك ارتفاع ATP يثبطه بينما AMP ينشطه [Biochemistry_Metabolism.pdf - صفحة 1].
            - 🟡 **لماذا يختلف Glucokinase الكبدي عن Hexokinase:** ارتفاع Km في Glucokinase يسمح للكبد بالتقاط الجلوكوز الزائد بعد الوجبات فقط دون حرمان الدماغ عند الصيام [Biochemistry_Metabolism.pdf - صفحة 2].

            ## ثالثاً: معلومات مهمة للحفظ
            - 🔴 **موقع التحلل السكري:** السيتوسول (Cytosol) وحصيلته الصافية 2 ATP + 2 NADH + 2 Pyruvate [Biochemistry_Metabolism.pdf - صفحة 1].
            - 🔴 **الإنزيم المنظِّم الرئيسي في دورة كريبس:** Isocitrate Dehydrogenase، وحصيلة كل Acetyl-CoA هي 3 NADH + 1 FADH2 + 1 GTP [Biochemistry_Metabolism.pdf - صفحة 3].
            - 🟡 **الحصيلة الكلية للفسفرة التأكسدية:** 30–32 ATP لكل جزيء جلوكوز عبر ATP Synthase في الغشاء الداخلي للميتوكوندريا [Biochemistry_Metabolism.pdf - صفحة 4].

            ## رابعاً: المقارنات والفروقات
            | وجه المقارنة | Hexokinase | Glucokinase | الصفحة |
            |---|---|---|---|
            | الألفة (Km) | عالية (Km منخفض) | منخفضة (Km مرتفع) | [Biochemistry_Metabolism.pdf - صفحة 2] |
            | التثبيط بـ G6P | يُثبّط مباشرة بـ G6P | لا يُثبّط بـ G6P | [Biochemistry_Metabolism.pdf - صفحة 2] |
            | التحفيز بالأنسولين | غير محفّز مباشرة | يُحفّز بالأنسولين في الكبد | [Biochemistry_Metabolism.pdf - صفحة 2] |

            ## خامساً: الآليات والمراحل والتسلسلات
            1. 🔴 دخول الجلوكوز ← فسفرته بـ Hexokinase/Glucokinase إلى G6P [Biochemistry_Metabolism.pdf - صفحة 1].
            2. 🔴 الخطوة المحدِّدة بإنزيم PFK-1 ← انقسام إلى جزيئي Pyruvate [Biochemistry_Metabolism.pdf - صفحة 1].
            3. 🟡 أكسدة Acetyl-CoA في حشوة الميتوكوندريا عبر دورة TCA [Biochemistry_Metabolism.pdf - صفحة 3].
            4. 🟡 تدرج البروتونات عبر الغشاء الداخلي ← تشغيل ATP Synthase [Biochemistry_Metabolism.pdf - صفحة 4].

            ## سادساً: النقاط عالية الأهمية للامتحان
            > *ملاحظة: تصنيف الأولويات التالية مستنتج من بنية الملف وتكرار مفاهيمه الأساسية، وليس ادعاءً بمعرفة أسئلة الامتحان الفعلية.*
            - 🔴 **مرشح للمراجعة:** الفرق بين Hexokinase و Glucokinase بسبب قابليته المباشرة لسؤال مقارنة أو MCQ [Biochemistry_Metabolism.pdf - صفحة 2].
            - 🔴 **نقطة محتملة للسؤال:** الإنزيم المحدِّد للسرعة في Glycolysis (PFK-1) مقابل دورة كريبس (Isocitrate Dehydrogenase) [Biochemistry_Metabolism.pdf - صفحة 1] [Biochemistry_Metabolism.pdf - صفحة 3].

            ## سابعاً: أسئلة امتحانية محتملة
            1. **اختيار من متعدد:** أي إنزيم يمثل الخطوة المحدِّدة للسرعة في التحلل السكري؟ (A) Hexokinase (B) PFK-1 (C) Pyruvate kinase
               **الإجابة النموذجية:** (B) PFK-1 — المرجع: [Biochemistry_Metabolism.pdf - صفحة 1].
            2. **قارن:** ما الفرق الرئيسي بين Hexokinase و Glucokinase من حيث Km والتثبيط بـ G6P؟
               **الإجابة النموذجية:** Hexokinase له Km منخفض ويُثبّط بـ G6P، بينما Glucokinase له Km مرتفع ولا يُثبّط بـ G6P ويُحفّز بالأنسولين — المرجع: [Biochemistry_Metabolism.pdf - صفحة 2].
            3. **صح أو خطأ:** تحدث دورة كريبس في السيتوسول وتنتج 2 ATP فقط.
               **الإجابة النموذجية:** خطأ؛ تحدث في حشوة الميتوكوندريا وتنتج 3 NADH و1 FADH2 و1 GTP لكل Acetyl-CoA — المرجع: [Biochemistry_Metabolism.pdf - صفحة 3].

            ## ثامناً: مراجعة سريعة قبل الامتحان
            - 🔴 Glycolysis = سيتوسول | PFK-1 | صافي 2 ATP + 2 NADH [Biochemistry_Metabolism.pdf - صفحة 1].
            - 🔴 Glucokinase = كبد + Km عالٍ + أنسولين + لا يتثبط بـ G6P [Biochemistry_Metabolism.pdf - صفحة 2].
            - 🟡 TCA = ميتوكوندريا | Isocitrate DH | 3 NADH + 1 FADH2 + 1 GTP [Biochemistry_Metabolism.pdf - صفحة 3].
            - 🟢 ETC + ATP Synthase = 30–32 ATP [Biochemistry_Metabolism.pdf - صفحة 4].
        """.trimIndent()

        private val SAMPLE_NEURO_EN_EXAM_SUMMARY = """
            ## 1. Priority Topic Map
            - 🔴 **Action Potential Ion Channels** [Neuro_Ch2.pdf - p. 1] — Foundational mechanism driving all neural signaling.
            - 🔴 **Absolute vs Relative Refractory Periods** [Neuro_Ch2.pdf - p. 3] — Classic confusable distinction.
            - 🟡 **Saltatory Conduction & Myelination** [Neuro_Ch2.pdf - p. 4] — Determines conduction velocity.
            - 🟢 **Chemical vs Electrical Synapses** [Neuro_Ch2.pdf - p. 5] — Comparative synaptic properties.

            ## 2. Core Concepts to Understand
            - 🔴 **All-or-None Threshold (-55 mV):** Once depolarization crosses -55 mV, voltage-gated Na+ channels open in a positive-feedback loop driving membrane potential toward +30 mV [Neuro_Ch2.pdf - p. 1].
            - 🟡 **Why Myelination Accelerates Conduction:** Myelin increases membrane resistance and lowers capacitance so action potentials regenerate only at Nodes of Ranvier [Neuro_Ch2.pdf - p. 4].

            ## 3. High-Yield Facts to Memorize
            - 🔴 **Resting Membrane Potential:** -70 mV maintained by Na+/K+-ATPase (3 Na+ out, 2 K+ in) and K+ leak channels [Neuro_Ch2.pdf - p. 1].
            - 🔴 **Threshold Potential:** -55 mV; Peak depolarization: +30 mV [Neuro_Ch2.pdf - p. 2].
            - 🟡 **Neurotransmitter Vesicle Fusion:** Triggered by voltage-gated Ca2+ influx at the presynaptic terminal [Neuro_Ch2.pdf - p. 5].

            ## 4. Comparisons & Key Distinctions
            | Criterion | Absolute Refractory Period | Relative Refractory Period | Page |
            |---|---|---|---|
            | Na+ Channel State | Inactivated (closed gate) | Partially recovered | [Neuro_Ch2.pdf - p. 3] |
            | Can Fire New AP? | No, regardless of stimulus strength | Yes, only with suprathreshold stimulus | [Neuro_Ch2.pdf - p. 3] |

            ## 5. Mechanisms, Stages, Processes & Formulas
            1. 🔴 Stimulus depolarizes membrane from -70 mV to threshold -55 mV [Neuro_Ch2.pdf - p. 1].
            2. 🔴 Rapid Na+ influx causes depolarization spike to +30 mV [Neuro_Ch2.pdf - p. 2].
            3. 🔴 Na+ inactivation + delayed K+ efflux drives repolarization and hyperpolarization [Neuro_Ch2.pdf - p. 2].
            4. 🟡 Nernst Equation for equilibrium potential:
            $$ E_{ion} = \frac{61.5}{z} \log_{10}\left(\frac{[\text{ion}]_{out}}{[\text{ion}]_{in}}\right) $$ [Neuro_Ch2.pdf - p. 2]

            ## 6. High-Yield Exam Focus Points
            > *Note: Priorities below are inferred from document emphasis and conceptual dependencies, not guaranteed exam questions.*
            - 🔴 **Candidate Exam Point:** Exact ion channel gate states during absolute vs relative refractory periods [Neuro_Ch2.pdf - p. 3].
            - 🟡 **Candidate Exam Point:** Role of presynaptic Ca2+ influx in exocytosis [Neuro_Ch2.pdf - p. 5].

            ## 7. Potential Exam Questions (With Model Answers)
            1. **MCQ:** Which ion influx directly triggers synaptic vesicle fusion at the axon terminal? (A) Na+ (B) K+ (C) Ca2+ (D) Cl-
               **Model Answer:** (C) Ca2+ — Reference: [Neuro_Ch2.pdf - p. 5].
            2. **Compare:** Differentiate Absolute vs Relative Refractory Periods.
               **Model Answer:** During the absolute period voltage-gated Na+ channels are inactivated so no AP can fire; during the relative period a stronger-than-normal stimulus can trigger an AP — Reference: [Neuro_Ch2.pdf - p. 3].

            ## 8. Rapid Pre-Exam Review Sheet
            - 🔴 Rest = -70 mV | Threshold = -55 mV | Peak = +30 mV [Neuro_Ch2.pdf - p. 1].
            - 🔴 Na+/K+ pump = 3 Na+ out / 2 K+ in [Neuro_Ch2.pdf - p. 1].
            - 🟡 Nodes of Ranvier = saltatory conduction [Neuro_Ch2.pdf - p. 4].
            - 🟢 Presynaptic Ca2+ = exocytosis trigger [Neuro_Ch2.pdf - p. 5].
        """.trimIndent()

        private val SAMPLE_ORGCHEM_AR_EXAM_SUMMARY = """
            ## أولاً: خريطة المواضيع المهمة
            - 🔴 **آلية الاستبدال النيوكليوفيلي SN2** [OrgChem_Ch6.pdf - صفحة 1] — خطوة واحدة، انقلاب في التشكيل الفراغي.
            - 🔴 **آلية الاستبدال النيوكليوفيلي SN1** [OrgChem_Ch6.pdf - صفحة 3] — خطوتان، كربوكاتيون وسطي، مزيج راسيمي.
            - 🟡 **تأثير المذيبات القطبية البروتونية واللابروتونية** [OrgChem_Ch6.pdf - صفحة 5] — مفتاح التمييز في مسائل التنبؤ بالتفاعل.
            - 🟢 **جودة المجموعة المغادرة (Leaving Group)** [OrgChem_Ch6.pdf - صفحة 6] — القواعد الضعيفة أفضل مجموعات مغادرة.

            ## ثانياً: أهم الأفكار التي يجب فهمها
            - 🔴 **الإعاقة الفراغية (Steric Hindrance) في SN2:** هجوم النيوكليوفيل من الخلف (Backside Attack) يجعل الهاليدات الأولية أسرع بكثير من الثالثية التي تمنع التفاعل تماماً [OrgChem_Ch6.pdf - صفحة 2].
            - 🔴 **استقرار الكربوكاتيون (Carbocation Stability) في SN1:** الهاليدات الثالثية (3°) تُكوّن كربوكاتيوناً مستقراً بفعل فرط الاقتران، مما يسرّع الخطوة البطيئة [OrgChem_Ch6.pdf - صفحة 3].

            ## ثالثاً: معلومات مهمة للحفظ
            - 🔴 **ترتيب سرعة SN2:** ميثيل > 1° > 2° >> 3° (لا يحدث) [OrgChem_Ch6.pdf - صفحة 2].
            - 🔴 **ترتيب سرعة SN1:** 3° > 2° >> 1° (نادر) [OrgChem_Ch6.pdf - صفحة 3].
            - 🟡 **مذيبات SN2 (قطبية لابروتونية):** DMSO, Acetone, DMF [OrgChem_Ch6.pdf - صفحة 5].
            - 🟡 **مذيبات SN1 (قطبية بروتونية):** H2O, EtOH, MeOH [OrgChem_Ch6.pdf - صفحة 5].

            ## رابعاً: المقارنات والفروقات
            | وجه المقارنة | SN2 | SN1 | الصفحة |
            |---|---|---|---|
            | قانون السرعة | Rate = k[RX][Nu] | Rate = k[RX] | [OrgChem_Ch6.pdf - صفحة 1] [OrgChem_Ch6.pdf - صفحة 3] |
            | الناتج الفراغي | انقلاب كامل (Walden Inversion) | مزيج راسيمي (Racemization) | [OrgChem_Ch6.pdf - صفحة 2] [OrgChem_Ch6.pdf - صفحة 4] |
            | المذيب المفضل | قطبي لابروتوني (DMSO/Acetone) | قطبي بروتوني (H2O/EtOH) | [OrgChem_Ch6.pdf - صفحة 5] |

            ## خامساً: الآليات والمراحل والتسلسلات
            1. 🔴 **آلية SN2 (خطوة متزامنة):** هجوم خلفي للنيوكليوفيل القوي + مغادرة المجموعة المغادرة في حالة انتقالية واحدة [OrgChem_Ch6.pdf - صفحة 1].
            2. 🔴 **آلية SN1 (خطوتان):** الخطوة 1 البطيئة (تأين وتكوين كربوكاتيون مستوٍ) ← الخطوة 2 السريعة (هجوم النيوكليوفيل من الوجهين) [OrgChem_Ch6.pdf - صفحة 3].

            ## سادساً: النقاط عالية الأهمية للامتحان
            > *ملاحظة: الأهمية الامتحانية مستنتجة من هيكل الفصل والمقارنات المركزية فيه وليست ضماناً لأسئلة الامتحان.*
            - 🔴 **مرشح للمراجعة:** تحديد نوع الآلية (SN1 أم SN2) انطلاقاً من درجة الهاليد ونوع المذيب [OrgChem_Ch6.pdf - صفحة 5].
            - 🟡 **نقطة محتملة للسؤال:** سبب تكوّن مزيج راسيمي في SN1 مقابل انقلاب التشكيل في SN2 [OrgChem_Ch6.pdf - صفحة 4].

            ## سابعاً: أسئلة امتحانية محتملة
            1. **علّل:** لماذا لا يخضع هاليد الألكيل الثالثي لتفاعل SN2؟
               **الإجابة النموذجية:** بسبب الإعاقة الفراغية الشديدة التي تمنع الهجوم الخلفي للنيوكليوفيل — المرجع: [OrgChem_Ch6.pdf - صفحة 2].
            2. **اختيار من متعدد:** أي مذيب يسرّع تفاعل SN2؟ (A) الماء (B) الإيثانول (C) الأسيتون (Acetone)
               **الإجابة النموذجية:** (C) الأسيتون لأنه مذيب قطبي لابروتوني لا يحجب النيوكليوفيل بروابط هيدروجينية — المرجع: [OrgChem_Ch6.pdf - صفحة 5].

            ## ثامناً: مراجعة سريعة قبل الامتحان
            - 🔴 SN2 = خطوة 1 | 1° | انقلاب Walden | مذيب لابروتوني (DMSO/Acetone) [OrgChem_Ch6.pdf - صفحة 1] [OrgChem_Ch6.pdf - صفحة 5].
            - 🔴 SN1 = خطوتان | 3° | كربوكاتيون + راسيمي | مذيب بروتوني (H2O/EtOH) [OrgChem_Ch6.pdf - صفحة 3] [OrgChem_Ch6.pdf - صفحة 5].
            - 🟢 أفضل مجموعة مغادرة: I- > Br- > Cl- >> F- [OrgChem_Ch6.pdf - صفحة 6].
        """.trimIndent()
    }
}
