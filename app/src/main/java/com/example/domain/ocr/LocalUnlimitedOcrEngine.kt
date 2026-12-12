package com.example.domain.ocr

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
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream

private const val LOCAL_GPU_OCR_TAG = "LiteRtUnlimitedOcr"

/**
 * Contract for on-device zero-API GPU/CPU OCR execution (enables deterministic JVM/Robolectric tests
 * without loading 3.8 GB native weights during unit tests).
 */
interface LocalOnDeviceOcrDelegate {
    fun isModelReady(): Boolean
    val activeAcceleratorLabel: String
    suspend fun ocrPageBitmap(
        bitmap: Bitmap,
        pageNumber: Int,
        language: AppLanguage
    ): String
    fun unload()
}

/**
 * Real on-device **Baidu Unlimited-OCR 2** inference engine powered by Google AI Edge **LiteRT-LM**
 * (`com.google.ai.edge.litertlm:litertlm-android`) running directly on the Android device's GPU
 * (OpenCL) with ZERO API calls, ZERO API keys, and ZERO cloud quota consumption!
 *
 * Hardware resilience strategy:
 * - Default (`GPU_FIRST`): initializes both text decoder (`backend`) and DeepEncoder vision tower
 *   (`visionBackend`) on **`Backend.GPU()`** (OpenCL) with persistent shader caching in `cacheDir`.
 * - If a device's OpenCL GPU driver does not support an MoE decoder op (common on certain Mali/Maleoon
 *   drivers), automatically degrades to **Hybrid (`Backend.CPU()` decoder + `Backend.GPU()` vision)**
 *   and finally **`Backend.CPU()`**, reporting the exact active hardware backend cleanly to the UI.
 */
class LiteRtUnlimitedOcrEngine(
    private val modelManager: LocalUnlimitedOcrModelManager
) : LocalOnDeviceOcrDelegate {

    private val engineMutex = Mutex()
    private var loadedEngine: Engine? = null
    private var loadedModelPath: String? = null
    private var loadedPreference: LocalOcrAcceleratorPreference? = null

    @Volatile
    override var activeAcceleratorLabel: String = ""
        private set

    override fun isModelReady(): Boolean = modelManager.isModelInstalled()

    override suspend fun ocrPageBitmap(
        bitmap: Bitmap,
        pageNumber: Int,
        language: AppLanguage
    ): String = withContext(Dispatchers.IO) {
        engineMutex.withLock {
            val engine = ensureEngineInitializedLocked()
            val jpegBytes = encodePageBitmapToJpeg(bitmap)
            val prompt = buildDocumentOcrPrompt(language)

            val output = StringBuilder()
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

            val finalText = output.toString().trim()
            if (finalText.isEmpty()) {
                throw IllegalStateException("On-device Unlimited-OCR 2 returned empty text for page $pageNumber.")
            }
            modelManager.incrementLocalPagesProcessed(1)
            finalText
        }
    }

    override fun unload() {
        runCatching { loadedEngine?.close() }
        loadedEngine = null
        loadedModelPath = null
        loadedPreference = null
        activeAcceleratorLabel = ""
        modelManager.reportActiveAccelerator("")
    }

    private fun ensureEngineInitializedLocked(): Engine {
        val file = modelManager.modelFile
        if (!file.exists() || file.length() < LocalUnlimitedOcrModelManager.MIN_VALID_MODEL_BYTES) {
            throw IllegalStateException("On-device Unlimited-OCR 2 model is not installed.")
        }
        val pref = modelManager.currentStatus.preferredAccelerator
        val existing = loadedEngine
        if (existing != null && loadedModelPath == file.absolutePath && loadedPreference == pref) {
            return existing
        }

        // Release prior engine if preference or file changed
        runCatching { existing?.close() }
        loadedEngine = null

        val attempts: List<Triple<Backend, Backend, String>> = when (pref) {
            LocalOcrAcceleratorPreference.GPU_FIRST -> listOf(
                Triple(Backend.GPU(), Backend.GPU(), "GPU (OpenCL)"),
                Triple(Backend.CPU(), Backend.GPU(), "Hybrid (GPU Vision + CPU)"),
                Triple(Backend.CPU(), Backend.CPU(), "CPU (On-Device)")
            )
            LocalOcrAcceleratorPreference.HYBRID_GPU_VISION -> listOf(
                Triple(Backend.CPU(), Backend.GPU(), "Hybrid (GPU Vision + CPU)"),
                Triple(Backend.CPU(), Backend.CPU(), "CPU (On-Device)")
            )
            LocalOcrAcceleratorPreference.CPU_ONLY -> listOf(
                Triple(Backend.CPU(), Backend.CPU(), "CPU (On-Device)")
            )
        }

        val cachePath = modelManager.shaderCacheDir.absolutePath
        var lastError: Throwable? = null
        for ((textBackend, visionBackend, label) in attempts) {
            try {
                Log.i(LOCAL_GPU_OCR_TAG, "Initializing on-device Unlimited-OCR 2 using $label ...")
                val config = EngineConfig(
                    modelPath = file.absolutePath,
                    backend = textBackend,
                    visionBackend = visionBackend,
                    maxNumTokens = MAX_OUTPUT_TOKENS,
                    maxNumImages = 1,
                    cacheDir = cachePath
                )
                val candidate = Engine(config)
                candidate.initialize()
                loadedEngine = candidate
                loadedModelPath = file.absolutePath
                loadedPreference = pref
                activeAcceleratorLabel = label
                modelManager.reportActiveAccelerator(label)
                Log.i(LOCAL_GPU_OCR_TAG, "On-device Unlimited-OCR 2 initialized successfully on $label")
                return candidate
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                lastError = t
                Log.w(LOCAL_GPU_OCR_TAG, "LiteRT-LM init failed on $label (${t.message}); trying next fallback backend")
            }
        }
        throw IllegalStateException(
            "Unable to initialize on-device Unlimited-OCR 2 engine: ${lastError?.localizedMessage ?: "Unsupported hardware"}",
            lastError
        )
    }

    private fun encodePageBitmapToJpeg(bitmap: Bitmap): ByteArray {
        val longest = maxOf(bitmap.width, bitmap.height)
        val working = if (longest > MAX_INPUT_IMAGE_SIDE_PX) {
            val scale = MAX_INPUT_IMAGE_SIDE_PX.toFloat() / longest.toFloat()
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
                working.compress(Bitmap.CompressFormat.JPEG, 92, baos)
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
        private const val MAX_INPUT_IMAGE_SIDE_PX = 1440
        private const val MAX_OUTPUT_TOKENS = 8192
        private const val PER_PAGE_INFERENCE_TIMEOUT_MS = 180_000L
    }
}

/**
 * Process-wide singleton holder so foreground ingestion, UI downloads/imports, and background
 * WorkManager OCR jobs share ONE [LocalUnlimitedOcrModelManager] and ONE loaded GPU [LiteRtUnlimitedOcrEngine]
 * (never double-loading the 3.8 GB model into device RAM).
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
}
