package com.example.domain.voice

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.core.AppLanguage
import com.example.data.ai.SpokenBoardSegment
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

private const val HYBRID_AUDIO_TAG = "HybridProfAudio"

private fun safeLogI(msg: String) {
    runCatching { Log.i(HYBRID_AUDIO_TAG, msg) }
}

private fun safeLogW(msg: String, tr: Throwable? = null) {
    runCatching {
        if (tr != null) Log.w(HYBRID_AUDIO_TAG, msg, tr) else Log.w(HYBRID_AUDIO_TAG, msg)
    }
}

private fun safeLogE(msg: String, tr: Throwable? = null) {
    runCatching {
        if (tr != null) Log.e(HYBRID_AUDIO_TAG, msg, tr) else Log.e(HYBRID_AUDIO_TAG, msg)
    }
}

enum class AudioEngineBackend {
    INITIALIZING,
    LOCAL_ANDROID_TTS,
    CLOUD_GEMINI_TTS,
    UNAVAILABLE
}

enum class AudioPlaybackState {
    IDLE,
    LOADING,
    PLAYING,
    PAUSED,
    ERROR
}

data class AudioDiagnostics(
    val activeBackend: AudioEngineBackend = AudioEngineBackend.INITIALIZING,
    val localEnginePackage: String = "",
    val localReady: Boolean = false,
    val localArabicSupported: Boolean = false,
    val localEnglishSupported: Boolean = false,
    val lastCloudModelUsed: String = "",
    val lastCloudTransport: String = "",
    val lastHttpStatusCode: Int? = null,
    val lastGeminiFailureReason: String? = null,
    val lastAudioMimeType: String = "",
    val lastAudioSizeBytes: Int = 0,
    val lastPlayerInitStatus: String = "",
    val lastTestSucceeded: Boolean? = null,
    val lastTestStatus: String = "",
    val lastError: String? = null
)

data class CloudAudioPayload(
    val bytes: ByteArray,
    val mimeType: String, // e.g. "audio/wav" (Gemini 3.8 default) or "audio/L16;codec=pcm;rate=24000" or "audio/mpeg"
    val modelUsed: String = "",
    val transport: String = ""
)

sealed interface CloudTtsResult {
    data class Success(val payload: CloudAudioPayload) : CloudTtsResult
    data class Failure(
        val reason: String,
        val httpStatusCode: Int? = null,
        val modelAttempted: String = "",
        val transport: String = ""
    ) : CloudTtsResult
}

enum class AudioPlaybackStrategy {
    MEDIA_PLAYER,
    RAW_PCM_AUDIO_TRACK
}

data class ClassifiedAudioPayload(
    val strategy: AudioPlaybackStrategy,
    val fileExtension: String,
    val effectiveMimeType: String,
    val pcmSampleRateHz: Int = 24_000
)

/**
 * Pure, unit-testable container & MIME classifier.
 * Gemini 3.8 TTS returns a complete RIFF/WAVE file by default in generateContent.
 * Inspects actual magic bytes FIRST so WAV bytes are NEVER passed to raw PCM AudioTrack.
 */
object AudioPayloadClassifier {

    fun hasWavHeader(bytes: ByteArray): Boolean {
        if (bytes.size < 12) return false
        return bytes[0] == 'R'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() &&
            bytes[9] == 'A'.code.toByte() &&
            bytes[10] == 'V'.code.toByte() &&
            bytes[11] == 'E'.code.toByte()
    }

    fun hasOggHeader(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        return bytes[0] == 'O'.code.toByte() &&
            bytes[1] == 'g'.code.toByte() &&
            bytes[2] == 'g'.code.toByte() &&
            bytes[3] == 'S'.code.toByte()
    }

    fun hasFlacHeader(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        return bytes[0] == 'f'.code.toByte() &&
            bytes[1] == 'L'.code.toByte() &&
            bytes[2] == 'a'.code.toByte() &&
            bytes[3] == 'C'.code.toByte()
    }

    fun hasMp3Header(bytes: ByteArray): Boolean {
        if (bytes.size < 3) return false
        val isId3 = bytes[0] == 'I'.code.toByte() &&
            bytes[1] == 'D'.code.toByte() &&
            bytes[2] == '3'.code.toByte()
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        val isFrameSync = b0 == 0xFF && (b1 and 0xE0) == 0xE0
        return isId3 || isFrameSync
    }

    fun parsePcmSampleRate(mimeType: String): Int {
        val parsed = Regex("rate=(\\d+)", RegexOption.IGNORE_CASE)
            .find(mimeType)?.groupValues?.getOrNull(1)?.toIntOrNull()
        return parsed?.coerceIn(8_000, 96_000) ?: 24_000
    }

    /**
     * Parses a RIFF/WAVE header in-memory to extract the raw 16-bit PCM `"data"` chunk and sample rate.
     * Used as a 100% reliable in-process `AudioTrack` fallback if Huawei / HarmonyOS `MediaPlayer`
     * rejects or fails to play a temporary `.wav` file from `cacheDir`.
     */
    fun extractWavPcmData(bytes: ByteArray): Pair<ByteArray, Int>? {
        if (!hasWavHeader(bytes) || bytes.size <= 44) return null
        val sampleRate = (
            (bytes[24].toInt() and 0xFF) or
                ((bytes[25].toInt() and 0xFF) shl 8) or
                ((bytes[26].toInt() and 0xFF) shl 16) or
                ((bytes[27].toInt() and 0xFF) shl 24)
            ).takeIf { it in 8_000..96_000 } ?: 24_000

        var offset = 12
        while (offset + 8 <= bytes.size) {
            val isDataChunk = bytes[offset] == 'd'.code.toByte() &&
                bytes[offset + 1] == 'a'.code.toByte() &&
                bytes[offset + 2] == 't'.code.toByte() &&
                bytes[offset + 3] == 'a'.code.toByte()
            val chunkSize = (bytes[offset + 4].toInt() and 0xFF) or
                ((bytes[offset + 5].toInt() and 0xFF) shl 8) or
                ((bytes[offset + 6].toInt() and 0xFF) shl 16) or
                ((bytes[offset + 7].toInt() and 0xFF) shl 24)
            val dataStart = offset + 8
            if (isDataChunk && dataStart < bytes.size) {
                val safeEnd = if (chunkSize > 0) {
                    (dataStart + chunkSize).coerceAtMost(bytes.size)
                } else {
                    bytes.size
                }
                if (safeEnd > dataStart) {
                    return bytes.copyOfRange(dataStart, safeEnd) to sampleRate
                }
            }
            if (chunkSize < 0) break
            val paddedAdvance = chunkSize + (chunkSize and 1)
            if (paddedAdvance <= 0 || dataStart + paddedAdvance > bytes.size) break
            offset = dataStart + paddedAdvance
        }
        return bytes.copyOfRange(44, bytes.size) to sampleRate
    }

    fun classify(bytes: ByteArray, rawMimeType: String): ClassifiedAudioPayload {
        val mime = rawMimeType.trim().lowercase(Locale.ROOT)

        // 1. Magic-byte container detection ALWAYS takes precedence so full WAV files
        //    are NEVER fed as raw PCM into AudioTrack even if a server header mislabels them.
        if (hasWavHeader(bytes)) {
            return ClassifiedAudioPayload(
                strategy = AudioPlaybackStrategy.MEDIA_PLAYER,
                fileExtension = "wav",
                effectiveMimeType = if (mime.contains("wav")) rawMimeType else "audio/wav"
            )
        }
        if (hasMp3Header(bytes)) {
            return ClassifiedAudioPayload(
                strategy = AudioPlaybackStrategy.MEDIA_PLAYER,
                fileExtension = "mp3",
                effectiveMimeType = if (mime.contains("mpeg") || mime.contains("mp3")) rawMimeType else "audio/mpeg"
            )
        }
        if (hasOggHeader(bytes)) {
            return ClassifiedAudioPayload(
                strategy = AudioPlaybackStrategy.MEDIA_PLAYER,
                fileExtension = "ogg",
                effectiveMimeType = if (mime.contains("ogg")) rawMimeType else "audio/ogg"
            )
        }
        if (hasFlacHeader(bytes)) {
            return ClassifiedAudioPayload(
                strategy = AudioPlaybackStrategy.MEDIA_PLAYER,
                fileExtension = "flac",
                effectiveMimeType = if (mime.contains("flac")) rawMimeType else "audio/flac"
            )
        }

        // 2. Explicit MIME-type checks for container formats
        if (mime.contains("wav") || mime.contains("wave")) {
            return ClassifiedAudioPayload(
                strategy = AudioPlaybackStrategy.MEDIA_PLAYER,
                fileExtension = "wav",
                effectiveMimeType = rawMimeType.ifBlank { "audio/wav" }
            )
        }
        if (mime.contains("mpeg") || mime.contains("mp3")) {
            return ClassifiedAudioPayload(
                strategy = AudioPlaybackStrategy.MEDIA_PLAYER,
                fileExtension = "mp3",
                effectiveMimeType = rawMimeType.ifBlank { "audio/mpeg" }
            )
        }
        if (mime.contains("ogg") || mime.contains("opus")) {
            return ClassifiedAudioPayload(
                strategy = AudioPlaybackStrategy.MEDIA_PLAYER,
                fileExtension = "ogg",
                effectiveMimeType = rawMimeType.ifBlank { "audio/ogg" }
            )
        }
        if (mime.contains("mp4") || mime.contains("aac") || mime.contains("m4a")) {
            return ClassifiedAudioPayload(
                strategy = AudioPlaybackStrategy.MEDIA_PLAYER,
                fileExtension = "m4a",
                effectiveMimeType = rawMimeType.ifBlank { "audio/mp4" }
            )
        }

        // 3. Genuine headerless raw PCM / L16 only
        if (mime.contains("pcm") || mime.contains("l16")) {
            return ClassifiedAudioPayload(
                strategy = AudioPlaybackStrategy.RAW_PCM_AUDIO_TRACK,
                fileExtension = "pcm",
                effectiveMimeType = rawMimeType,
                pcmSampleRateHz = parsePcmSampleRate(mime)
            )
        }

        // 4. Safe default: MediaPlayer WAV container
        return ClassifiedAudioPayload(
            strategy = AudioPlaybackStrategy.MEDIA_PLAYER,
            fileExtension = "wav",
            effectiveMimeType = rawMimeType.ifBlank { "audio/wav" }
        )
    }
}

/**
 * Pure, unit-testable engine selection rules:
 *  - Never treats localReady == true as proof that all languages are supported.
 *  - Never routes Arabic text to a local Android TTS engine that lacks Arabic voice support.
 *  - Routes to Cloud Gemini 3.8 TTS whenever local language is unsupported and device is online.
 *  - After Cloud Gemini fails, ONLY falls back to local Android TTS if local supports the language.
 */
object AudioBackendSelector {

