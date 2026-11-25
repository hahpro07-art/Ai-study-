package com.example.domain.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.core.AppLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

private const val VOICE_TAG = "ProfessorVoice"

/**
 * Lifecycle-safe Android TextToSpeech controller for the Interactive Professor Smartboard.
 * Automatically selects Arabic or English speech synthesis based on spoken content and exposes
 * real-time speech progress so board handwriting stays synchronized with the professor's voice.
 */
class ProfessorTtsEngine(context: Context) {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null

    private val _isReady = MutableStateFlow(false)
    val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _isMuted = MutableStateFlow(false)
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    private val _speechRate = MutableStateFlow(1.0f)
    val speechRate: StateFlow<Float> = _speechRate.asStateFlow()

    private val _spokenProgress = MutableStateFlow(0f)
    val spokenProgress: StateFlow<Float> = _spokenProgress.asStateFlow()

    private var activeUtteranceId: String? = null
    private var activeTotalChars: Int = 1
    private var onCurrentDoneCallback: (() -> Unit)? = null
    private var pendingSpeech: Triple<String, AppLanguage, (() -> Unit)?>? = null

    private val speechAudioAttributes: android.media.AudioAttributes = android.media.AudioAttributes.Builder()
        .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    init {
        tts = TextToSpeech(appContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val engine = tts ?: return@TextToSpeech
                runCatching { engine.setAudioAttributes(speechAudioAttributes) }
                val defaultPkg = runCatching { engine.defaultEngine.orEmpty() }.getOrDefault("")
                val arAvail = runCatching {
                    engine.isLanguageAvailable(Locale.forLanguageTag("ar-SA")) >= TextToSpeech.LANG_AVAILABLE ||
                        engine.isLanguageAvailable(Locale.forLanguageTag("ar")) >= TextToSpeech.LANG_AVAILABLE
                }.getOrDefault(false) && !defaultPkg.contains("pico", ignoreCase = true)

                if (!arAvail) {
                    val installed = runCatching { engine.engines?.mapNotNull { it.name }.orEmpty() }.getOrDefault(emptyList())
                    val altPkg = listOf("com.google.android.tts", "com.samsung.SMT", "com.microsoft.tts")
                        .firstOrNull { it in installed && it != defaultPkg }
                    if (!altPkg.isNullOrBlank()) {
                        var altEngine: TextToSpeech? = null
                        altEngine = TextToSpeech(appContext, { altStatus ->
                            val candidate = altEngine
                            if (altStatus == TextToSpeech.SUCCESS && candidate != null) {
                                runCatching { candidate.setAudioAttributes(speechAudioAttributes) }
                                val old = tts
                                tts = candidate
                                runCatching { old?.shutdown() }
                                attachProgressListener(candidate)
                            } else {
                                runCatching { candidate?.shutdown() }
                                attachProgressListener(engine)
                            }
                        }, altPkg)
                        return@TextToSpeech
                    }
                }
                attachProgressListener(engine)
            } else {
                Log.w(VOICE_TAG, "TextToSpeech init failed with status $status")
                _isReady.value = false
            }
        }
    }

    private fun attachProgressListener(engine: TextToSpeech) {
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                if (utteranceId == activeUtteranceId) {
                    _isSpeaking.value = true
                    _spokenProgress.value = 0.02f
                }
            }

            override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                if (utteranceId == activeUtteranceId && activeTotalChars > 0) {
                    val ratio = (end.toFloat() / activeTotalChars.toFloat()).coerceIn(0.02f, 1f)
                    _spokenProgress.value = ratio
                }
            }

            override fun onDone(utteranceId: String?) {
                if (utteranceId == activeUtteranceId) {
                    _isSpeaking.value = false
                    _spokenProgress.value = 1f
                    val cb = onCurrentDoneCallback
                    onCurrentDoneCallback = null
                    if (cb != null) mainHandler.post { cb() }
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                if (utteranceId == activeUtteranceId) {
                    _isSpeaking.value = false
                    onCurrentDoneCallback = null
                }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                if (utteranceId == activeUtteranceId) {
                    Log.w(VOICE_TAG, "TTS error code: $errorCode")
                    _isSpeaking.value = false
                    onCurrentDoneCallback = null
                }
            }
        })
        _isReady.value = true
        pendingSpeech?.let { (text, lang, cb) ->
            pendingSpeech = null
            speak(text, lang, cb)
        }
    }

    fun speak(text: String, preferredLanguage: AppLanguage, onDone: (() -> Unit)? = null) {
        val qc = com.example.domain.language.LanguageQualityControlEngine.reviewLocally(
            rawText = text,
            preferredLanguage = preferredLanguage,
            hasEnglishTtsAvailable = false
        )
        val cleanText = if (qc.isSafeForTts) {
            qc.preparedSpeechText
        } else {
            ScientificSpeechNormalizer.normalizeForSpeech(text, preferredLanguage)
        }
        if (cleanText.isBlank()) {
            onDone?.invoke()
            return
        }
        if (_isMuted.value) {
            stop()
            return
        }
        val engine = tts
        if (!_isReady.value || engine == null) {
            pendingSpeech = Triple(cleanText, preferredLanguage, onDone)
            return
        }

        val targetLocale = detectBestLocale(cleanText, preferredLanguage)
        if (!applyBestAvailableLocale(engine, targetLocale)) {
            _isSpeaking.value = false
            onDone?.invoke()
            return
        }
        val sp = runCatching {
            appContext.getSharedPreferences("scholar_offline_tts_prefs", Context.MODE_PRIVATE)
        }.getOrNull()
        val effectiveRate = sp?.getFloat("speech_rate", _speechRate.value)?.coerceIn(0.7f, 1.5f) ?: _speechRate.value
        val effectivePitch = sp?.getFloat("speech_pitch", 0.98f)?.coerceIn(0.8f, 1.2f) ?: 0.98f
        engine.setSpeechRate(effectiveRate)
        engine.setPitch(effectivePitch)

        val uttId = "prof_${UUID.randomUUID()}"
        activeUtteranceId = uttId
        activeTotalChars = cleanText.length.coerceAtLeast(1)
        onCurrentDoneCallback = onDone
        _spokenProgress.value = 0f

        val params = Bundle().apply {
            putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, uttId)
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
            putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, android.media.AudioManager.STREAM_MUSIC)
        }
        val result = engine.speak(cleanText, TextToSpeech.QUEUE_FLUSH, params, uttId)
        if (result == TextToSpeech.SUCCESS) {
            _isSpeaking.value = true
        } else {
            _isSpeaking.value = false
            onCurrentDoneCallback = null
        }
    }

    fun stop() {
        pendingSpeech = null
        activeUtteranceId = null
        onCurrentDoneCallback = null
        runCatching { tts?.stop() }
        _isSpeaking.value = false
    }

    fun setSpeechRate(rate: Float) {
        val clamped = rate.coerceIn(0.75f, 1.5f)
        _speechRate.value = clamped
        runCatching { tts?.setSpeechRate(clamped) }
    }

    fun toggleMute(): Boolean {
        val next = !_isMuted.value
        _isMuted.value = next
        if (next) stop()
        return next
    }

    fun release() {
        stop()
        runCatching { tts?.shutdown() }
        tts = null
        _isReady.value = false
    }

    private fun detectBestLocale(text: String, preferred: AppLanguage): Locale {
        var arabicChars = 0
        var latinChars = 0
        for (ch in text) {
            if (ch in '\u0600'..'\u06FF' || ch in '\u0750'..'\u077F') arabicChars++
            else if (ch in 'A'..'Z' || ch in 'a'..'z') latinChars++
        }
        return when {
            arabicChars > latinChars / 3 && arabicChars >= 4 -> Locale.forLanguageTag("ar")
            latinChars > arabicChars && latinChars >= 6 -> Locale.US
            preferred == AppLanguage.AR -> Locale.forLanguageTag("ar")
            else -> Locale.US
        }
    }

    private fun applyBestAvailableLocale(engine: TextToSpeech, target: Locale): Boolean {
        val candidates = if (target.language == "ar") {
            listOf(Locale.forLanguageTag("ar-SA"), Locale.forLanguageTag("ar-EG"), Locale.forLanguageTag("ar"))
        } else {
            listOf(Locale.US, Locale.UK, Locale.ENGLISH)
        }
        for (loc in candidates) {
            val availability = runCatching { engine.isLanguageAvailable(loc) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
            if (availability >= TextToSpeech.LANG_AVAILABLE) {
                engine.language = loc
                return true
            }
        }
        return false
    }

    private fun sanitizeForSpeech(raw: String): String =
        raw.replace("**", "")
            .replace("__", "")
            .replace("`", "")
            .replace("#", "")
            .replace(Regex("\\s+"), " ")
            .trim()
}

