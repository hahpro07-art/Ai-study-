package com.example

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.example.core.AppLanguage
import com.example.data.ai.BaiduOcrMediaItem
import com.example.data.ai.BaiduOcrRawResponse
import com.example.data.ai.BaiduOcrTransport
import com.example.data.ai.GeminiModelOption
import com.example.domain.ocr.BaiduQuotaManager
import com.example.domain.ocr.GeminiOcrFallbackDelegate
import com.example.domain.ocr.InMemoryOcrQuotaPersistence
import com.example.domain.ocr.LocalOcrAcceleratorPreference
import com.example.domain.ocr.LocalOcrModelState
import com.example.domain.ocr.LocalOnDeviceOcrDelegate
import com.example.domain.ocr.LocalUnlimitedOcrModelManager
import com.example.domain.ocr.OcrEngineSource
import com.example.domain.ocr.OcrProcessingStatus
import com.example.domain.ocr.PdfChunkSlicer
import com.example.domain.ocr.ScholarOcrManager
import com.example.domain.pdf.IngestionOcrAuditReport
import com.example.domain.pdf.PageExtractionQualityEvaluator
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
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LocalGpuOcrUnitTest {

    private lateinit var context: Context
    private lateinit var tempModelDir: File
    private lateinit var tempPdf: File

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        tempModelDir = File(context.cacheDir, "test_local_gpu_ocr_${System.nanoTime()}").apply { mkdirs() }
        tempPdf = File.createTempFile("scholar_local_gpu_ocr_test", ".pdf").apply {
            writeBytes("%PDF-1.4\n%fake-pdf\n%%EOF".toByteArray())
        }
    }

    @After
    fun teardown() {
        tempModelDir.deleteRecursively()
        tempPdf.delete()
    }

    private fun testBitmap(): Bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)

    private fun createNoApiCloudGuards(
        baiduCalls: AtomicInteger,
        geminiCalls: AtomicInteger
    ): Pair<BaiduOcrTransport, GeminiOcrFallbackDelegate> {
        val baidu = object : BaiduOcrTransport {
            override suspend fun execute(
                mediaItems: List<BaiduOcrMediaItem>,
                totalPageCount: Int,
                requestId: String,
                readTimeoutMs: Int
            ): BaiduOcrRawResponse {
                baiduCalls.incrementAndGet()
                return BaiduOcrRawResponse(
                    contentText = "Cloud Baidu fallback text",
                    modelUsed = "unlimited-ocr-2"
                )
            }
        }
        val gemini = GeminiOcrFallbackDelegate { _, _, _, _, _, _, _ ->
            geminiCalls.incrementAndGet()
            "Gemini cloud fallback text" to false
        }
        return baidu to gemini
    }

    @Test
    fun singlePageOcr_runsOnDeviceGpuWithZeroApiCallsAndZeroQuota() = runBlocking {
        val gpuCalls = AtomicInteger(0)
        val baiduCalls = AtomicInteger(0)
        val geminiCalls = AtomicInteger(0)

        val localGpu = object : LocalOnDeviceOcrDelegate {
            override fun isModelReady(): Boolean = true
            override val activeAcceleratorLabel: String = "GPU (OpenCL)"
            override suspend fun ocrPageBitmap(bitmap: Bitmap, pageNumber: Int, language: AppLanguage): String {
                gpuCalls.incrementAndGet()
                return "# Cardiac Physiology\n\nStroke volume equals EDV minus ESV: \$SV = EDV - ESV\$."
            }
            override fun unload() = Unit
        }

        val quotaMgr = BaiduQuotaManager(
            persistence = InMemoryOcrQuotaPersistence(),
            configuredMonthlyLimitProvider = { 100 },
            isBaiduConfiguredProvider = { false } // No Baidu API key configured at all!
        )
        val (baidu, gemini) = createNoApiCloudGuards(baiduCalls, geminiCalls)

        val manager = ScholarOcrManager(
            quotaManager = quotaMgr,
            baiduTransport = baidu,
            geminiDelegate = gemini,
            localGpuDelegate = localGpu,
            pdfChunkSlicer = PdfChunkSlicer { _, _, _ -> ByteArray(0) }
        )

        assertTrue(manager.isLocalGpuOcrReady())

        val result = manager.ocrSinglePage(
            bitmap = testBitmap(),
            documentId = "doc-gpu-1",
            documentFingerprint = "fp-gpu-1",
            fileName = "cardiology_scan.pdf",
            pageNumber = 1,
            language = AppLanguage.EN,
            selectedGeminiModel = GeminiModelOption.GEMINI_3_8_FLASH
        )

        assertEquals(OcrEngineSource.BAIDU_LOCAL_GPU_OCR, result.source)
        assertEquals(OcrProcessingStatus.COMPLETED, result.status)
        assertTrue(result.extractedText.contains("Stroke volume equals EDV minus ESV"))
        assertEquals(1, gpuCalls.get())
        assertEquals("Zero Baidu Cloud API calls expected", 0, baiduCalls.get())
        assertEquals("Zero Gemini Cloud API calls expected", 0, geminiCalls.get())
        assertEquals("Zero cloud quota consumed", 0, quotaMgr.currentSnapshot.baiduPagesProcessedThisMonth)
    }

    @Test
    fun multiPageOcr_runsEntireScannedWaveOnDeviceGpuWithZeroCloudCalls() = runBlocking {
        val gpuCalls = AtomicInteger(0)
        val baiduCalls = AtomicInteger(0)
        val geminiCalls = AtomicInteger(0)

        val localGpu = object : LocalOnDeviceOcrDelegate {
            override fun isModelReady(): Boolean = true
            override val activeAcceleratorLabel: String = "GPU (OpenCL)"
            override suspend fun ocrPageBitmap(bitmap: Bitmap, pageNumber: Int, language: AppLanguage): String {
                gpuCalls.incrementAndGet()
                return "## الصفحة $pageNumber\nمحتوى طبي مستخرج محلياً عبر معالج الرسوميات دون أي API."
            }
            override fun unload() = Unit
        }

        val quotaMgr = BaiduQuotaManager(
            persistence = InMemoryOcrQuotaPersistence(),
            configuredMonthlyLimitProvider = { 0 },
            isBaiduConfiguredProvider = { false }
        )
        val (baidu, gemini) = createNoApiCloudGuards(baiduCalls, geminiCalls)

        val manager = ScholarOcrManager(
            quotaManager = quotaMgr,
            baiduTransport = baidu,
            geminiDelegate = gemini,
            localGpuDelegate = localGpu,
            pdfChunkSlicer = PdfChunkSlicer { _, _, _ -> ByteArray(0) }
        )

        val completedPages = mutableListOf<Int>()
        val outcome = manager.ocrDocumentPages(
            pdfFile = tempPdf,
            totalPdfPages = 3,
            documentId = "doc-gpu-multi",
            documentFingerprint = "fp-gpu-multi",
            fileName = "arabic_lecture_scan.pdf",
            pendingPageNumbers = listOf(1, 2, 3),
            language = AppLanguage.AR,
            selectedGeminiModel = GeminiModelOption.GEMINI_3_8_FLASH,
            pageBitmapProvider = { testBitmap() },
            onPageCompleted = { completedPages += it.pageNumber }
        )

        assertEquals(listOf(1, 2, 3), completedPages)
        assertEquals(3, outcome.resultsByPage.size)
        assertTrue(outcome.failedPageNumbers.isEmpty())
        assertTrue(outcome.resultsByPage.values.all { it.source == OcrEngineSource.BAIDU_LOCAL_GPU_OCR })
        assertEquals(3, gpuCalls.get())
        assertEquals(0, baiduCalls.get())
        assertEquals(0, geminiCalls.get())
    }

    @Test
    fun localGpuFailure_fallsBackGracefullyToGeminiWhenBaiduNotConfigured() = runBlocking {
        val baiduCalls = AtomicInteger(0)
        val geminiCalls = AtomicInteger(0)

        val failingLocalGpu = object : LocalOnDeviceOcrDelegate {
            override fun isModelReady(): Boolean = true
            override val activeAcceleratorLabel: String = "GPU (OpenCL)"
            override suspend fun ocrPageBitmap(bitmap: Bitmap, pageNumber: Int, language: AppLanguage): String {
                throw IllegalStateException("Simulated OpenCL OOM")
            }
            override fun unload() = Unit
        }

        val quotaMgr = BaiduQuotaManager(
            persistence = InMemoryOcrQuotaPersistence(),
            configuredMonthlyLimitProvider = { 0 },
            isBaiduConfiguredProvider = { false }
        )
        val (baidu, gemini) = createNoApiCloudGuards(baiduCalls, geminiCalls)

        val manager = ScholarOcrManager(
            quotaManager = quotaMgr,
            baiduTransport = baidu,
            geminiDelegate = gemini,
            localGpuDelegate = failingLocalGpu
        )

        val res = manager.ocrSinglePage(
            bitmap = testBitmap(),
            documentId = "doc-fallback",
            documentFingerprint = "fp-fallback",
            fileName = "fallback_test.pdf",
            pageNumber = 1,
            language = AppLanguage.EN,
            selectedGeminiModel = GeminiModelOption.GEMINI_3_8_FLASH
        )

        assertEquals(OcrEngineSource.GEMINI_VISION, res.source)
        assertEquals(0, baiduCalls.get())
        assertEquals(1, geminiCalls.get())
    }

    @Test
    fun modelManager_detectsInstalledModelSwitchesAcceleratorAndDeletesCleanly() {
        val manager = LocalUnlimitedOcrModelManager(context, modelsDirOverride = tempModelDir)

        // Initially not downloaded (safe CPU_ONLY default when hardware lacks verified OpenCL GPU)
        assertFalse(manager.isModelInstalled())
        assertEquals(LocalOcrModelState.NOT_DOWNLOADED, manager.currentStatus.state)
        assertEquals(LocalOcrAcceleratorPreference.CPU_ONLY, manager.currentStatus.preferredAccelerator)

        // Switch accelerator preference (CPU -> Hybrid)
        manager.updatePreferredAccelerator(LocalOcrAcceleratorPreference.HYBRID_GPU_VISION)
        assertEquals(LocalOcrAcceleratorPreference.HYBRID_GPU_VISION, manager.currentStatus.preferredAccelerator)

        // Write a valid-sized model file (>= 1 MB floor) and refresh disk state
        RandomAccessFile(manager.modelFile, "rw").use { raf ->
            raf.setLength(LocalUnlimitedOcrModelManager.MIN_VALID_MODEL_BYTES + 1024L)
        }
        manager.refreshDiskState()

        assertTrue(manager.isModelInstalled())
        assertEquals(LocalOcrModelState.READY, manager.currentStatus.state)
        assertTrue(manager.currentStatus.isModelFilePresent)
        assertEquals(LocalOcrAcceleratorPreference.HYBRID_GPU_VISION, manager.currentStatus.preferredAccelerator)

        // Counter increments cleanly
        manager.incrementLocalPagesProcessed(5)
        assertEquals(5L, manager.currentStatus.localGpuPagesProcessed)

        // Delete removes file and invokes unload callback
        val unloadCalled = AtomicBoolean(false)
        manager.deleteInstalledModel { unloadCalled.set(true) }
        assertTrue(unloadCalled.get())
        assertFalse(manager.isModelInstalled())
        assertEquals(LocalOcrModelState.NOT_DOWNLOADED, manager.currentStatus.state)
    }

    @Test
    fun auditSummary_reportsLocalGpuOcrPagesAndStrictNativeFirstStillSkipsDigitalPages() {
        val nativeDecision = PageExtractionQualityEvaluator.evaluateNativeExtraction(
            pageNumber = 1,
            extractedText = "Chapter 4: Renal Physiology. Glomerular filtration rate is regulated by afferent and efferent arteriolar tone.",
            hasVisualGraphics = false,
            extractionMethod = "PDFBOX"
        )
        assertFalse("Readable digital PDF page must skip even On-Device GPU OCR", nativeDecision.requiresOcr)

        val audit = IngestionOcrAuditReport(
            totalPdfPages = 10,
            nativeExtractedPages = 8,
            localGpuOcrPages = 2,
            baiduOcrPages = 0,
            geminiOcrPages = 0,
            skippedNativeSufficientPages = 8
        )
        val en = audit.formatConciseSummary(isArabic = false)
        val ar = audit.formatConciseSummary(isArabic = true)
        assertTrue(en.contains("Local GPU OCR 2"))
        assertTrue(ar.contains("GPU محلي 2"))
    }
}
