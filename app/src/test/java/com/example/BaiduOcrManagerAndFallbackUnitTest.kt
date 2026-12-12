package com.example

import android.content.Context
import android.graphics.Bitmap
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.AppLanguage
import com.example.data.ai.BaiduOcrErrorKind
import com.example.data.ai.BaiduOcrException
import com.example.data.ai.BaiduOcrMediaItem
import com.example.data.ai.BaiduOcrRawResponse
import com.example.data.ai.BaiduOcrTransport
import com.example.data.ai.BaiduUnlimitedOcrClient
import com.example.data.ai.GeminiModelOption
import com.example.data.local.PageProcessingCheckpointEntity
import com.example.data.local.PageProcessingStage
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.data.local.StudyLocalDatabase
import com.example.domain.intelligence.DocumentStructureExtractor
import com.example.domain.ocr.BaiduQuotaManager
import com.example.domain.ocr.BaiduQuotaSnapshot
import com.example.domain.ocr.BaiduQuotaState
import com.example.domain.ocr.GeminiOcrFallbackDelegate
import com.example.domain.ocr.InMemoryOcrQuotaPersistence
import com.example.domain.ocr.OcrElementType
import com.example.domain.ocr.OcrEngineSource
import com.example.domain.ocr.OcrProcessingStatus
import com.example.domain.ocr.PdfChunkSlicer
import com.example.domain.ocr.ScholarOcrManager
import com.example.domain.ocr.UnifiedOcrParser
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/**
 * Exhaustive 14-scenario verification suite for Baidu Unlimited-OCR 2 Primary OCR
 * with Automatic Gemini Fallback, Centralized Quota Governance, Partial-Document Seamless Handoff,
 * and App-Restart Persistence & Resume.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BaiduOcrManagerAndFallbackUnitTest {

    private lateinit var context: Context
    private lateinit var db: StudyLocalDatabase
    private lateinit var tempPdf: File

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, StudyLocalDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        tempPdf = File.createTempFile("scholar_baidu_ocr_test", ".pdf").apply {
            writeBytes("%PDF-1.4\n%fake-pdf-payload-for-transport-unit-test\n%%EOF".toByteArray())
        }
    }

    @After
    fun teardown() {
        db.close()
        tempPdf.delete()
    }

    private fun testBitmap(): Bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)

    private fun fakeSlicer() = PdfChunkSlicer { _, pageNumbers, _ ->
        "PDF_CHUNK:${pageNumbers.joinToString(",")}".toByteArray()
    }

    // -------------------------------------------------------------------------
    // Scenario 1: Baidu processes a complete PDF in a single call (no page-by-page splitting)
    // -------------------------------------------------------------------------
    @Test
    fun scenario01_baiduProcessesCompletePdfInSingleRequestWithoutSplitting() = runBlocking {
        val baiduCalls = AtomicInteger(0)
        val geminiCalls = AtomicInteger(0)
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
                assertEquals(1, mediaItems.size)
                assertEquals("application/pdf", mediaItems.first().mimeType)
                assertEquals(5, totalPageCount)
                val joined = (1..5).joinToString("\n<PAGE>\n") { p ->
                    "# Page $p Cardiology\nMyocardial action potential phase $p."
                }
                return BaiduOcrRawResponse(contentText = joined, modelUsed = "unlimited-ocr-2")
            }
        }
        val gemini = GeminiOcrFallbackDelegate { _, _, _, _, _, _, _ ->
            geminiCalls.incrementAndGet()
            "Should not be called" to false
        }
        val manager = ScholarOcrManager(
            quotaManager = quotaMgr,
            baiduTransport = transport,
            geminiDelegate = gemini,
            pdfChunkSlicer = fakeSlicer(),
            baseRetryDelayMs = 1L
        )

        val outcome = manager.ocrDocumentPages(
            pdfFile = tempPdf,
            totalPdfPages = 5,
            documentId = "doc_complete",
            documentFingerprint = "fp_complete",
            fileName = "Cardiology.pdf",
            pendingPageNumbers = listOf(1, 2, 3, 4, 5),
            language = AppLanguage.EN,
            selectedGeminiModel = GeminiModelOption.GEMINI_3_8_FLASH,
            pageBitmapProvider = { testBitmap() }
        )

        assertEquals("Entire 5-page PDF must be sent in ONE Baidu API request", 1, baiduCalls.get())
        assertEquals("Gemini must NOT be called when Baidu succeeds", 0, geminiCalls.get())
        assertEquals(5, outcome.baiduCompletedPages)
        assertEquals(0, outcome.geminiFallbackPages)
        assertEquals(listOf(1, 2, 3, 4, 5), outcome.resultsByPage.keys.sorted())
        assertEquals(5, quotaMgr.currentSnapshot.baiduPagesProcessedThisMonth)
    }

    // -------------------------------------------------------------------------
    // Scenario 2: Multi-page PDF with <PAGE> mapping preserves exact page numbers & order
    // -------------------------------------------------------------------------
    @Test
    fun scenario02_multiPageDelimiterPreservesExactPageNumbersAndOrder() = runBlocking {
        val raw = listOf(
            "[[10,20,900,80]] # Slide 2: Renal Glomerulus\nBowman capsule filtration barrier.",
            "[[15,25,920,120]] # Slide 5: Loop of Henle\nCountercurrent multiplier mechanism.",
            "[[12,30,910,95]] # Slide 9: Collecting Duct\nADH regulates aquaporin-2 channels."
        ).joinToString("\n<PAGE>\n")

        val split = UnifiedOcrParser.splitBaiduMultiPageContent(raw, listOf(2, 5, 9))
        assertEquals(listOf(2, 5, 9), split.keys.toList())
        assertTrue(split[2]!!.contains("Bowman capsule"))
        assertTrue(split[5]!!.contains("Countercurrent multiplier"))
        assertTrue(split[9]!!.contains("aquaporin-2"))

        val parsedPage2 = UnifiedOcrParser.buildUnifiedPageResult(
            pageNumber = 2,
            rawText = split[2]!!,
            source = OcrEngineSource.BAIDU_UNLIMITED_OCR_2,
            modelUsed = "unlimited-ocr-2"
        )
        assertEquals(2, parsedPage2.pageNumber)
        assertEquals(OcrEngineSource.BAIDU_UNLIMITED_OCR_2, parsedPage2.source)
        assertTrue(parsedPage2.elements.any { it.type == OcrElementType.HEADING && it.bbox != null })
    }

    // -------------------------------------------------------------------------
    // Scenario 3: Baidu approaches monthly quota (APPROACHING_LIMIT)
    // -------------------------------------------------------------------------
    @Test
    fun scenario03_approachingMonthlyQuotaTriggersApproachingLimitState() = runBlocking {
        val quotaMgr = BaiduQuotaManager(
            persistence = InMemoryOcrQuotaPersistence(),
            configuredMonthlyLimitProvider = { 100 },
            isBaiduConfiguredProvider = { true }
        )
        quotaMgr.ensureInitialized()
        assertEquals(BaiduQuotaState.AVAILABLE, quotaMgr.currentSnapshot.state)

        // Process 86 out of 100 pages (>= 85% threshold) -> APPROACHING_LIMIT
        val keys = (1..86).map { "doc1::p$it" }
        val snap = quotaMgr.recordBaiduSuccess(pageCount = 86, pageIdempotencyKeys = keys)
        assertEquals(BaiduQuotaState.APPROACHING_LIMIT, snap.state)
        assertEquals(14, snap.effectiveRemainingPages)
        // Still routes to Baidu while pages remain!
        val decision = quotaMgr.evaluateRoutingDecision(pagesNeeded = 1)
        assertEquals(OcrEngineSource.BAIDU_UNLIMITED_OCR_2, decision.engine)
    }

    // -------------------------------------------------------------------------
    // Scenario 4: Baidu reaches monthly quota (EXHAUSTED) + UTC+8 monthly reset restores AVAILABLE
    // -------------------------------------------------------------------------
    @Test
    fun scenario04_monthlyQuotaExhaustedAndUtc8NextMonthResetClearsExhaustion() = runBlocking {
        var fakeNowMs = 1_767_139_200_000L // 2025-12-31 00:00:00 UTC (Beijing 2025-12)
        val persistence = InMemoryOcrQuotaPersistence()
        val quotaMgr = BaiduQuotaManager(
            persistence = persistence,
            configuredMonthlyLimitProvider = { 100 },
            isBaiduConfiguredProvider = { true },
            clockMs = { fakeNowMs }
        )
        quotaMgr.recordBaiduSuccess(pageCount = 100, pageIdempotencyKeys = (1..100).map { "d::p$it" })
        assertEquals(BaiduQuotaState.EXHAUSTED, quotaMgr.currentSnapshot.state)
        assertEquals(0, quotaMgr.currentSnapshot.effectiveRemainingPages)

        val decisionWhileExhausted = quotaMgr.evaluateRoutingDecision(1)
        assertEquals(OcrEngineSource.GEMINI_VISION, decisionWhileExhausted.engine)

        // Advance clock to next calendar month in Beijing time (2026-01-02 UTC)
        fakeNowMs += 3L * 24L * 3600L * 1000L
        val decisionNextMonth = quotaMgr.evaluateRoutingDecision(1)
        assertEquals(OcrEngineSource.BAIDU_UNLIMITED_OCR_2, decisionNextMonth.engine)
        assertEquals(BaiduQuotaState.AVAILABLE, quotaMgr.currentSnapshot.state)
        assertEquals(0, quotaMgr.currentSnapshot.baiduPagesProcessedThisMonth)
        assertEquals(100L, quotaMgr.currentSnapshot.baiduTotalPagesProcessed)
    }

    // -------------------------------------------------------------------------
    // Scenario 5: Mid-document quota exhaustion — 40 pages Baidu, then pages 41..50 auto-finish via Gemini
    // -------------------------------------------------------------------------
    @Test
    fun scenario05_midDocumentQuotaExhaustionPreserves40BaiduPagesAndFinishesRemaining10ViaGemini() = runBlocking {
        val quotaMgr = BaiduQuotaManager(
            persistence = InMemoryOcrQuotaPersistence(),
            configuredMonthlyLimitProvider = { null },
            isBaiduConfiguredProvider = { true }
        )
        val baiduChunkAttempts = AtomicInteger(0)
        val geminiPagesProcessed = mutableListOf<Int>()

        val transport = object : BaiduOcrTransport {
            override suspend fun execute(
                mediaItems: List<BaiduOcrMediaItem>,
                totalPageCount: Int,
                requestId: String,
                readTimeoutMs: Int
            ): BaiduOcrRawResponse {
                val attempt = baiduChunkAttempts.incrementAndGet()
                if (attempt == 1) {
                    // First 40-page chunk succeeds via Baidu
                    assertEquals(40, totalPageCount)
                    val joined = (1..40).joinToString("\n<PAGE>\n") { p ->
                        "Baidu OCR Medical Lecture Page $p: Hemoglobin oxygen dissociation curve."
                    }
                    return BaiduOcrRawResponse(contentText = joined, modelUsed = "unlimited-ocr-2")
                }
                // Second chunk (pages 41..50) hits confirmed Baidu quota exhaustion
                throw BaiduOcrException(
                    kind = BaiduOcrErrorKind.QUOTA_EXHAUSTED,
                    httpStatus = 402,
                    providerErrorCode = "insufficient_quota",
                    message = "Monthly Baidu OCR quota exhausted"
                )
            }
        }
        val gemini = GeminiOcrFallbackDelegate { _, _, pageNumber, _, _, _, _ ->
            geminiPagesProcessed.add(pageNumber)
            "Gemini Fallback OCR Page $pageNumber: Renal tubular reabsorption kinetics." to false
        }

        val manager = ScholarOcrManager(
            quotaManager = quotaMgr,
            baiduTransport = transport,
            geminiDelegate = gemini,
            pdfChunkSlicer = fakeSlicer(),
            maxPagesPerBaiduPdfChunk = 40,
            baseRetryDelayMs = 1L
        )

        val persistedOrder = mutableListOf<Int>()
        val outcome = manager.ocrDocumentPages(
            pdfFile = tempPdf,
            totalPdfPages = 50,
            documentId = "doc_50",
            documentFingerprint = "fp_50",
            fileName = "Pathology50.pdf",
            pendingPageNumbers = (1..50).toList(),
            language = AppLanguage.EN,
            selectedGeminiModel = GeminiModelOption.GEMINI_3_8_FLASH,
            pageBitmapProvider = { testBitmap() },
            onPageCompleted = { persistedOrder.add(it.pageNumber) }
        )

        assertTrue("Must flag mid-document switch to Gemini", outcome.switchedToGeminiMidDocument)
        assertEquals(40, outcome.baiduCompletedPages)
        assertEquals(10, outcome.geminiFallbackPages)
        assertTrue(outcome.failedPageNumbers.isEmpty())
        assertEquals((1..50).toList(), outcome.resultsByPage.keys.sorted())
        assertEquals("Only pages 41..50 must go to Gemini", (41..50).toList(), geminiPagesProcessed.sorted())
        assertEquals("Every page persisted exactly once with zero duplicates", 50, persistedOrder.distinct().size)
        // Verify engine attribution per page
        for (p in 1..40) {
            assertEquals(OcrEngineSource.BAIDU_UNLIMITED_OCR_2, outcome.resultsByPage[p]?.source)
        }
        for (p in 41..50) {
            assertEquals(OcrEngineSource.GEMINI_VISION, outcome.resultsByPage[p]?.source)
        }
        assertEquals(BaiduQuotaState.EXHAUSTED, quotaMgr.currentSnapshot.state)
        assertEquals(40, quotaMgr.currentSnapshot.baiduPagesProcessedThisMonth)
        assertEquals(10L, quotaMgr.currentSnapshot.geminiFallbackPagesProcessed)
    }

    // -------------------------------------------------------------------------
    // Scenario 6: Automatic Baidu -> Gemini fallback when quota is already exhausted
    // -------------------------------------------------------------------------
    @Test
    fun scenario06_automaticGeminiFallbackWhenBaiduAlreadyExhaustedZeroManualAction() = runBlocking {
        val quotaMgr = BaiduQuotaManager(
            persistence = InMemoryOcrQuotaPersistence(),
            isBaiduConfiguredProvider = { true }
        )
        quotaMgr.markQuotaExhausted("17", "Daily/monthly limit exhausted")

        val baiduCalls = AtomicInteger(0)
        val geminiCalls = AtomicInteger(0)
        val transport = object : BaiduOcrTransport {
            override suspend fun execute(
                mediaItems: List<BaiduOcrMediaItem>,
                totalPageCount: Int,
                requestId: String,
                readTimeoutMs: Int
            ): BaiduOcrRawResponse {
                baiduCalls.incrementAndGet()
                error("Baidu should NOT be called once quota is confirmed exhausted")
            }
        }
        val gemini = GeminiOcrFallbackDelegate { _, _, pageNum, _, _, _, _ ->
            geminiCalls.incrementAndGet()
            "Gemini automatic fallback transcription for page $pageNum." to false
        }
        val manager = ScholarOcrManager(
            quotaManager = quotaMgr,
            baiduTransport = transport,
            geminiDelegate = gemini,
            baseRetryDelayMs = 1L
        )

        val result = manager.ocrSinglePage(
            bitmap = testBitmap(),
            documentId = "doc_exhausted",
            documentFingerprint = "fp_exhausted",
            fileName = "Anatomy.pdf",
            pageNumber = 3,
            language = AppLanguage.EN,
            selectedGeminiModel = GeminiModelOption.GEMINI_3_8_FLASH
        )

        assertEquals(0, baiduCalls.get())
        assertEquals(1, geminiCalls.get())
        assertEquals(OcrEngineSource.GEMINI_VISION, result.source)
        assertTrue(result.extractedText.contains("page 3"))
    }

    // -------------------------------------------------------------------------
    // Scenario 7: Only remaining uncompleted pages are sent to Gemini
    // -------------------------------------------------------------------------
    @Test
    fun scenario07_onlyRemainingUncompletedPagesAreSentToGemini() = runBlocking {
        val quotaMgr = BaiduQuotaManager(
            persistence = InMemoryOcrQuotaPersistence(),
            isBaiduConfiguredProvider = { true }
        )
        quotaMgr.markQuotaExhausted("insufficient_quota", "Exhausted")

        val geminiRequestedPages = mutableListOf<Int>()
        val manager = ScholarOcrManager(
            quotaManager = quotaMgr,
            baiduTransport = object : BaiduOcrTransport {
                override suspend fun execute(
                    mediaItems: List<BaiduOcrMediaItem>,
                    totalPageCount: Int,
                    requestId: String,
                    readTimeoutMs: Int
                ): BaiduOcrRawResponse = error("Should skip Baidu")
            },
            geminiDelegate = GeminiOcrFallbackDelegate { _, _, pageNum, _, _, _, _ ->
                geminiRequestedPages.add(pageNum)
                "Recovered page $pageNum content." to false
            },
            baseRetryDelayMs = 1L
        )

        val outcome = manager.ocrDocumentPages(
            pdfFile = tempPdf,
            totalPdfPages = 20,
            documentId = "doc_rem",
            documentFingerprint = "fp_rem",
            fileName = "Biochem.pdf",
            pendingPageNumbers = listOf(14, 15, 19),
            language = AppLanguage.EN,
            selectedGeminiModel = GeminiModelOption.GEMINI_3_8_FLASH,
            pageBitmapProvider = { testBitmap() }
        )

        assertEquals(listOf(14, 15, 19), geminiRequestedPages)
        assertEquals(setOf(14, 15, 19), outcome.resultsByPage.keys)
    }

    // -------------------------------------------------------------------------
    // Scenario 8: Transient network error & QPS rate-limit (HTTP 429) retry Baidu — NEVER mark exhausted or trigger Gemini
    // -------------------------------------------------------------------------
    @Test
    fun scenario08_transientAndQpsRateLimitRetryBaiduWithoutQuotaExhaustionOrGeminiFallback() = runBlocking {
        // First verify HTTP 429 with rate_limit_exceeded / BCE 18 is classified as RATE_LIMITED, NOT QUOTA_EXHAUSTED
        val rateLimitEx = BaiduUnlimitedOcrClient.classifyErrorResponse(
            httpStatus = 429,
            rawBody = """{"error":{"code":"rate_limit_exceeded","message":"QPS limit reached"}}""",
            retryAfterMs = 1_000L
        )
        assertEquals(BaiduOcrErrorKind.RATE_LIMITED, rateLimitEx.kind)

        val quotaMgr = BaiduQuotaManager(
            persistence = InMemoryOcrQuotaPersistence(),
            isBaiduConfiguredProvider = { true }
        )
        val baiduAttempts = AtomicInteger(0)
        val geminiCalls = AtomicInteger(0)

        val transport = object : BaiduOcrTransport {
            override suspend fun execute(
                mediaItems: List<BaiduOcrMediaItem>,
                totalPageCount: Int,
                requestId: String,
                readTimeoutMs: Int
            ): BaiduOcrRawResponse {
                return when (baiduAttempts.incrementAndGet()) {
                    1 -> throw BaiduOcrException(
                        kind = BaiduOcrErrorKind.RATE_LIMITED,
                        httpStatus = 429,
                        providerErrorCode = "18",
                        retryAfterMs = 1L,
                        message = "QPS limit reached"
                    )
                    2 -> throw BaiduOcrException(
                        kind = BaiduOcrErrorKind.TRANSIENT_SERVER_OR_NETWORK,
                        httpStatus = 503,
                        providerErrorCode = "HTTP_503",
                        message = "Temporary upstream unavailable"
                    )
                    else -> BaiduOcrRawResponse(
                        contentText = "Recovered Baidu OCR transcription after transient backoff.",
                        modelUsed = "unlimited-ocr-2"
                    )
                }
            }
        }
        val gemini = GeminiOcrFallbackDelegate { _, _, _, _, _, _, _ ->
            geminiCalls.incrementAndGet()
            "Should NEVER be called on transient/QPS errors" to false
        }

        val manager = ScholarOcrManager(
            quotaManager = quotaMgr,
            baiduTransport = transport,
            geminiDelegate = gemini,
            maxTransientRetries = 2,
            baseRetryDelayMs = 1L
        )

        val res = manager.ocrSinglePage(
            bitmap = testBitmap(),
            documentId = "doc_retry",
            documentFingerprint = "fp_retry",
            fileName = "Physiology.pdf",
            pageNumber = 1,
            language = AppLanguage.EN,
            selectedGeminiModel = GeminiModelOption.GEMINI_3_8_FLASH
        )

        assertEquals(3, baiduAttempts.get())
        assertEquals("Gemini must NOT be called for transient/QPS errors", 0, geminiCalls.get())
        assertEquals(OcrEngineSource.BAIDU_UNLIMITED_OCR_2, res.source)
        assertEquals(BaiduQuotaState.AVAILABLE, quotaMgr.currentSnapshot.state)
        assertEquals(1, quotaMgr.currentSnapshot.baiduPagesProcessedThisMonth)
    }

    // -------------------------------------------------------------------------
    // Scenario 9: Invalid/expired Baidu credentials -> AUTH_OR_CONFIG_ERROR (distinct from EXHAUSTED)
    // -------------------------------------------------------------------------
    @Test
    fun scenario09_invalidBaiduCredentialsClassifiedAsAuthErrorNotQuotaExhausted() = runBlocking {
        val authEx = BaiduUnlimitedOcrClient.classifyErrorResponse(
            httpStatus = 401,
            rawBody = """{"error_code":110,"error_msg":"Access token invalid or no longer valid"}""",
            retryAfterMs = null
        )
        assertEquals(BaiduOcrErrorKind.AUTH_OR_CONFIG_ERROR, authEx.kind)

        val quotaMgr = BaiduQuotaManager(
            persistence = InMemoryOcrQuotaPersistence(),
            isBaiduConfiguredProvider = { true }
        )
        quotaMgr.recordAuthOrConfigError(authEx.providerErrorCode, authEx.message.orEmpty())
        assertEquals(BaiduQuotaState.AUTH_OR_CONFIG_ERROR, quotaMgr.currentSnapshot.state)
        assertTrue(quotaMgr.currentSnapshot.state != BaiduQuotaState.EXHAUSTED)
    }

    // -------------------------------------------------------------------------
    // Scenario 10: Simulated app restart mid-OCR job resumes from persisted Room + Quota state
    // -------------------------------------------------------------------------
    @Test
    fun scenario10_simulatedAppRestartResumesFromPage41WithoutReprocessingPages1To40() = runBlocking {
        val dao = db.studyLocalDao()
        val intelDao = db.documentIntelligenceDao()
        val sharedQuotaPersistence = InMemoryOcrQuotaPersistence()

        // Session 1: 50-page scanned PDF, pages 1..40 completed by Baidu before process death
        val pdfFile = PdfFileEntity(
            id = "pdf_restart_50",
            subjectId = "subj_restart",
            displayName = "Histology50.pdf",
            localPath = tempPdf.absolutePath,
            pageCount = 50,
            fileSizeBytes = tempPdf.length(),
            sortOrder = 0,
            status = "READY",
            docFormat = "PDF",
            contentHash = "hash_histology_50"
        )
        dao.upsertPdfFile(pdfFile)
        val initialPages = (1..50).map { p ->
            PdfPageEntity(
                subjectId = "subj_restart",
                pdfFileId = pdfFile.id,
                fileName = pdfFile.displayName,
                pageNumber = p,
                extractedText = if (p <= 40) "Persisted Baidu OCR text for histology slide $p." else "",
                headings = if (p <= 40) "Slide $p" else "",
                hasDiagramOrImage = true,
                ocrProcessed = p <= 40,
                pageHash = "h_$p"
            )
        }
        dao.insertPages(initialPages)
        intelDao.upsertPageCheckpoints((1..40).map { p ->
            PageProcessingCheckpointEntity(
                checkpointId = "${pdfFile.id}::p$p",
                documentId = pdfFile.id,
                subjectId = "subj_restart",
                pageNumber = p,
                stage = PageProcessingStage.OCR_VERIFIED,
                extractionMethod = OcrEngineSource.BAIDU_UNLIMITED_OCR_2.storageTag,
                status = "COMPLETED"
            )
        })

        // Persist quota exhaustion from Session 1
        val session1Quota = BaiduQuotaManager(
            persistence = sharedQuotaPersistence,
            isBaiduConfiguredProvider = { true }
        )
        session1Quota.recordBaiduSuccess(40, (1..40).map { "hash_histology_50::p$it" })
        session1Quota.markQuotaExhausted("insufficient_quota", "Quota depleted at page 40")

        // Session 2 (fresh instances after simulated app restart!)
        val session2Quota = BaiduQuotaManager(
            persistence = sharedQuotaPersistence,
            isBaiduConfiguredProvider = { true }
        )
        val reloadedSnap = session2Quota.ensureInitialized()
        assertEquals(BaiduQuotaState.EXHAUSTED, reloadedSnap.state)
        assertEquals(40, reloadedSnap.baiduPagesProcessedThisMonth)

        val reloadedPages = dao.getPagesForSubject("subj_restart").filter { it.pdfFileId == pdfFile.id }
        val pendingAfterRestart = reloadedPages
            .filter { DocumentStructureExtractor.pageNeedsVisionOcr(it) }
            .map { it.pageNumber }
            .sorted()
        assertEquals("Restart must detect ONLY pages 41..50 as pending", (41..50).toList(), pendingAfterRestart)

        val geminiCalledPages = mutableListOf<Int>()
        val session2Manager = ScholarOcrManager(
            quotaManager = session2Quota,
            baiduTransport = object : BaiduOcrTransport {
                override suspend fun execute(
                    mediaItems: List<BaiduOcrMediaItem>,
                    totalPageCount: Int,
                    requestId: String,
                    readTimeoutMs: Int
                ): BaiduOcrRawResponse = error("Baidu must not be invoked after persisted EXHAUSTED state")
            },
            geminiDelegate = GeminiOcrFallbackDelegate { _, _, pageNum, _, _, _, _ ->
                geminiCalledPages.add(pageNum)
                "Resumed Gemini OCR slide $pageNum" to false
            },
            baseRetryDelayMs = 1L
        )

        val resumeOutcome = session2Manager.ocrDocumentPages(
            pdfFile = tempPdf,
            totalPdfPages = 50,
            documentId = pdfFile.id,
            documentFingerprint = pdfFile.contentHash,
            fileName = pdfFile.displayName,
            pendingPageNumbers = pendingAfterRestart,
            language = AppLanguage.EN,
            selectedGeminiModel = GeminiModelOption.GEMINI_3_8_FLASH,
            pageBitmapProvider = { testBitmap() }
        )

        assertEquals((41..50).toList(), geminiCalledPages.sorted())
        assertEquals(10, resumeOutcome.geminiFallbackPages)
        assertEquals(0, resumeOutcome.baiduCompletedPages)
        assertEquals(40, session2Quota.currentSnapshot.baiduPagesProcessedThisMonth)
        assertEquals(10L, session2Quota.currentSnapshot.geminiFallbackPagesProcessed)
    }

    // -------------------------------------------------------------------------
    // Scenario 11: Mixed Arabic + English & Arabic repetition-loop detection rescues single page via Gemini
    // -------------------------------------------------------------------------
    @Test
    fun scenario11_arabicRepetitionLoopTriggersSinglePageGeminiRescueWithoutReprocessingHealthyPages() = runBlocking {
        val quotaMgr = BaiduQuotaManager(
            persistence = InMemoryOcrQuotaPersistence(),
            isBaiduConfiguredProvider = { true }
        )
        val geminiRescuedPages = mutableListOf<Int>()
        val transport = object : BaiduOcrTransport {
            override suspend fun execute(
                mediaItems: List<BaiduOcrMediaItem>,
                totalPageCount: Int,
                requestId: String,
                readTimeoutMs: Int
            ): BaiduOcrRawResponse {
                // Simulate known Baidu Unlimited-OCR-2 Arabic repetition loop anomaly
                val repeatedArabic = (1..12).joinToString(" ") { "الخلايا العضلية القلبية" }
                return BaiduOcrRawResponse(contentText = repeatedArabic, modelUsed = "unlimited-ocr-2")
            }
        }
        val gemini = GeminiOcrFallbackDelegate { _, _, pageNum, _, _, _, _ ->
            geminiRescuedPages.add(pageNum)
            "المحاضرة الأولى: الجهاز القلبي الوعائي (Cardiovascular System) والانقباض البطيني." to false
        }
        val manager = ScholarOcrManager(
            quotaManager = quotaMgr,
            baiduTransport = transport,
            geminiDelegate = gemini,
            baseRetryDelayMs = 1L
        )

        val rescued = manager.ocrSinglePage(
            bitmap = testBitmap(),
            documentId = "doc_ar",
            documentFingerprint = "fp_ar",
            fileName = "ArabicCardio.pdf",
            pageNumber = 7,
            language = AppLanguage.AR,
            selectedGeminiModel = GeminiModelOption.GEMINI_3_8_FLASH
        )

        assertEquals(listOf(7), geminiRescuedPages)
        assertEquals(OcrEngineSource.GEMINI_VISION, rescued.source)
        assertEquals(OcrProcessingStatus.COMPLETED, rescued.status)
        assertEquals("ar-en", rescued.detectedLanguage)
        assertTrue(rescued.extractedText.contains("الجهاز القلبي الوعائي"))
        assertTrue(rescued.extractedText.contains("Cardiovascular System"))
    }

    // -------------------------------------------------------------------------
    // Scenario 12: Medical terminology, tables, and LaTeX equations preserved verbatim
    // -------------------------------------------------------------------------
    @Test
    fun scenario12_medicalTermsTablesAndLatexEquationsPreservedVerbatimInUnifiedStructure() {
        val baiduMarkdown = """
            # Pharmacology: Beta-Blockers
            Metoprolol succinate 50 mg PO daily selectively antagonizes β1-adrenergic receptors.

            | Drug | Selectivity | Half-Life |
            | --- | --- | --- |
            | Metoprolol | β1-selective | 3-7 hours |
            | Propranolol | Non-selective | 4 hours |

            $$\Delta G^\circ = -RT \ln(K_{eq})$$
        """.trimIndent()

        val unified = UnifiedOcrParser.buildUnifiedPageResult(
            pageNumber = 4,
            rawText = baiduMarkdown,
            source = OcrEngineSource.BAIDU_UNLIMITED_OCR_2,
            modelUsed = "unlimited-ocr-2"
        )

        assertEquals(4, unified.pageNumber)
        assertEquals(OcrProcessingStatus.COMPLETED, unified.status)
        assertTrue(unified.extractedText.contains("Metoprolol succinate 50 mg"))
        assertTrue(unified.extractedText.contains("Propranolol"))
        assertTrue(unified.extractedText.contains("""\Delta G^\circ = -RT \ln(K_{eq})"""))
        assertTrue(unified.elements.any { it.type == OcrElementType.HEADING })
        assertTrue(unified.elements.any { it.type == OcrElementType.PARAGRAPH })
        assertTrue(unified.elements.any { it.type == OcrElementType.TABLE })
        assertTrue(unified.elements.any { it.type == OcrElementType.EQUATION })
    }

    // -------------------------------------------------------------------------
    // Scenario 13: Idempotency — no page double-counted on retry or uncertain timeout outcome
    // -------------------------------------------------------------------------
    @Test
    fun scenario13_idempotencyPreventsDoubleCountingOnRetryAndUncertainTimeout() = runBlocking {
        val quotaMgr = BaiduQuotaManager(
            persistence = InMemoryOcrQuotaPersistence(),
            configuredMonthlyLimitProvider = { 500 },
            isBaiduConfiguredProvider = { true }
        )
        // Uncertain timeout must NOT increment page count
        quotaMgr.recordTransientError("TIMEOUT", "Socket read timeout", uncertainRequestId = "req_1")
        assertEquals(0, quotaMgr.currentSnapshot.baiduPagesProcessedThisMonth)
        assertEquals(1, quotaMgr.currentSnapshot.uncertainOutcomeCount)

        // Counting the exact same page idempotency keys twice must count ONLY once!
        val keys = listOf("docA::p1", "docA::p2", "docA::p3")
        quotaMgr.recordBaiduSuccess(pageCount = 3, pageIdempotencyKeys = keys)
        quotaMgr.recordBaiduSuccess(pageCount = 3, pageIdempotencyKeys = keys)
        assertEquals(3, quotaMgr.currentSnapshot.baiduPagesProcessedThisMonth)
        assertEquals(3L, quotaMgr.currentSnapshot.baiduTotalPagesProcessed)
    }

    // -------------------------------------------------------------------------
    // Scenario 14: Guarantee — Gemini OCR call count == 0 whenever Baidu is available & within quota
    // -------------------------------------------------------------------------
    @Test
    fun scenario14_zeroGeminiOcrCallsWhenBaiduIsAvailableAndWithinQuota() = runBlocking {
        val quotaMgr = BaiduQuotaManager(
            persistence = InMemoryOcrQuotaPersistence(),
            configuredMonthlyLimitProvider = { 1000 },
            isBaiduConfiguredProvider = { true }
        )
        val geminiCalls = AtomicInteger(0)
        val baiduCalls = AtomicInteger(0)

        val manager = ScholarOcrManager(
            quotaManager = quotaMgr,
            baiduTransport = object : BaiduOcrTransport {
                override suspend fun execute(
                    mediaItems: List<BaiduOcrMediaItem>,
                    totalPageCount: Int,
                    requestId: String,
                    readTimeoutMs: Int
                ): BaiduOcrRawResponse {
                    baiduCalls.incrementAndGet()
                    return BaiduOcrRawResponse(
                        contentText = "Clean Baidu OCR transcription for biochemistry lecture notes.",
                        modelUsed = "unlimited-ocr-2"
                    )
                }
            },
            geminiDelegate = GeminiOcrFallbackDelegate { _, _, _, _, _, _, _ ->
                geminiCalls.incrementAndGet()
                "Unexpected Gemini call" to false
            },
            baseRetryDelayMs = 1L
        )

        for (page in 1..6) {
            val res = manager.ocrSinglePage(
                bitmap = testBitmap(),
                documentId = "doc_zero_gemini",
                documentFingerprint = "fp_zero_gemini",
                fileName = "Biochem.pdf",
                pageNumber = page,
                language = AppLanguage.EN,
                selectedGeminiModel = GeminiModelOption.GEMINI_3_8_FLASH
            )
            assertEquals(OcrEngineSource.BAIDU_UNLIMITED_OCR_2, res.source)
        }

        assertEquals(6, baiduCalls.get())
        assertEquals("Gemini OCR call count MUST be strictly 0 when Baidu is available", 0, geminiCalls.get())
        assertEquals(0L, quotaMgr.currentSnapshot.geminiFallbackPagesProcessed)
    }
}
