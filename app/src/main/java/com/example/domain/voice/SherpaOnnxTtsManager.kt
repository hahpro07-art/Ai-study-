package com.example.domain.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import com.example.core.AppLanguage
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

private const val SHERPA_TAG = "SherpaOnnxTts"

data class SherpaVoiceModelSpec(
    val id: String,
    val displayNameAr: String,
    val displayNameEn: String,
    val subtitleAr: String,
    val subtitleEn: String,
    val language: AppLanguage,
    val downloadUrl: String,
    val approxSizeMb: Int,
    val qualityRank: Int,
    val speakerId: Int = 0
)

enum class SherpaModelStatus {
    NOT_INSTALLED,
    DOWNLOADING,
    EXTRACTING,
    INSTALLED,
    ERROR
}

data class SherpaModelDownloadState(
    val modelId: String,
    val status: SherpaModelStatus = SherpaModelStatus.NOT_INSTALLED,
    val progress: Float = 0f,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = 0L,
    val errorMessage: String? = null
)

data class ResolvedSherpaModelFiles(
    val onnxFile: File,
    val tokensFile: File,
    val espeakDataDir: File
)

/**
 * Pure, JVM-unit-testable catalog and audio/archive utilities for official k2-fsa/sherpa-onnx
 * Piper VITS neural voice models (100% offline synthesis after one-time model data download).
 */
object SherpaVoiceCatalog {

    val MODELS: List<SherpaVoiceModelSpec> = listOf(
        SherpaVoiceModelSpec(
            id = "vits-piper-ar_JO-kareem-medium",
            displayNameAr = "كريم — صوت عربي عصبي طبيعي (Sherpa-ONNX)",
            displayNameEn = "Kareem — Natural Arabic Neural HQ (Sherpa-ONNX)",
            subtitleAr = "أعلى جودة نطق عربي طبيعي بدون إنترنت • VITS Piper",
            subtitleEn = "Highest quality offline natural Arabic • VITS Piper",
            language = AppLanguage.AR,
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-ar_JO-kareem-medium.tar.bz2",
            approxSizeMb = 63,
            qualityRank = 100
        ),
        SherpaVoiceModelSpec(
            id = "vits-piper-ar_JO-kareem-low",
            displayNameAr = "كريم السريع — عربي عصبي خفيف (Sherpa-ONNX)",
            displayNameEn = "Kareem Fast — Lightweight Arabic Neural (Sherpa-ONNX)",
            subtitleAr = "تحميل سريع وحجم خفيف جداً (~18 MB) • يعمل بدون إنترنت",
            subtitleEn = "Fast download & compact (~18 MB) • 100% offline",
            language = AppLanguage.AR,
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-ar_JO-kareem-low.tar.bz2",
            approxSizeMb = 18,
            qualityRank = 88
        ),
        SherpaVoiceModelSpec(
            id = "vits-piper-en_US-lessac-medium",
            displayNameAr = "Lessac — صوت إنجليزي عصبي طبيعي (Sherpa-ONNX)",
            displayNameEn = "Lessac — Natural English Neural HQ (Sherpa-ONNX)",
            subtitleAr = "نطق إنجليزي أكاديمي طبيعي للمصطلحات والمحاضرات • بدون إنترنت",
            subtitleEn = "Natural academic English neural voice • 100% offline",
            language = AppLanguage.EN,
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_US-lessac-medium.tar.bz2",
            approxSizeMb = 63,
            qualityRank = 98
        )
    )

    fun findById(modelId: String): SherpaVoiceModelSpec? = MODELS.firstOrNull { it.id == modelId }

    fun modelsForLanguage(language: AppLanguage): List<SherpaVoiceModelSpec> =
        MODELS.filter { it.language == language }.sortedByDescending { it.qualityRank }

    /**
     * Selects the best installed Sherpa-ONNX voice model for [language], honoring the user's
     * preferred model ID when it matches the language and is installed.
     */
    fun chooseInstalledModelForLanguage(
        installedModelIds: Set<String>,
        preferredModelId: String,
        language: AppLanguage
    ): SherpaVoiceModelSpec? {
        val preferred = findById(preferredModelId)
        if (preferred != null && preferred.language == language && preferred.id in installedModelIds) {
            return preferred
        }
        return modelsForLanguage(language).firstOrNull { it.id in installedModelIds }
    }

