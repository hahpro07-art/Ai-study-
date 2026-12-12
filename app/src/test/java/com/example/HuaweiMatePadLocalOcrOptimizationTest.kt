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
import com.example.domain.ocr.DeviceCompatibilityOutcome
import com.example.domain.ocr.DeviceThermalLevel
import com.example.domain.ocr.GeminiOcrFallbackDelegate
import com.example.domain.ocr.InMemoryOcrQuotaPersistence
import com.example.domain.ocr.LocalOcrAcceleratorPreference
import com.example.domain.ocr.LocalOcrDeviceDiagnostics
import com.example.domain.ocr.LocalOcrPerformanceProfile
import com.example.domain.ocr.LocalOcrSafetyException
import com.example.domain.ocr.LocalOcrSafetyGovernor
import com.example.domain.ocr.LocalOcrSessionController
import com.example.domain.ocr.LocalOnDeviceOcrDelegate
import com.example.domain.ocr.LocalUnlimitedOcrModelManager
import com.example.domain.ocr.OcrEngineSource
import com.example.domain.ocr.PdfChunkSlicer
import com.example.domain.ocr.PrePageSafetyVerdict
import com.example.domain.ocr.RawDeviceCapabilities
import com.example.domain.ocr.ScholarOcrManager
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HuaweiMatePadLocalOcrOptimizationTest {

    private lateinit var context: Context
    private lateinit var tempModelDir: File
    private lateinit var tempPdf: File

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        tempModelDir = File(context.cacheDir, "test_huawei_ocr_${System.nanoTime()}").apply { mkdirs() }
        tempPdf = File.createTempFile("huawei_matepad_ocr", ".pdf").apply {
            writeBytes("%PDF-1.4\n%test\n%%EOF".toByteArray())
        }
    }

    @After
    fun teardown() {
        tempModelDir.deleteRecursively()
        tempPdf.delete()
    }

    private fun gib(gb: Double): Long = (gb * 1024.0 * 1024.0 * 1024.0).toLong()

    private fun huaweiMatePad115Gen3Caps(
        availableRamGb: Double = 3.5,
        availableStorageGb: Double = 24.0,
        thermal: DeviceThermalLevel = DeviceThermalLevel.NONE,
        isLowMem: Boolean = false,
        powerSave: Boolean = false
    ): RawDeviceCapabilities = RawDeviceCapabilities(
        manufacturer = "HUAWEI",
        brand = "HUAWEI",
        model = "TXZ-W09",
        deviceHardware = "kirin_t82b",
        socModel = "Kirin T82B",
        cpuInfoHardware = "HiSilicon Kirin T82B",
        supportedAbis = listOf("arm64-v8a", "armeabi-v7a"),
        cpuCoreCount = 8,
        androidSdkInt = 31,
        androidRelease = "12",
        harmonyOsVersion = "4.3.0",
        emuiOrMagicOsVersion = "",
        gpuRenderer = "Maleoon 920C",
        gpuVendor = "Huawei",
        hasOpenClLibrary = true, // Even if libOpenCL.so exists on vendor partition, Maleoon must NOT be forced!
        openClLibraryPath = "/vendor/lib64/libOpenCL.so",
        hasVulkan = true,
        hasNnapi = true,
        totalRamBytes = gib(7.55), // 8 GB LPDDR5 reported by kernel
        availableRamBytes = gib(availableRamGb),
        lowMemoryThresholdBytes = gib(0.3),
        isSystemLowMemory = isLowMem,
        appHeapMaxBytes = gib(0.5),
        appHeapUsedBytes = gib(0.08),
        nativeHeapAllocatedBytes = gib(0.05),
        largeMemoryClassMb = 512,
        availableStorageBytes = gib(availableStorageGb),
        availableCacheBytes = gib(6.0),
        thermalLevel = thermal,
        isPowerSaveMode = powerSave,
        isBackgroundRestricted = false,
        isIgnoringBatteryOptimizations = false
    )

    private fun highEndAdrenoCaps(): RawDeviceCapabilities = RawDeviceCapabilities(
        manufacturer = "Google",
        brand = "Snapdragon",
        model = "TabletPro12",
        deviceHardware = "qcom",
        socModel = "SM8650",
        cpuInfoHardware = "Qualcomm Technologies, Inc SM8650",
        supportedAbis = listOf("arm64-v8a"),
        cpuCoreCount = 8,
        androidSdkInt = 35,
        androidRelease = "15",
        harmonyOsVersion = "",
        emuiOrMagicOsVersion = "",
        gpuRenderer = "Adreno (TM) 750",
        gpuVendor = "Qualcomm",
        hasOpenClLibrary = true,
        openClLibraryPath = "/vendor/lib64/libOpenCL.so",
        hasVulkan = true,
        hasNnapi = true,
        totalRamBytes = gib(11.6),
        availableRamBytes = gib(6.2),
        lowMemoryThresholdBytes = gib(0.4),
        isSystemLowMemory = false,
        appHeapMaxBytes = gib(0.5),
        appHeapUsedBytes = gib(0.06),
        nativeHeapAllocatedBytes = gib(0.04),
        largeMemoryClassMb = 512,
        availableStorageBytes = gib(40.0),
        availableCacheBytes = gib(10.0),
        thermalLevel = DeviceThermalLevel.NONE,
        isPowerSaveMode = false,
        isBackgroundRestricted = false,
        isIgnoringBatteryOptimizations = true
    )

    @Test
    fun huaweiMatePad115Gen3_classifiedPartiallyCompatibleAndDefaultsToSafeCpuNeverForcingMaleoonGpu() {
        val caps = huaweiMatePad115Gen3Caps()
        assertTrue(caps.isHuaweiDevice)
        assertTrue(caps.isKirinChipset)
        assertTrue(caps.isMaleoonGpu)
        assertFalse("Maleoon OpenCL must never be marked verified-safe", caps.isGpuAccelerationVerifiedSafe)

        val report = LocalOcrDeviceDiagnostics.evaluate(caps, isModelAlreadyInstalled = false)

        assertEquals(DeviceCompatibilityOutcome.PARTIALLY_COMPATIBLE, report.outcome)
        assertEquals(LocalOcrAcceleratorPreference.CPU_ONLY, report.recommendedAccelerator)
        assertEquals(LocalOcrPerformanceProfile.BALANCED, report.recommendedProfile)
        assertTrue(report.canLoadModelSafelyNow)
        assertTrue(report.warningsEn.any { it.contains("Huawei", ignoreCase = true) })

        // Even if someone requests PERFORMANCE or GPU_FIRST on Huawei, safety governor steps down safely
        val effectiveProfile = LocalOcrSafetyGovernor.resolveEffectiveProfile(
            requestedProfile = LocalOcrPerformanceProfile.PERFORMANCE,
            autoSelect = false,
            report = report
        )
        assertEquals(LocalOcrPerformanceProfile.BALANCED, effectiveProfile)

        val safeAccel = LocalOcrSafetyGovernor.resolveSafeAcceleratorPreference(
            requestedAccelerator = LocalOcrAcceleratorPreference.GPU_FIRST,
            effectiveProfile = effectiveProfile,
            caps = caps,
            isAutoProfile = false
        )
        assertEquals(LocalOcrAcceleratorPreference.CPU_ONLY, safeAccel)
    }

    @Test
    fun lowRamOrNonArm64Device_classifiedNotCompatibleAndBlockedBeforeLoad() {
        val lowRamCaps = huaweiMatePad115Gen3Caps().copy(
            totalRamBytes = gib(3.8),
            availableRamBytes = gib(1.4)
        )
        val lowRamReport = LocalOcrDeviceDiagnostics.evaluate(lowRamCaps, isModelAlreadyInstalled = false)
        assertEquals(DeviceCompatibilityOutcome.NOT_COMPATIBLE, lowRamReport.outcome)
        assertFalse(lowRamReport.canLoadModelSafelyNow)
        assertTrue(lowRamReport.minimumRequirementsEn.contains("8 GB"))

        val preloadVerdict = LocalOcrSafetyGovernor.evaluateBeforeModelLoad(lowRamReport)
        assertFalse(preloadVerdict.allowedToProceed)
        assertEquals(LocalOcrSafetyException.StopReason.INCOMPATIBLE_DEVICE, preloadVerdict.stopReason)

        val arm32Caps = highEndAdrenoCaps().copy(supportedAbis = listOf("armeabi-v7a"))
        val arm32Report = LocalOcrDeviceDiagnostics.evaluate(arm32Caps, isModelAlreadyInstalled = false)
        assertEquals(DeviceCompatibilityOutcome.NOT_COMPATIBLE, arm32Report.outcome)
        assertFalse(arm32Report.canLoadModelSafelyNow)

        val lowStorageCaps = huaweiMatePad115Gen3Caps(availableStorageGb = 1.9)
        val lowStorageReport = LocalOcrDeviceDiagnostics.evaluate(lowStorageCaps, isModelAlreadyInstalled = false)
        assertEquals(DeviceCompatibilityOutcome.NOT_COMPATIBLE, lowStorageReport.outcome)
        assertFalse(lowStorageReport.canLoadModelSafelyNow)
    }

    @Test
    fun highRamAdrenoDevice_classifiedFullyCompatibleWithGpuRecommendation() {
        val caps = highEndAdrenoCaps()
        assertTrue(caps.isGpuAccelerationVerifiedSafe)

        val report = LocalOcrDeviceDiagnostics.evaluate(caps, isModelAlreadyInstalled = false)
        assertEquals(DeviceCompatibilityOutcome.FULLY_COMPATIBLE, report.outcome)
        assertEquals(LocalOcrAcceleratorPreference.GPU_FIRST, report.recommendedAccelerator)
        assertTrue(report.canLoadModelSafelyNow)
    }

    @Test
    fun thermalAndMemoryGuardrails_throttleOnModerateAndStopSafelyOnSevereOrLowRam() {
        val moderateHeatCaps = huaweiMatePad115Gen3Caps(thermal = DeviceThermalLevel.MODERATE)
        val moderateReport = LocalOcrDeviceDiagnostics.evaluate(moderateHeatCaps, isModelAlreadyInstalled = true)
        val modVerdict = LocalOcrSafetyGovernor.evaluateBeforeNextPage(
            caps = moderateHeatCaps,
            requestedProfile = LocalOcrPerformanceProfile.PERFORMANCE,
            autoSelect = false,
            report = moderateReport
        )
        assertTrue(modVerdict.allowedToProceed)
        assertTrue(modVerdict.throttledForHeat)
        assertEquals(LocalOcrPerformanceProfile.BATTERY_SAVER, modVerdict.effectiveProfile)
        assertTrue("Cooldown delay must be injected when warm", modVerdict.extraCooldownMs >= 900L)

        val severeHeatCaps = huaweiMatePad115Gen3Caps(thermal = DeviceThermalLevel.SEVERE)
        val severeReport = LocalOcrDeviceDiagnostics.evaluate(severeHeatCaps, isModelAlreadyInstalled = true)
        val severeVerdict = LocalOcrSafetyGovernor.evaluateBeforeNextPage(
            caps = severeHeatCaps,
            requestedProfile = LocalOcrPerformanceProfile.BALANCED,
            autoSelect = true,
            report = severeReport
        )
        assertFalse(severeVerdict.allowedToProceed)
        assertEquals(LocalOcrSafetyException.StopReason.THERMAL_CRITICAL, severeVerdict.stopReason)

        val lowAvailRamCaps = huaweiMatePad115Gen3Caps(availableRamGb = 0.55)
        val lowAvailReport = LocalOcrDeviceDiagnostics.evaluate(lowAvailRamCaps, isModelAlreadyInstalled = true)
        val memVerdict = LocalOcrSafetyGovernor.evaluateBeforeNextPage(
            caps = lowAvailRamCaps,
            requestedProfile = LocalOcrPerformanceProfile.BALANCED,
            autoSelect = true,
            report = lowAvailReport
        )
        assertFalse(memVerdict.allowedToProceed)
        assertEquals(LocalOcrSafetyException.StopReason.LOW_MEMORY, memVerdict.stopReason)
    }

    @Test
    fun loadFailureCircuitBreaker_blocksRepeatedRetriesUntilExplicitReset() {
        val manager = LocalUnlimitedOcrModelManager(context, modelsDirOverride = tempModelDir)
        manager.recordLoadFailure("Simulated native OOM during Maleoon OpenCL init")

        assertTrue(manager.currentStatus.loadFailureBlockedReason.contains("OOM"))
        assertFalse(manager.currentStatus.isReady)
        assertEquals(DeviceCompatibilityOutcome.NOT_COMPATIBLE, manager.currentStatus.compatibilityReport?.outcome)

        manager.clearLoadFailureCircuitBreaker()
        assertTrue(manager.currentStatus.loadFailureBlockedReason.isBlank())
    }

    @Test
    fun strictLocalOnlyMode_neverFallsBackToCloudAndPreservesCompletedPagesOnSafetyStop() = runBlocking {
        val baiduCalls = AtomicInteger(0)
        val geminiCalls = AtomicInteger(0)
        val batchCompleted = AtomicBoolean(false)

        val baidu = object : BaiduOcrTransport {
            override suspend fun execute(
                mediaItems: List<BaiduOcrMediaItem>,
                totalPageCount: Int,
                requestId: String,
                readTimeoutMs: Int
            ): BaiduOcrRawResponse {
                baiduCalls.incrementAndGet()
                return BaiduOcrRawResponse("Cloud text", "unlimited-ocr-2")
            }
        }
        val gemini = GeminiOcrFallbackDelegate { _, _, _, _, _, _, _ ->
            geminiCalls.incrementAndGet()
            "Gemini text" to false
        }
        val quotaMgr = BaiduQuotaManager(
            persistence = InMemoryOcrQuotaPersistence(),
            configuredMonthlyLimitProvider = { 100 },
            isBaiduConfiguredProvider = { true }
        )

        // Case A: Local-Only enabled + local model unavailable -> MUST block cloud completely
        val unavailableLocalOnly = object : LocalOnDeviceOcrDelegate {
            override fun isModelReady(): Boolean = false
            override val isLocalOnlyMode: Boolean = true
            override val activeAcceleratorLabel: String = ""
            override suspend fun ocrPageBitmap(bitmap: Bitmap, pageNumber: Int, language: AppLanguage): String = ""
            override fun unload() = Unit
        }
        val managerA = ScholarOcrManager(quotaMgr, baidu, gemini, localGpuDelegate = unavailableLocalOnly)
        try {
            managerA.ocrSinglePage(
                bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888),
                documentId = "doc-local-only",
                documentFingerprint = "fp-lo",
                fileName = "private_notes.pdf",
                pageNumber = 1,
                language = AppLanguage.EN,
                selectedGeminiModel = GeminiModelOption.GEMINI_3_8_FLASH
            )
            fail("Expected LocalOcrSafetyException when Local-Only mode blocks cloud OCR")
        } catch (ex: LocalOcrSafetyException) {
            assertEquals(LocalOcrSafetyException.StopReason.LOCAL_ONLY_CLOUD_BLOCKED, ex.stopReason)
        }
        assertEquals(0, baiduCalls.get())
        assertEquals(0, geminiCalls.get())

        // Case B: Local-Only multi-page run stops safely on page 2 due to LOW_MEMORY -> page 1 preserved, 0 cloud calls!
        val pageCounter = AtomicInteger(0)
        val lowMemoryAfterPage1 = object : LocalOnDeviceOcrDelegate {
            override fun isModelReady(): Boolean = true
            override val isLocalOnlyMode: Boolean = true
            override val activeAcceleratorLabel: String = "ARM64 CPU (XNNPACK)"
            override fun checkPrePageSafety(): PrePageSafetyVerdict {
                return if (pageCounter.get() >= 1) {
                    PrePageSafetyVerdict(
                        allowedToProceed = false,
                        effectiveProfile = LocalOcrPerformanceProfile.BATTERY_SAVER,
                        stopReason = LocalOcrSafetyException.StopReason.LOW_MEMORY,
                        humanMessageEn = "Low memory safety stop before page 2"
                    )
                } else {
                    PrePageSafetyVerdict(
                        allowedToProceed = true,
                        effectiveProfile = LocalOcrPerformanceProfile.BALANCED
                    )
                }
            }

            override suspend fun ocrPageBitmap(bitmap: Bitmap, pageNumber: Int, language: AppLanguage): String {
                pageCounter.incrementAndGet()
                return "Page $pageNumber local text"
            }

            override fun onBatchCompleted() {
                batchCompleted.set(true)
            }

            override fun unload() = Unit
        }

        val managerB = ScholarOcrManager(
            quotaManager = quotaMgr,
            baiduTransport = baidu,
            geminiDelegate = gemini,
            localGpuDelegate = lowMemoryAfterPage1,
            pdfChunkSlicer = PdfChunkSlicer { _, _, _ -> ByteArray(0) }
        )

        val outcome = managerB.ocrDocumentPages(
            pdfFile = tempPdf,
            totalPdfPages = 3,
            documentId = "doc-safe-stop",
            documentFingerprint = "fp-stop",
            fileName = "scan.pdf",
            pendingPageNumbers = listOf(1, 2, 3),
            language = AppLanguage.EN,
            selectedGeminiModel = GeminiModelOption.GEMINI_3_8_FLASH,
            pageBitmapProvider = { Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888) }
        )

        assertEquals(1, outcome.resultsByPage.size)
        assertEquals(OcrEngineSource.BAIDU_LOCAL_GPU_OCR, outcome.resultsByPage[1]?.source)
        assertEquals(setOf(2, 3), outcome.failedPageNumbers)
        assertTrue("Post-batch memory cleanup hook must run", batchCompleted.get())
        assertEquals("Zero Baidu Cloud calls allowed in Local-Only mode", 0, baiduCalls.get())
        assertEquals("Zero Gemini calls allowed in Local-Only mode", 0, geminiCalls.get())
    }

    @Test
    fun sessionController_supportsCleanPauseResumeAndCancel() = runBlocking {
        val controller = LocalOcrSessionController()
        controller.beginSession()
        controller.pause()
        assertTrue(controller.isPaused)

        val resumed = AtomicBoolean(false)
        val waiter = async {
            controller.awaitIfPaused()
            resumed.set(true)
        }
        delay(200L)
        assertFalse("Should still be paused before resume()", resumed.get())

        controller.resume()
        waiter.await()
        assertTrue("Should continue immediately after resume()", resumed.get())

        controller.cancel()
        assertTrue(controller.isCancelled)
        try {
            controller.awaitIfPaused()
            fail("Cancelled session must throw LocalOcrSafetyException")
        } catch (ex: LocalOcrSafetyException) {
            assertEquals(LocalOcrSafetyException.StopReason.PAUSED_OR_CANCELLED, ex.stopReason)
        }
    }
}
