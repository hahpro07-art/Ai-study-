package com.example.domain.ocr

import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import android.util.Log
import com.example.core.AppLanguage
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream

private const val LOCAL_GPU_OCR_TAG = "LiteRtUnlimitedOcr"

/**
 * Contract for on-device zero-API GPU/CPU OCR execution (enables deterministic JVM/Robolectric tests
 * without loading 3.81 GB native weights during unit tests).
 */
interface LocalOnDeviceOcrDelegate {
    fun isModelReady(): Boolean
    val activeAcceleratorLabel: String
    val isLocalOnlyMode: Boolean get() = false
    fun recommendedRenderWidthPx(): Int = LocalOcrPerformanceProfile.BALANCED.maxImageSidePx
    suspend fun awaitSessionResumedOrCancel() = Unit
    fun checkPrePageSafety(): PrePageSafetyVerdict? = null
    suspend fun ocrPageBitmap(
        bitmap: Bitmap,
        pageNumber: Int,
        language: AppLanguage
    ): String
    fun onBatchCompleted() = Unit
    fun onMemoryPressure(trimLevel: Int) = unload()
    fun unload()
}

/**
 * Huawei-safe, memory-governed on-device **Baidu Unlimited-OCR 2** inference engine powered by
 * Google AI Edge **LiteRT-LM** (`com.google.ai.edge.litertlm:litertlm-android`).
 *
 * Anti-freeze & HarmonyOS stability guarantees:
 * 1. **Single-model lock**: Never loads more than one model copy in RAM (`engineMutex`).
 * 2. **Lazy load + post-batch release**: Loads ONLY when an eligible scanned page needs OCR, and
 *    releases model weights after a document batch finishes on Battery Saver / Balanced profiles
 *    (and immediately upon Android/HarmonyOS `onTrimMemory` / `onLowMemory`).
 * 3. **Huawei Kirin / Maleoon protection**: Detects Maleoon / HarmonyOS dynamically and defaults to
 *    stable **ARM64 CPU (XNNPACK)** rather than forcing unverified OpenCL MoE kernels that stall
 *    tablets.
 * 4. **Pre-load & per-page memory + thermal guardrails**: Refuses to load below 2.2 GB free RAM or
 *    under `SEVERE` heat, pauses safely before LMKD kills ScholarAI (< 750 MB free), and throttles
 *    automatically under `MODERATE` heat.
 * 5. **Load-failure circuit breaker**: Catches `OutOfMemoryError` / native init errors, immediately
 *    unloads, records the failure reason, and refuses repeated retry loops that freeze the tablet.
 */