    /**
     * Validates tar archive entry paths to prevent path traversal (Zip-Slip) attacks.
     */
    fun sanitizeTarEntryRelativePath(rawEntryName: String): String? {
        val normalized = rawEntryName.replace('\\', '/').trimStart('/')
        if (normalized.isBlank()) return null
        val segments = normalized.split('/').filter { it.isNotEmpty() && it != "." }
        if (segments.isEmpty() || segments.any { it == ".." }) return null
        return segments.joinToString("/")
    }

    /**
     * Locates the extracted `.onnx` model weights, `tokens.txt`, and `espeak-ng-data` directory
     * inside [modelDir], supporting both flat and nested archive layouts.
     */
    fun resolveInstalledModelFiles(modelDir: File): ResolvedSherpaModelFiles? {
        if (!modelDir.exists() || !modelDir.isDirectory) return null
        var onnxFile: File? = null
        var tokensFile: File? = null
        var espeakDir: File? = null

        modelDir.walkTopDown().maxDepth(4).forEach { file ->
            val name = file.name
            if (name.startsWith("._")) return@forEach
            when {
                file.isFile && name.endsWith(".onnx", ignoreCase = true) -> {
                    if (onnxFile == null || file.length() > (onnxFile?.length() ?: 0L)) {
                        onnxFile = file
                    }
                }
                file.isFile && name.equals("tokens.txt", ignoreCase = true) -> {
                    if (tokensFile == null) tokensFile = file
                }
                file.isDirectory && name.equals("espeak-ng-data", ignoreCase = true) -> {
                    if (espeakDir == null) espeakDir = file
                }
            }
        }
        val onnx = onnxFile ?: return null
        val tokens = tokensFile ?: return null
        val espeak = espeakDir ?: return null
        if (onnx.length() < 100_000L || tokens.length() <= 0L) return null
        return ResolvedSherpaModelFiles(onnx, tokens, espeak)
    }

    /**
     * Converts Sherpa-ONNX float PCM samples (`-1.0f..1.0f`) to 16-bit signed Little-Endian PCM bytes
     * for maximum compatibility across Huawei MatePad / HarmonyOS / Android `AudioTrack`.
     */
    fun floatSamplesToPcm16Le(samples: FloatArray, offset: Int = 0, length: Int = samples.size): ByteArray {
        val safeOffset = offset.coerceIn(0, samples.size)
        val safeLen = length.coerceIn(0, samples.size - safeOffset)
        val out = ByteArray(safeLen * 2)
        var byteIdx = 0
        for (i in safeOffset until (safeOffset + safeLen)) {
            val clamped = samples[i].coerceIn(-1f, 1f)
            val s = (clamped * 32767f).toInt().coerceIn(-32768, 32767)
            out[byteIdx++] = (s and 0xFF).toByte()
            out[byteIdx++] = ((s ushr 8) and 0xFF).toByte()
        }
        return out
    }

    /**
     * Computes real normalized RMS speech amplitude (`0f..1f`) over a slice of float PCM samples
     * for authentic lip-sync animation of the professor avatar.
     */
    fun computeRmsAmplitude(samples: FloatArray, offset: Int = 0, length: Int = samples.size): Float {
        val safeOffset = offset.coerceIn(0, samples.size)
        val safeLen = length.coerceIn(0, samples.size - safeOffset)
        if (safeLen <= 0) return 0f
        var sumSq = 0.0
        for (i in safeOffset until (safeOffset + safeLen)) {
            val v = samples[i].toDouble()
            sumSq += v * v
        }
        val rms = sqrt(sumSq / safeLen.toDouble()).toFloat()
        return (rms * 3.8f).coerceIn(0f, 1f)
    }
}

