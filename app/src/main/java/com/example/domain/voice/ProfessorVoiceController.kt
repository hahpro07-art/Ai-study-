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

    private data class QueuedSpeechBatch(
        val text: String,
        val locale: Locale,
        val startOffset: Int
    )

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null

    private val _isReady = MutableStateFlow(false)
    val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _isMuted = MutableStateFlow(false)
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    private val _speechRate = MutableStateFlow(0.94f)
    val speechRate: StateFlow<Float> = _speechRate.asStateFlow()

    private val _spokenProgress = MutableStateFlow(0f)
    val spokenProgress: StateFlow<Float> = _spokenProgress.asStateFlow()

    private val _isArabicSupported = MutableStateFlow(true)
    val isArabicSupported: StateFlow<Boolean> = _isArabicSupported.asStateFlow()

    private val _isEnglishSupported = MutableStateFlow(true)
    val isEnglishSupported: StateFlow<Boolean> = _isEnglishSupported.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private var hasArabicAvailable: Boolean = false
    private var hasEnglishAvailable: Boolean = false
    private var activeEnginePackage: String = ""
    private var userCustomRateSelected: Boolean = false

    private var activeSequenceToken: String? = null
    private var queuedBatches: List<QueuedSpeechBatch> = emptyList()
    private var batchIndexByUtteranceId = mutableMapOf<String, Int>()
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
                val arAvail = checkArabicAvailable(engine, defaultPkg)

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
                _errorMessage.value = "محرك النطق المحلي (Android TTS) غير متاح على هذا الجهاز."
            }
        }
    }

    private fun checkArabicAvailable(engine: TextToSpeech, enginePkg: String): Boolean {
        if (enginePkg.contains("pico", ignoreCase = true)) return false
        return listOf(Locale.forLanguageTag("ar-SA"), Locale.forLanguageTag("ar-EG"), Locale.forLanguageTag("ar"))
            .any { loc ->
                runCatching { engine.isLanguageAvailable(loc) >= TextToSpeech.LANG_AVAILABLE }.getOrDefault(false)
            }
    }

    private fun checkEnglishAvailable(engine: TextToSpeech): Boolean {
        return listOf(Locale.US, Locale.UK, Locale.ENGLISH)
            .any { loc ->
                runCatching { engine.isLanguageAvailable(loc) >= TextToSpeech.LANG_AVAILABLE }.getOrDefault(false)
            }
    }

    private fun attachProgressListener(engine: TextToSpeech) {
        activeEnginePackage = runCatching { engine.defaultEngine.orEmpty() }.getOrDefault("")
        hasArabicAvailable = checkArabicAvailable(engine, activeEnginePackage)
        hasEnglishAvailable = checkEnglishAvailable(engine)
        _isArabicSupported.value = hasArabicAvailable
        _isEnglishSupported.value = hasEnglishAvailable

        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                val idx = batchIndexByUtteranceId[utteranceId] ?: return
                _isSpeaking.value = true
                if (idx == 0 && _spokenProgress.value < 0.02f) {
                    _spokenProgress.value = 0.02f
                }
            }

            override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                val idx = batchIndexByUtteranceId[utteranceId] ?: return
                val batch = queuedBatches.getOrNull(idx) ?: return
                if (activeTotalChars > 0) {
                    val ratio = ((batch.startOffset + end).toFloat() / activeTotalChars.toFloat()).coerceIn(0.02f, 1f)
                    _spokenProgress.value = ratio
                }
            }

            override fun onDone(utteranceId: String?) {
                val idx = batchIndexByUtteranceId[utteranceId] ?: return
                val seqToken = activeSequenceToken ?: return
                val batch = queuedBatches.getOrNull(idx)
                val nextIndex = idx + 1
                if (nextIndex < queuedBatches.size) {
                    if (batch != null && activeTotalChars > 0) {
                        val endRatio = ((batch.startOffset + batch.text.length).toFloat() / activeTotalChars.toFloat())
                            .coerceIn(0.02f, 0.99f)
                        _spokenProgress.value = endRatio
                    }
                    // When transitioning between batches of different locales, speak next batch cleanly with QUEUE_ADD
                    val nextBatch = queuedBatches[nextIndex]
                    if (batch == null || batch.locale.language != nextBatch.locale.language) {
                        mainHandler.post {
                            if (activeSequenceToken == seqToken) {
                                enqueueBatchRunFrom(engine, seqToken, nextIndex, flushFirst = false)
                            }
                        }
                    }
                } else {
                    _isSpeaking.value = false
                    _spokenProgress.value = 1f
                    activeSequenceToken = null
                    val cb = onCurrentDoneCallback
                    onCurrentDoneCallback = null
                    if (cb != null) mainHandler.post { cb() }
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                if (batchIndexByUtteranceId.containsKey(utteranceId)) {
                    _isSpeaking.value = false
                    activeSequenceToken = null
                    onCurrentDoneCallback = null
                    _errorMessage.value = "تعذّر إكمال القراءة الصوتية عبر محرك الجهاز."
                }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                if (batchIndexByUtteranceId.containsKey(utteranceId)) {
                    Log.w(VOICE_TAG, "TTS error code: $errorCode")
                    _isSpeaking.value = false
                    activeSequenceToken = null
                    onCurrentDoneCallback = null
                    _errorMessage.value = "تعذّر تشغيل الصوت المحلي (رمز الخطأ: $errorCode)."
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
        _errorMessage.value = null
        val engine = tts
        if (!_isReady.value || engine == null) {
            pendingSpeech = Triple(text, preferredLanguage, onDone)
            return
        }

        val qc = com.example.domain.language.LanguageQualityControlEngine.reviewLocally(
            rawText = text,
            preferredLanguage = preferredLanguage,
            hasEnglishTtsAvailable = hasEnglishAvailable
        )
        val rawSegments = if (qc.isSafeForTts && qc.speechSegments.isNotEmpty()) {
            qc.speechSegments
        } else {
            val normalized = ScientificSpeechNormalizer.normalizeForSpeech(text, preferredLanguage)
            if (normalized.isBlank()) {
                onDone?.invoke()
                return
            }
            val detectedLang = if (detectBestLocale(normalized, preferredLanguage).language == "ar") {
                AppLanguage.AR
            } else {
                AppLanguage.EN
            }
            listOf(
                com.example.domain.language.PreparedSpeechSegment(
                    index = 0,
                    text = normalized,
                    language = detectedLang,
                    modelTarget = if (detectedLang == AppLanguage.AR) "tts_ar" else "tts_en"
                )
            )
        }

        val batches = buildPlayableBatches(rawSegments, preferredLanguage, engine)
        if (batches.isEmpty()) {
            val needsArabic = rawSegments.any { it.language == AppLanguage.AR } ||
                preferredLanguage == AppLanguage.AR
            _isSpeaking.value = false
            _spokenProgress.value = 1f
            _errorMessage.value = if (needsArabic && !hasArabicAvailable) {
                val engLabel = activeEnginePackage.ifBlank { "محرك النظام" }
                if (preferredLanguage == AppLanguage.AR) {
                    "حزمة الصوت العربية غير مثبتة في محرك الجهاز ($engLabel). ثبّت الصوت العربي من إعدادات Android TTS أو اختر محرك Google/Sherpa-ONNX."
                } else {
                    "Local Arabic TTS voice pack is not installed on ($engLabel). Install Arabic in Android TTS settings or switch engine."
                }
            } else {
                if (preferredLanguage == AppLanguage.AR) {
                    "تعذّر العثور على حزمة صوت محلية متوافقة لهذا النص."
                } else {
                    "No compatible local TTS voice pack available for this text."
                }
            }
            onDone?.invoke()
            return
        }

        if (_isMuted.value) {
            stop()
            return
        }

        val seqToken = "prof_${UUID.randomUUID()}"
        activeSequenceToken = seqToken
        queuedBatches = batches
        batchIndexByUtteranceId.clear()
        activeTotalChars = batches.sumOf { it.text.length }.coerceAtLeast(1)
        onCurrentDoneCallback = onDone
        _spokenProgress.value = 0f

        enqueueBatchRunFrom(engine, seqToken, startIndex = 0, flushFirst = true)
    }

    private fun enqueueBatchRunFrom(
        engine: TextToSpeech,
        seqToken: String,
        startIndex: Int,
        flushFirst: Boolean
    ) {
        if (activeSequenceToken != seqToken || startIndex >= queuedBatches.size) return
        val firstBatch = queuedBatches[startIndex]
        if (!applyBestAvailableLocale(engine, firstBatch.locale)) {
            _isSpeaking.value = false
            activeSequenceToken = null
            _errorMessage.value = "تعذّر ضبط لغة الصوت (${firstBatch.locale.language}) على المحرك المحلي."
            val cb = onCurrentDoneCallback
            onCurrentDoneCallback = null
            cb?.let { mainHandler.post { it() } }
            return
        }

        applyNaturalProsody(engine, firstBatch.locale)

        var idx = startIndex
        var useFlush = flushFirst
        var startedAny = false
        while (idx < queuedBatches.size && queuedBatches[idx].locale.language == firstBatch.locale.language) {
            val batch = queuedBatches[idx]
            val uttId = "${seqToken}_$idx"
            batchIndexByUtteranceId[uttId] = idx
            val queueMode = if (useFlush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            useFlush = false

            val params = Bundle().apply {
                putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, uttId)
                putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
                putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, android.media.AudioManager.STREAM_MUSIC)
            }
            val result = engine.speak(batch.text, queueMode, params, uttId)
            if (result == TextToSpeech.SUCCESS) {
                startedAny = true
            } else {
                Log.w(VOICE_TAG, "engine.speak failed at batch $idx (result=$result)")
            }
            idx++
        }

        if (startedAny) {
            _isSpeaking.value = true
        } else {
            _isSpeaking.value = false
            activeSequenceToken = null
            onCurrentDoneCallback = null
            _errorMessage.value = "فشل بدء النطق عبر محرك TTS المحلي."
        }
    }

    private fun applyNaturalProsody(engine: TextToSpeech, locale: Locale) {
        val sp = runCatching {
            appContext.getSharedPreferences("scholar_offline_tts_prefs", Context.MODE_PRIVATE)
        }.getOrNull()
        val hasSavedRate = sp?.contains("speech_rate") == true
        val defaultNaturalRate = if (locale.language == "ar") 0.94f else 0.98f
        val effectiveRate = when {
            userCustomRateSelected -> _speechRate.value
            hasSavedRate -> sp?.getFloat("speech_rate", defaultNaturalRate) ?: defaultNaturalRate
            else -> defaultNaturalRate
        }.coerceIn(0.7f, 1.5f)
        val effectivePitch = sp?.getFloat("speech_pitch", 0.96f)?.coerceIn(0.8f, 1.2f) ?: 0.96f
        engine.setSpeechRate(effectiveRate)
        engine.setPitch(effectivePitch)
    }

    private fun buildPlayableBatches(
        segments: List<com.example.domain.language.PreparedSpeechSegment>,
        preferredLanguage: AppLanguage,
        engine: TextToSpeech
    ): List<QueuedSpeechBatch> {
        val localeAr = Locale.forLanguageTag("ar")
        val localeEn = Locale.US

        // Step 1: Map each segment to its playable target locale and strip unsupported characters
        val mapped = mutableListOf<Pair<Locale, String>>()
        for (seg in segments) {
            val wantsEn = seg.language == AppLanguage.EN
            val targetLocale: Locale
            val cleanedText: String
            if (wantsEn) {
                if (hasEnglishAvailable) {
                    targetLocale = localeEn
                    cleanedText = sanitizeTextForTargetLocale(seg.text, isArabicTarget = false)
                } else if (hasArabicAvailable) {
                    // Fallback gracefully into Arabic stream without raw unpronounceable Latin when EN TTS missing
                    val converted = ScientificSpeechNormalizer.normalizeForSpeech(seg.text, AppLanguage.AR)
                    targetLocale = localeAr
                    cleanedText = sanitizeTextForTargetLocale(converted, isArabicTarget = true)
                } else {
                    continue
                }
            } else {
                if (hasArabicAvailable) {
                    targetLocale = localeAr
                    cleanedText = sanitizeTextForTargetLocale(seg.text, isArabicTarget = true)
                } else {
                    // Never push Arabic prose into an English-only voice!
                    continue
                }
            }
            if (cleanedText.isNotBlank()) {
                mapped.add(targetLocale to cleanedText)
            }
        }

        if (mapped.isEmpty()) return emptyList()

        // Step 2: Coalesce adjacent same-language segments into smooth natural utterances
        val coalesced = mutableListOf<Pair<Locale, StringBuilder>>()
        for ((loc, txt) in mapped) {
            val prev = coalesced.lastOrNull()
            if (prev != null && prev.first.language == loc.language) {
                if (prev.second.isNotEmpty()) prev.second.append(", ")
                prev.second.append(txt)
            } else {
                coalesced.add(loc to StringBuilder(txt))
            }
        }

        // Step 3: Split oversized blocks safely below TextToSpeech.getMaxSpeechInputLength()
        val maxLen = runCatching { TextToSpeech.getMaxSpeechInputLength().coerceIn(800, 3500) }.getOrDefault(1800)
        val batches = mutableListOf<QueuedSpeechBatch>()
        var offset = 0
        for ((loc, sb) in coalesced) {
            val full = sb.toString().trim()
            if (full.isEmpty()) continue
            val chunks = if (full.length <= maxLen) {
                listOf(full)
            } else {
                ScientificSpeechNormalizer.splitIntoSafeSpeechChunks(full, maxChunkChars = maxLen)
            }
            for (chunk in chunks) {
                val c = chunk.trim()
                if (c.isNotEmpty() && applyBestAvailableLocale(engine, loc)) {
                    batches.add(QueuedSpeechBatch(text = c, locale = loc, startOffset = offset))
                    offset += c.length
                }
            }
        }
        return batches
    }

    private fun sanitizeTextForTargetLocale(raw: String, isArabicTarget: Boolean): String {
        var cleaned = sanitizeForSpeech(raw)
        if (isArabicTarget && !hasEnglishAvailable) {
            cleaned = cleaned.replace(Regex("[A-Za-z]{2,}"), " ")
        } else if (!isArabicTarget) {
            cleaned = cleaned.replace(Regex("[\u0600-\u06FF\u0750-\u077F]+"), " ")
        }
        return cleaned.replace(Regex("\\s+"), " ").trim()
    }

    fun openSystemTtsSettings() {
        runCatching {
            val intent = Intent("com.android.settings.TTS_SETTINGS").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
        }
    }

    fun stop() {
        pendingSpeech = null
        activeSequenceToken = null
        queuedBatches = emptyList()
        batchIndexByUtteranceId.clear()
        onCurrentDoneCallback = null
        runCatching { tts?.stop() }
        _isSpeaking.value = false
    }

    fun setSpeechRate(rate: Float) {
        val clamped = rate.coerceIn(0.75f, 1.5f)
        userCustomRateSelected = true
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
