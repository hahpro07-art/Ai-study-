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
import android.util.Log
import com.example.core.AppLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val VOICE_TAG = "ProfessorVoice"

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
