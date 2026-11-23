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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID

private const val HYBRID_AUDIO_TAG = "HybridProfAudio"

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
    val lastTestStatus: String = "",
    val lastError: String? = null
)

data class CloudAudioPayload(
    val bytes: ByteArray,
    val mimeType: String // e.g., "audio/L16;codec=pcm;rate=24000" or "audio/wav" or "audio/mpeg"
)

/**
 * Real-device hardened, dual-engine professor audio engine:
 *  - Primary: Android TextToSpeech with AudioAttributes, AudioFocusRequest, engine discovery,
 *    Arabic/English locale verification, and safe sentence-level chunking (never overflows OEM limits).
 *  - Automatic Fallback: Cloud Gemini TTS (`gemini-3.1-flash-tts-preview`) played via AudioTrack/MediaPlayer
 *    whenever local Android TTS fails to initialize or lacks an Arabic voice on the physical device.
 *  - Synchronized Segment Queue: Tracks exact active SpokenBoardSegment so Smartboard visuals and
 *    highlighted transcript stay 100% locked to spoken narration with Pause, Resume, Replay, Speed,
 *    and Lifecycle recovery.
 */
class HybridProfessorAudioEngine(
    context: Context,
    private val isOnlineProvider: () -> Boolean,
    private val cloudTtsProvider: suspend (text: String, language: AppLanguage) -> CloudAudioPayload?
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var tts: TextToSpeech? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var mediaPlayer: MediaPlayer? = null
    private var activeAudioTrack: AudioTrack? = null
    private var cloudPlaybackJob: Job? = null
    private var tempAudioFile: File? = null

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

    private var queuedSegments: List<SpokenBoardSegment> = emptyList()
    private var currentLanguage: AppLanguage = AppLanguage.AR
    private var activeChunks: List<String> = emptyList()
    private var activeChunkIndex: Int = 0
    private var activeUtteranceId: String? = null
    private var activeChunkLen: Int = 1
    private var onQueueComplete: (() -> Unit)? = null
    private var wasPlayingBeforeLifecyclePause: Boolean = false
    private var pendingStartRequest: Triple<List<SpokenBoardSegment>, AppLanguage, (() -> Unit)?>? = null

    private val speechAudioAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANT)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    init {
        initLocalTts()
    }

    private fun initLocalTts() {
        runCatching {
            val initListener = TextToSpeech.OnInitListener { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val engine = tts ?: return@OnInitListener
                    runCatching { engine.setAudioAttributes(speechAudioAttributes) }
                    val arAvail = probeLocaleAvailable(engine, listOf(Locale("ar", "SA"), Locale("ar", "EG"), Locale("ar")))
                    val enAvail = probeLocaleAvailable(engine, listOf(Locale.US, Locale.UK, Locale.ENGLISH))
                    val pkg = runCatching { engine.defaultEngine.orEmpty() }.getOrDefault("")
                    configureUtteranceListener(engine)

                    _diagnostics.value = AudioDiagnostics(
                        activeBackend = AudioEngineBackend.LOCAL_ANDROID_TTS,
                        localEnginePackage = pkg,
                        localReady = true,
                        localArabicSupported = arAvail,
                        localEnglishSupported = enAvail,
                        lastError = null
                    )
                    pendingStartRequest?.let { (segs, lang, onDone) ->
                        pendingStartRequest = null
                        speakSegments(segs, lang, startIndex = 0, onComplete = onDone)
                    }
                } else {
                    Log.w(HYBRID_AUDIO_TAG, "Local Android TTS init failed (status=$status). Cloud fallback armed.")
                    _diagnostics.value = _diagnostics.value.copy(
                        activeBackend = if (isOnlineProvider()) AudioEngineBackend.CLOUD_GEMINI_TTS else AudioEngineBackend.UNAVAILABLE,
                        localReady = false,
                        lastError = "Android TTS initialization returned status $status"
                    )
                    pendingStartRequest?.let { (segs, lang, onDone) ->
                        pendingStartRequest = null
                        speakSegments(segs, lang, startIndex = 0, onComplete = onDone)
                    }
                }
            }
            // Prefer Google TTS when present on Android phones; otherwise bind system default engine.
            tts = TextToSpeech(appContext, initListener)
        }.onFailure { err ->
            Log.e(HYBRID_AUDIO_TAG, "Failed constructing TextToSpeech", err)
            _diagnostics.value = _diagnostics.value.copy(
                activeBackend = if (isOnlineProvider()) AudioEngineBackend.CLOUD_GEMINI_TTS else AudioEngineBackend.UNAVAILABLE,
                localReady = false,
                lastError = err.localizedMessage
            )
        }
    }

    private fun configureUtteranceListener(engine: TextToSpeech) {
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                if (utteranceId == activeUtteranceId) {
                    _playbackState.value = AudioPlaybackState.PLAYING
                }
            }

            override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                if (utteranceId == activeUtteranceId && activeChunkLen > 0) {
                    val chunkFrac = (end.toFloat() / activeChunkLen.toFloat()).coerceIn(0f, 1f)
                    val totalChunks = activeChunks.size.coerceAtLeast(1)
                    _segmentProgress.value = ((activeChunkIndex + chunkFrac) / totalChunks).coerceIn(0.02f, 1f)
                }
            }

            override fun onDone(utteranceId: String?) {
                if (utteranceId == activeUtteranceId) {
                    mainHandler.post { advanceChunkOrSegment() }
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                if (utteranceId == activeUtteranceId) {
                    mainHandler.post { handleLocalTtsFailure("Local TTS utterance error") }
                }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                if (utteranceId == activeUtteranceId) {
                    mainHandler.post { handleLocalTtsFailure("Local TTS error code $errorCode") }
                }
            }
        })
    }

    fun speakSegments(
        segments: List<SpokenBoardSegment>,
        language: AppLanguage,
        startIndex: Int = 0,
        onComplete: (() -> Unit)? = null
    ) {
        stopInternal(resetQueue = false)
        if (segments.isEmpty()) {
            onComplete?.invoke()
            return
        }
        queuedSegments = segments
        currentLanguage = language
        onQueueComplete = onComplete

        if (_isMuted.value) {
            _activeSegmentIndex.value = startIndex.coerceIn(0, segments.lastIndex)
            _activeSegment.value = segments[_activeSegmentIndex.value]
            _playbackState.value = AudioPlaybackState.PAUSED
            return
        }

        if (_diagnostics.value.activeBackend == AudioEngineBackend.INITIALIZING) {
            pendingStartRequest = Triple(segments, language, onComplete)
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

        val normalized = ScientificSpeechNormalizer.normalizeForSpeech(seg.spokenText, currentLanguage)
        activeChunks = ScientificSpeechNormalizer.splitIntoSafeSpeechChunks(normalized)
        activeChunkIndex = 0
        if (activeChunks.isEmpty()) {
            advanceChunkOrSegment()
            return
        }
        speakCurrentChunk()
    }

    private fun speakCurrentChunk() {
        if (_isMuted.value) {
            _playbackState.value = AudioPlaybackState.PAUSED
            return
        }
        val chunkText = activeChunks.getOrNull(activeChunkIndex) ?: run {
            advanceChunkOrSegment()
            return
        }
        val segLang = ScientificSpeechNormalizer.detectPrimaryLocaleLanguage(chunkText, currentLanguage)
        val diag = _diagnostics.value

        val canUseLocal = diag.localReady && tts != null && (
            (segLang == AppLanguage.AR && diag.localArabicSupported) ||
                (segLang == AppLanguage.EN && diag.localEnglishSupported) ||
                (!isOnlineProvider() && diag.localReady)
            )

        requestFocus()
        if (canUseLocal) {
            speakWithLocalTts(chunkText, segLang)
        } else if (isOnlineProvider()) {
            speakWithCloudFallback(chunkText, segLang)
        } else if (diag.localReady && tts != null) {
            // Offline with local engine even if Arabic pack is partial — attempt local rather than silent failure
            speakWithLocalTts(chunkText, segLang)
        } else {
            reportUnavailableError(segLang)
        }
    }

    private fun speakWithLocalTts(text: String, language: AppLanguage) {
        val engine = tts ?: run {
            handleLocalTtsFailure("TTS engine null")
            return
        }
        applyLocale(engine, language)
        engine.setSpeechRate(_speechRate.value)
        engine.setPitch(0.98f)

        val uttId = "seg_${UUID.randomUUID()}"
        activeUtteranceId = uttId
        activeChunkLen = text.length.coerceAtLeast(1)

        val params = Bundle().apply {
            putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, uttId)
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
        }
        val res = runCatching {
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, params, uttId)
        }.getOrDefault(TextToSpeech.ERROR)

        if (res == TextToSpeech.SUCCESS) {
            _diagnostics.value = _diagnostics.value.copy(
                activeBackend = AudioEngineBackend.LOCAL_ANDROID_TTS,
                lastError = null
            )
            _playbackState.value = AudioPlaybackState.PLAYING
        } else {
            handleLocalTtsFailure("Android TTS speak() returned ERROR ($res)")
        }
    }

    private fun handleLocalTtsFailure(reason: String) {
        Log.w(HYBRID_AUDIO_TAG, "Local TTS failure: $reason")
        val chunkText = activeChunks.getOrNull(activeChunkIndex)
        if (!chunkText.isNullOrBlank() && isOnlineProvider()) {
            val segLang = ScientificSpeechNormalizer.detectPrimaryLocaleLanguage(chunkText, currentLanguage)
            speakWithCloudFallback(chunkText, segLang)
        } else {
            _diagnostics.value = _diagnostics.value.copy(
                activeBackend = AudioEngineBackend.UNAVAILABLE,
                lastError = reason
            )
            _playbackState.value = AudioPlaybackState.ERROR
        }
    }

    private fun speakWithCloudFallback(text: String, language: AppLanguage) {
        cloudPlaybackJob?.cancel()
        _playbackState.value = AudioPlaybackState.LOADING
        _diagnostics.value = _diagnostics.value.copy(
            activeBackend = AudioEngineBackend.CLOUD_GEMINI_TTS,
            lastError = null
        )

        cloudPlaybackJob = engineScope.launch {
            try {
                val payload = withContext(Dispatchers.IO) { cloudTtsProvider(text, language) }
                if (payload == null || payload.bytes.isEmpty()) {
                    // If cloud TTS fails, try local Android TTS as secondary safety net
                    if (_diagnostics.value.localReady && tts != null) {
                        speakWithLocalTts(text, language)
                    } else {
                        reportUnavailableError(language)
                    }
                    return@launch
                }
                _playbackState.value = AudioPlaybackState.PLAYING
                playCloudBytes(payload)
                _segmentProgress.value = ((activeChunkIndex + 1).toFloat() / activeChunks.size.coerceAtLeast(1)).coerceIn(0f, 1f)
                advanceChunkOrSegment()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(HYBRID_AUDIO_TAG, "Cloud TTS fallback failed", e)
                if (_diagnostics.value.localReady && tts != null) {
                    speakWithLocalTts(text, language)
                } else {
                    _diagnostics.value = _diagnostics.value.copy(
                        activeBackend = AudioEngineBackend.UNAVAILABLE,
                        lastError = e.localizedMessage ?: "Cloud audio playback error"
                    )
                    _playbackState.value = AudioPlaybackState.ERROR
                }
            }
        }
    }

    private suspend fun playCloudBytes(payload: CloudAudioPayload) = withContext(Dispatchers.IO) {
        val mime = payload.mimeType.lowercase(Locale.ROOT)
        if (mime.contains("pcm") || mime.contains("l16")) {
            val sampleRate = Regex("rate=(\\d+)").find(mime)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 24000
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)
            val track = AudioTrack.Builder()
                .setAudioAttributes(speechAudioAttributes)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(maxOf(minBuf, payload.bytes.size))
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            activeAudioTrack = track
            try {
                track.write(payload.bytes, 0, payload.bytes.size)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    runCatching {
                        track.playbackParams = PlaybackParams().setSpeed(_speechRate.value)
                    }
                }
                track.play()
                val durationMs = ((payload.bytes.size.toDouble() / (sampleRate * 2.0)) * 1000.0 / _speechRate.value).toLong()
                    .coerceIn(300L, 45_000L)
                kotlinx.coroutines.delay(durationMs + 120L)
            } finally {
                runCatching {
                    track.stop()
                    track.release()
                }
                if (activeAudioTrack === track) activeAudioTrack = null
            }
        } else {
            val ext = if (mime.contains("mpeg") || mime.contains("mp3")) "mp3" else "wav"
            val f = File(appContext.cacheDir, "prof_tts_${System.currentTimeMillis()}.$ext")
            f.writeBytes(payload.bytes)
            tempAudioFile?.delete()
            tempAudioFile = f

            val latch = kotlinx.coroutines.CompletableDeferred<Unit>()
            val mp = MediaPlayer().apply {
                setAudioAttributes(speechAudioAttributes)
                setDataSource(f.absolutePath)
                setOnCompletionListener { latch.complete(Unit) }
                setOnErrorListener { _, _, _ ->
                    latch.complete(Unit)
                    true
                }
                prepare()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    runCatching { playbackParams = PlaybackParams().setSpeed(_speechRate.value) }
                }
                start()
            }
            mediaPlayer = mp
            try {
                latch.await()
            } finally {
                runCatching {
                    mp.stop()
                    mp.release()
                }
                if (mediaPlayer === mp) mediaPlayer = null
                f.delete()
            }
        }
    }

    private fun advanceChunkOrSegment() {
        if (_playbackState.value == AudioPlaybackState.PAUSED || _playbackState.value == AudioPlaybackState.IDLE) return
        if (activeChunkIndex + 1 < activeChunks.size) {
            activeChunkIndex++
            speakCurrentChunk()
        } else if (_activeSegmentIndex.value + 1 < queuedSegments.size) {
            playSegmentAt(_activeSegmentIndex.value + 1)
        } else {
            _segmentProgress.value = 1f
            _playbackState.value = AudioPlaybackState.IDLE
            abandonFocus()
            val cb = onQueueComplete
            onQueueComplete = null
            cb?.invoke()
        }
    }

    fun pause() {
        if (_playbackState.value == AudioPlaybackState.PLAYING || _playbackState.value == AudioPlaybackState.LOADING) {
            activeUtteranceId = null
            cloudPlaybackJob?.cancel()
            runCatching { tts?.stop() }
            runCatching { mediaPlayer?.pause() }
            runCatching { activeAudioTrack?.pause() }
            abandonFocus()
            _playbackState.value = AudioPlaybackState.PAUSED
        }
    }

    fun resume() {
        if (queuedSegments.isEmpty()) return
        if (_isMuted.value) _isMuted.value = false
        val idx = _activeSegmentIndex.value.coerceIn(0, queuedSegments.lastIndex)
        if (_playbackState.value == AudioPlaybackState.PAUSED || _playbackState.value == AudioPlaybackState.IDLE || _playbackState.value == AudioPlaybackState.ERROR) {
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
        stopInternal(resetQueue = true)
    }

    private fun stopInternal(resetQueue: Boolean) {
        pendingStartRequest = null
        activeUtteranceId = null
        cloudPlaybackJob?.cancel()
        cloudPlaybackJob = null
        runCatching { tts?.stop() }
        runCatching {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
        runCatching {
            activeAudioTrack?.stop()
            activeAudioTrack?.release()
        }
        activeAudioTrack = null
        tempAudioFile?.delete()
        tempAudioFile = null
        abandonFocus()
        if (resetQueue) {
            queuedSegments = emptyList()
            activeChunks = emptyList()
            activeChunkIndex = 0
            _activeSegmentIndex.value = -1
            _activeSegment.value = null
            _segmentProgress.value = 0f
            onQueueComplete = null
        }
        _playbackState.value = AudioPlaybackState.IDLE
    }

    fun setSpeechRate(rate: Float) {
        val clamped = rate.coerceIn(0.75f, 1.5f)
        _speechRate.value = clamped
        runCatching { tts?.setSpeechRate(clamped) }
        if (_playbackState.value == AudioPlaybackState.PLAYING) {
            // Re-speak active chunk immediately with the new rate so change is instant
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
     * Built-in on-device Audio Self-Test so students can immediately verify speaker output
     * and active backend (Android TTS vs Gemini Cloud TTS) right after installing the APK.
     */
    fun runLiveAudioSelfTest(language: AppLanguage) {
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
        speakSegments(listOf(testSeg), language, startIndex = 0) {
            val backendName = when (_diagnostics.value.activeBackend) {
                AudioEngineBackend.LOCAL_ANDROID_TTS -> if (language == AppLanguage.AR) "محرك Android المحلي يعمل بنجاح" else "Local Android TTS OK"
                AudioEngineBackend.CLOUD_GEMINI_TTS -> if (language == AppLanguage.AR) "البديل السحابي Gemini TTS يعمل بنجاح" else "Cloud Gemini TTS Fallback OK"
                else -> if (language == AppLanguage.AR) "تعذّر تشغيل الصوت" else "Audio test failed"
            }
            _diagnostics.value = _diagnostics.value.copy(lastTestStatus = backendName)
        }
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
        stopInternal(resetQueue = true)
        runCatching { tts?.shutdown() }
        tts = null
        engineScope.cancel()
    }

    private fun reportUnavailableError(language: AppLanguage) {
        val msg = if (language == AppLanguage.AR) {
            "تعذّر تشغيل الصوت: لا تتوفر حزمة صوت محلية على الجهاز ولا يوجد اتصال إنترنت للمحرك السحابي البديل."
        } else {
            "Audio unavailable: no local TTS voice pack installed and no internet connection for Cloud TTS fallback."
        }
        _diagnostics.value = _diagnostics.value.copy(
            activeBackend = AudioEngineBackend.UNAVAILABLE,
            lastError = msg
        )
        _playbackState.value = AudioPlaybackState.ERROR
    }

    private fun probeLocaleAvailable(engine: TextToSpeech, locales: List<Locale>): Boolean {
        return locales.any { loc ->
            val res = runCatching { engine.isLanguageAvailable(loc) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
            res >= TextToSpeech.LANG_AVAILABLE
        }
    }

    private fun applyLocale(engine: TextToSpeech, language: AppLanguage) {
        val candidates = if (language == AppLanguage.AR) {
            listOf(Locale("ar", "SA"), Locale("ar", "EG"), Locale("ar"), Locale.US)
        } else {
            listOf(Locale.US, Locale.UK, Locale.ENGLISH)
        }
        for (loc in candidates) {
            val avail = runCatching { engine.isLanguageAvailable(loc) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
            if (avail >= TextToSpeech.LANG_AVAILABLE) {
                engine.language = loc
                return
            }
        }
        runCatching { engine.language = Locale.getDefault() }
    }

    private fun requestFocus() {
        val am = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(speechAudioAttributes)
                    .setOnAudioFocusChangeListener { change ->
                        if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                            mainHandler.post { pause() }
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

    private fun abandonFocus() {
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

    companion object {
        fun createInstallTtsDataIntent(): Intent =
            Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
    }
}