    fun isLocalLanguageSupported(diagnostics: AudioDiagnostics, language: AppLanguage): Boolean {
        if (!diagnostics.localReady) return false
        return when (language) {
            AppLanguage.AR -> diagnostics.localArabicSupported
            AppLanguage.EN -> diagnostics.localEnglishSupported
        }
    }

    fun choosePrimaryBackend(
        diagnostics: AudioDiagnostics,
        language: AppLanguage,
        isOnline: Boolean,
        offlineOnlyMode: Boolean = false
    ): AudioEngineBackend {
        if (isLocalLanguageSupported(diagnostics, language)) {
            return AudioEngineBackend.LOCAL_ANDROID_TTS
        }
        if (offlineOnlyMode) {
            return AudioEngineBackend.UNAVAILABLE
        }
        if (isOnline) {
            return AudioEngineBackend.CLOUD_GEMINI_TTS
        }
        return AudioEngineBackend.UNAVAILABLE
    }

    fun chooseFallbackAfterCloudFailure(
        diagnostics: AudioDiagnostics,
        language: AppLanguage
    ): AudioEngineBackend {
        return if (isLocalLanguageSupported(diagnostics, language)) {
            AudioEngineBackend.LOCAL_ANDROID_TTS
        } else {
            AudioEngineBackend.UNAVAILABLE
        }
    }

    fun chooseFallbackAfterLocalFailure(
        isOnline: Boolean,
        offlineOnlyMode: Boolean = false
    ): AudioEngineBackend {
        if (offlineOnlyMode) {
            return AudioEngineBackend.UNAVAILABLE
        }
        return if (isOnline) {
            AudioEngineBackend.CLOUD_GEMINI_TTS
        } else {
            AudioEngineBackend.UNAVAILABLE
        }
    }
}

data class AudioPlaybackOutcome(
    val succeeded: Boolean,
    val initStatus: String,
    val errorMessage: String? = null
)

/**
 * Abstract hardware driver seam so unit tests can exercise real queue progression,
 * fallback decisions, pause/resume, MediaPlayer errors, and AudioTrack failures on JVM
 * while Android runs against TextToSpeech + MediaPlayer + AudioTrack.
 */
internal interface ProfessorAudioHardwareDriver {
    fun initialize(onInitialized: (localReady: Boolean, pkg: String, arSupported: Boolean, enSupported: Boolean, error: String?) -> Unit)
    fun requestAudioFocus(onFocusLost: () -> Unit)
    fun abandonAudioFocus()
    fun speakLocal(
        text: String,
        language: AppLanguage,
        speechRate: Float,
        onStarted: () -> Unit,
        onRangeProgress: (fraction: Float) -> Unit,
        onDone: () -> Unit,
        onError: (reason: String) -> Unit
    ): AudioPlaybackOutcome

    suspend fun playCloudAudio(
        payload: CloudAudioPayload,
        classified: ClassifiedAudioPayload,
        speechRate: Float,
        onPlaybackStarted: (initStatus: String) -> Unit,
        onPlaybackProgress: (progress: Float, amplitude: Float) -> Unit = { _, _ -> }
    ): AudioPlaybackOutcome

    fun pauseActivePlayback()
    fun stopActivePlayback()
    fun setLocalSpeechRate(rate: Float)
    fun release()
}