class LiteRtUnlimitedOcrEngine(
    private val modelManager: LocalUnlimitedOcrModelManager
) : LocalOnDeviceOcrDelegate {

    private val engineMutex = Mutex()
    private var loadedEngine: Engine? = null
    private var loadedModelPath: String? = null
    private var loadedBackendKey: String? = null
    private var loadedMaxTokens: Int = 0

    @Volatile
    override var activeAcceleratorLabel: String = ""
        private set

    override val isLocalOnlyMode: Boolean
        get() = modelManager.currentStatus.localOnlyMode

    override fun isModelReady(): Boolean {
        val status = modelManager.currentStatus
        if (!modelManager.isModelInstalled()) return false
        if (status.loadFailureBlockedReason.isNotBlank()) return false
        val report = status.compatibilityReport ?: modelManager.refreshCompatibilityReport()
        return report.outcome != DeviceCompatibilityOutcome.NOT_COMPATIBLE && report.canLoadModelSafelyNow
    }

    override fun recommendedRenderWidthPx(): Int {
        val status = modelManager.currentStatus
        val report = status.compatibilityReport ?: modelManager.refreshCompatibilityReport()
        val effective = LocalOcrSafetyGovernor.resolveEffectiveProfile(
            requestedProfile = status.performanceProfile,
            autoSelect = status.autoSelectProfile,
            report = report
        )
        return effective.maxImageSidePx
    }

    override suspend fun awaitSessionResumedOrCancel() {
        val controller = modelManager.sessionController
        if (controller.isPaused) {
            modelManager.updateTelemetry { it.copy(sessionState = LocalOcrSessionState.PAUSED_BY_USER) }
        }
        controller.awaitIfPaused()
    }

    override fun checkPrePageSafety(): PrePageSafetyVerdict {
        val status = modelManager.currentStatus
        val report = modelManager.refreshCompatibilityReport()
        val verdict = LocalOcrSafetyGovernor.evaluateBeforeNextPage(
            caps = report.capabilities,
            requestedProfile = status.performanceProfile,
            autoSelect = status.autoSelectProfile,
            report = report
        )
        if (!verdict.allowedToProceed) {
            unload()
            val isThermal = verdict.stopReason == LocalOcrSafetyException.StopReason.THERMAL_CRITICAL
            modelManager.updateTelemetry { prev ->
                prev.copy(
                    sessionState = if (isThermal) LocalOcrSessionState.STOPPED_THERMAL else LocalOcrSessionState.STOPPED_LOW_MEMORY,
                    thermalThrottleCount = prev.thermalThrottleCount + if (isThermal) 1 else 0,
                    memorySafetyStopCount = prev.memorySafetyStopCount + if (!isThermal) 1 else 0,
                    lastSafetyNotice = verdict.humanMessageEn
                )
            }
        } else if (verdict.throttledForHeat) {
            modelManager.updateTelemetry { prev ->
                prev.copy(
                    sessionState = LocalOcrSessionState.THROTTLED_THERMAL,
                    thermalThrottleCount = prev.thermalThrottleCount + 1,
                    effectiveProfile = verdict.effectiveProfile,
                    lastSafetyNotice = "Thermal throttle active (${report.capabilities.thermalLevel.labelEn})"
                )
            }
        }
        return verdict
    }

    override suspend fun ocrPageBitmap(
        bitmap: Bitmap,
        pageNumber: Int,
        language: AppLanguage
    ): String = withContext(Dispatchers.IO) {
        awaitSessionResumedOrCancel()

        val prePageVerdict = checkPrePageSafety()
        if (!prePageVerdict.allowedToProceed) {
            throw LocalOcrSafetyException(
                stopReason = prePageVerdict.stopReason ?: LocalOcrSafetyException.StopReason.LOW_MEMORY,
                message = prePageVerdict.humanMessageEn
            )
        }

        val pageStartMs = System.currentTimeMillis()
        val resultText = engineMutex.withLock {
            val status = modelManager.currentStatus
            val report = modelManager.refreshCompatibilityReport()
            val effectiveProfile = prePageVerdict.effectiveProfile

            val engine = ensureEngineInitializedLocked(
                report = report,
                effectiveProfile = effectiveProfile,
                requestedAccel = status.preferredAccelerator,
                isAutoProfile = status.autoSelectProfile
            )

            modelManager.updateTelemetry {
                it.copy(
                    sessionState = if (prePageVerdict.throttledForHeat) {
                        LocalOcrSessionState.THROTTLED_THERMAL
                    } else {
                        LocalOcrSessionState.RUNNING
                    },
                    effectiveProfile = effectiveProfile
                )
            }

            val jpegBytes = encodePageBitmapToJpeg(
                bitmap = bitmap,
                maxSidePx = effectiveProfile.maxImageSidePx,
                jpegQuality = effectiveProfile.jpegQuality
            )
            val prompt = buildDocumentOcrPrompt(language)

            val output = StringBuilder()
            try {
                withTimeout(PER_PAGE_INFERENCE_TIMEOUT_MS) {
                    engine.createConversation().use { conversation ->
                        val contents = Contents.of(
                            Content.ImageBytes(jpegBytes),
                            Content.Text(prompt)
                        )
                        conversation.sendMessageAsync(contents).collect { message ->
                            val chunkText = message.toString()
                            if (chunkText.isNotEmpty()) {
                                output.append(chunkText)
                            }
                        }
                    }
                }
            } catch (oom: OutOfMemoryError) {
                unloadLocked()
                modelManager.recordLoadFailure("OutOfMemoryError during page $pageNumber inference.")
                throw LocalOcrSafetyException(
                    stopReason = LocalOcrSafetyException.StopReason.LOW_MEMORY,
                    message = "Out of memory during local OCR on page $pageNumber. Model unloaded safely.",
                    cause = oom
                )
            }

            val finalText = output.toString().trim()
            if (finalText.isEmpty()) {
                throw IllegalStateException("On-device Unlimited-OCR 2 returned empty text for page $pageNumber.")
            }

            val elapsedMs = (System.currentTimeMillis() - pageStartMs).coerceAtLeast(1L)
            val postCaps = LocalOcrDeviceDiagnostics.probe(modelManager.appContext)
            val usedRamMb = ((postCaps.totalRamBytes - postCaps.availableRamBytes).coerceAtLeast(0L)) / (1024L * 1024L)
            val availRamMb = postCaps.availableRamBytes / (1024L * 1024L)
            modelManager.incrementLocalPagesProcessed(1)
            modelManager.updateTelemetry { prev ->
                val newCount = prev.totalMeasuredPages + 1
                val newAvg = ((prev.avgPageLatencyMs * prev.totalMeasuredPages) + elapsedMs) / newCount
                prev.copy(
                    lastPageLatencyMs = elapsedMs,
                    avgPageLatencyMs = newAvg,
                    totalMeasuredPages = newCount,
                    peakObservedUsedRamMb = maxOf(prev.peakObservedUsedRamMb, usedRamMb),
                    lastAvailableRamMb = availRamMb,
                    lastThermalLevel = postCaps.thermalLevel,
                    effectiveProfile = effectiveProfile,
                    activeBackendLabel = activeAcceleratorLabel
                )
            }
            finalText
        }

        // Apply thermal / battery-saver inter-page cooldown outside mutex so UI stays responsive
        if (prePageVerdict.extraCooldownMs > 0L) {
            delay(prePageVerdict.extraCooldownMs)
        }
        resultText
    }

    override fun onBatchCompleted() {
        val status = modelManager.currentStatus
        val effective = status.telemetry.effectiveProfile
        if (effective.unloadAfterBatch) {
            Log.i(LOCAL_GPU_OCR_TAG, "Releasing on-device Unlimited-OCR 2 weights after batch (${effective.labelEn}) to keep tablet RAM free.")
            unload()
        }
        modelManager.updateTelemetry {
            if (it.sessionState == LocalOcrSessionState.RUNNING || it.sessionState == LocalOcrSessionState.THROTTLED_THERMAL) {
                it.copy(sessionState = LocalOcrSessionState.IDLE)
            } else it
        }
    }

    override fun onMemoryPressure(trimLevel: Int) {
        if (trimLevel >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            trimLevel == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
            trimLevel >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
        ) {
            Log.w(LOCAL_GPU_OCR_TAG, "System memory trim ($trimLevel) received — unloading local Unlimited-OCR 2 weights immediately.")
            unload()
        }
    }

    override fun unload() {
        unloadLocked()
    }

    private fun unloadLocked() {
        runCatching { loadedEngine?.close() }
        loadedEngine = null
        loadedModelPath = null
        loadedBackendKey = null
        loadedMaxTokens = 0
        activeAcceleratorLabel = ""
        modelManager.reportActiveAccelerator("")
    }

    private fun ensureEngineInitializedLocked(
        report: DeviceOcrCompatibilityReport,
        effectiveProfile: LocalOcrPerformanceProfile,
        requestedAccel: LocalOcrAcceleratorPreference,
        isAutoProfile: Boolean
    ): Engine {
        val file = modelManager.modelFile
        if (!file.exists() || file.length() < LocalUnlimitedOcrModelManager.MIN_VALID_MODEL_BYTES) {
            throw LocalOcrSafetyException(
                stopReason = LocalOcrSafetyException.StopReason.INCOMPATIBLE_DEVICE,
                message = "On-device Unlimited-OCR 2 model is not installed."
            )
        }

        val loadVerdict = LocalOcrSafetyGovernor.evaluateBeforeModelLoad(report)
        if (!loadVerdict.allowedToProceed) {
            throw LocalOcrSafetyException(
                stopReason = loadVerdict.stopReason ?: LocalOcrSafetyException.StopReason.INCOMPATIBLE_DEVICE,
                message = loadVerdict.humanMessageEn
            )
        }

        val safeAccel = LocalOcrSafetyGovernor.resolveSafeAcceleratorPreference(
            requestedAccelerator = requestedAccel,
            effectiveProfile = effectiveProfile,
            caps = report.capabilities,
            isAutoProfile = isAutoProfile
        )
        val targetTokens = effectiveProfile.maxOutputTokens
        val existing = loadedEngine
        if (existing != null &&
            loadedModelPath == file.absolutePath &&
            loadedBackendKey == safeAccel.storageKey &&
            loadedMaxTokens == targetTokens
        ) {
            return existing
        }

        // Release prior engine cleanly before allocating a new one (NEVER hold two model copies!)
        unloadLocked()

        val attempts: List<Triple<Backend, Backend, String>> = when (safeAccel) {
            LocalOcrAcceleratorPreference.GPU_FIRST -> listOf(
                Triple(Backend.GPU(), Backend.GPU(), "GPU (OpenCL)"),
                Triple(Backend.CPU(), Backend.GPU(), "Hybrid (GPU Vision + CPU)"),
                Triple(Backend.CPU(), Backend.CPU(), "ARM64 CPU (XNNPACK)")
            )
            LocalOcrAcceleratorPreference.HYBRID_GPU_VISION -> listOf(
                Triple(Backend.CPU(), Backend.GPU(), "Hybrid (GPU Vision + CPU)"),
                Triple(Backend.CPU(), Backend.CPU(), "ARM64 CPU (XNNPACK)")
            )
            LocalOcrAcceleratorPreference.CPU_ONLY -> listOf(
                Triple(Backend.CPU(), Backend.CPU(), "ARM64 CPU (XNNPACK)")
            )
        }

        modelManager.updateTelemetry { it.copy(sessionState = LocalOcrSessionState.LOADING_MODEL) }
        val cachePath = modelManager.shaderCacheDir.absolutePath
        var lastError: Throwable? = null
        for ((textBackend, visionBackend, label) in attempts) {
            val loadStart = System.currentTimeMillis()
            try {
                Log.i(LOCAL_GPU_OCR_TAG, "Initializing Unlimited-OCR 2 using $label (maxTokens=$targetTokens) ...")
                val config = EngineConfig(
                    modelPath = file.absolutePath,
                    backend = textBackend,
                    visionBackend = visionBackend,
                    maxNumTokens = targetTokens,
                    maxNumImages = 1,
                    cacheDir = cachePath
                )
                val candidate = Engine(config)
                candidate.initialize()
                val loadDurationMs = (System.currentTimeMillis() - loadStart).coerceAtLeast(1L)

                loadedEngine = candidate
                loadedModelPath = file.absolutePath
                loadedBackendKey = safeAccel.storageKey
                loadedMaxTokens = targetTokens
                activeAcceleratorLabel = label
                modelManager.reportActiveAccelerator(label)
                modelManager.updateTelemetry {
                    it.copy(
                        lastModelLoadTimeMs = loadDurationMs,
                        activeBackendLabel = label,
                        effectiveProfile = effectiveProfile,
                        sessionState = LocalOcrSessionState.RUNNING
                    )
                }
                Log.i(LOCAL_GPU_OCR_TAG, "On-device Unlimited-OCR 2 ready on $label in ${loadDurationMs}ms")
                return candidate
            } catch (ce: CancellationException) {
                throw ce
            } catch (oom: OutOfMemoryError) {
                unloadLocked()
                val msg = "OutOfMemoryError loading Unlimited-OCR 2 on $label. Device does not have enough contiguous free RAM right now."
                modelManager.recordLoadFailure(msg)
                throw LocalOcrSafetyException(
                    stopReason = LocalOcrSafetyException.StopReason.LOW_MEMORY,
                    message = msg,
                    cause = oom
                )
            } catch (linkErr: UnsatisfiedLinkError) {
                unloadLocked()
                val msg = "Native LiteRT-LM library unavailable for this CPU ABI (${linkErr.localizedMessage})."
                modelManager.recordLoadFailure(msg)
                throw LocalOcrSafetyException(
                    stopReason = LocalOcrSafetyException.StopReason.INCOMPATIBLE_DEVICE,
                    message = msg,
                    cause = linkErr
                )
            } catch (t: Throwable) {
                lastError = t
                Log.w(LOCAL_GPU_OCR_TAG, "LiteRT-LM init failed on $label (${t.message}); trying next safe fallback")
            }
        }

        val failMsg = "Unable to initialize on-device Unlimited-OCR 2: ${lastError?.localizedMessage ?: "Unsupported hardware"}"
        modelManager.recordLoadFailure(failMsg)
        throw LocalOcrSafetyException(
            stopReason = LocalOcrSafetyException.StopReason.MODEL_LOAD_FAILED,
            message = failMsg,
            cause = lastError
        )
    }

    private fun encodePageBitmapToJpeg(
        bitmap: Bitmap,
        maxSidePx: Int,
        jpegQuality: Int
    ): ByteArray {
        val longest = maxOf(bitmap.width, bitmap.height)
        val working = if (longest > maxSidePx) {
            val scale = maxSidePx.toFloat() / longest.toFloat()
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).toInt().coerceAtLeast(1),
                (bitmap.height * scale).toInt().coerceAtLeast(1),
                true
            )
        } else {
            bitmap
        }
        return try {
            ByteArrayOutputStream().use { baos ->
                working.compress(Bitmap.CompressFormat.JPEG, jpegQuality.coerceIn(75, 95), baos)
                baos.toByteArray()
            }
        } finally {
            if (working !== bitmap && !working.isRecycled) {
                working.recycle()
            }
        }
    }

    private fun buildDocumentOcrPrompt(language: AppLanguage): String = when (language) {
        AppLanguage.AR ->
            "Convert this document page verbatim to structured Markdown. Preserve all Arabic and English text, medical terminology, headings, tables, and LaTeX equations without rewriting or omitting anything."
        AppLanguage.EN ->
            "Convert this document page verbatim to structured Markdown. Preserve exact wording, medical/scientific terminology, headings, Markdown tables, and LaTeX equations without paraphrasing."
    }

    companion object {
        private const val PER_PAGE_INFERENCE_TIMEOUT_MS = 180_000L
    }
}

/**
 * Process-wide singleton holder so foreground ingestion, UI downloads/imports, memory-trim hooks,
 * and background WorkManager OCR jobs share ONE [LocalUnlimitedOcrModelManager] and ONE loaded
 * [LiteRtUnlimitedOcrEngine] (never double-loading the 3.81 GB model into device RAM).
 */
object LocalUnlimitedOcrRegistry {
    @Volatile
    private var modelManagerInstance: LocalUnlimitedOcrModelManager? = null

    @Volatile
    private var engineInstance: LiteRtUnlimitedOcrEngine? = null

    fun getModelManager(context: android.content.Context): LocalUnlimitedOcrModelManager {
        return modelManagerInstance ?: synchronized(this) {
            modelManagerInstance ?: LocalUnlimitedOcrModelManager(context.applicationContext).also {
                modelManagerInstance = it
            }
        }
    }

    fun getEngine(context: android.content.Context): LiteRtUnlimitedOcrEngine {
        return engineInstance ?: synchronized(this) {
            engineInstance ?: LiteRtUnlimitedOcrEngine(getModelManager(context)).also {
                engineInstance = it
            }
        }
    }

    fun onTrimMemory(level: Int) {
        engineInstance?.onMemoryPressure(level)
    }
}
