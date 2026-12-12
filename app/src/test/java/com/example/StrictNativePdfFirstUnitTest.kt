package com.example

import android.content.Context
import android.graphics.Bitmap
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.AppLanguage
import com.example.data.ai.BaiduOcrMediaItem
import com.example.data.ai.BaiduOcrRawResponse
import com.example.data.ai.BaiduOcrTransport
import com.example.data.ai.GeminiModelOption
import com.example.data.ai.StudyAiService
import com.example.data.local.OcrResultCacheEntity
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.data.local.PdfStorageManager
import com.example.data.local.ProcessingPipelineVersion
import com.example.data.local.StudyLocalDatabase
import com.example.domain.intelligence.DocumentStructureExtractor
import com.example.domain.ocr.BaiduQuotaManager
import com.example.domain.ocr.GeminiOcrFallbackDelegate
import com.example.domain.ocr.InMemoryOcrQuotaPersistence
import com.example.domain.ocr.OcrEngineSource
import com.example.domain.ocr.PdfChunkSlicer
import com.example.domain.ocr.ScholarOcrManager
import com.example.domain.pdf.IngestionOcrAuditReport
import com.example.domain.pdf.NativePdfTextExtractor
import com.example.domain.pdf.PageExtractionQualityEvaluator
import com.example.domain.pdf.PageOcrDecision
import com.example.domain.pdf.PdfIngestionEngine
import com.example.domain.pdf.PdfPageRenderer
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/**
 * Automated verification of all 10 required tests for:
 * "ScholarAI — Strict Native PDF Text First, OCR Only When Necessary".
 *
 * Proves that readable embedded PDF pages (regardless of length, titles, Arabic,
 * equations, tables, or embedded images) consume ZERO Baidu OCR pages and ZERO Gemini OCR calls.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StrictNativePdfFirstUnitTest {

    private lateinit var context: Context
    private lateinit var db: StudyLocalDatabase
    private val tempFiles = mutableListOf<File>()

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(context)
        db = Room.inMemoryDatabaseBuilder(context, StudyLocalDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun teardown() {
        db.close()
        tempFiles.forEach { runCatching { it.delete() } }
        tempFiles.clear()
    }

    private fun createRealDigitalPdf(pageLines: List<List<String>>): File {
        val file = File.createTempFile("strict_native_test_", ".pdf")
        tempFiles.add(file)
        PDDocument().use { doc ->
            for (lines in pageLines) {
                val page = PDPage()
                doc.addPage(page)
                if (lines.isNotEmpty()) {
                    PDPageContentStream(doc, page).use { cs ->
                        cs.beginText()
                        cs.setFont(PDType1Font.HELVETICA, 12f)
                        cs.setLeading(16f)
                        cs.newLineAtOffset(50f, 720f)
                        lines.forEach { line ->
                            cs.showText(line)
                            cs.newLine()
                        }
                        cs.endText()
                    }
                }
            }
            doc.save(file)
        }
        return file
    }

    private fun buildCountingOcrManager(
        baiduCalls: AtomicInteger,
        geminiCalls: AtomicInteger,
        baiduResponseText: String = "Scanned page OCR text extracted cleanly by Baidu Unlimited-OCR 2."
    ): ScholarOcrManager {
        val quotaMgr = BaiduQuotaManager(
            persistence = InMemoryOcrQuotaPersistence(),
            configuredMonthlyLimitProvider = { 500 },
            isBaiduConfiguredProvider = { true }
        )
        val transport = object : BaiduOcrTransport {
            override suspend fun execute(
                mediaItems: List<BaiduOcrMediaItem>,
                totalPageCount: Int,
                requestId: String,
                readTimeoutMs: Int
            ): BaiduOcrRawResponse {
                baiduCalls.incrementAndGet()
                val perPage = (1..totalPageCount).joinToString("\n<PAGE>\n") { idx ->
                    "$baiduResponseText (chunk item $idx)"
                }
                return BaiduOcrRawResponse(contentText = perPage, modelUsed = "unlimited-ocr-2")
            }
        }
        val gemini = GeminiOcrFallbackDelegate { _, _, _, _, _, _, _ ->
            geminiCalls.incrementAndGet()
            "Gemini OCR fallback text" to false
        }
        val slicer = PdfChunkSlicer { _, pageNums, _ ->
            "SUBPDF:${pageNums.joinToString(",")}".toByteArray()
        }
        return ScholarOcrManager(
            quotaManager = quotaMgr,
            baiduTransport = transport,
            geminiDelegate = gemini,
            pdfChunkSlicer = slicer,
            baseRetryDelayMs = 1L
        )
    }

    // -------------------------------------------------------------------------
    // Test 1: A normal digital PDF page skips OCR (0 Baidu, 0 Gemini)
    // -------------------------------------------------------------------------
    @Test
    fun test01_normalDigitalPdfPageSkipsOcrCompletely() = runBlocking {
        val pdfFile = createRealDigitalPdf(
            listOf(
                listOf(
                    "Renal Physiology Lecture 1",
                    "The nephron is the functional unit of the kidney responsible for filtration,",
                    "reabsorption, and secretion across the glomerulus and tubular segments."
                )
            )
        )
        val drafts = NativePdfTextExtractor().extractPages(pdfFile, pageCount = 1)
        assertEquals(1, drafts.size)
        val draft = drafts.first()
        assertFalse("Normal digital PDF page must skip OCR", draft.needsVisionOcr)
        assertEquals(PageOcrDecision.CLEAN_NATIVE, draft.qualityReport?.decision)
        assertTrue(draft.qualityReport?.nativeExtractionSuccess == true)
        assertTrue(draft.qualityReport?.nativeTextReadable == true)

        // Verify pending-page OCR wave consumes 0 Baidu and 0 Gemini calls
        val baiduCalls = AtomicInteger(0)
        val geminiCalls = AtomicInteger(0)
        val ocrManager = buildCountingOcrManager(baiduCalls, geminiCalls)
        val engine = PdfIngestionEngine(
            storageManager = PdfStorageManager(context),
            localDao = db.studyLocalDao(),
            pageRenderer = PdfPageRenderer(),
            textExtractor = NativePdfTextExtractor(),
            aiService = StudyAiService(),
            docIntelligenceDao = db.documentIntelligenceDao(),
            ocrManager = ocrManager
        )
        val fileEntity = PdfFileEntity(
            id = "pdf_normal_1",
            subjectId = "subj_1",
            displayName = "Renal.pdf",
            localPath = pdfFile.absolutePath,
            pageCount = 1,
            fileSizeBytes = pdfFile.length(),
            sortOrder = 0,
            status = "READY",
            docFormat = "PDF",
            contentHash = "hash_normal_1"
        )
        db.studyLocalDao().upsertPdfFile(fileEntity)
        db.studyLocalDao().insertPages(
            listOf(
                PdfPageEntity(
                    subjectId = "subj_1",
                    pdfFileId = fileEntity.id,
                    fileName = fileEntity.displayName,
                    pageNumber = 1,
                    extractedText = draft.text,
                    headings = draft.headings,
                    hasDiagramOrImage = false,
                    ocrProcessed = false
                )
            )
        )

        val wave = engine.runVisionOcrForDocumentPendingPages(
            pdfFile = fileEntity,
            language = AppLanguage.EN
        )
        assertEquals(0, wave.processedPages)
        assertEquals(0, baiduCalls.get())
        assertEquals(0, geminiCalls.get())
        assertEquals(0, ocrManager.quotaManager.currentSnapshot.baiduPagesProcessedThisMonth)
    }

    // -------------------------------------------------------------------------
    // Test 2: A short digital page containing a title skips OCR
    // -------------------------------------------------------------------------
    @Test
    fun test02_shortDigitalTitlePageSkipsOcr() = runBlocking {
        val pdfFile = createRealDigitalPdf(
            listOf(
                listOf("Chapter 3"),
                listOf("Part II: Enzymes"),
                listOf("Summary")
            )
        )
        val drafts = NativePdfTextExtractor().extractPages(pdfFile, pageCount = 3)
        assertEquals(3, drafts.size)
        drafts.forEach { d ->
            assertTrue("Short title text must be preserved: p.${d.pageNumber}", d.text.isNotBlank())
            assertFalse("Short digital title page p.${d.pageNumber} MUST skip OCR", d.needsVisionOcr)
            assertEquals(PageOcrDecision.CLEAN_NATIVE, d.qualityReport?.decision)
        }
    }

    // -------------------------------------------------------------------------
    // Test 3: A readable Arabic PDF page skips OCR
    // -------------------------------------------------------------------------
    @Test
    fun test03_readableArabicPdfPageSkipsOcr() {
        val shortArabicTitle = PageExtractionQualityEvaluator.evaluateNativeExtraction(
            pageNumber = 1,
            extractedText = "المحاضرة الأولى: علم الأدوية",
            hasVisualGraphics = false,
            extractionMethod = "PDFBOX"
        )
        assertFalse("Short readable Arabic title must skip OCR", shortArabicTitle.requiresOcr)
        assertTrue(shortArabicTitle.nativeTextReadable)
        assertEquals(PageOcrDecision.CLEAN_NATIVE, shortArabicTitle.decision)

        val mixedArabicParagraph = PageExtractionQualityEvaluator.evaluateNativeExtraction(
            pageNumber = 2,
            extractedText = "تعمل الميتوكوندريا (Mitochondria) على إنتاج جزيئات ATP عبر الفسفرة التأكسدية.",
            hasVisualGraphics = false,
            extractionMethod = "PDFBOX"
        )
        assertFalse("Readable mixed Arabic+English page must skip OCR", mixedArabicParagraph.requiresOcr)
        assertTrue(mixedArabicParagraph.nativeTextReadable)
        assertEquals(PageOcrDecision.CLEAN_NATIVE, mixedArabicParagraph.decision)
    }

    // -------------------------------------------------------------------------
    // Test 4: A readable page containing chemical & mathematical equations skips OCR
    // -------------------------------------------------------------------------
    @Test
    fun test04_readableEquationsPageSkipsOcr() {
        val equationsText = """
            2H₂ + O₂ → 2H₂O
            ΔG° = -RT ln(Keq)
            pH = pKa + log([A⁻]/[HA])
            Na⁺/K⁺-ATPase: 3Na⁺ + ATP → 2K⁺ + ADP + Pi
            α, β, γ, μ, Ω, λ = 589 nm
        """.trimIndent()

        val report = PageExtractionQualityEvaluator.evaluateNativeExtraction(
            pageNumber = 4,
            extractedText = equationsText,
            hasVisualGraphics = false,
            extractionMethod = "PDFBOX"
        )
        assertTrue("Equation signals must be recognized", report.hasEquationSignals)
        assertTrue("Readable equations must be marked nativeTextReadable", report.nativeTextReadable)
        assertFalse("Readable scientific equations page MUST skip OCR", report.requiresOcr)
        assertEquals(PageOcrDecision.CLEAN_NATIVE, report.decision)
    }

    // -------------------------------------------------------------------------
    // Test 5: A readable page containing an extractable table skips OCR
    // -------------------------------------------------------------------------
    @Test
    fun test05_readableExtractableTablePageSkipsOcr() {
        val tableText = """
            | Drug | Dose | Route | t1/2 |
            | --- | --- | --- | --- |
            | Aspirin | 81 mg | PO | 20 min |
            | Heparin | 5000 U | IV | 1.5 h |
        """.trimIndent()

        val report = PageExtractionQualityEvaluator.evaluateNativeExtraction(
            pageNumber = 5,
            extractedText = tableText,
            hasVisualGraphics = false,
            extractionMethod = "PDFBOX"
        )
        assertTrue("Table signals must be recognized", report.hasTableSignals)
        assertTrue("Readable table must be marked nativeTextReadable", report.nativeTextReadable)
        assertFalse("Readable extractable table page MUST skip OCR", report.requiresOcr)
        assertEquals(PageOcrDecision.CLEAN_NATIVE, report.decision)
    }

    // -------------------------------------------------------------------------
    // Test 6: A scanned page with no embedded text uses Baidu OCR (0 Gemini)
    // -------------------------------------------------------------------------
    @Test
    fun test06_scannedPageWithNoEmbeddedTextUsesBaiduOcr() = runBlocking {
        // Real blank/image-only PDF page with 0 embedded text
        val scannedPdf = createRealDigitalPdf(listOf(emptyList()))
        val drafts = NativePdfTextExtractor().extractPages(scannedPdf, pageCount = 1)
        assertEquals(1, drafts.size)
        assertTrue("Scanned page with empty text must require OCR", drafts.first().needsVisionOcr)
        assertTrue(drafts.first().qualityReport?.isScannedOrImageOnly == true)

        val baiduCalls = AtomicInteger(0)
        val geminiCalls = AtomicInteger(0)
        val ocrManager = buildCountingOcrManager(
            baiduCalls = baiduCalls,
            geminiCalls = geminiCalls,
            baiduResponseText = "Baidu OCR extracted text: Nephron Glomerular Filtration Rate GFR = 125 mL/min"
        )
        val engine = PdfIngestionEngine(
            storageManager = PdfStorageManager(context),
            localDao = db.studyLocalDao(),
            pageRenderer = PdfPageRenderer(),
            textExtractor = NativePdfTextExtractor(),
            aiService = StudyAiService(),
            docIntelligenceDao = db.documentIntelligenceDao(),
            ocrManager = ocrManager
        )
        val fileEntity = PdfFileEntity(
            id = "pdf_scanned_6",
            subjectId = "subj_6",
            displayName = "ScannedNotes.pdf",
            localPath = scannedPdf.absolutePath,
            pageCount = 1,
            fileSizeBytes = scannedPdf.length(),
            sortOrder = 0,
            status = "READY",
            docFormat = "PDF",
            contentHash = "hash_scanned_6"
        )
        db.studyLocalDao().upsertPdfFile(fileEntity)
        db.studyLocalDao().insertPages(
            listOf(
                PdfPageEntity(
                    subjectId = "subj_6",
                    pdfFileId = fileEntity.id,
                    fileName = fileEntity.displayName,
                    pageNumber = 1,
                    extractedText = "",
                    headings = "",
                    hasDiagramOrImage = true,
                    ocrProcessed = false
                )
            )
        )

        val wave = engine.runVisionOcrForDocumentPendingPages(
            pdfFile = fileEntity,
            language = AppLanguage.EN
        )
        assertEquals(1, wave.processedPages)
        assertEquals("Scanned page must use Baidu OCR", 1, baiduCalls.get())
        assertEquals("Gemini must NOT be called when Baidu succeeds", 0, geminiCalls.get())
        val updatedPage = db.studyLocalDao().getPage(fileEntity.id, 1)
        assertTrue(updatedPage?.ocrProcessed == true)
        assertTrue(updatedPage?.extractedText?.contains("Glomerular Filtration Rate") == true)
    }

    // -------------------------------------------------------------------------
    // Test 7: A page with corrupted or unreadable extracted text is eligible for OCR
    // -------------------------------------------------------------------------
    @Test
    fun test07_corruptedOrUnreadableExtractedTextIsEligibleForOcr() {
        // Case A: Unicode replacement glyphs (U+FFFD) present in raw PDFBox stream before cleaning
        val withReplacement = PageExtractionQualityEvaluator.evaluateNativeExtraction(
            pageNumber = 1,
            extractedText = "Some text",
            hasVisualGraphics = false,
            extractionMethod = "PDFBOX",
            rawExtractedText = "Some \uFFFD\uFFFD\uFFFD\uFFFD text \uFFFD\uFFFD"
        )
        assertTrue("U+FFFD corruption must make page eligible for OCR", withReplacement.requiresOcr)
        assertTrue(withReplacement.unicodeCorruptionIndicators.isNotEmpty())

        // Case B: Private Use Area CID font glyph leak
        val withPua = PageExtractionQualityEvaluator.evaluateNativeExtraction(
            pageNumber = 2,
            extractedText = "Header",
            hasVisualGraphics = false,
            extractionMethod = "PDFBOX",
            rawExtractedText = "\uE001\uE002\uE003\uE004\uE005\uE006\uE007\uE008 Header"
        )
        assertTrue("PUA CID glyph leak must make page eligible for OCR", withPua.requiresOcr)
        assertTrue(withPua.unicodeCorruptionIndicators.isNotEmpty())

        // Case C: Disconnected single-character CID gibberish
        val gibberish = PageExtractionQualityEvaluator.evaluateNativeExtraction(
            pageNumber = 3,
            extractedText = "A 1 B 2 C 3 D 4 E 5 F 6 G 7 H 8 I 9 J 0 K 1 L 2",
            hasVisualGraphics = false,
            extractionMethod = "PDFBOX"
        )
        assertTrue("Disconnected glyph gibberish must make page eligible for OCR", gibberish.requiresOcr)

        // Case D: Broken Arabic UTF-8-as-Latin-1 mojibake
        val mojibake = PageExtractionQualityEvaluator.evaluateNativeExtraction(
            pageNumber = 4,
            extractedText = "Ø§Ù„Ù…Ø­Ø§Ø¶Ø±Ø© Ø§Ù„Ø£ÙˆÙ„Ù‰ Ø¹Ù„Ù…",
            hasVisualGraphics = false,
            extractionMethod = "PDFBOX"
        )
        assertTrue("Arabic mojibake encoding corruption must make page eligible for OCR", mojibake.requiresOcr)
    }

    // -------------------------------------------------------------------------
    // Test 8: A page with readable text AND an embedded image does NOT automatically receive full-page OCR
    // -------------------------------------------------------------------------
    @Test
    fun test08_readableTextWithEmbeddedImageSkipsFullPageOcrAndSeparatesVisualAnalysis() = runBlocking {
        val textWithFigure = "Figure 2.1: Cardiac conduction system from SA node to Purkinje fibers."
        val report = PageExtractionQualityEvaluator.evaluateNativeExtraction(
            pageNumber = 8,
            extractedText = textWithFigure,
            hasVisualGraphics = true,
            extractionMethod = "PDFBOX"
        )

        assertTrue("Native text must be classified as readable", report.nativeTextReadable)
        assertFalse("Readable text + embedded image MUST NOT trigger full-page OCR", report.requiresOcr)
        assertTrue("Separate visual-analysis flag must be true for embedded diagram", report.requiresVisualAnalysis)
        assertEquals(PageOcrDecision.NEEDS_VISUAL_SUPPLEMENT, report.decision)

        // Verify direct call to runVisionOcrForSinglePage (non-forced) also respects strict quota protection!
        val pdfFile = createRealDigitalPdf(listOf(listOf(textWithFigure)))
        val baiduCalls = AtomicInteger(0)
        val geminiCalls = AtomicInteger(0)
        val ocrManager = buildCountingOcrManager(baiduCalls, geminiCalls)
        val engine = PdfIngestionEngine(
            storageManager = PdfStorageManager(context),
            localDao = db.studyLocalDao(),
            pageRenderer = PdfPageRenderer(),
            textExtractor = NativePdfTextExtractor(),
            aiService = StudyAiService(),
            docIntelligenceDao = db.documentIntelligenceDao(),
            ocrManager = ocrManager
        )
        val fileEntity = PdfFileEntity(
            id = "pdf_img_text_8",
            subjectId = "subj_8",
            displayName = "CardiacDiagram.pdf",
            localPath = pdfFile.absolutePath,
            pageCount = 1,
            fileSizeBytes = pdfFile.length(),
            sortOrder = 0,
            status = "READY",
            docFormat = "PDF",
            contentHash = "hash_img_text_8"
        )
        db.studyLocalDao().upsertPdfFile(fileEntity)
        db.studyLocalDao().insertPages(
            listOf(
                PdfPageEntity(
                    subjectId = "subj_8",
                    pdfFileId = fileEntity.id,
                    fileName = fileEntity.displayName,
                    pageNumber = 1,
                    extractedText = textWithFigure,
                    headings = "Figure 2.1",
                    hasDiagramOrImage = true,
                    ocrProcessed = false
                )
            )
        )

        val returned = engine.runVisionOcrForSinglePage(
            pdfFile = fileEntity,
            pageNumber = 1,
            language = AppLanguage.EN,
            bypassCache = false,
            forceEngine = null
        )
        assertEquals(textWithFigure, returned)
        assertEquals("0 Baidu calls for readable text + diagram page", 0, baiduCalls.get())
        assertEquals("0 Gemini calls for readable text + diagram page", 0, geminiCalls.get())
    }

    // -------------------------------------------------------------------------
    // Test 9: Initial ingestion and pending-page pipeline produce the EXACT SAME OCR decision
    // -------------------------------------------------------------------------
    @Test
    fun test09_initialIngestionAndPendingPagePipelineProduceIdenticalOcrDecision() {
        val sampleCases = listOf(
            Triple("Normal paragraph about synaptic transmission across the neuromuscular junction.", false, false),
            Triple("Chapter 1: Overview", false, false),
            Triple("المحاضرة الثانية: الفيزيولوجيا العصبية", false, false),
            Triple("2H₂ + O₂ → 2H₂O\nΔG° = -RT ln(Keq)", false, false),
            Triple("| Ion | ICF | ECF |\n|---|---|---|\n| Na+ | 12 | 145 |", false, false),
            Triple("Figure 4: Nephron anatomy with Bowman capsule and proximal tubule.", true, false),
            Triple("", true, true),
            Triple("A 1 B 2 C 3 D 4 E 5 F 6 G 7 H 8 I 9 J 0", false, true),
            Triple("Page 12 / 40", true, true)
        )

        sampleCases.forEachIndexed { idx, (text, hasImage, expectedNeedsOcr) ->
            val pageNum = idx + 1
            // Initial ingestion path decision (`draft.needsVisionOcr`)
            val ingestionDecision = PageExtractionQualityEvaluator.evaluateNativeExtraction(
                pageNumber = pageNum,
                extractedText = text,
                hasVisualGraphics = hasImage,
                extractionMethod = "PDFBOX",
                rawExtractedText = text
            ).requiresOcr

            // Pending-page / KB / Deep Explanation / Summary path (`DocumentStructureExtractor.pageNeedsVisionOcr`)
            val storedEntity = PdfPageEntity(
                subjectId = "s_parity",
                pdfFileId = "f_parity",
                fileName = "Parity.pdf",
                pageNumber = pageNum,
                extractedText = text,
                headings = "",
                hasDiagramOrImage = hasImage,
                ocrProcessed = false
            )
            val pendingDecision = DocumentStructureExtractor.pageNeedsVisionOcr(storedEntity)

            assertEquals("Case $pageNum expected OCR=$expectedNeedsOcr", expectedNeedsOcr, ingestionDecision)
            assertEquals(
                "Initial ingestion and pending-page pipeline MUST produce identical OCR decision for case $pageNum",
                ingestionDecision,
                pendingDecision
            )
        }
    }

    // -------------------------------------------------------------------------
    // Test 10: Reprocessing an unchanged page hits OCR cache and does NOT consume quota again
    // -------------------------------------------------------------------------
    @Test
    fun test10_reprocessingUnchangedPageUsesOcrCacheAndConsumesZeroAdditionalQuota() = runBlocking {
        val scannedPdf = createRealDigitalPdf(listOf(emptyList()))
        val baiduCalls = AtomicInteger(0)
        val geminiCalls = AtomicInteger(0)
        val ocrManager = buildCountingOcrManager(
            baiduCalls = baiduCalls,
            geminiCalls = geminiCalls,
            baiduResponseText = "First-pass Baidu OCR output for unchanged scanned slide."
        )
        val engine = PdfIngestionEngine(
            storageManager = PdfStorageManager(context),
            localDao = db.studyLocalDao(),
            pageRenderer = PdfPageRenderer(),
            textExtractor = NativePdfTextExtractor(),
            aiService = StudyAiService(),
            docIntelligenceDao = db.documentIntelligenceDao(),
            ocrManager = ocrManager
        )
        val fileEntity = PdfFileEntity(
            id = "pdf_cache_10",
            subjectId = "subj_10",
            displayName = "UnchangedScan.pdf",
            localPath = scannedPdf.absolutePath,
            pageCount = 1,
            fileSizeBytes = scannedPdf.length(),
            sortOrder = 0,
            status = "READY",
            docFormat = "PDF",
            contentHash = "same_unchanged_sha256_hash"
        )
        db.studyLocalDao().upsertPdfFile(fileEntity)
        db.studyLocalDao().insertPages(
            listOf(
                PdfPageEntity(
                    subjectId = "subj_10",
                    pdfFileId = fileEntity.id,
                    fileName = fileEntity.displayName,
                    pageNumber = 1,
                    extractedText = "",
                    headings = "",
                    hasDiagramOrImage = true,
                    ocrProcessed = false
                )
            )
        )

        // Pass 1: Scanned page consumes 1 Baidu call and writes to OcrResultCacheEntity
        val firstWave = engine.runVisionOcrForDocumentPendingPages(fileEntity, AppLanguage.EN)
        assertEquals(1, firstWave.processedPages)
        assertEquals(1, baiduCalls.get())
        assertEquals(1, ocrManager.quotaManager.currentSnapshot.baiduPagesProcessedThisMonth)

        // Simulate reprocessing/recovery of the SAME unchanged document (page text cleared, same contentHash)
        val existingPage = db.studyLocalDao().getPage(fileEntity.id, 1)!!
        db.studyLocalDao().insertPages(listOf(existingPage.copy(extractedText = "", ocrProcessed = false)))

        // Pass 2: Must hit OcrResultCacheEntity and consume ZERO additional Baidu/Gemini quota!
        val secondWave = engine.runVisionOcrForDocumentPendingPages(fileEntity, AppLanguage.EN)
        assertEquals(1, secondWave.processedPages)
        assertEquals("Reprocessing unchanged page MUST NOT call Baidu again", 1, baiduCalls.get())
        assertEquals("Reprocessing unchanged page MUST NOT call Gemini", 0, geminiCalls.get())
        assertEquals(
            "Baidu monthly quota count must remain unchanged at 1",
            1,
            ocrManager.quotaManager.currentSnapshot.baiduPagesProcessedThisMonth
        )
        val restored = db.studyLocalDao().getPage(fileEntity.id, 1)
        assertTrue(restored?.extractedText?.contains("First-pass Baidu OCR output") == true)

        // Verify IngestionOcrAuditReport summary formatting
        val audit = IngestionOcrAuditReport(
            totalPdfPages = 10,
            nativeExtractedPages = 8,
            baiduOcrPages = 1,
            geminiOcrPages = 0,
            cacheHitOcrPages = 1,
            skippedNativeSufficientPages = 8,
            visualAnalysisNeededPages = 2,
            extractionFailurePages = 0
        )
        val summaryEn = audit.formatConciseSummary(isArabic = false)
        assertTrue(summaryEn.contains("Native 8"))
        assertTrue(summaryEn.contains("OCR Skipped 8"))
        assertTrue(summaryEn.contains("Baidu OCR 1"))
        assertTrue(summaryEn.contains("Visual Analysis 2"))
    }
}