/**
 * Real On-Device Sherpa-ONNX Neural TTS Manager powered by `k2-fsa/sherpa-onnx` native AAR.
 * - Zero cloud calls for synthesis (100% offline once a model data archive is downloaded).
 * - Google Play Policy compliant: native `.so` binaries are bundled at compile time in the APK;
 *   only non-executable `.onnx` weights, `tokens.txt`, and `espeak-ng-data` data files are downloaded.
 */
class SherpaOnnxTtsManager(
    context: Context,
    private val onInstalledModelsChanged: () -> Unit = {}
) {
    private val appContext = context.applicationContext
    private val modelsRootDir = File(appContext.filesDir, "sherpa_onnx_models")
    private val prefs = appContext.getSharedPreferences("sherpa_onnx_tts_prefs", Context.MODE_PRIVATE)
    private val managerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val ttsMutex = Mutex()
    private var loadedModelId: String? = null
    private var loadedOfflineTts: OfflineTts? = null

    private val downloadJobs = mutableMapOf<String, Job>()
    private val stopRequested = AtomicBoolean(false)
    @Volatile private var activeAudioTrack: AudioTrack? = null

    private val speechAudioAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private val _modelsState = MutableStateFlow<Map<String, SherpaModelDownloadState>>(emptyMap())
    val modelsState: StateFlow<Map<String, SherpaModelDownloadState>> = _modelsState.asStateFlow()

    private val _selectedModelId = MutableStateFlow(
        prefs.getString(KEY_SELECTED_MODEL_ID, SherpaVoiceCatalog.MODELS.first().id).orEmpty()
    )
    val selectedModelId: StateFlow<String> = _selectedModelId.asStateFlow()

    init {
        refreshInstalledModelsOnDisk(notifyCallback = false)
    }

    fun refreshInstalledModelsOnDisk(notifyCallback: Boolean = true) {
        val currentMap = _modelsState.value.toMutableMap()
        for (spec in SherpaVoiceCatalog.MODELS) {
            val existing = currentMap[spec.id]
            if (existing?.status == SherpaModelStatus.DOWNLOADING || existing?.status == SherpaModelStatus.EXTRACTING) {
                continue
            }
            val installed = SherpaVoiceCatalog.resolveInstalledModelFiles(modelDir(spec.id)) != null
            currentMap[spec.id] = SherpaModelDownloadState(
                modelId = spec.id,
                status = if (installed) SherpaModelStatus.INSTALLED else SherpaModelStatus.NOT_INSTALLED,
                progress = if (installed) 1f else 0f
            )
        }
        _modelsState.value = currentMap
        if (notifyCallback) {
            onInstalledModelsChanged()
        }
    }

    fun installedModelIds(): Set<String> =
        _modelsState.value.values
            .filter { it.status == SherpaModelStatus.INSTALLED }
            .map { it.modelId }
            .toSet()

    fun isLanguageInstalled(language: AppLanguage): Boolean =
        SherpaVoiceCatalog.chooseInstalledModelForLanguage(
            installedModelIds = installedModelIds(),
            preferredModelId = _selectedModelId.value,
            language = language
        ) != null

    fun activeSpecForLanguage(language: AppLanguage): SherpaVoiceModelSpec? =
        SherpaVoiceCatalog.chooseInstalledModelForLanguage(
            installedModelIds = installedModelIds(),
            preferredModelId = _selectedModelId.value,
            language = language
        )

    fun selectModel(modelId: String) {
        if (SherpaVoiceCatalog.findById(modelId) == null) return
        _selectedModelId.value = modelId
        prefs.edit().putString(KEY_SELECTED_MODEL_ID, modelId).apply()
        onInstalledModelsChanged()
    }

    fun downloadModel(modelId: String) {
        val spec = SherpaVoiceCatalog.findById(modelId) ?: return
        synchronized(downloadJobs) {
            if (downloadJobs[modelId]?.isActive == true) return
            val job = managerScope.launch {
                performDownloadAndExtract(spec)
            }
            downloadJobs[modelId] = job
        }
    }

    fun cancelDownload(modelId: String) {
        synchronized(downloadJobs) {
            downloadJobs.remove(modelId)?.cancel()
        }
        updateModelState(
            SherpaModelDownloadState(
                modelId = modelId,
                status = if (SherpaVoiceCatalog.resolveInstalledModelFiles(modelDir(modelId)) != null) {
                    SherpaModelStatus.INSTALLED
                } else {
                    SherpaModelStatus.NOT_INSTALLED
                }
            )
        )
    }

    fun deleteModel(modelId: String) {
        cancelDownload(modelId)
        managerScope.launch {
            ttsMutex.withLock {
                if (loadedModelId == modelId) {
                    runCatching { loadedOfflineTts?.release() }
                    loadedOfflineTts = null
                    loadedModelId = null
                }
            }
            runCatching { modelDir(modelId).deleteRecursively() }
            runCatching { File(modelsRootDir, "$modelId.tar.bz2.part").delete() }
            runCatching { File(modelsRootDir, "${modelId}_staging").deleteRecursively() }
            updateModelState(
                SherpaModelDownloadState(
                    modelId = modelId,
                    status = SherpaModelStatus.NOT_INSTALLED
                )
            )
            onInstalledModelsChanged()
        }
    }

    private suspend fun performDownloadAndExtract(spec: SherpaVoiceModelSpec) {
        val archiveFile = File(modelsRootDir, "${spec.id}.tar.bz2.part")
        val stagingDir = File(modelsRootDir, "${spec.id}_staging")
        val finalDir = modelDir(spec.id)

        try {
            if (!modelsRootDir.exists()) modelsRootDir.mkdirs()
            if (archiveFile.exists()) archiveFile.delete()
            if (stagingDir.exists()) stagingDir.deleteRecursively()

            updateModelState(
                SherpaModelDownloadState(
                    modelId = spec.id,
                    status = SherpaModelStatus.DOWNLOADING,
                    progress = 0.01f
                )
            )

            // 1. Download .tar.bz2 archive following GitHub Releases -> CDN redirects
            val connection = openConnectionFollowingRedirects(spec.downloadUrl)
            try {
                val code = connection.responseCode
                if (code !in 200..299) {
                    throw IllegalStateException("HTTP $code while downloading ${spec.id}")
                }
                val totalBytes = connection.contentLengthLong.takeIf { it > 0L }
                    ?: (spec.approxSizeMb.toLong() * 1024L * 1024L)
                var downloaded = 0L
                var lastReportedAt = 0L
                val buffer = ByteArray(32 * 1024)

                connection.inputStream.use { input ->
                    FileOutputStream(archiveFile).use { output ->
                        while (true) {
                            if (!currentCoroutineContext().isActive) {
                                throw CancellationException("Download cancelled")
                            }
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastReportedAt >= 180L) {
                                lastReportedAt = now
                                val frac = (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0.01f, 0.99f)
                                updateModelState(
                                    SherpaModelDownloadState(
                                        modelId = spec.id,
                                        status = SherpaModelStatus.DOWNLOADING,
                                        progress = frac,
                                        bytesDownloaded = downloaded,
                                        totalBytes = totalBytes
                                    )
                                )
                            }
                        }
                    }
                }
                updateModelState(
                    SherpaModelDownloadState(
                        modelId = spec.id,
                        status = SherpaModelStatus.EXTRACTING,
                        progress = 1f,
                        bytesDownloaded = downloaded,
                        totalBytes = maxOf(downloaded, totalBytes)
                    )
                )
            } finally {
                runCatching { connection.disconnect() }
            }

            // 2. Extract .tar.bz2 safely (with Zip-Slip path sanitization)
            stagingDir.mkdirs()
            val canonicalStaging = stagingDir.canonicalPath
            FileInputStream(archiveFile).use { fis ->
                BufferedInputStream(fis, 64 * 1024).use { bis ->
                    BZip2CompressorInputStream(bis, true).use { bzis ->
                        TarArchiveInputStream(bzis).use { tis ->
                            var entry = tis.nextEntry
                            val copyBuf = ByteArray(32 * 1024)
                            while (entry != null) {
                                if (!currentCoroutineContext().isActive) {
                                    throw CancellationException("Extraction cancelled")
                                }
                                val safeRel = SherpaVoiceCatalog.sanitizeTarEntryRelativePath(entry.name)
                                if (safeRel != null) {
                                    val target = File(stagingDir, safeRel)
                                    val canonicalTarget = target.canonicalPath
                                    if (canonicalTarget == canonicalStaging ||
                                        canonicalTarget.startsWith("$canonicalStaging${File.separator}")
                                    ) {
                                        if (entry.isDirectory) {
                                            target.mkdirs()
                                        } else if (entry.isFile) {
                                            target.parentFile?.mkdirs()
                                            FileOutputStream(target).use { out ->
                                                while (true) {
                                                    val n = tis.read(copyBuf)
                                                    if (n <= 0) break
                                                    out.write(copyBuf, 0, n)
                                                }
                                            }
                                        }
                                    }
                                }
                                entry = tis.nextEntry
                            }
                        }
                    }
                }
            }

            // 3. Validate extracted model weights & data files before activation
            val resolved = SherpaVoiceCatalog.resolveInstalledModelFiles(stagingDir)
                ?: throw IllegalStateException("Extracted archive missing .onnx, tokens.txt, or espeak-ng-data")

            if (finalDir.exists()) finalDir.deleteRecursively()
            if (!stagingDir.renameTo(finalDir)) {
                stagingDir.copyRecursively(finalDir, overwrite = true)
                stagingDir.deleteRecursively()
            }
            runCatching { archiveFile.delete() }

            runCatching {
                Log.i(SHERPA_TAG, "Installed Sherpa-ONNX model ${spec.id} (onnx=${resolved.onnxFile.name})")
            }
            updateModelState(
                SherpaModelDownloadState(
                    modelId = spec.id,
                    status = SherpaModelStatus.INSTALLED,
                    progress = 1f
                )
            )
            // Auto-select this newly installed model if it matches Arabic or no preferred installed model exists
            val currentPref = _selectedModelId.value
            if (currentPref.isBlank() || currentPref !in installedModelIds() || spec.language == AppLanguage.AR) {
                selectModel(spec.id)
            } else {
                onInstalledModelsChanged()
            }
        } catch (ce: CancellationException) {
            runCatching { archiveFile.delete() }
            runCatching { stagingDir.deleteRecursively() }
            throw ce
        } catch (e: Exception) {
            runCatching { archiveFile.delete() }
            runCatching { stagingDir.deleteRecursively() }
            runCatching { Log.e(SHERPA_TAG, "Failed downloading Sherpa-ONNX model ${spec.id}", e) }
            updateModelState(
                SherpaModelDownloadState(
                    modelId = spec.id,
                    status = SherpaModelStatus.ERROR,
                    progress = 0f,
                    errorMessage = e.localizedMessage ?: "Model download failed"
                )
            )
        } finally {
            synchronized(downloadJobs) {
                downloadJobs.remove(spec.id)
            }
        }
    }

    private fun openConnectionFollowingRedirects(urlStr: String, maxRedirects: Int = 6): HttpURLConnection {
        var currentUrl = urlStr
        repeat(maxRedirects) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 45_000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "ScholarAI-Android-SherpaONNX/1.0")
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) throw IllegalStateException("Redirect $code without Location header")
                currentUrl = URL(URL(currentUrl), loc).toString()
            } else {
                return conn
            }
        }
        throw IllegalStateException("Too many redirects downloading Sherpa-ONNX model")
    }

    /**
     * Synthesizes [text] completely offline using `com.k2fsa.sherpa.onnx.OfflineTts` and plays PCM audio
     * directly via Android `AudioTrack` while streaming real RMS amplitude & exact progress for lip-sync.
     */
    suspend fun synthesizeAndPlay(
        text: String,
        language: AppLanguage,
        speechRate: Float,
        preferredModelId: String = _selectedModelId.value,
        onPlaybackStarted: (initStatus: String) -> Unit,
        onPlaybackProgress: (progress: Float, amplitude: Float) -> Unit
    ): AudioPlaybackOutcome = withContext(Dispatchers.IO) {
        stopRequested.set(false)
        val spec = SherpaVoiceCatalog.chooseInstalledModelForLanguage(
            installedModelIds = installedModelIds(),
            preferredModelId = preferredModelId,
            language = language
        ) ?: return@withContext AudioPlaybackOutcome(
            succeeded = false,
            initStatus = "Sherpa-ONNX model not installed for ${language.name}",
            errorMessage = "No installed Sherpa-ONNX model for ${language.name}"
        )

        val files = SherpaVoiceCatalog.resolveInstalledModelFiles(modelDir(spec.id))
            ?: return@withContext AudioPlaybackOutcome(
                succeeded = false,
                initStatus = "Sherpa-ONNX model files missing for ${spec.id}",
                errorMessage = "Installed Sherpa-ONNX model files missing on disk"
            )

        val tts = try {
            getOrLoadTts(spec, files)
        } catch (e: Throwable) {
            val msg = "Sherpa-ONNX init failed (${spec.id}): ${e.localizedMessage ?: e.javaClass.simpleName}"
            runCatching { Log.e(SHERPA_TAG, msg, e) }
            return@withContext AudioPlaybackOutcome(succeeded = false, initStatus = msg, errorMessage = msg)
        }

        if (stopRequested.get() || !currentCoroutineContext().isActive) {
            return@withContext AudioPlaybackOutcome(succeeded = true, initStatus = "Sherpa-ONNX cancelled before synthesis")
        }

        val generated = try {
            ttsMutex.withLock {
                tts.generateWithCallback(
                    text = text,
                    sid = spec.speakerId,
                    speed = speechRate.coerceIn(0.65f, 1.55f),
                    callback = { if (stopRequested.get()) 0 else 1 }
                )
            }
        } catch (e: Throwable) {
            val msg = "Sherpa-ONNX synthesis error (${spec.id}): ${e.localizedMessage ?: e.javaClass.simpleName}"
            runCatching { Log.e(SHERPA_TAG, msg, e) }
            return@withContext AudioPlaybackOutcome(succeeded = false, initStatus = msg, errorMessage = msg)
        }

        if (stopRequested.get() || !currentCoroutineContext().isActive) {
            return@withContext AudioPlaybackOutcome(succeeded = true, initStatus = "Sherpa-ONNX cancelled after synthesis")
        }

        val samples = generated.samples
        val sampleRate = generated.sampleRate.takeIf { it in 8_000..48_000 } ?: 22_050
        if (samples.isEmpty()) {
            return@withContext AudioPlaybackOutcome(
                succeeded = false,
                initStatus = "Sherpa-ONNX produced 0 PCM samples",
                errorMessage = "Sherpa-ONNX generated empty audio"
            )
        }

        playPcmFloatSamples(
            spec = spec,
            samples = samples,
            sampleRate = sampleRate,
            onPlaybackStarted = onPlaybackStarted,
            onPlaybackProgress = onPlaybackProgress
        )
    }

    private suspend fun getOrLoadTts(
        spec: SherpaVoiceModelSpec,
        files: ResolvedSherpaModelFiles
    ): OfflineTts = ttsMutex.withLock {
        val cached = loadedOfflineTts
        if (cached != null && loadedModelId == spec.id) {
            return@withLock cached
        }
        runCatching { cached?.release() }
        loadedOfflineTts = null
        loadedModelId = null

        val vitsConfig = OfflineTtsVitsModelConfig(
            model = files.onnxFile.absolutePath,
            lexicon = "",
            tokens = files.tokensFile.absolutePath,
            dataDir = files.espeakDataDir.absolutePath,
            dictDir = "",
            noiseScale = 0.667f,
            noiseScaleW = 0.8f,
            lengthScale = 1.0f
        )
        val modelConfig = OfflineTtsModelConfig(
            vits = vitsConfig,
            numThreads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4),
            debug = false,
            provider = "cpu"
        )
        val config = OfflineTtsConfig(
            model = modelConfig,
            ruleFsts = "",
            ruleFars = "",
            maxNumSentences = 1,
            silenceScale = 0.2f
        )
        // assetManager = null loads directly from filesystem paths in app filesDir
        val newTts = OfflineTts(assetManager = null, config = config)
        loadedOfflineTts = newTts
        loadedModelId = spec.id
        newTts
    }

    private suspend fun playPcmFloatSamples(
        spec: SherpaVoiceModelSpec,
        samples: FloatArray,
        sampleRate: Int,
        onPlaybackStarted: (initStatus: String) -> Unit,
        onPlaybackProgress: (progress: Float, amplitude: Float) -> Unit
    ): AudioPlaybackOutcome {
        val minBufBytes = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val audioFormat = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(sampleRate)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()

        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(speechAudioAttributes)
                .setAudioFormat(audioFormat)
                .setBufferSizeInBytes(minBufBytes * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (e: Exception) {
            val msg = "Sherpa-ONNX AudioTrack init failed: ${e.localizedMessage}"
            return AudioPlaybackOutcome(succeeded = false, initStatus = msg, errorMessage = msg)
        }

        if (track.state != AudioTrack.STATE_INITIALIZED) {
            runCatching { track.release() }
            val msg = "Sherpa-ONNX AudioTrack failed to initialize (rate=${sampleRate}Hz)"
            return AudioPlaybackOutcome(succeeded = false, initStatus = msg, errorMessage = msg)
        }

        activeAudioTrack = track
        try {
            track.setVolume(1.0f)
            track.play()
            val durationMs = ((samples.size.toLong() * 1000L) / sampleRate.toLong()).coerceAtLeast(100L)
            onPlaybackStarted("Sherpa-ONNX (${spec.id}, ${sampleRate}Hz, ${durationMs}ms)")

            // Stream in ~55ms chunks for responsive pause/stop and smooth real-time lip-sync
            val chunkSamples = (sampleRate / 18).coerceIn(512, 4096)
            var cursor = 0
            while (cursor < samples.size && !stopRequested.get() && currentCoroutineContext().isActive) {
                val count = minOf(chunkSamples, samples.size - cursor)
                val rms = SherpaVoiceCatalog.computeRmsAmplitude(samples, cursor, count)
                val pcmBytes = SherpaVoiceCatalog.floatSamplesToPcm16Le(samples, cursor, count)
                val written = track.write(pcmBytes, 0, pcmBytes.size, AudioTrack.WRITE_BLOCKING)
                if (written < 0) {
                    return AudioPlaybackOutcome(
                        succeeded = false,
                        initStatus = "Sherpa-ONNX AudioTrack write error $written",
                        errorMessage = "AudioTrack write error $written"
                    )
                }
                cursor += count
                val progress = (cursor.toFloat() / samples.size.toFloat()).coerceIn(0.02f, 0.99f)
                onPlaybackProgress(progress, rms)
            }

            if (!stopRequested.get() && currentCoroutineContext().isActive) {
                onPlaybackProgress(1f, 0f)
            }
            return AudioPlaybackOutcome(
                succeeded = true,
                initStatus = "Sherpa-ONNX (${spec.id}) completed (${durationMs}ms)"
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            val msg = "Sherpa-ONNX playback error: ${e.localizedMessage}"
            return AudioPlaybackOutcome(succeeded = false, initStatus = msg, errorMessage = msg)
        } finally {
            runCatching { track.pause() }
            runCatching { track.flush() }
            runCatching { track.stop() }
            runCatching { track.release() }
            if (activeAudioTrack === track) activeAudioTrack = null
        }
    }

    fun stopPlayback() {
        stopRequested.set(true)
        val t = activeAudioTrack
        activeAudioTrack = null
        runCatching { t?.pause() }
        runCatching { t?.flush() }
        runCatching { t?.stop() }
    }

    fun release() {
        stopPlayback()
        synchronized(downloadJobs) {
            downloadJobs.values.forEach { it.cancel() }
            downloadJobs.clear()
        }
        runCatching { loadedOfflineTts?.release() }
        loadedOfflineTts = null
        loadedModelId = null
        managerScope.cancel()
    }

    private fun modelDir(modelId: String): File = File(modelsRootDir, modelId)

    private fun updateModelState(state: SherpaModelDownloadState) {
        _modelsState.update { it + (state.modelId to state) }
    }

    companion object {
        private const val KEY_SELECTED_MODEL_ID = "selected_sherpa_model_id"
    }
}