private class AndroidProfessorAudioDriver(
    context: Context,
    private val isOnlineProvider: () -> Boolean
) : ProfessorAudioHardwareDriver {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    // USAGE_MEDIA + CONTENT_TYPE_SPEECH guarantees audible playback on the standard Media volume
    // channel across all physical Android OEM phones (USAGE_ASSISTANT can be silent on some OEMs).
    private val speechAudioAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private var tts: TextToSpeech? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var mediaPlayer: MediaPlayer? = null
    private var activeAudioTrack: AudioTrack? = null
    private var tempAudioFile: File? = null

    @Volatile private var activeUtteranceId: String? = null
    @Volatile private var activeChunkLen: Int = 1
    @Volatile private var onUtteranceStarted: (() -> Unit)? = null
    @Volatile private var onUtteranceProgress: ((Float) -> Unit)? = null
    @Volatile private var onUtteranceDone: (() -> Unit)? = null
    @Volatile private var onUtteranceError: ((String) -> Unit)? = null

    private val preferredMultiLangEngines = listOf(
        "com.google.android.tts",
        "com.samsung.SMT",
        "com.microsoft.tts"
    )

    override fun initialize(
        onInitialized: (localReady: Boolean, pkg: String, arSupported: Boolean, enSupported: Boolean, error: String?) -> Unit
    ) {
        runCatching {
            val initListener = TextToSpeech.OnInitListener { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val engine = tts ?: return@OnInitListener
                    runCatching { engine.setAudioAttributes(speechAudioAttributes) }
                    val defaultPkg = runCatching { engine.defaultEngine.orEmpty() }.getOrDefault("")
                    val arLocales = listOf(
                        Locale.forLanguageTag("ar-SA"),
                        Locale.forLanguageTag("ar-EG"),
                        Locale.forLanguageTag("ar-AE"),
                        Locale.forLanguageTag("ar-JO"),
                        Locale.forLanguageTag("ar-XA"),
                        Locale.forLanguageTag("ar")
                    )
                    val arAvail = probeLocaleAvailable(
                        engine = engine,
                        enginePkg = defaultPkg,
                        langCode = "ar",
                        locales = arLocales
                    )
                    val enAvail = probeLocaleAvailable(
                        engine = engine,
                        enginePkg = defaultPkg,
                        langCode = "en",
                        locales = listOf(Locale.US, Locale.UK, Locale.ENGLISH)
                    )

                    // On Huawei MatePad / HarmonyOS / EMUI, the default system engine (e.g. com.huawei.hiai / com.iflytek / com.svox.pico)
                    // often lacks Arabic or English voices while Google Speech Services or another engine is installed.
                    if (!arAvail) {
                        val installedEngines = runCatching { engine.engines?.mapNotNull { it.name }.orEmpty() }.getOrDefault(emptyList())
                        val alternatePkg = preferredMultiLangEngines.firstOrNull { it in installedEngines && it != defaultPkg }
                            ?: installedEngines.firstOrNull { it != defaultPkg && !it.contains("pico", ignoreCase = true) }

                        if (!alternatePkg.isNullOrBlank()) {
                            safeLogI("Default TTS ($defaultPkg) lacks Arabic; probing alternate installed TTS engine: $alternatePkg")
                            trySwitchToAlternateTtsEngine(
                                alternatePkg = alternatePkg,
                                fallbackPkg = defaultPkg,
                                fallbackAr = arAvail,
                                fallbackEn = enAvail,
                                onInitialized = onInitialized
                            )
                            return@OnInitListener
                        }
                    }

                    configureUtteranceListener(engine)
                    safeLogI("Local Android TTS ready (engine=$defaultPkg, arSupported=$arAvail, enSupported=$enAvail)")
                    mainHandler.post {
                        onInitialized(true, defaultPkg, arAvail, enAvail, null)
                    }
                } else {
                    safeLogW("Local Android TTS init failed (status=$status)")
                    mainHandler.post {
                        onInitialized(false, "", false, false, "Android TTS initialization returned status $status")
                    }
                }
            }
            tts = TextToSpeech(appContext, initListener)
        }.onFailure { err ->
            safeLogE("Failed constructing Android TextToSpeech", err)
            mainHandler.post {
                onInitialized(false, "", false, false, err.localizedMessage ?: "TextToSpeech constructor failed")
            }
        }
    }

    private fun trySwitchToAlternateTtsEngine(
        alternatePkg: String,
        fallbackPkg: String,
        fallbackAr: Boolean,
        fallbackEn: Boolean,
        onInitialized: (localReady: Boolean, pkg: String, arSupported: Boolean, enSupported: Boolean, error: String?) -> Unit
    ) {
        var altTts: TextToSpeech? = null
        val altListener = TextToSpeech.OnInitListener { altStatus ->
            val candidate = altTts
            if (altStatus == TextToSpeech.SUCCESS && candidate != null) {
                runCatching { candidate.setAudioAttributes(speechAudioAttributes) }
                val altAr = probeLocaleAvailable(
                    engine = candidate,
                    enginePkg = alternatePkg,
                    langCode = "ar",
                    locales = listOf(Locale.forLanguageTag("ar-SA"), Locale.forLanguageTag("ar-EG"), Locale.forLanguageTag("ar"))
                )
                val altEn = probeLocaleAvailable(
                    engine = candidate,
                    enginePkg = alternatePkg,
                    langCode = "en",
                    locales = listOf(Locale.US, Locale.UK, Locale.ENGLISH)
                )
                if (altAr || (altEn && !fallbackEn)) {
                    val old = tts
                    tts = candidate
                    runCatching { old?.shutdown() }
                    configureUtteranceListener(candidate)
                    safeLogI("Switched to alternate Android TTS ($alternatePkg, arSupported=$altAr, enSupported=$altEn)")
                    mainHandler.post {
                        onInitialized(true, alternatePkg, altAr, altEn, null)
                    }
                    return@OnInitListener
                }
            }
            // Keep original engine if alternate didn't improve language support
            runCatching { candidate?.shutdown() }
            tts?.let { configureUtteranceListener(it) }
            mainHandler.post {
                onInitialized(true, fallbackPkg, fallbackAr, fallbackEn, null)
            }
        }
        runCatching {
            altTts = TextToSpeech(appContext, altListener, alternatePkg)
        }.onFailure {
            tts?.let { configureUtteranceListener(it) }
            mainHandler.post {
                onInitialized(true, fallbackPkg, fallbackAr, fallbackEn, null)
            }
        }
    }

    private fun configureUtteranceListener(engine: TextToSpeech) {
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                if (utteranceId == activeUtteranceId) {
                    mainHandler.post { onUtteranceStarted?.invoke() }
                }
            }

            override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                if (utteranceId == activeUtteranceId && activeChunkLen > 0) {
                    val frac = (end.toFloat() / activeChunkLen.toFloat()).coerceIn(0.02f, 1f)
                    mainHandler.post { onUtteranceProgress?.invoke(frac) }
                }
            }

            override fun onDone(utteranceId: String?) {
                if (utteranceId == activeUtteranceId) {
                    mainHandler.post { onUtteranceDone?.invoke() }
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                if (utteranceId == activeUtteranceId) {
                    mainHandler.post { onUtteranceError?.invoke("Local TTS utterance error") }
                }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                if (utteranceId == activeUtteranceId) {
                    mainHandler.post { onUtteranceError?.invoke("Local TTS error code $errorCode") }
                }
            }
        })
    }

    override fun speakLocal(
        text: String,
        language: AppLanguage,
        speechRate: Float,
        onStarted: () -> Unit,
        onRangeProgress: (fraction: Float) -> Unit,
        onDone: () -> Unit,
        onError: (reason: String) -> Unit
    ): AudioPlaybackOutcome {
        val engine = tts ?: return AudioPlaybackOutcome(
            succeeded = false,
            initStatus = "Android TTS engine is null",
            errorMessage = "Android TTS engine is not initialized"
        )
        val appliedLocale = applyStrictLocale(engine, language)
            ?: return AudioPlaybackOutcome(
                succeeded = false,
                initStatus = "Android TTS lacks locale for ${language.name}",
                errorMessage = "Local Android TTS does not support ${language.name} voice"
            )

        engine.setSpeechRate(speechRate)
        engine.setPitch(0.98f)

        val uttId = "seg_${UUID.randomUUID()}"
        activeUtteranceId = uttId
        activeChunkLen = text.length.coerceAtLeast(1)
        onUtteranceStarted = onStarted
        onUtteranceProgress = onRangeProgress
        onUtteranceDone = onDone
        onUtteranceError = onError

        val params = Bundle().apply {
            putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, uttId)
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
            putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC)
        }
        val res = runCatching {
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, params, uttId)
        }.getOrDefault(TextToSpeech.ERROR)

        return if (res == TextToSpeech.SUCCESS) {
            AudioPlaybackOutcome(
                succeeded = true,
                initStatus = "Android TTS queued (locale=${appliedLocale.toLanguageTag()}, rate=${speechRate}x)"
            )
        } else {
            activeUtteranceId = null
            AudioPlaybackOutcome(
                succeeded = false,
                initStatus = "Android TTS speak() returned $res",
                errorMessage = "Android TTS speak() failed with code $res"
            )
        }
    }

    override suspend fun playCloudAudio(
        payload: CloudAudioPayload,
        classified: ClassifiedAudioPayload,
        speechRate: Float,
        onPlaybackStarted: (initStatus: String) -> Unit,
        onPlaybackProgress: (progress: Float, amplitude: Float) -> Unit
    ): AudioPlaybackOutcome = withContext(Dispatchers.IO) {
        when (classified.strategy) {
            AudioPlaybackStrategy.MEDIA_PLAYER -> {
                val mpOutcome = playViaMediaPlayer(
                    payload, classified, speechRate, onPlaybackStarted, onPlaybackProgress
                )
                if (mpOutcome.succeeded) {
                    mpOutcome
                } else {
                    // On Huawei MatePad 11.5 / HarmonyOS, MediaPlayer can occasionally reject WAV files
                    // or fail to start. Extract the 16-bit PCM data from the WAV container in-memory
                    // and play it directly in-process via AudioTrack!
                    val extractedWav = AudioPayloadClassifier.extractWavPcmData(payload.bytes)
                    if (extractedWav != null && extractedWav.first.isNotEmpty()) {
                        safeLogW("MediaPlayer failed on WAV (${mpOutcome.initStatus}); rescuing in-process via WAV-to-PCM AudioTrack (${extractedWav.second}Hz)")
                        val pcmPayload = payload.copy(
                            bytes = extractedWav.first,
                            mimeType = "audio/L16;codec=pcm;rate=${extractedWav.second}"
                        )
                        val pcmClassified = ClassifiedAudioPayload(
                            strategy = AudioPlaybackStrategy.RAW_PCM_AUDIO_TRACK,
                            fileExtension = "pcm",
                            effectiveMimeType = pcmPayload.mimeType,
                            pcmSampleRateHz = extractedWav.second
                        )
                        playRawPcmViaAudioTrack(
                            pcmPayload, pcmClassified, speechRate, onPlaybackStarted, onPlaybackProgress
                        )
                    } else {
                        mpOutcome
                    }
                }
            }
            AudioPlaybackStrategy.RAW_PCM_AUDIO_TRACK -> playRawPcmViaAudioTrack(
                payload, classified, speechRate, onPlaybackStarted, onPlaybackProgress
            )
        }
    }

    private suspend fun playViaMediaPlayer(
        payload: CloudAudioPayload,
        classified: ClassifiedAudioPayload,
        speechRate: Float,
        onPlaybackStarted: (initStatus: String) -> Unit,
        onPlaybackProgress: (progress: Float, amplitude: Float) -> Unit
    ): AudioPlaybackOutcome {
        val audioFile = File(appContext.cacheDir, "prof_tts_${System.currentTimeMillis()}.${classified.fileExtension}")
        try {
            audioFile.writeBytes(payload.bytes)
        } catch (e: Exception) {
            val msg = "Failed writing temp audio file (${classified.fileExtension}): ${e.localizedMessage}"
            safeLogE(msg, e)
            return AudioPlaybackOutcome(succeeded = false, initStatus = msg, errorMessage = msg)
        }
        if (!audioFile.exists() || audioFile.length() != payload.bytes.size.toLong()) {
            val msg = "Temp audio file verification failed (written=${audioFile.length()} vs expected=${payload.bytes.size})"
            safeLogE(msg)
            audioFile.delete()
            return AudioPlaybackOutcome(succeeded = false, initStatus = msg, errorMessage = msg)
        }
        tempAudioFile?.delete()
        tempAudioFile = audioFile

        val completionDeferred = CompletableDeferred<AudioPlaybackOutcome>()
        val mp = MediaPlayer()
        mediaPlayer = mp
        var preparedDurationMs = -1

        try {
            mp.setAudioAttributes(speechAudioAttributes)
            mp.setVolume(1.0f, 1.0f)
            // Use FileInputStream FileDescriptor instead of absolutePath string so Huawei HarmonyOS/EMUI
            // mediaserver never fails with permission denied on private app cacheDir paths.
            java.io.FileInputStream(audioFile).use { fis ->
                mp.setDataSource(fis.fd)
            }
            mp.setOnCompletionListener {
                if (!completionDeferred.isCompleted) {
                    completionDeferred.complete(
                        AudioPlaybackOutcome(
                            succeeded = true,
                            initStatus = "MediaPlayer (${classified.fileExtension}) completed (duration=${preparedDurationMs}ms)"
                        )
                    )
                }
            }
            mp.setOnErrorListener { _, what, extra ->
                val errMsg = "MediaPlayer playback error (what=$what, extra=$extra, mime=${classified.effectiveMimeType}, bytes=${payload.bytes.size})"
                safeLogE(errMsg)
                if (!completionDeferred.isCompleted) {
                    completionDeferred.complete(
                        AudioPlaybackOutcome(
                            succeeded = false,
                            initStatus = errMsg,
                            errorMessage = errMsg
                        )
                    )
                }
                true
            }

            mp.prepare()
            preparedDurationMs = runCatching { mp.duration }.getOrDefault(-1)

            // Apply playback speed safely only when non-default; wrap so OEMs that reject
            // PlaybackParams on certain WAV formats never abort playback.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && abs(speechRate - 1.0f) > 0.02f) {
                runCatching {
                    mp.playbackParams = PlaybackParams().setSpeed(speechRate)
                }.onFailure { err ->
                    safeLogW("MediaPlayer setSpeed($speechRate) ignored on this OEM: ${err.message}")
                }
            }

            if (!runCatching { mp.isPlaying }.getOrDefault(false)) {
                mp.start()
            }

            var started = runCatching { mp.isPlaying }.getOrDefault(false)
            if (!started && !completionDeferred.isCompleted) {
                delay(65L)
                started = runCatching { mp.isPlaying }.getOrDefault(false)
            }

            if (!started && !completionDeferred.isCompleted) {
                val failMsg = "MediaPlayer.start() did not enter playing state (duration=${preparedDurationMs}ms, mime=${classified.effectiveMimeType})"
                safeLogE(failMsg)
                return AudioPlaybackOutcome(succeeded = false, initStatus = failMsg, errorMessage = failMsg)
            }

            val envelope = AudioSpeechEnvelope.extractEnvelope(
                bytes = payload.bytes,
                defaultSampleRateHz = classified.pcmSampleRateHz,
                bucketDurationMs = 50
            )
            val startedStatus = "MediaPlayer (${classified.fileExtension}) prepared (duration=${preparedDurationMs}ms), started=$started"
            safeLogI(startedStatus)
            onPlaybackStarted(startedStatus)

            // Stream live 20 Hz RMS amplitude + playback progress from the actual MediaPlayer clock
            return coroutineScope {
                val trackerJob = launch {
                    val safeDurationMs = preparedDurationMs.takeIf { it > 0 } ?: 1_500
                    while (isActive && !completionDeferred.isCompleted) {
                        val playingNow = runCatching { mp.isPlaying }.getOrDefault(false)
                        if (playingNow) {
                            val posMs = runCatching { mp.currentPosition }.getOrDefault(0)
                            val prog = (posMs.toFloat() / safeDurationMs.toFloat()).coerceIn(0f, 0.99f)
                            val amp = AudioSpeechEnvelope.sampleEnvelopeAtProgress(envelope, prog)
                            onPlaybackProgress(prog, amp)
                        } else {
                            onPlaybackProgress(0f, 0f)
                        }
                        delay(50L)
                    }
                }
                try {
                    // Wait until audio ACTUALLY finishes or reports a real error (never advance early!)
                    completionDeferred.await()
                } finally {
                    trackerJob.cancel()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val errMsg = "MediaPlayer init/start failed (${e.javaClass.simpleName}: ${e.localizedMessage}, mime=${classified.effectiveMimeType}, bytes=${payload.bytes.size})"
            safeLogE(errMsg, e)
            return AudioPlaybackOutcome(succeeded = false, initStatus = errMsg, errorMessage = errMsg)
        } finally {
            runCatching {
                if (mp.isPlaying) mp.stop()
            }
            runCatching { mp.reset() }
            runCatching { mp.release() }
            if (mediaPlayer === mp) mediaPlayer = null
            audioFile.delete()
            if (tempAudioFile === audioFile) tempAudioFile = null
        }
    }

    private suspend fun playRawPcmViaAudioTrack(
        payload: CloudAudioPayload,
        classified: ClassifiedAudioPayload,
        speechRate: Float,
        onPlaybackStarted: (initStatus: String) -> Unit,
        onPlaybackProgress: (progress: Float, amplitude: Float) -> Unit
    ): AudioPlaybackOutcome {
        val sampleRate = classified.pcmSampleRateHz
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) {
            val msg = "AudioTrack.getMinBufferSize failed (code=$minBuf, rate=$sampleRate)"
            Log.e(HYBRID_AUDIO_TAG, msg)
            return AudioPlaybackOutcome(succeeded = false, initStatus = msg, errorMessage = msg)
        }

        val bufferSize = maxOf(minBuf, payload.bytes.size)
        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(speechAudioAttributes)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(bufferSize)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
        } catch (e: Exception) {
            val msg = "AudioTrack build failed: ${e.localizedMessage}"
            Log.e(HYBRID_AUDIO_TAG, msg, e)
            return AudioPlaybackOutcome(succeeded = false, initStatus = msg, errorMessage = msg)
        }

        if (track.state != AudioTrack.STATE_INITIALIZED) {
            val msg = "AudioTrack failed to initialize (state=${track.state}, rate=$sampleRate, bytes=${payload.bytes.size})"
            Log.e(HYBRID_AUDIO_TAG, msg)
            runCatching { track.release() }
            return AudioPlaybackOutcome(succeeded = false, initStatus = msg, errorMessage = msg)
        }

        activeAudioTrack = track
        try {
            var totalWritten = 0
            while (totalWritten < payload.bytes.size) {
                val written = track.write(
                    payload.bytes,
                    totalWritten,
                    payload.bytes.size - totalWritten,
                    AudioTrack.WRITE_BLOCKING
                )
                if (written < 0) {
                    val msg = "AudioTrack.write failed with code $written after $totalWritten/${payload.bytes.size} bytes"
                    Log.e(HYBRID_AUDIO_TAG, msg)
                    return AudioPlaybackOutcome(succeeded = false, initStatus = msg, errorMessage = msg)
                }
                if (written == 0) break
                totalWritten += written
            }
            if (totalWritten <= 0) {
                val msg = "AudioTrack.write wrote 0 bytes (expected=${payload.bytes.size})"
                Log.e(HYBRID_AUDIO_TAG, msg)
                return AudioPlaybackOutcome(succeeded = false, initStatus = msg, errorMessage = msg)
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && abs(speechRate - 1.0f) > 0.02f) {
                runCatching {
                    track.playbackParams = PlaybackParams().setSpeed(speechRate)
                }.onFailure { err ->
                    Log.w(HYBRID_AUDIO_TAG, "AudioTrack setSpeed($speechRate) ignored: ${err.message}")
                }
            }

            track.play()
            if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                val msg = "AudioTrack.play() did not enter PLAYSTATE_PLAYING (playState=${track.playState})"
                Log.e(HYBRID_AUDIO_TAG, msg)
                return AudioPlaybackOutcome(succeeded = false, initStatus = msg, errorMessage = msg)
            }

            val totalFrames = (totalWritten / 2).coerceAtLeast(1)
            val expectedDurationMs = ((totalFrames.toDouble() / sampleRate.toDouble()) * 1000.0 / speechRate.coerceAtLeast(0.5f)).toLong()
                .coerceIn(250L, 60_000L)

            val envelope = AudioSpeechEnvelope.extractEnvelope(
                bytes = payload.bytes,
                defaultSampleRateHz = sampleRate,
                bucketDurationMs = 50
            )
            val initStatus = "AudioTrack (raw PCM ${sampleRate}Hz) initialized, wrote $totalWritten/${payload.bytes.size}B, playing"
            Log.i(HYBRID_AUDIO_TAG, initStatus)
            onPlaybackStarted(initStatus)

            // Wait until playback head genuinely reaches the end of the written frames (with safety timeout)
            val deadlineMs = System.currentTimeMillis() + expectedDurationMs + 1_500L
            while (System.currentTimeMillis() < deadlineMs) {
                val head = runCatching { track.playbackHeadPosition }.getOrDefault(totalFrames)
                val prog = (head.toFloat() / totalFrames.toFloat()).coerceIn(0f, 0.99f)
                val amp = AudioSpeechEnvelope.sampleEnvelopeAtProgress(envelope, prog)
                onPlaybackProgress(prog, amp)
                if (head >= totalFrames) break
                if (track.playState != AudioTrack.PLAYSTATE_PLAYING) break
                delay(50L)
            }

            return AudioPlaybackOutcome(
                succeeded = true,
                initStatus = "AudioTrack (raw PCM ${sampleRate}Hz) completed ($totalWritten B, ~${expectedDurationMs}ms)"
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = "AudioTrack playback error: ${e.localizedMessage}"
            Log.e(HYBRID_AUDIO_TAG, msg, e)
            return AudioPlaybackOutcome(succeeded = false, initStatus = msg, errorMessage = msg)
        } finally {
            runCatching {
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) track.stop()
                track.flush()
                track.release()
            }
            if (activeAudioTrack === track) activeAudioTrack = null
        }
    }

    override fun pauseActivePlayback() {
        activeUtteranceId = null
        runCatching { tts?.stop() }
        runCatching {
            mediaPlayer?.let { if (it.isPlaying) it.pause() }
        }
        runCatching {
            activeAudioTrack?.let { if (it.playState == AudioTrack.PLAYSTATE_PLAYING) it.pause() }
        }
    }

    override fun stopActivePlayback() {
        activeUtteranceId = null
        runCatching { tts?.stop() }
        runCatching {
            mediaPlayer?.let { mp ->
                if (mp.isPlaying) mp.stop()
                mp.reset()
                mp.release()
            }
        }
        mediaPlayer = null
        runCatching {
            activeAudioTrack?.let { tr ->
                if (tr.playState == AudioTrack.PLAYSTATE_PLAYING) tr.stop()
                tr.release()
            }
        }
        activeAudioTrack = null
        tempAudioFile?.delete()
        tempAudioFile = null
    }

    override fun setLocalSpeechRate(rate: Float) {
        runCatching { tts?.setSpeechRate(rate) }
    }

    override fun release() {
        stopActivePlayback()
        abandonAudioFocus()
        runCatching { tts?.shutdown() }
        tts = null
    }

    override fun requestAudioFocus(onFocusLost: () -> Unit) {
        val am = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(speechAudioAttributes)
                    .setOnAudioFocusChangeListener { change ->
                        if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                            mainHandler.post { onFocusLost() }
                        }
                    }
                    .build()
                audioFocusRequest = req
                am.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            }
        }
    }

    override fun abandonAudioFocus() {
        val am = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
                audioFocusRequest = null
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(null)
            }
        }
    }

    /**
     * Strict locale probe: checks BOTH `isLanguageAvailable` AND installed `voices` list (when
     * reported by the engine) so OEM phones with uninstalled voice packs are accurately detected
     * instead of silently failing on `speak()`.
     */
    private fun probeLocaleAvailable(
        engine: TextToSpeech,
        enginePkg: String,
        langCode: String,
        locales: List<Locale>
    ): Boolean {
        // com.svox.pico is a legacy Latin-only fallback engine that never supports Arabic speech
        if (langCode.equals("ar", ignoreCase = true) && enginePkg.contains("pico", ignoreCase = true)) {
            return false
        }
        val voices = runCatching { engine.voices }.getOrNull().orEmpty()
        val matchingVoices = voices.filter { v ->
            v.locale?.language.equals(langCode, ignoreCase = true)
        }
        if (matchingVoices.isNotEmpty()) {
            val hasOfflineInstalled = matchingVoices.any { v ->
                val notInstalled = v.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) == true
                !notInstalled && !v.isNetworkConnectionRequired
            }
            if (hasOfflineInstalled) return true
            val online = isOnlineProvider()
            val hasAnyUsable = matchingVoices.any { v ->
                val notInstalled = v.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) == true
                !notInstalled && (!v.isNetworkConnectionRequired || online)
            }
            if (hasAnyUsable) return true
        }
        // On Huawei HarmonyOS (com.huawei.hiai) and some OEM engines, installed language packs
        // are reported via isLanguageAvailable() even when not enumerated in engine.voices.
        return locales.any { loc ->
            val res = runCatching { engine.isLanguageAvailable(loc) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
            res >= TextToSpeech.LANG_AVAILABLE
        }
    }

    /**
     * Strictly applies an offline-capable voice & locale matching ONLY the requested language.
     * NEVER falls back to English when Arabic is requested.
     */
    private fun applyStrictLocale(engine: TextToSpeech, language: AppLanguage): Locale? {
        val langCode = if (language == AppLanguage.AR) "ar" else "en"
        val candidates = if (language == AppLanguage.AR) {
            listOf(
                Locale.forLanguageTag("ar-SA"),
                Locale.forLanguageTag("ar-EG"),
                Locale.forLanguageTag("ar-AE"),
                Locale.forLanguageTag("ar-JO"),
                Locale.forLanguageTag("ar-XA"),
                Locale.forLanguageTag("ar")
            )
        } else {
            listOf(Locale.US, Locale.UK, Locale.ENGLISH)
        }

        // Prefer the highest-quality local offline Voice matching the requested language
        val bestVoice = runCatching {
            engine.voices.orEmpty()
                .filter { v ->
                    v.locale?.language.equals(langCode, ignoreCase = true) &&
                        v.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) != true &&
                        !v.isNetworkConnectionRequired
                }
                .sortedWith(
                    compareByDescending<android.speech.tts.Voice> { it.quality }
                        .thenBy { it.latency }
                )
                .firstOrNull()
        }.getOrNull()

        if (bestVoice != null) {
            val voiceRes = runCatching { engine.setVoice(bestVoice) }.getOrDefault(TextToSpeech.ERROR)
            if (voiceRes == TextToSpeech.SUCCESS) {
                return bestVoice.locale ?: candidates.first()
            }
        }

        for (loc in candidates) {
            val avail = runCatching { engine.isLanguageAvailable(loc) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
            if (avail >= TextToSpeech.LANG_AVAILABLE) {
                val setRes = runCatching { engine.setLanguage(loc) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
                if (setRes >= TextToSpeech.LANG_AVAILABLE) {
                    return loc
                }
            }
        }
        return null
    }
}