/**
 * Lifecycle-safe Android SpeechRecognizer wrapper allowing students to speak their answers
 * or ask live questions directly to the Professor on the Smartboard.
 */
class StudentSpeechInputController(context: Context) {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null

    val isAvailable: Boolean = SpeechRecognizer.isRecognitionAvailable(appContext)

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    private val _rmsLevel = MutableStateFlow(0f)
    val rmsLevel: StateFlow<Float> = _rmsLevel.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    fun startListening(
        language: AppLanguage,
        onNoSpeech: (() -> Unit)? = null,
        onFinalResult: (String) -> Unit
    ) {
        mainHandler.post {
            if (!isAvailable) {
                _errorMessage.value = if (language == AppLanguage.AR) {
                    "التعرف على الصوت غير متاح على هذا الجهاز — يمكنك الكتابة مباشرة."
                } else {
                    "Speech recognition is not available on this device — type your response below."
                }
                onNoSpeech?.invoke()
                return@post
            }
            stopInternal()
            _errorMessage.value = null
            _partialTranscript.value = ""
            var lastCapturedPartial = ""
            var deliveredFinal = false

            val sr = SpeechRecognizer.createSpeechRecognizer(appContext)
            recognizer = sr
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    _isListening.value = true
                }

                override fun onBeginningOfSpeech() {
                    _isListening.value = true
                }

                override fun onRmsChanged(rmsdB: Float) {
                    val norm = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                    _rmsLevel.value = norm
                }

                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() {
                    _isListening.value = false
                    _rmsLevel.value = 0f
                }

                override fun onError(error: Int) {
                    _isListening.value = false
                    _rmsLevel.value = 0f
                    // Rescue valid partial speech if Android SpeechRecognizer timed out / returned NO_MATCH
                    // right after the student finished speaking a complete phrase.
                    if (!deliveredFinal && lastCapturedPartial.isNotBlank() &&
                        (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                    ) {
                        deliveredFinal = true
                        val rescued = lastCapturedPartial
                        _partialTranscript.value = ""
                        onFinalResult(rescued)
                        return
                    }
                    if (error != SpeechRecognizer.ERROR_CLIENT &&
                        error != SpeechRecognizer.ERROR_NO_MATCH &&
                        error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                    ) {
                        _errorMessage.value = if (language == AppLanguage.AR) {
                            "تعذّر التقاط الصوت بوضوح. حاول مرة أخرى أو اكتب إجابتك."
                        } else {
                            "Could not capture audio clearly. Please try again or type your answer."
                        }
                    } else if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                        _errorMessage.value = if (language == AppLanguage.AR) {
                            "لم أسمع صوتاً واضحاً — اضغط على الميكروفون أو اكتب إجابتك."
                        } else {
                            "No speech detected — tap the mic or type your answer."
                        }
                    }
                    if (!deliveredFinal) {
                        onNoSpeech?.invoke()
                    }
                }

                override fun onResults(results: Bundle?) {
                    _isListening.value = false
                    _rmsLevel.value = 0f
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val best = matches?.firstOrNull()?.trim().orEmpty().ifBlank { lastCapturedPartial }
                    if (!deliveredFinal && best.isNotBlank()) {
                        deliveredFinal = true
                        _partialTranscript.value = ""
                        onFinalResult(best)
                    } else if (!deliveredFinal) {
                        onNoSpeech?.invoke()
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val partial = matches?.firstOrNull()?.trim().orEmpty()
                    if (partial.isNotBlank()) {
                        lastCapturedPartial = partial
                        _partialTranscript.value = partial
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })

            val localeTag = if (language == AppLanguage.AR) "ar-SA" else "en-US"
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeTag)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1_800L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1_500L)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false)
                }
            }
            runCatching {
                sr.startListening(intent)
                _isListening.value = true
            }.onFailure { err ->
                Log.w(VOICE_TAG, "startListening failed", err)
                _isListening.value = false
                _errorMessage.value = err.localizedMessage
                onNoSpeech?.invoke()
            }
        }
    }

    fun stopListening() {
        mainHandler.post { stopInternal() }
    }

    fun clearError() {
        _errorMessage.value = null
    }

    private fun stopInternal() {
        runCatching {
            recognizer?.stopListening()
            recognizer?.cancel()
            recognizer?.destroy()
        }
        recognizer = null
        _isListening.value = false
        _rmsLevel.value = 0f
    }

    fun release() {
        mainHandler.post { stopInternal() }
    }
}