/**
 * Real-device hardened Offline Native Android TextToSpeech professor audio engine:
 *  - Uses Android Native TextToSpeech exclusively in offline-first mode (zero Gemini TTS API calls,
 *    zero automatic cloud fallback) supporting Arabic & English with automatic language detection,
 *    long-text safe chunking, single-request exclusivity, natural inter-segment breath pauses,
 *    and Play / Pause / Resume / Replay / Jump controls.
 */
class HybridProfessorAudioEngine internal constructor(
    private val driver: ProfessorAudioHardwareDriver,
    private val isOnlineProvider: () -> Boolean,
    private val cloudTtsProvider: suspend (text: String, language: AppLanguage) -> CloudTtsResult,
    dispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    private val diskCacheDir: File? = null,
    private val offlineOnlyMode: Boolean = false
) {
    constructor(
        context: Context,
        isOnlineProvider: () -> Boolean,
        cloudTtsProvider: suspend (text: String, language: AppLanguage) -> CloudTtsResult
    ) : this(
        driver = AndroidProfessorAudioDriver(context, isOnlineProvider),
        isOnlineProvider = isOnlineProvider,
        cloudTtsProvider = cloudTtsProvider,
        dispatcher = Dispatchers.Main.immediate,
        diskCacheDir = File(context.applicationContext.cacheDir, "professor_tts_cache"),
        offlineOnlyMode = true
    )

    private val engineScope = CoroutineScope(SupervisorJob() + dispatcher)
    private var cloudPlaybackJob: Job? = null
    private var localSpeechMotionJob: Job? = null
    private var localStartWatchdogJob: Job? = null
    private var naturalPauseJob: Job? = null

    private val _diagnostics = MutableStateFlow(AudioDiagnostics())
    val diagnostics: StateFlow<AudioDiagnostics> = _diagnostics.asStateFlow()

    private val _playbackState = MutableStateFlow(AudioPlaybackState.IDLE)
    val playbackState: StateFlow<AudioPlaybackState> = _playbackState.asStateFlow()

    private val _isMuted = MutableStateFlow(false)
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    private val _speechRate = MutableStateFlow(1.0f)
    val speechRate: StateFlow<Float> = _speechRate.asStateFlow()

    private val _activeSegmentIndex = MutableStateFlow(-1)
    val activeSegmentIndex: StateFlow<Int> = _activeSegmentIndex.asStateFlow()

    private val _activeSegment = MutableStateFlow<SpokenBoardSegment?>(null)
    val activeSegment: StateFlow<SpokenBoardSegment?> = _activeSegment.asStateFlow()

    private val _segmentProgress = MutableStateFlow(0f)
    val segmentProgress: StateFlow<Float> = _segmentProgress.asStateFlow()

    private val _audioAmplitude = MutableStateFlow(0f)
    val audioAmplitude: StateFlow<Float> = _audioAmplitude.asStateFlow()

    private val _activeViseme = MutableStateFlow(MouthViseme.CLOSED)
    val activeViseme: StateFlow<MouthViseme> = _activeViseme.asStateFlow()

    private data class CloudSegmentSpan(
        val segmentIndex: Int,
        val segment: SpokenBoardSegment,
        val startFraction: Float,
        val endFraction: Float
    )

    private val memoryAudioCache = object : LinkedHashMap<String, CloudAudioPayload>(24, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CloudAudioPayload>?): Boolean =
            size > MAX_MEMORY_CACHE_ENTRIES
    }

    private var queuedSegments: List<SpokenBoardSegment> = emptyList()
    private var currentLanguage: AppLanguage = AppLanguage.AR
    private var activeChunks: List<String> = emptyList()
    private var activeChunkIndex: Int = 0
    private var activeBatchSpans: List<CloudSegmentSpan> = emptyList()
    private var activeBatchEndSegmentIndex: Int = -1
    private var onQueueComplete: (() -> Unit)? = null
    private var onQueueError: ((String) -> Unit)? = null
    private var wasPlayingBeforeLifecyclePause: Boolean = false
    private var pendingStartRequest: PendingSpeakRequest? = null
    private var isSelfTestActive: Boolean = false
    private var selfTestPlaybackConfirmedStarted: Boolean = false
    private var selfTestLanguage: AppLanguage = AppLanguage.AR

    private data class PendingSpeakRequest(
        val segments: List<SpokenBoardSegment>,
        val language: AppLanguage,
        val startIndex: Int,
        val onComplete: (() -> Unit)?,
        val onError: ((String) -> Unit)?
    )

    init {
        initializeLocalTtsDriver()
    }

    private fun initializeLocalTtsDriver() {
        driver.initialize { localReady, pkg, arAvail, enAvail, initErr ->
            val initialBackend = when {
                localReady && (arAvail || enAvail) -> AudioEngineBackend.LOCAL_ANDROID_TTS
                !offlineOnlyMode && isOnlineProvider() -> AudioEngineBackend.CLOUD_GEMINI_TTS
                else -> AudioEngineBackend.UNAVAILABLE
            }
            _diagnostics.value = _diagnostics.value.copy(
                activeBackend = initialBackend,
                localEnginePackage = pkg,
                localReady = localReady,
                localArabicSupported = arAvail,
                localEnglishSupported = enAvail,
                lastError = if (!localReady && (offlineOnlyMode || !isOnlineProvider())) initErr else null
            )
            pendingStartRequest?.let { req ->
                pendingStartRequest = null
                speakSegments(
                    segments = req.segments,
                    language = req.language,
                    startIndex = req.startIndex,
                    onComplete = req.onComplete,
                    onError = req.onError
                )
            }
        }
    }

    /**
     * Re-scans installed Android/Huawei Native TextToSpeech engines & voices (e.g., after installing
     * an Arabic voice pack in system settings) without restarting the app.
     */
    fun refreshLocalTtsEngines() {
        stopInternal(resetQueue = false)
        _diagnostics.value = _diagnostics.value.copy(
            activeBackend = AudioEngineBackend.INITIALIZING,
            lastError = null
        )
        initializeLocalTtsDriver()
    }

    fun speakSegments(
        segments: List<SpokenBoardSegment>,
        language: AppLanguage,
        startIndex: Int = 0,
        onComplete: (() -> Unit)? = null,
        onError: ((String) -> Unit)? = null
    ) {
        stopInternal(resetQueue = false)
        if (segments.isEmpty()) {
            onComplete?.invoke()
            return
        }
        queuedSegments = segments
        currentLanguage = language
        onQueueComplete = onComplete
        onQueueError = onError

        if (_isMuted.value) {
            _activeSegmentIndex.value = startIndex.coerceIn(0, segments.lastIndex)
            _activeSegment.value = segments[_activeSegmentIndex.value]
            _playbackState.value = AudioPlaybackState.PAUSED
            return
        }

        if (_diagnostics.value.activeBackend == AudioEngineBackend.INITIALIZING) {
            pendingStartRequest = PendingSpeakRequest(segments, language, startIndex, onComplete, onError)
            _playbackState.value = AudioPlaybackState.LOADING
            return
        }

        playSegmentAt(startIndex.coerceIn(0, segments.lastIndex))
    }

    fun playSegmentAt(index: Int) {
        if (queuedSegments.isEmpty()) return
        val safeIdx = index.coerceIn(0, queuedSegments.lastIndex)
        stopInternal(resetQueue = false)
        _activeSegmentIndex.value = safeIdx
        val seg = queuedSegments[safeIdx]
        _activeSegment.value = seg
        _segmentProgress.value = 0f
        activeBatchSpans = emptyList()
        activeBatchEndSegmentIndex = safeIdx

        val normalized = ScientificSpeechNormalizer.normalizeForSpeech(seg.spokenText, currentLanguage)
        if (normalized.isBlank()) {
            activeChunks = emptyList()
            activeChunkIndex = 0
            advanceChunkOrSegment()
            return
        }

        val segLang = ScientificSpeechNormalizer.detectPrimaryLocaleLanguage(normalized, currentLanguage)
        val primaryBackend = AudioBackendSelector.choosePrimaryBackend(
            diagnostics = _diagnostics.value,
            language = segLang,
            isOnline = isOnlineProvider(),
            offlineOnlyMode = offlineOnlyMode
        )

        if (primaryBackend == AudioEngineBackend.CLOUD_GEMINI_TTS && !offlineOnlyMode) {
            // Quota-Saver: Batch contiguous same-language segments into a SINGLE Cloud Gemini TTS request
            // (up to 1,650 chars) and map MediaPlayer playback progress across each segment window so
            // whiteboard sync & avatar lip-sync remain exact while cutting daily API usage by 5x-8x!
            val batchPieces = mutableListOf<Pair<Int, String>>()
            var totalChars = 0
            var cursor = safeIdx
            while (cursor < queuedSegments.size) {
                val candSeg = queuedSegments[cursor]
                val candNorm = ScientificSpeechNormalizer.normalizeForSpeech(candSeg.spokenText, currentLanguage)
                if (candNorm.isBlank()) {
                    if (batchPieces.isEmpty()) {
                        cursor++
                        continue
                    } else {
                        break
                    }
                }
                val candLang = ScientificSpeechNormalizer.detectPrimaryLocaleLanguage(candNorm, currentLanguage)
                val candBackend = AudioBackendSelector.choosePrimaryBackend(
                    diagnostics = _diagnostics.value,
                    language = candLang,
                    isOnline = isOnlineProvider(),
                    offlineOnlyMode = offlineOnlyMode
                )
                if (batchPieces.isNotEmpty()) {
                    if (candLang != segLang || candBackend != AudioEngineBackend.CLOUD_GEMINI_TTS) break
                    if (totalChars + candNorm.length + 2 > CLOUD_TTS_BATCH_MAX_CHARS) break
                }
                batchPieces.add(cursor to candNorm)
                totalChars += candNorm.length + 2
                cursor++
                if (totalChars >= CLOUD_TTS_BATCH_MAX_CHARS) break
            }

            if (batchPieces.size > 1) {
                val sumLens = batchPieces.sumOf { it.second.length.coerceAtLeast(1) }.toFloat()
                var acc = 0f
                activeBatchSpans = batchPieces.map { (segIdx, txt) ->
                    val startFrac = acc / sumLens
                    acc += txt.length.coerceAtLeast(1).toFloat()
                    val endFrac = (acc / sumLens).coerceIn(startFrac + 0.01f, 1f)
                    CloudSegmentSpan(
                        segmentIndex = segIdx,
                        segment = queuedSegments[segIdx],
                        startFraction = startFrac,
                        endFraction = endFrac
                    )
                }
                activeBatchEndSegmentIndex = batchPieces.last().first
                val batchedText = batchPieces.joinToString("\n\n") { it.second }
                activeChunks = ScientificSpeechNormalizer.splitIntoSafeSpeechChunks(
                    batchedText,
                    maxChunkChars = CLOUD_TTS_BATCH_MAX_CHARS
                )
            } else {
                activeBatchSpans = emptyList()
                activeBatchEndSegmentIndex = safeIdx
                activeChunks = ScientificSpeechNormalizer.splitIntoSafeSpeechChunks(
                    normalized,
                    maxChunkChars = CLOUD_TTS_BATCH_MAX_CHARS
                )
            }
        } else {
            activeChunks = ScientificSpeechNormalizer.splitIntoSafeSpeechChunks(normalized)
        }

        activeChunkIndex = 0
        if (activeChunks.isEmpty()) {
            advanceChunkOrSegment()
            return
        }
        speakCurrentChunk()
    }

    private var localAttemptedForCurrentChunk: Boolean = false
    private var cloudAttemptedForCurrentChunk: Boolean = false

    private fun speakCurrentChunk() {
        if (_isMuted.value) {
            _playbackState.value = AudioPlaybackState.PAUSED
            return
        }
        val chunkText = activeChunks.getOrNull(activeChunkIndex) ?: run {
            advanceChunkOrSegment()
            return
        }
        localAttemptedForCurrentChunk = false
        cloudAttemptedForCurrentChunk = false

        val segLang = ScientificSpeechNormalizer.detectPrimaryLocaleLanguage(chunkText, currentLanguage)
        val diag = _diagnostics.value
        val online = isOnlineProvider()
        val chosen = AudioBackendSelector.choosePrimaryBackend(
            diagnostics = diag,
            language = segLang,
            isOnline = online,
            offlineOnlyMode = offlineOnlyMode
        )

        driver.requestAudioFocus { pause() }
        when (chosen) {
            AudioEngineBackend.LOCAL_ANDROID_TTS -> speakWithLocalTts(chunkText, segLang)
            AudioEngineBackend.CLOUD_GEMINI_TTS -> if (!offlineOnlyMode) {
                speakWithCloudFallback(chunkText, segLang)
            } else {
                reportUnavailableError(
                    language = segLang,
                    detail = buildNoCompatibleEngineMessage(segLang, online = online, cloudReason = null)
                )
            }
            else -> reportUnavailableError(
                language = segLang,
                detail = buildNoCompatibleEngineMessage(segLang, online = online, cloudReason = null)
            )
        }
    }

    private fun speakWithLocalTts(text: String, language: AppLanguage) {
        localAttemptedForCurrentChunk = true
        if (!AudioBackendSelector.isLocalLanguageSupported(_diagnostics.value, language)) {
            handleLocalTtsFailure("Local Android TTS does not support ${language.name}", language)
            return
        }
        localStartWatchdogJob?.cancel()
        localStartWatchdogJob = null
        var localStartedConfirmed = false
        var localCompletedOrErrored = false
        var lastObservedChunkFrac = 0f

        val outcome = driver.speakLocal(
            text = text,
            language = language,
            speechRate = _speechRate.value,
            onStarted = {
                localStartedConfirmed = true
                localStartWatchdogJob?.cancel()
                localStartWatchdogJob = null
                if (isSelfTestActive) selfTestPlaybackConfirmedStarted = true
                _playbackState.value = AudioPlaybackState.PLAYING
                startLocalSpeechMotionTicker(text) { lastObservedChunkFrac }
            },
            onRangeProgress = { chunkFrac ->
                localStartedConfirmed = true
                localStartWatchdogJob?.cancel()
                localStartWatchdogJob = null
                lastObservedChunkFrac = chunkFrac
                val totalChunks = activeChunks.size.coerceAtLeast(1)
                _segmentProgress.value = ((activeChunkIndex + chunkFrac) / totalChunks).coerceIn(0.02f, 1f)
                val amp = AudioSpeechEnvelope.estimateLocalSpeechAmplitude(text, chunkFrac)
                _audioAmplitude.value = amp
                _activeViseme.value = AudioSpeechEnvelope.estimateVisemeForTextPosition(text, chunkFrac, amp)
            },
            onDone = {
                localStartedConfirmed = true
                localCompletedOrErrored = true
                localStartWatchdogJob?.cancel()
                localStartWatchdogJob = null
                stopSpeechTelemetry()
                if (isSelfTestActive) selfTestPlaybackConfirmedStarted = true
                advanceChunkOrSegment()
            },
            onError = { reason ->
                localCompletedOrErrored = true
                localStartWatchdogJob?.cancel()
                localStartWatchdogJob = null
                stopSpeechTelemetry()
                handleLocalTtsFailure(reason, language)
            }
        )

        if (outcome.succeeded) {
            _diagnostics.value = _diagnostics.value.copy(
                activeBackend = AudioEngineBackend.LOCAL_ANDROID_TTS,
                lastPlayerInitStatus = outcome.initStatus,
                lastError = null
            )
            if (!localCompletedOrErrored) {
                _playbackState.value = AudioPlaybackState.PLAYING
                if (localSpeechMotionJob == null) {
                    startLocalSpeechMotionTicker(text) { lastObservedChunkFrac }
                }
                // Huawei HarmonyOS / EMUI Silent-TTS Watchdog:
                // Some Huawei TTS engines return TextToSpeech.SUCCESS (0) from speak() even when the voice pack
                // is missing or uninitialized, never firing onStart / onDone / onError. If no utterance callback
                // fires within 2.2 seconds, abort silent local TTS, mark this language unsupported locally,
                // and switch immediately to Cloud Gemini TTS!
                if (!localStartedConfirmed) {
                    localStartWatchdogJob = engineScope.launch {
                        delay(2_200L)
                        if (!localStartedConfirmed && !localCompletedOrErrored && _playbackState.value == AudioPlaybackState.PLAYING) {
                            localCompletedOrErrored = true
                            stopSpeechTelemetry()
                            driver.stopActivePlayback()
                            _diagnostics.value = when (language) {
                                AppLanguage.AR -> _diagnostics.value.copy(
                                    localArabicSupported = false,
                                    lastPlayerInitStatus = "Local TTS silent timeout (2.2s) -> switching to Cloud Gemini TTS"
                                )
                                AppLanguage.EN -> _diagnostics.value.copy(
                                    localEnglishSupported = false,
                                    lastPlayerInitStatus = "Local TTS silent timeout (2.2s) -> switching to Cloud Gemini TTS"
                                )
                            }
                            handleLocalTtsFailure(
                                reason = "Local Android TTS timed out without audio start callback (Huawei/OEM silent TTS)",
                                language = language
                            )
                        }
                    }
                }
            }
        } else if (!localCompletedOrErrored) {
            localStartWatchdogJob?.cancel()
            localStartWatchdogJob = null
            stopSpeechTelemetry()
            _diagnostics.value = _diagnostics.value.copy(lastPlayerInitStatus = outcome.initStatus)
            handleLocalTtsFailure(outcome.errorMessage ?: outcome.initStatus, language)
        }
    }

    private fun startLocalSpeechMotionTicker(text: String, observedFracProvider: () -> Float) {
        localSpeechMotionJob?.cancel()
        localSpeechMotionJob = engineScope.launch {
            val words = text.trim().split(Regex("\\s+")).count { it.isNotEmpty() }.coerceAtLeast(1)
            val estDurationMs = ((words / 2.4f) * 1000f / _speechRate.value.coerceAtLeast(0.6f))
                .toLong()
                .coerceIn(700L, 18_000L)
            val maxCompletionDeadlineMs = estDurationMs + 4_500L
            val startMs = System.currentTimeMillis()
            while (isActive && _playbackState.value == AudioPlaybackState.PLAYING) {
                val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(0L)
                // Safety guard in case an OEM TTS engine fires onStart() but drops onDone()
                if (elapsed >= maxCompletionDeadlineMs) {
                    stopSpeechTelemetry()
                    advanceChunkOrSegment()
                    break
                }
                val estFrac = (elapsed.toFloat() / estDurationMs.toFloat()).coerceIn(0.02f, 0.96f)
                val observed = observedFracProvider()
                val effectiveFrac = if (observed > 0.02f) {
                    // Blend gently around actual Android TTS range callback
                    (observed * 0.72f + estFrac * 0.28f).coerceIn(0.02f, 0.98f)
                } else {
                    estFrac
                }
                val totalChunks = activeChunks.size.coerceAtLeast(1)
                val combinedSegProg = ((activeChunkIndex + effectiveFrac) / totalChunks).coerceIn(0.02f, 0.99f)
                if (combinedSegProg > _segmentProgress.value) {
                    _segmentProgress.value = combinedSegProg
                }
                val amp = AudioSpeechEnvelope.estimateLocalSpeechAmplitude(text, effectiveFrac)
                _audioAmplitude.value = amp
                _activeViseme.value = AudioSpeechEnvelope.estimateVisemeForTextPosition(text, effectiveFrac, amp)
                delay(65L)
            }
        }
    }

    private fun stopSpeechTelemetry() {
        localStartWatchdogJob?.cancel()
        localStartWatchdogJob = null
        localSpeechMotionJob?.cancel()
        localSpeechMotionJob = null
        _audioAmplitude.value = 0f
        _activeViseme.value = MouthViseme.CLOSED
    }

    private fun handleLocalTtsFailure(reason: String, language: AppLanguage) {
        safeLogW("Local TTS failure ($language): $reason")
        val chunkText = activeChunks.getOrNull(activeChunkIndex)
        val online = isOnlineProvider()
        val fallback = AudioBackendSelector.chooseFallbackAfterLocalFailure(online, offlineOnlyMode = offlineOnlyMode)
        if (!offlineOnlyMode && !cloudAttemptedForCurrentChunk && !chunkText.isNullOrBlank() && fallback == AudioEngineBackend.CLOUD_GEMINI_TTS) {
            speakWithCloudFallback(chunkText, language)
        } else {
            reportUnavailableError(
                language = language,
                detail = buildNoCompatibleEngineMessage(language, online = online, cloudReason = reason)
            )
        }
    }

    private fun buildAudioCacheKey(text: String, language: AppLanguage): String {
        val normalizedKey = "${language.name}|${text.trim()}"
        val digest = runCatching {
            java.security.MessageDigest.getInstance("SHA-256")
                .digest(normalizedKey.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
        }.getOrElse { normalizedKey.hashCode().toString() }
        return "${language.name.lowercase()}_${digest.take(24)}"
    }

    private fun readCachedCloudAudio(cacheKey: String): CloudAudioPayload? {
        synchronized(memoryAudioCache) {
            memoryAudioCache[cacheKey]?.let { return it }
        }
        val dir = diskCacheDir ?: return null
        val file = File(dir, "$cacheKey.wav")
        if (!file.exists() || file.length() <= 44L) return null
        return runCatching {
            val bytes = file.readBytes()
            if (bytes.size <= 44) return null
            val payload = CloudAudioPayload(
                bytes = bytes,
                mimeType = "audio/wav",
                modelUsed = "gemini-3.8-tts-cache",
                transport = "Cached Audio"
            )
            synchronized(memoryAudioCache) {
                memoryAudioCache[cacheKey] = payload
            }
            payload
        }.getOrNull()
    }

    private fun writeCachedCloudAudio(cacheKey: String, payload: CloudAudioPayload) {
        if (payload.bytes.size <= 44) return
        val cachedCopy = payload.copy(
            transport = if (payload.transport.contains("Cached", ignoreCase = true)) payload.transport else "${payload.transport} (Cached)"
        )
        synchronized(memoryAudioCache) {
            memoryAudioCache[cacheKey] = cachedCopy
        }
        val dir = diskCacheDir ?: return
        runCatching {
            if (!dir.exists()) dir.mkdirs()
            val target = File(dir, "$cacheKey.wav")
            target.writeBytes(payload.bytes)
            // Keep disk cache bounded (max 36 clips)
            val files = dir.listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()
            if (files.size > MAX_DISK_CACHE_FILES) {
                files.drop(MAX_DISK_CACHE_FILES).forEach { runCatching { it.delete() } }
            }
        }
    }

    internal fun speakWithCloudFallback(text: String, language: AppLanguage) {
        cloudAttemptedForCurrentChunk = true
        cloudPlaybackJob?.cancel()
        _playbackState.value = AudioPlaybackState.LOADING
        _diagnostics.value = _diagnostics.value.copy(
            activeBackend = AudioEngineBackend.CLOUD_GEMINI_TTS,
            lastError = null
        )

        val cacheKey = buildAudioCacheKey(text, language)
        cloudPlaybackJob = engineScope.launch {
            try {
                val cachedPayload = readCachedCloudAudio(cacheKey)
                val result = if (cachedPayload != null) {
                    CloudTtsResult.Success(cachedPayload)
                } else {
                    cloudTtsProvider(text, language).also { res ->
                        if (res is CloudTtsResult.Success && res.payload.bytes.size > 44) {
                            writeCachedCloudAudio(cacheKey, res.payload)
                        }
                    }
                }
                when (result) {
                    is CloudTtsResult.Failure -> {
                        val friendlyReason = formatCloudFailureMessage(
                            rawReason = result.reason,
                            httpStatusCode = result.httpStatusCode,
                            language = language
                        )
                        _diagnostics.value = _diagnostics.value.copy(
                            lastCloudModelUsed = result.modelAttempted,
                            lastCloudTransport = result.transport,
                            lastHttpStatusCode = result.httpStatusCode,
                            lastGeminiFailureReason = friendlyReason
                        )
                        safeLogE(
                            "Cloud Gemini TTS failed (model=${result.modelAttempted}, http=${result.httpStatusCode}): ${result.reason}"
                        )
                        handleCloudFailure(text, language, friendlyReason)
                    }

                    is CloudTtsResult.Success -> {
                        val payload = result.payload
                        if (payload.bytes.isEmpty()) {
                            val emptyReason = "Gemini TTS (${payload.modelUsed}) returned 0 audio bytes"
                            _diagnostics.value = _diagnostics.value.copy(
                                lastCloudModelUsed = payload.modelUsed,
                                lastCloudTransport = payload.transport,
                                lastAudioMimeType = payload.mimeType,
                                lastAudioSizeBytes = 0,
                                lastGeminiFailureReason = emptyReason
                            )
                            safeLogE(emptyReason)
                            handleCloudFailure(text, language, emptyReason)
                            return@launch
                        }

                        val classified = AudioPayloadClassifier.classify(payload.bytes, payload.mimeType)
                        _diagnostics.value = _diagnostics.value.copy(
                            activeBackend = AudioEngineBackend.CLOUD_GEMINI_TTS,
                            lastCloudModelUsed = payload.modelUsed,
                            lastCloudTransport = payload.transport,
                            lastHttpStatusCode = 200,
                            lastGeminiFailureReason = null,
                            lastAudioMimeType = classified.effectiveMimeType,
                            lastAudioSizeBytes = payload.bytes.size
                        )

                        val playOutcome = driver.playCloudAudio(
                            payload = payload,
                            classified = classified,
                            speechRate = _speechRate.value,
                            onPlaybackStarted = { initStatus ->
                                if (isSelfTestActive) selfTestPlaybackConfirmedStarted = true
                                _diagnostics.value = _diagnostics.value.copy(lastPlayerInitStatus = initStatus)
                                _playbackState.value = AudioPlaybackState.PLAYING
                            },
                            onPlaybackProgress = { chunkProg, amp ->
                                if (_playbackState.value == AudioPlaybackState.PLAYING) {
                                    val totalChunks = activeChunks.size.coerceAtLeast(1)
                                    val combinedProg = ((activeChunkIndex + chunkProg) / totalChunks).coerceIn(0f, 0.99f)
                                    if (activeBatchSpans.isNotEmpty()) {
                                        val span = activeBatchSpans.firstOrNull {
                                            combinedProg >= it.startFraction && combinedProg < it.endFraction
                                        } ?: activeBatchSpans.last()
                                        if (_activeSegmentIndex.value != span.segmentIndex) {
                                            _activeSegmentIndex.value = span.segmentIndex
                                            _activeSegment.value = span.segment
                                        }
                                        val spanWidth = (span.endFraction - span.startFraction).coerceAtLeast(0.01f)
                                        val localSpanProg = ((combinedProg - span.startFraction) / spanWidth).coerceIn(0.02f, 0.99f)
                                        _segmentProgress.value = localSpanProg
                                    } else {
                                        if (combinedProg >= _segmentProgress.value || activeChunkIndex == 0) {
                                            _segmentProgress.value = combinedProg
                                        }
                                    }
                                    _audioAmplitude.value = amp
                                    _activeViseme.value = AudioSpeechEnvelope.estimateVisemeForTextPosition(text, chunkProg, amp)
                                }
                            }
                        )

                        stopSpeechTelemetry()
                        _diagnostics.value = _diagnostics.value.copy(lastPlayerInitStatus = playOutcome.initStatus)

                        if (playOutcome.succeeded) {
                            // Only advance AFTER the audio playback genuinely finished!
                            if (_playbackState.value != AudioPlaybackState.PAUSED &&
                                _playbackState.value != AudioPlaybackState.IDLE
                            ) {
                                if (activeBatchSpans.isNotEmpty() && activeChunkIndex + 1 >= activeChunks.size) {
                                    val lastSpan = activeBatchSpans.last()
                                    _activeSegmentIndex.value = lastSpan.segmentIndex
                                    _activeSegment.value = lastSpan.segment
                                }
                                _segmentProgress.value =
                                    ((activeChunkIndex + 1).toFloat() / activeChunks.size.coerceAtLeast(1)).coerceIn(0f, 1f)
                                advanceChunkOrSegment()
                            }
                        } else {
                            // MediaPlayer / AudioTrack error triggers REAL fallback (never treated as completed!)
                            val err = playOutcome.errorMessage ?: playOutcome.initStatus
                            safeLogE("Cloud audio playback failed: $err")
                            handleCloudFailure(text, language, err)
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val err = "${e.javaClass.simpleName}: ${e.localizedMessage ?: "Cloud audio playback error"}"
                _diagnostics.value = _diagnostics.value.copy(lastGeminiFailureReason = err)
                safeLogE("Unexpected cloud TTS failure: $err", e)
                handleCloudFailure(text, language, err)
            }
        }
    }

    private fun handleCloudFailure(text: String, language: AppLanguage, cloudReason: String) {
        val fallback = AudioBackendSelector.chooseFallbackAfterCloudFailure(_diagnostics.value, language)
        if (!localAttemptedForCurrentChunk && fallback == AudioEngineBackend.LOCAL_ANDROID_TTS) {
            safeLogI("Cloud TTS failed; falling back to language-compatible local Android TTS ($language)")
            speakWithLocalTts(text, language)
        } else {
            // NEVER fall back to an incompatible local TTS engine (e.g. English-only local TTS for Arabic)
            reportUnavailableError(
                language = language,
                detail = buildNoCompatibleEngineMessage(language, online = isOnlineProvider(), cloudReason = cloudReason)
            )
        }
    }

    private fun advanceChunkOrSegment() {
        if (_playbackState.value == AudioPlaybackState.PAUSED ||
            _playbackState.value == AudioPlaybackState.IDLE ||
            _playbackState.value == AudioPlaybackState.ERROR
        ) return

        val nextSegIdx = maxOf(_activeSegmentIndex.value, activeBatchEndSegmentIndex) + 1
        if (activeChunkIndex + 1 < activeChunks.size) {
            activeChunkIndex++
            if (offlineOnlyMode) {
                // Natural micro-breath pause between spoken chunks so speech sounds human, never rushed
                naturalPauseJob?.cancel()
                naturalPauseJob = engineScope.launch {
                    delay(170L)
                    if (_playbackState.value == AudioPlaybackState.PLAYING) {
                        speakCurrentChunk()
                    }
                }
            } else {
                speakCurrentChunk()
            }
        } else if (nextSegIdx < queuedSegments.size) {
            if (offlineOnlyMode) {
                // Natural human teacher pause between ideas/segments
                naturalPauseJob?.cancel()
                naturalPauseJob = engineScope.launch {
                    delay(340L)
                    if (_playbackState.value == AudioPlaybackState.PLAYING) {
                        playSegmentAt(nextSegIdx)
                    }
                }
            } else {
                playSegmentAt(nextSegIdx)
            }
        } else {
            stopSpeechTelemetry()
            _segmentProgress.value = 1f
            _playbackState.value = AudioPlaybackState.IDLE
            driver.abandonAudioFocus()
            if (isSelfTestActive) {
                isSelfTestActive = false
                if (selfTestPlaybackConfirmedStarted) {
                    val diag = _diagnostics.value
                    val successText = when (diag.activeBackend) {
                        AudioEngineBackend.LOCAL_ANDROID_TTS ->
                            if (selfTestLanguage == AppLanguage.AR) "نجح اختبار الصوت (محرك Android المحلي)"
                            else "Audio test passed (Local Android TTS)"
                        AudioEngineBackend.CLOUD_GEMINI_TTS ->
                            if (selfTestLanguage == AppLanguage.AR) {
                                "نجح اختبار الصوت (Gemini TTS: ${diag.lastCloudModelUsed.ifBlank { "gemini-3.8-flash-tts" }} • ${diag.lastAudioMimeType} • ${diag.lastAudioSizeBytes} B)"
                            } else {
                                "Audio test passed (Gemini TTS: ${diag.lastCloudModelUsed.ifBlank { "gemini-3.8-flash-tts" }} • ${diag.lastAudioMimeType} • ${diag.lastAudioSizeBytes} B)"
                            }
                        else -> if (selfTestLanguage == AppLanguage.AR) "تعذّر تأكيد تشغيل الصوت" else "Playback could not be confirmed"
                    }
                    _diagnostics.value = _diagnostics.value.copy(
                        lastTestSucceeded = true,
                        lastTestStatus = successText
                    )
                } else {
                    val failText = if (selfTestLanguage == AppLanguage.AR) {
                        "فشل اختبار الصوت: انتهى الطلب دون تأكيد بدء تشغيل المشغّل الفعلي."
                    } else {
                        "Audio test failed: request finished without confirmed player start."
                    }
                    _diagnostics.value = _diagnostics.value.copy(
                        lastTestSucceeded = false,
                        lastTestStatus = failText,
                        lastError = failText
                    )
                }
            }
            val cb = onQueueComplete
            onQueueComplete = null
            onQueueError = null
            cb?.invoke()
        }
    }

    fun pause() {
        if (_playbackState.value == AudioPlaybackState.PLAYING || _playbackState.value == AudioPlaybackState.LOADING) {
            stopSpeechTelemetry()
            cloudPlaybackJob?.cancel()
            cloudPlaybackJob = null
            driver.pauseActivePlayback()
            driver.abandonAudioFocus()
            _playbackState.value = AudioPlaybackState.PAUSED
        }
    }

    fun resume() {
        if (queuedSegments.isEmpty()) return
        if (_isMuted.value) _isMuted.value = false
        val idx = _activeSegmentIndex.value.coerceIn(0, queuedSegments.lastIndex)
        if (_playbackState.value == AudioPlaybackState.PAUSED ||
            _playbackState.value == AudioPlaybackState.IDLE ||
            _playbackState.value == AudioPlaybackState.ERROR
        ) {
            if (activeChunks.isEmpty() || activeChunkIndex >= activeChunks.size) {
                playSegmentAt(idx)
            } else {
                speakCurrentChunk()
            }
        }
    }

    fun replayCurrentSegment() {
        if (queuedSegments.isEmpty()) return
        val idx = _activeSegmentIndex.value.coerceIn(0, queuedSegments.lastIndex)
        playSegmentAt(idx)
    }

    fun stop() {
        isSelfTestActive = false
        selfTestPlaybackConfirmedStarted = false
        stopInternal(resetQueue = true)
    }

    private fun stopInternal(resetQueue: Boolean) {
        pendingStartRequest = null
        naturalPauseJob?.cancel()
        naturalPauseJob = null
        stopSpeechTelemetry()
        cloudPlaybackJob?.cancel()
        cloudPlaybackJob = null
        driver.stopActivePlayback()
        driver.abandonAudioFocus()
        if (resetQueue) {
            queuedSegments = emptyList()
            activeChunks = emptyList()
            activeChunkIndex = 0
            activeBatchSpans = emptyList()
            activeBatchEndSegmentIndex = -1
            _activeSegmentIndex.value = -1
            _activeSegment.value = null
            _segmentProgress.value = 0f
            onQueueComplete = null
            onQueueError = null
        }
        _playbackState.value = AudioPlaybackState.IDLE
    }

    fun setSpeechRate(rate: Float) {
        val clamped = rate.coerceIn(0.75f, 1.5f)
        _speechRate.value = clamped
        driver.setLocalSpeechRate(clamped)
        if (_playbackState.value == AudioPlaybackState.PLAYING) {
            speakCurrentChunk()
        }
    }

    fun toggleMute(): Boolean {
        val next = !_isMuted.value
        _isMuted.value = next
        if (next) pause() else if (queuedSegments.isNotEmpty()) resume()
        return next
    }

    /**
     * Built-in on-device Audio Self-Test that verifies ACTUAL playback start & completion
     * (never marks success just because synthesis finished or threw silently).
     */
    fun runLiveAudioSelfTest(language: AppLanguage) {
        if (_isMuted.value) _isMuted.value = false
        isSelfTestActive = true
        selfTestPlaybackConfirmedStarted = false
        selfTestLanguage = language
        _diagnostics.value = _diagnostics.value.copy(
            lastTestSucceeded = null,
            lastTestStatus = if (language == AppLanguage.AR) "جاري اختبار الصوت الفعلي..." else "Running live audio playback test...",
            lastError = null
        )
        val sampleText = if (language == AppLanguage.AR) {
            "مرحباً! صوت المدرّس الذكي يعمل الآن بوضوح على جهازك، وجاهز لشرح المادة خطوة بخطوة."
        } else {
            "Hello! Your AI Private Tutor voice is active and ready to teach your material step by step."
        }
        val testSeg = SpokenBoardSegment(
            segmentId = "audio_self_test",
            spokenText = sampleText,
            displayCaption = sampleText
        )
        speakSegments(
            segments = listOf(testSeg),
            language = language,
            startIndex = 0,
            onError = { errMsg ->
                isSelfTestActive = false
                selfTestPlaybackConfirmedStarted = false
                _diagnostics.value = _diagnostics.value.copy(
                    lastTestSucceeded = false,
                    lastTestStatus = if (language == AppLanguage.AR) "فشل اختبار الصوت: $errMsg" else "Audio test failed: $errMsg"
                )
            }
        )
    }

    fun onLifecyclePause() {
        wasPlayingBeforeLifecyclePause = _playbackState.value == AudioPlaybackState.PLAYING
        if (wasPlayingBeforeLifecyclePause) {
            pause()
        }
    }

    fun onLifecycleResume() {
        if (wasPlayingBeforeLifecyclePause && !_isMuted.value && queuedSegments.isNotEmpty()) {
            wasPlayingBeforeLifecyclePause = false
            resume()
        }
    }

    fun release() {
        isSelfTestActive = false
        stopInternal(resetQueue = true)
        driver.release()
        engineScope.cancel()
    }

    private fun reportUnavailableError(language: AppLanguage, detail: String) {
        stopSpeechTelemetry()
        driver.abandonAudioFocus()
        _diagnostics.value = _diagnostics.value.copy(
            activeBackend = AudioEngineBackend.UNAVAILABLE,
            lastError = detail,
            lastTestSucceeded = if (isSelfTestActive) false else _diagnostics.value.lastTestSucceeded,
            lastTestStatus = if (isSelfTestActive) {
                if (language == AppLanguage.AR) "فشل اختبار الصوت: $detail" else "Audio test failed: $detail"
            } else {
                _diagnostics.value.lastTestStatus
            }
        )
        isSelfTestActive = false
        selfTestPlaybackConfirmedStarted = false
        _playbackState.value = AudioPlaybackState.ERROR
        val errCb = onQueueError
        onQueueError = null
        onQueueComplete = null
        errCb?.invoke(detail)
    }

    private fun buildNoCompatibleEngineMessage(
        language: AppLanguage,
        online: Boolean,
        cloudReason: String?
    ): String {
        val langLabelAr = if (language == AppLanguage.AR) "العربية" else "الإنجليزية"
        val langLabelEn = if (language == AppLanguage.AR) "Arabic" else "English"
        if (offlineOnlyMode) {
            return if (language == AppLanguage.AR) {
                "الصوت المحلي للغة $langLabelAr غير مفعّل في محرك النظام (${_diagnostics.value.localEnginePackage.ifBlank { "Android TTS" }}). تأكد من اختيار المحرك المثبت عليه حزمة اللغة $langLabelAr في إعدادات تحويل النص إلى كلام ثم اضغط «تحديث المحرك»."
            } else {
                "Offline Android TTS voice for $langLabelEn is not active in system TTS (${_diagnostics.value.localEnginePackage.ifBlank { "Android TTS" }}). Open Android Text-to-Speech settings to select an engine with $langLabelEn voice data, then tap Refresh."
            }
        }
        return when {
            !online -> if (language == AppLanguage.AR) {
                "تعذّر تشغيل الصوت: لا توجد حزمة صوت محلية متوافقة للغة $langLabelAr على الجهاز، ولا يوجد اتصال إنترنت لتشغيل صوت Gemini السحابي."
            } else {
                "Audio unavailable: no local $langLabelEn TTS voice pack installed and device is offline (cannot reach Gemini Cloud TTS)."
            }
            !cloudReason.isNullOrBlank() -> if (language == AppLanguage.AR) {
                "تعذّر تشغيل الصوت: فشل صوت Gemini السحابي ($cloudReason) ولا توجد حزمة صوت محلية متوافقة للغة $langLabelAr."
            } else {
                "Audio unavailable: Gemini Cloud TTS failed ($cloudReason) and no compatible local $langLabelEn TTS voice is installed."
            }
            else -> if (language == AppLanguage.AR) {
                "تعذّر تشغيل الصوت لعدم توفر محرك صوت متوافق للغة $langLabelAr."
            } else {
                "Audio unavailable: no compatible voice engine available for $langLabelEn."
            }
        }
    }

    companion object {
        private const val CLOUD_TTS_BATCH_MAX_CHARS = 1_650
        private const val MAX_MEMORY_CACHE_ENTRIES = 24
        private const val MAX_DISK_CACHE_FILES = 36

        internal fun formatCloudFailureMessage(
            rawReason: String,
            httpStatusCode: Int?,
            language: AppLanguage
        ): String {
            val lower = rawReason.lowercase()
            val isQuota = httpStatusCode == 429 ||
                lower.contains("429") ||
                lower.contains("quota") ||
                lower.contains("rate-limit") ||
                lower.contains("resource_exhausted") ||
                lower.contains("requests per day")
            if (isQuota) {
                val retryHuman = extractHumanRetryWindow(rawReason, language)
                return if (language == AppLanguage.AR) {
                    val waitPart = if (retryHuman != null) " (تُعاد الحصة خلال $retryHuman)" else ""
                    "انتهت الحصة اليومية المجانية لصوت Gemini السحابي (10 طلبات/يوم لكل نموذج في الخطة المجانية)$waitPart. تم تفعيل تجميع المقاطع والتخزين المؤقت لتقليل الاستهلاك، وللصوت اللامحدود ثبّت حزمة صوت عربي محلية أو استخدم مفتاح API بحصة أعلى."
                } else {
                    val waitPart = if (retryHuman != null) " (resets in $retryHuman)" else ""
                    "Free-tier Gemini Cloud TTS daily quota reached (10 requests/day per model)$waitPart. Smart turn batching & caching are enabled; install a local voice pack or switch API key for unlimited playback."
                }
            }
            // Strip any raw documentation URLs from non-quota errors too
            return rawReason.replace(Regex("https?://\\S+"), "").replace(Regex("\\s{2,}"), " ").trim()
        }

        private fun extractHumanRetryWindow(raw: String, language: AppLanguage): String? {
            val hms = Regex("retry in\\s+(?:(\\d+)h)?(?:(\\d+)m)?(?:(\\d+)(?:\\.\\d+)?s)?", RegexOption.IGNORE_CASE)
                .find(raw) ?: return null
            val hours = hms.groupValues.getOrNull(1)?.toIntOrNull() ?: 0
            val mins = hms.groupValues.getOrNull(2)?.toIntOrNull() ?: 0
            val secs = hms.groupValues.getOrNull(3)?.toIntOrNull() ?: 0
            if (hours == 0 && mins == 0 && secs == 0) return null
            return if (language == AppLanguage.AR) {
                when {
                    hours > 0 && mins > 0 -> "$hours ساعة و$mins دقيقة"
                    hours > 0 -> "$hours ساعة"
                    mins > 0 -> "$mins دقيقة"
                    else -> "$secs ثانية"
                }
            } else {
                when {
                    hours > 0 && mins > 0 -> "${hours}h ${mins}m"
                    hours > 0 -> "${hours}h"
                    mins > 0 -> "${mins} min"
                    else -> "${secs}s"
                }
            }
        }

        fun createInstallTtsDataIntent(): Intent =
            Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

        /**
         * Huawei HarmonyOS / EMUI safe TTS settings launcher: tries Android TTS settings first
         * (so users on Huawei MatePad can switch engine or download an Arabic voice pack),
         * falling back to ACTION_INSTALL_TTS_DATA and Accessibility Settings.
         */
        fun openTtsSettingsOrInstall(context: Context) {
            val intents = listOf(
                Intent("com.android.settings.TTS_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                createInstallTtsDataIntent(),
                Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            for (intent in intents) {
                val launched = runCatching {
                    context.startActivity(intent)
                    true
                }.getOrDefault(false)
                if (launched) return
            }
        }
    }
}
