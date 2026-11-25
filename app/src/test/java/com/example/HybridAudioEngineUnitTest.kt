package com.example

import com.example.core.AppLanguage
import com.example.data.ai.AutonomousTutorTurn
import com.example.data.ai.SpokenBoardSegment
import com.example.data.ai.TutorExpression
import com.example.data.ai.TutorPedagogicalAction
import com.example.data.ai.TutorStageFocus
import com.example.domain.voice.AudioBackendSelector
import com.example.domain.voice.AudioDiagnostics
import com.example.domain.voice.AudioEngineBackend
import com.example.domain.voice.AudioPayloadClassifier
import com.example.domain.voice.AudioPlaybackOutcome
import com.example.domain.voice.AudioPlaybackState
import com.example.domain.voice.AudioPlaybackStrategy
import com.example.domain.voice.AudioSpeechEnvelope
import com.example.domain.voice.ClassifiedAudioPayload
import com.example.domain.voice.CloudAudioPayload
import com.example.domain.voice.CloudTtsResult
import com.example.domain.voice.HybridProfessorAudioEngine
import com.example.domain.voice.MouthViseme
import com.example.domain.voice.ProfessorAudioHardwareDriver
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

@OptIn(ExperimentalCoroutinesApi::class)
class HybridAudioEngineUnitTest {

    private fun fakeWavBytes(payloadSize: Int = 256): ByteArray {
        val bytes = ByteArray(44 + payloadSize)
        // "RIFF"
        bytes[0] = 'R'.code.toByte()
        bytes[1] = 'I'.code.toByte()
        bytes[2] = 'F'.code.toByte()
        bytes[3] = 'F'.code.toByte()
        // "WAVE"
        bytes[8] = 'W'.code.toByte()
        bytes[9] = 'A'.code.toByte()
        bytes[10] = 'V'.code.toByte()
        bytes[11] = 'E'.code.toByte()
        return bytes
    }

    private fun fakeRawPcmBytes(size: Int = 512): ByteArray = ByteArray(size) { (it % 127).toByte() }

    private class FakeHardwareDriver(
        private val localReady: Boolean,
        private val localArabic: Boolean,
        private val localEnglish: Boolean,
        private val localEnginePkg: String = "com.google.android.tts"
    ) : ProfessorAudioHardwareDriver {
        val localCalls = mutableListOf<Pair<String, AppLanguage>>()
        val cloudPlayCalls = mutableListOf<Pair<CloudAudioPayload, ClassifiedAudioPayload>>()
        var localSpeakBehavior: (
            text: String,
            lang: AppLanguage,
            onStarted: () -> Unit,
            onDone: () -> Unit,
            onError: (String) -> Unit
        ) -> AudioPlaybackOutcome = { _, _, onStarted, onDone, _ ->
            onStarted()
            onDone()
            AudioPlaybackOutcome(succeeded = true, initStatus = "Fake Android TTS OK")
        }

        var cloudPlayBehavior: suspend (
            payload: CloudAudioPayload,
            classified: ClassifiedAudioPayload,
            onPlaybackStarted: (String) -> Unit
        ) -> AudioPlaybackOutcome = { payload, classified, onStarted ->
            val status = "Fake ${classified.strategy} (${classified.fileExtension}) played ${payload.bytes.size}B"
            onStarted(status)
            AudioPlaybackOutcome(succeeded = true, initStatus = status)
        }

        var pauseCount = 0
        var stopCount = 0

        override fun initialize(
            onInitialized: (Boolean, String, Boolean, Boolean, String?) -> Unit
        ) {
            onInitialized(localReady, localEnginePkg, localArabic, localEnglish, if (localReady) null else "No TTS engine")
        }

        override fun requestAudioFocus(onFocusLost: () -> Unit) = Unit
        override fun abandonAudioFocus() = Unit

        override fun speakLocal(
            text: String,
            language: AppLanguage,
            speechRate: Float,
            onStarted: () -> Unit,
            onRangeProgress: (Float) -> Unit,
            onDone: () -> Unit,
            onError: (String) -> Unit
        ): AudioPlaybackOutcome {
            localCalls.add(text to language)
            return localSpeakBehavior(text, language, onStarted, onDone, onError)
        }

        var cloudPlayProgressCallback: ((progress: Float, amplitude: Float) -> Unit)? = null

        override suspend fun playCloudAudio(
            payload: CloudAudioPayload,
            classified: ClassifiedAudioPayload,
            speechRate: Float,
            onPlaybackStarted: (String) -> Unit,
            onPlaybackProgress: (progress: Float, amplitude: Float) -> Unit
        ): AudioPlaybackOutcome {
            cloudPlayCalls.add(payload to classified)
            cloudPlayProgressCallback = onPlaybackProgress
            return cloudPlayBehavior(payload, classified, onPlaybackStarted)
        }

        override fun pauseActivePlayback() {
            pauseCount++
        }

        override fun stopActivePlayback() {
            stopCount++
        }

        override fun setLocalSpeechRate(rate: Float) = Unit
        override fun release() = Unit
    }

    @Test
    fun wavPayloadIsAlwaysClassifiedForMediaPlayerEvenIfMimeSaysPcm() {
        val wav = fakeWavBytes(400)

        val standardWav = AudioPayloadClassifier.classify(wav, "audio/wav")
        assertEquals(AudioPlaybackStrategy.MEDIA_PLAYER, standardWav.strategy)
        assertEquals("wav", standardWav.fileExtension)

        // Critical guard: RIFF/WAVE bytes MUST NEVER go to raw PCM AudioTrack!
        val mislabeledWav = AudioPayloadClassifier.classify(wav, "audio/L16;codec=pcm;rate=24000")
        assertEquals(AudioPlaybackStrategy.MEDIA_PLAYER, mislabeledWav.strategy)
        assertEquals("wav", mislabeledWav.fileExtension)
        assertEquals("audio/wav", mislabeledWav.effectiveMimeType)

        // Genuine headerless raw PCM routes to AudioTrack with parsed sample rate
        val rawPcm = AudioPayloadClassifier.classify(fakeRawPcmBytes(), "audio/L16;codec=pcm;rate=24000")
        assertEquals(AudioPlaybackStrategy.RAW_PCM_AUDIO_TRACK, rawPcm.strategy)
        assertEquals(24_000, rawPcm.pcmSampleRateHz)
    }

    @Test
    fun backendSelectorNeverTreatsLocalReadyAsSupportingAllLanguages() {
        val englishOnlyDevice = AudioDiagnostics(
            localReady = true,
            localArabicSupported = false,
            localEnglishSupported = true
        )

        // Arabic missing locally + online -> MUST choose Cloud Gemini TTS, NOT local Android TTS
        assertEquals(
            AudioEngineBackend.CLOUD_GEMINI_TTS,
            AudioBackendSelector.choosePrimaryBackend(englishOnlyDevice, AppLanguage.AR, isOnline = true)
        )
        // Arabic missing locally + offline -> UNAVAILABLE (never route Arabic to English-only local TTS)
        assertEquals(
            AudioEngineBackend.UNAVAILABLE,
            AudioBackendSelector.choosePrimaryBackend(englishOnlyDevice, AppLanguage.AR, isOnline = false)
        )
        // After cloud fails for Arabic on English-only device -> UNAVAILABLE (never fall back to incompatible local)
        assertEquals(
            AudioEngineBackend.UNAVAILABLE,
            AudioBackendSelector.chooseFallbackAfterCloudFailure(englishOnlyDevice, AppLanguage.AR)
        )
        // English IS supported locally -> local Android TTS allowed as primary and as cloud fallback
        assertEquals(
            AudioEngineBackend.LOCAL_ANDROID_TTS,
            AudioBackendSelector.choosePrimaryBackend(englishOnlyDevice, AppLanguage.EN, isOnline = false)
        )
        assertEquals(
            AudioEngineBackend.LOCAL_ANDROID_TTS,
            AudioBackendSelector.chooseFallbackAfterCloudFailure(englishOnlyDevice, AppLanguage.EN)
        )
    }

    @Test
    fun arabicWithoutLocalArabicPackPlaysViaGemini38WavAndVerifiesSelfTest() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val driver = FakeHardwareDriver(localReady = true, localArabic = false, localEnglish = true)
        val wav = fakeWavBytes(1024)
        val cloudRequests = mutableListOf<Pair<String, AppLanguage>>()

        val engine = HybridProfessorAudioEngine(
            driver = driver,
            isOnlineProvider = { true },
            cloudTtsProvider = { text, lang ->
                cloudRequests.add(text to lang)
                CloudTtsResult.Success(
                    CloudAudioPayload(
                        bytes = wav,
                        mimeType = "audio/wav",
                        modelUsed = "gemini-3.8-flash-tts",
                        transport = "Firebase AI Logic"
                    )
                )
            },
            dispatcher = dispatcher
        )

        engine.runLiveAudioSelfTest(AppLanguage.AR)
        advanceUntilIdle()

        // Local English-only engine MUST NOT be invoked for Arabic
        assertTrue(driver.localCalls.isEmpty())
        assertEquals(1, cloudRequests.size)
        assertEquals(AppLanguage.AR, cloudRequests.first().second)
        assertEquals(1, driver.cloudPlayCalls.size)
        assertEquals(AudioPlaybackStrategy.MEDIA_PLAYER, driver.cloudPlayCalls.first().second.strategy)

        val diag = engine.diagnostics.value
        assertEquals(AudioEngineBackend.CLOUD_GEMINI_TTS, diag.activeBackend)
        assertEquals("gemini-3.8-flash-tts", diag.lastCloudModelUsed)
        assertEquals("audio/wav", diag.lastAudioMimeType)
        assertEquals(wav.size, diag.lastAudioSizeBytes)
        assertEquals(200, diag.lastHttpStatusCode)
        assertEquals(true, diag.lastTestSucceeded)
        assertTrue(diag.lastPlayerInitStatus.contains("MEDIA_PLAYER"))
        assertEquals(AudioPlaybackState.IDLE, engine.playbackState.value)

        engine.release()
    }

    @Test
    fun englishWithoutLocalPackPlaysViaGemini38Wav() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val driver = FakeHardwareDriver(localReady = false, localArabic = false, localEnglish = false)
        val wav = fakeWavBytes(600)
        val cloudRequests = mutableListOf<Pair<String, AppLanguage>>()

        val engine = HybridProfessorAudioEngine(
            driver = driver,
            isOnlineProvider = { true },
            cloudTtsProvider = { text, lang ->
                cloudRequests.add(text to lang)
                CloudTtsResult.Success(
                    CloudAudioPayload(
                        bytes = wav,
                        mimeType = "audio/wav",
                        modelUsed = "gemini-3.8-flash-tts",
                        transport = "Firebase AI Logic"
                    )
                )
            },
            dispatcher = dispatcher
        )

        var completed = false
        engine.speakSegments(
            segments = listOf(SpokenBoardSegment("s1", "Photosynthesis converts light energy into glucose.", "Photosynthesis")),
            language = AppLanguage.EN,
            onComplete = { completed = true }
        )
        advanceUntilIdle()

        assertTrue(completed)
        assertEquals(1, cloudRequests.size)
        assertEquals(AppLanguage.EN, cloudRequests.first().second)
        assertEquals(AudioPlaybackStrategy.MEDIA_PLAYER, driver.cloudPlayCalls.first().second.strategy)
        assertEquals(AudioEngineBackend.CLOUD_GEMINI_TTS, engine.diagnostics.value.activeBackend)
        engine.release()
    }

    @Test
    fun cloudFailureDoesNotFallbackToIncompatibleLocalEngineAndSurfacesDiagnostics() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val driver = FakeHardwareDriver(localReady = true, localArabic = false, localEnglish = true)

        val engine = HybridProfessorAudioEngine(
            driver = driver,
            isOnlineProvider = { true },
            cloudTtsProvider = { _, _ ->
                CloudTtsResult.Failure(
                    reason = "HTTP 503: Service temporarily unavailable",
                    httpStatusCode = 503,
                    modelAttempted = "gemini-3.8-flash-tts",
                    transport = "Firebase AI Logic"
                )
            },
            dispatcher = dispatcher
        )

        engine.runLiveAudioSelfTest(AppLanguage.AR)
        advanceUntilIdle()

        // Must NOT attempt English-only local engine for Arabic after cloud fails
        assertTrue(driver.localCalls.isEmpty())
        assertEquals(AudioPlaybackState.ERROR, engine.playbackState.value)
        val diag = engine.diagnostics.value
        assertEquals(AudioEngineBackend.UNAVAILABLE, diag.activeBackend)
        assertEquals(503, diag.lastHttpStatusCode)
        assertEquals("HTTP 503: Service temporarily unavailable", diag.lastGeminiFailureReason)
        assertEquals(false, diag.lastTestSucceeded)
        assertNotNull(diag.lastError)
        engine.release()
    }

    @Test
    fun mediaPlayerErrorTriggersRealFallbackInsteadOfAdvancingSegment() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val driver = FakeHardwareDriver(localReady = true, localArabic = false, localEnglish = true)
        driver.cloudPlayBehavior = { _, _, _ ->
            AudioPlaybackOutcome(
                succeeded = false,
                initStatus = "MediaPlayer playback error (what=1, extra=-1004)",
                errorMessage = "MediaPlayer playback error (what=1, extra=-1004)"
            )
        }

        val engine = HybridProfessorAudioEngine(
            driver = driver,
            isOnlineProvider = { true },
            cloudTtsProvider = { _, _ ->
                CloudTtsResult.Success(
                    CloudAudioPayload(fakeWavBytes(200), "audio/wav", "gemini-3.8-flash-tts", "Firebase AI Logic")
                )
            },
            dispatcher = dispatcher
        )

        var completed = false
        val segments = listOf(
            SpokenBoardSegment("seg1", "المقطع الأول من الدرس", "المقطع 1"),
            SpokenBoardSegment("seg2", "المقطع الثاني من الدرس", "المقطع 2")
        )
        engine.speakSegments(segments, AppLanguage.AR, onComplete = { completed = true })
        advanceUntilIdle()

        // MUST NOT falsely treat MediaPlayer error as completed or skip to segment 2!
        assertFalse(completed)
        assertEquals(0, engine.activeSegmentIndex.value)
        assertEquals(AudioPlaybackState.ERROR, engine.playbackState.value)
        assertTrue(engine.diagnostics.value.lastPlayerInitStatus.contains("MediaPlayer playback error"))
        engine.release()
    }

    @Test
    fun offlineWithoutCompatibleLocalPackShowsClearUnavailableError() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val driver = FakeHardwareDriver(localReady = false, localArabic = false, localEnglish = false)
        var cloudCalled = false

        val engine = HybridProfessorAudioEngine(
            driver = driver,
            isOnlineProvider = { false },
            cloudTtsProvider = { _, _ ->
                cloudCalled = true
                CloudTtsResult.Failure("Should not be called while offline")
            },
            dispatcher = dispatcher
        )

        engine.runLiveAudioSelfTest(AppLanguage.AR)
        advanceUntilIdle()

        assertFalse(cloudCalled)
        assertEquals(AudioPlaybackState.ERROR, engine.playbackState.value)
        assertEquals(AudioEngineBackend.UNAVAILABLE, engine.diagnostics.value.activeBackend)
        assertEquals(false, engine.diagnostics.value.lastTestSucceeded)
        assertTrue(engine.diagnostics.value.lastError.orEmpty().contains("اتصال"))
        engine.release()
    }

    @Test
    fun pauseResumeAndMultiSegmentProgressionPlayAllSegmentsInOrderAndRespectLiveOnlineState() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val driver = FakeHardwareDriver(localReady = true, localArabic = false, localEnglish = true)
        var onlineFlag = false // Starts offline, flips online dynamically!

        val seg0Gate = CompletableDeferred<Unit>()
        val playedTexts = mutableListOf<String>()

        driver.cloudPlayBehavior = { payload, _, onStarted ->
            onStarted("MediaPlayer started (${payload.bytes.size}B)")
            if (playedTexts.size == 1) {
                // Hold first segment open until test pauses or releases it
                seg0Gate.await()
            }
            AudioPlaybackOutcome(succeeded = true, initStatus = "MediaPlayer completed")
        }

        val engine = HybridProfessorAudioEngine(
            driver = driver,
            isOnlineProvider = { onlineFlag },
            cloudTtsProvider = { text, _ ->
                playedTexts.add(text)
                CloudTtsResult.Success(
                    CloudAudioPayload(fakeWavBytes(300), "audio/wav", "gemini-3.8-flash-tts", "Firebase AI Logic")
                )
            },
            dispatcher = dispatcher
        )

        val segments = listOf(
            SpokenBoardSegment("s1", "أولاً نعرّف الذرة ومكوناتها.", "1"),
            SpokenBoardSegment("s2", "ثانياً نشرح الإلكترونات والمدارات.", "2"),
            SpokenBoardSegment("s3", "ثالثاً نستعرض الروابط الكيميائية.", "3")
        )

        // 1. Initially offline -> fails cleanly
        engine.speakSegments(segments, AppLanguage.AR)
        advanceUntilIdle()
        assertEquals(AudioPlaybackState.ERROR, engine.playbackState.value)
        assertTrue(playedTexts.isEmpty())

        // 2. Connectivity comes back online -> live provider reflects change without recreating engine!
        onlineFlag = true
        var allCompleted = false
        engine.speakSegments(segments, AppLanguage.AR, onComplete = { allCompleted = true })
        testScheduler.runCurrent()

        assertEquals(AudioPlaybackState.PLAYING, engine.playbackState.value)
        assertEquals(0, engine.activeSegmentIndex.value)
        assertFalse(allCompleted)

        // 3. Pause mid-segment 0 -> state becomes PAUSED and does NOT advance early
        engine.pause()
        advanceUntilIdle()
        assertEquals(AudioPlaybackState.PAUSED, engine.playbackState.value)
        assertEquals(0, engine.activeSegmentIndex.value)
        assertTrue(driver.pauseCount >= 1)

        // 4. Resume -> releases gate and plays through ALL 3 segments sequentially
        seg0Gate.complete(Unit)
        engine.resume()
        advanceUntilIdle()

        assertTrue(allCompleted)
        assertEquals(AudioPlaybackState.IDLE, engine.playbackState.value)
        assertEquals(2, engine.activeSegmentIndex.value)
        // Segment 0 resumed + segment 1 + segment 2 all played (strip optional spoken-only tashkeel)
        val stripTashkeel = Regex("[\\u064B-\\u065F\\u0670]")
        val normalizedPlayed = playedTexts.map { it.replace(stripTashkeel, "") }
        assertTrue(normalizedPlayed.any { it.contains("الذرة") })
        assertTrue(normalizedPlayed.any { it.contains("الإلكترونات") })
        assertTrue(normalizedPlayed.any { it.contains("الروابط") })
        engine.release()
    }

    @Test
    fun cloudFailureFallsBackToCompatibleLocalEngineWhenLanguageIsSupported() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val driver = FakeHardwareDriver(localReady = true, localArabic = false, localEnglish = true)

        val engine = HybridProfessorAudioEngine(
            driver = driver,
            isOnlineProvider = { true },
            cloudTtsProvider = { _, _ ->
                CloudTtsResult.Failure(
                    reason = "HTTP 429: Quota exceeded",
                    httpStatusCode = 429,
                    modelAttempted = "gemini-3.8-flash-tts",
                    transport = "Firebase AI Logic"
                )
            },
            dispatcher = dispatcher
        )

        // Simulate cloud path triggered for English when local English IS supported
        engine.speakWithCloudFallback("Newton's second law explains force and acceleration.", AppLanguage.EN)
        advanceUntilIdle()

        assertEquals(1, driver.localCalls.size)
        assertEquals(AppLanguage.EN, driver.localCalls.first().second)
        assertEquals(AudioEngineBackend.LOCAL_ANDROID_TTS, engine.diagnostics.value.activeBackend)
        assertEquals(429, engine.diagnostics.value.lastHttpStatusCode)
        assertEquals(AudioPlaybackState.IDLE, engine.playbackState.value)
        engine.release()
    }

    private fun buildSyntheticWav(sampleRateHz: Int = 24_000, samples: ShortArray): ByteArray {
        val dataBytes = samples.size * 2
        val totalSize = 44 + dataBytes
        val out = ByteArray(totalSize)
        fun writeAscii(pos: Int, s: String) {
            s.forEachIndexed { idx, c -> out[pos + idx] = c.code.toByte() }
        }
        fun writeInt32(pos: Int, v: Int) {
            out[pos] = (v and 0xFF).toByte()
            out[pos + 1] = ((v ushr 8) and 0xFF).toByte()
            out[pos + 2] = ((v ushr 16) and 0xFF).toByte()
            out[pos + 3] = ((v ushr 24) and 0xFF).toByte()
        }
        fun writeInt16(pos: Int, v: Int) {
            out[pos] = (v and 0xFF).toByte()
            out[pos + 1] = ((v ushr 8) and 0xFF).toByte()
        }
        writeAscii(0, "RIFF")
        writeInt32(4, totalSize - 8)
        writeAscii(8, "WAVE")
        writeAscii(12, "fmt ")
        writeInt32(16, 16)
        writeInt16(20, 1) // PCM
        writeInt16(22, 1) // mono
        writeInt32(24, sampleRateHz)
        writeInt32(28, sampleRateHz * 2)
        writeInt16(32, 2)
        writeInt16(34, 16)
        writeAscii(36, "data")
        writeInt32(40, dataBytes)
        for (i in samples.indices) {
            writeInt16(44 + i * 2, samples[i].toInt())
        }
        return out
    }

    @Test
    fun speechEnvelopeExtractorDetectsSilenceAndLoudSpeechFromWavBytes() {
        val sampleRate = 8_000
        // 100ms silence + 100ms loud 440Hz sine wave + 100ms silence
        val segmentSamples = sampleRate / 10 // 800 samples = 100ms
        val pcm = ShortArray(segmentSamples * 3) { idx ->
            if (idx in segmentSamples until (segmentSamples * 2)) {
                (sin(2.0 * PI * 440.0 * idx / sampleRate) * 24_000.0).toInt().toShort()
            } else {
                0
            }
        }
        val wav = buildSyntheticWav(sampleRate, pcm)
        val env = AudioSpeechEnvelope.extractEnvelope(wav, defaultSampleRateHz = sampleRate, bucketDurationMs = 50)

        assertEquals(6, env.size)
        // First 2 buckets (silence) must close the mouth cleanly (0f)
        assertEquals(0f, env[0], 0.01f)
        assertEquals(0f, env[1], 0.01f)
        // Middle 2 buckets (loud speech) must drive strong amplitude (> 0.7f)
        assertTrue("Expected loud mid bucket > 0.7, got ${env[2]}", env[2] > 0.7f)
        assertTrue("Expected loud mid bucket > 0.7, got ${env[3]}", env[3] > 0.7f)
        // Final 2 buckets (silence) drop back to 0f
        assertEquals(0f, env[4], 0.01f)
        assertEquals(0f, env[5], 0.01f)
    }

    @Test
    fun visemeEstimationMapsArabicAndEnglishPhonemesAccurately() {
        // Silence always closes mouth
        assertEquals(MouthViseme.CLOSED, AudioSpeechEnvelope.estimateVisemeForTextPosition("القلب", 0.3f, 0.02f))
        // Arabic vowels & bilabials
        assertEquals(MouthViseme.OPEN_AH, AudioSpeechEnvelope.estimateVisemeForTextPosition("ا", 0.0f, 0.8f))
        assertEquals(MouthViseme.ROUND_OO, AudioSpeechEnvelope.estimateVisemeForTextPosition("و", 0.0f, 0.8f))
        assertEquals(MouthViseme.WIDE_EE, AudioSpeechEnvelope.estimateVisemeForTextPosition("ي", 0.0f, 0.8f))
        assertEquals(MouthViseme.CLOSED, AudioSpeechEnvelope.estimateVisemeForTextPosition("م", 0.0f, 0.35f))
        // English vowels & punctuation
        assertEquals(MouthViseme.OPEN_AH, AudioSpeechEnvelope.estimateVisemeForTextPosition("a", 0.0f, 0.8f))
        assertEquals(MouthViseme.ROUND_OO, AudioSpeechEnvelope.estimateVisemeForTextPosition("o", 0.0f, 0.8f))
        assertEquals(MouthViseme.WIDE_EE, AudioSpeechEnvelope.estimateVisemeForTextPosition("i", 0.0f, 0.8f))
        assertEquals(MouthViseme.CLOSED, AudioSpeechEnvelope.estimateVisemeForTextPosition(".", 0.0f, 0.9f))
    }

    @Test
    fun autonomousTutorTurnParsesStageFocusExpressionsAndInfersDefaults() {
        // Explicit keys parse accurately (case-insensitive)
        assertEquals(TutorStageFocus.MODEL_3D_FOCUS, TutorStageFocus.fromKey("MODEL_3D_FOCUS"))
        assertEquals(TutorStageFocus.BOARD_FULL_FOCUS, TutorStageFocus.fromKey("board_full_focus"))
        assertEquals(TutorStageFocus.TUTOR_AND_BOARD, TutorStageFocus.fromKey("UNKNOWN_KEY"))
        assertEquals(TutorExpression.POINTING_BOARD, TutorExpression.fromKey("POINTING_BOARD"))
        assertEquals(TutorExpression.QUESTIONING, TutorExpression.fromKey("questioning"))
        assertEquals(TutorExpression.EXPLAINING, TutorExpression.fromKey("UNKNOWN"))

        // Explicit AI overrides win over action inference
        assertEquals(
            TutorStageFocus.MODEL_3D_FOCUS,
            AutonomousTutorTurn.inferStageFocus(TutorPedagogicalAction.DRAW_VECTOR, "MODEL_3D_FOCUS")
        )
        assertEquals(
            TutorExpression.ENCOURAGING,
            AutonomousTutorTurn.inferTutorExpression(TutorPedagogicalAction.EXPLAIN, "ENCOURAGING")
        )

        // When stageFocus / tutorExpression are omitted by AI, sensible pedagogical defaults are inferred
        assertEquals(
            TutorStageFocus.TUTOR_SPOTLIGHT,
            AutonomousTutorTurn.inferStageFocus(TutorPedagogicalAction.ASK_CHECKPOINT, "")
        )
        assertEquals(
            TutorExpression.QUESTIONING,
            AutonomousTutorTurn.inferTutorExpression(TutorPedagogicalAction.ASK_CHECKPOINT, "")
        )
        assertEquals(
            TutorStageFocus.VISUAL_IMAGE_FOCUS,
            AutonomousTutorTurn.inferStageFocus(TutorPedagogicalAction.GENERATE_SCIENTIFIC_IMAGE, "")
        )
        assertEquals(
            TutorStageFocus.BOARD_FULL_FOCUS,
            AutonomousTutorTurn.inferStageFocus(TutorPedagogicalAction.WRITE_EQUATION, "")
        )
        assertEquals(
            TutorExpression.POINTING_BOARD,
            AutonomousTutorTurn.inferTutorExpression(TutorPedagogicalAction.DRAW_VECTOR, "")
        )
        assertEquals(
            TutorExpression.ENCOURAGING,
            AutonomousTutorTurn.inferTutorExpression(TutorPedagogicalAction.COMPLETE_TOPIC, "")
        )
    }

    @Test
    fun hybridAudioEngineEmitsLiveAmplitudeAndVisemeAndResetsOnPauseAndCompletion() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val driver = FakeHardwareDriver(localReady = false, localArabic = false, localEnglish = false)
        val gate = CompletableDeferred<Unit>()

        driver.cloudPlayBehavior = { _, _, onStarted ->
            onStarted("MediaPlayer started")
            driver.cloudPlayProgressCallback?.invoke(0.42f, 0.85f)
            gate.await()
            AudioPlaybackOutcome(succeeded = true, initStatus = "MediaPlayer completed")
        }

        val engine = HybridProfessorAudioEngine(
            driver = driver,
            isOnlineProvider = { true },
            cloudTtsProvider = { _, _ ->
                CloudTtsResult.Success(
                    CloudAudioPayload(fakeWavBytes(512), "audio/wav", "gemini-3.8-flash-tts", "Firebase AI Logic")
                )
            },
            dispatcher = dispatcher
        )

        engine.speakSegments(
            segments = listOf(SpokenBoardSegment("s1", "Aaaaaaa oooooo", "Aaaaaaa oooooo")),
            language = AppLanguage.EN
        )
        testScheduler.runCurrent()

        assertEquals(AudioPlaybackState.PLAYING, engine.playbackState.value)
        assertTrue("Expected live audio amplitude > 0.5", engine.audioAmplitude.value > 0.5f)
        assertTrue("Expected open viseme during speech", engine.activeViseme.value != MouthViseme.CLOSED)

        // Pausing immediately closes the mouth and zeros waveform amplitude
        engine.pause()
        advanceUntilIdle()
        assertEquals(0f, engine.audioAmplitude.value, 0.001f)
        assertEquals(MouthViseme.CLOSED, engine.activeViseme.value)

        // Resuming and finishing resets amplitude & viseme cleanly
        gate.complete(Unit)
        engine.resume()
        advanceUntilIdle()
        assertEquals(AudioPlaybackState.IDLE, engine.playbackState.value)
        assertEquals(0f, engine.audioAmplitude.value, 0.001f)
        assertEquals(MouthViseme.CLOSED, engine.activeViseme.value)
        engine.release()
    }

    @Test
    fun wavPcmExtractorExtractsSampleRateAndDataChunkForHuaweiInProcessAudioTrackFallback() {
        val sampleRate = 24_000
        val originalSamples = ShortArray(400) { idx -> ((idx * 37) - 3000).toShort() }
        val wavBytes = buildSyntheticWav(sampleRateHz = sampleRate, samples = originalSamples)

        val extracted = AudioPayloadClassifier.extractWavPcmData(wavBytes)
        assertNotNull(extracted)
        val (pcmBytes, parsedRate) = extracted!!
        assertEquals(sampleRate, parsedRate)
        assertEquals(originalSamples.size * 2, pcmBytes.size)
        // Verify first sample little-endian bytes match
        val firstSample = ((pcmBytes[0].toInt() and 0xFF) or (pcmBytes[1].toInt() shl 8)).toShort()
        assertEquals(originalSamples[0], firstSample)
    }

    @Test
    fun huaweiSilentLocalTtsWatchdogSwitchesToCloudGeminiTtsWhenCallbacksNeverFire() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val driver = FakeHardwareDriver(
            localReady = true,
            localArabic = true,
            localEnglish = true,
            localEnginePkg = "com.huawei.hiai.tts"
        )
        // Simulate Huawei silent TTS bug: speakLocal returns succeeded=true but NEVER invokes onStarted, onDone, or onError!
        driver.localSpeakBehavior = { _, _, _, _, _ ->
            AudioPlaybackOutcome(succeeded = true, initStatus = "Huawei TTS queued silently")
        }

        val wav = fakeWavBytes(640)
        var cloudFallbackInvoked = false
        val engine = HybridProfessorAudioEngine(
            driver = driver,
            isOnlineProvider = { true },
            cloudTtsProvider = { _, _ ->
                cloudFallbackInvoked = true
                CloudTtsResult.Success(
                    CloudAudioPayload(
                        bytes = wav,
                        mimeType = "audio/wav",
                        modelUsed = "gemini-3.8-flash-tts",
                        transport = "Gemini REST API"
                    )
                )
            },
            dispatcher = dispatcher
        )

        var completed = false
        engine.speakSegments(
            segments = listOf(SpokenBoardSegment("s1", "مرحباً بك على جهاز هواوي ميت باد.", "مرحباً")),
            language = AppLanguage.AR,
            onComplete = { completed = true }
        )

        // Advance past the 2.2s Huawei silent-TTS start watchdog
        advanceUntilIdle()

        assertTrue("Expected Huawei silent local TTS watchdog to trigger Cloud Gemini TTS", cloudFallbackInvoked)
        assertTrue("Expected segment to complete via Cloud Gemini TTS", completed)
        assertFalse("Expected localArabicSupported to be disabled after silent hang", engine.diagnostics.value.localArabicSupported)
        assertEquals(AudioEngineBackend.CLOUD_GEMINI_TTS, engine.diagnostics.value.activeBackend)
        assertEquals(AudioPlaybackState.IDLE, engine.playbackState.value)
        engine.release()
    }

    @Test
    fun cloudTtsBatchesMultiSegmentTurnCachesReplaysAndFormatsQuotaErrorsCleanly() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val driver = FakeHardwareDriver(localReady = true, localArabic = false, localEnglish = true)
        val observedIndices = mutableListOf<Int>()
        var apiCalls = 0

        driver.cloudPlayBehavior = { payload, _, onStarted ->
            onStarted("MediaPlayer started (${payload.bytes.size}B)")
            driver.cloudPlayProgressCallback?.invoke(0.10f, 0.7f)
            driver.cloudPlayProgressCallback?.invoke(0.50f, 0.8f)
            driver.cloudPlayProgressCallback?.invoke(0.88f, 0.6f)
            AudioPlaybackOutcome(succeeded = true, initStatus = "MediaPlayer completed")
        }

        val engine = HybridProfessorAudioEngine(
            driver = driver,
            isOnlineProvider = { true },
            cloudTtsProvider = { _, _ ->
                apiCalls++
                CloudTtsResult.Success(
                    CloudAudioPayload(fakeWavBytes(480), "audio/wav", "gemini-3.8-flash-tts", "Gemini REST API")
                )
            },
            dispatcher = dispatcher
        )

        val segments = listOf(
            SpokenBoardSegment("s1", "المقطع الأول يشرح تعريف الخلية الحيوانية ومكوناتها الأساسية.", "1"),
            SpokenBoardSegment("s2", "المقطع الثاني يوضح دور الميتوكوندريا في إنتاج الطاقة الكيميائية.", "2"),
            SpokenBoardSegment("s3", "المقطع الثالث يقدم مثالاً تطبيقياً وسؤال تحقق سريع للطالب.", "3")
        )

        // First playback of 3-segment turn must make ONLY 1 Cloud TTS API call (batched)
        engine.speakSegments(segments, AppLanguage.AR)
        advanceUntilIdle()
        assertEquals("Expected 3 segments to batch into 1 Cloud TTS call", 1, apiCalls)
        assertEquals(2, engine.activeSegmentIndex.value)
        assertEquals(AudioPlaybackState.IDLE, engine.playbackState.value)

        // Replaying the exact same turn must hit the audio cache (ZERO extra API calls!)
        engine.speakSegments(segments, AppLanguage.AR)
        advanceUntilIdle()
        assertEquals("Expected replay to hit audio cache with 0 extra API calls", 1, apiCalls)
        assertTrue(engine.diagnostics.value.lastCloudTransport.contains("Cached", ignoreCase = true))

        // Quota error formatting strips raw URLs and produces clean Arabic guidance with retry countdown
        val rawQuota = "HTTP 429: You exceeded your current quota. See https://aistudio.google.com/docs/rate-limits " +
            "Quota exceeded for metric: generativelanguage.googleapis.com/generate_content_free_tier_requests, " +
            "limit: 10, model: gemini-3.8-flash-lite-tts. Please retry in 14m22.436s"
        val formattedAr = HybridProfessorAudioEngine.formatCloudFailureMessage(rawQuota, 429, AppLanguage.AR)
        assertFalse(formattedAr.contains("https://"))
        assertTrue(formattedAr.contains("14 دقيقة"))
        assertTrue(formattedAr.contains("10 طلبات/يوم"))

        observedIndices.clear()
        engine.release()
    }

    @Test
    fun offlineOnlyModeNeverCallsGeminiCloudTtsAndSpeaksArabicAndEnglishLocally() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val localReadyDriver = FakeHardwareDriver(localReady = true, localArabic = true, localEnglish = true)
        var cloudCalls = 0

        val offlineEngine = HybridProfessorAudioEngine(
            driver = localReadyDriver,
            isOnlineProvider = { true }, // Even when online, offlineOnlyMode MUST NOT call Gemini TTS!
            cloudTtsProvider = { _, _ ->
                cloudCalls++
                CloudTtsResult.Success(
                    CloudAudioPayload(fakeWavBytes(240), "audio/wav", "gemini-3.8-flash-tts", "Gemini REST API")
                )
            },
            dispatcher = dispatcher,
            offlineOnlyMode = true
        )

        val longArabicText = "في هذا الدرس سنتعلم أولاً تركيب الخلية الحية ووظيفة كل عضي داخلها. " +
            "ثانياً سنقارن بين الخلية النباتية والخلية الحيوانية بدقة علمية واضحة ومبسطة. " +
            "ثالثاً سنطبق ما تعلمناه على أمثلة عملية وأسئلة تفاعلية داخل السبورة الذكية."
        val segments = listOf(
            SpokenBoardSegment("ar_1", longArabicText, "مقدمة الخلية"),
            SpokenBoardSegment("en_1", "Now let us examine mitochondria and ATP synthesis clearly.", "Mitochondria")
        )

        var completed = false
        offlineEngine.speakSegments(segments, AppLanguage.AR, onComplete = { completed = true })
        advanceUntilIdle()

        assertTrue(completed)
        assertEquals("Offline-only mode must make 0 Gemini Cloud TTS calls", 0, cloudCalls)
        assertTrue(localReadyDriver.localCalls.any { it.second == AppLanguage.AR })
        assertTrue(localReadyDriver.localCalls.any { it.second == AppLanguage.EN })
        assertEquals(AudioEngineBackend.LOCAL_ANDROID_TTS, offlineEngine.diagnostics.value.activeBackend)
        offlineEngine.release()

        // When local Arabic voice is missing in offlineOnlyMode, MUST fail clearly and STILL NEVER call Gemini Cloud TTS!
        val missingArDriver = FakeHardwareDriver(localReady = true, localArabic = false, localEnglish = true)
        val strictNoFallbackEngine = HybridProfessorAudioEngine(
            driver = missingArDriver,
            isOnlineProvider = { true },
            cloudTtsProvider = { _, _ ->
                cloudCalls++
                CloudTtsResult.Success(
                    CloudAudioPayload(fakeWavBytes(240), "audio/wav", "gemini-3.8-flash-tts", "Gemini REST API")
                )
            },
            dispatcher = dispatcher,
            offlineOnlyMode = true
        )
        strictNoFallbackEngine.speakSegments(listOf(SpokenBoardSegment("ar_fail", "مرحباً بكم في الدرس", "مرحباً")), AppLanguage.AR)
        advanceUntilIdle()

        assertEquals("Offline-only mode must NEVER fall back to Gemini Cloud TTS", 0, cloudCalls)
        assertEquals(AudioPlaybackState.ERROR, strictNoFallbackEngine.playbackState.value)
        assertEquals(AudioEngineBackend.UNAVAILABLE, strictNoFallbackEngine.diagnostics.value.activeBackend)
        strictNoFallbackEngine.release()
    }

    @Test
    fun scientificSpeechNormalizerExpandsArabicMedicalTermsAndSplitsBilingualRuns() {
        val rawBoardText = "**ملاحظة:** يحمل جزيء DNA المعلومات الوراثية وينتج ATP بمعدل 120/80 mmHg مع H2O و Na+."
        val spokenAr = com.example.domain.voice.ScientificSpeechNormalizer.normalizeForSpeech(rawBoardText, AppLanguage.AR)

        // Must strip markdown symbols and expand medical/chemical abbreviations into natural Arabic phonetics
        assertFalse("Must strip markdown asterisks", spokenAr.contains("**"))
        assertTrue("Expected DNA Arabic phonetic expansion, got: $spokenAr", spokenAr.contains("دي إن إيه"))
        assertTrue("Expected ATP Arabic phonetic expansion, got: $spokenAr", spokenAr.contains("إيه تي بي"))
        assertTrue("Expected mmHg Arabic expansion, got: $spokenAr", spokenAr.contains("ملليمتر زئبق"))
        assertTrue("Expected H2O Arabic expansion, got: $spokenAr", spokenAr.contains("الماء"))
        assertTrue("Expected Na+ Arabic expansion, got: $spokenAr", spokenAr.contains("أيون الصوديوم"))

        // Bilingual run splitter keeps Arabic and English runs separate for clean switching
        val runs = com.example.domain.voice.ScientificSpeechNormalizer.splitBilingualSpeechRuns(
            "تنتج الخلية الطاقة داخل Mitochondria عبر التنفس الخلوي.",
            AppLanguage.AR
        )
        assertTrue("Expected at least 2 language runs, got ${runs.size}", runs.size >= 2)
        assertTrue(runs.any { it.language == AppLanguage.AR })
        assertTrue(runs.any { it.language == AppLanguage.EN && it.text.contains("Mitochondria") })
    }

    @Test
    fun localVoiceQualityRankerPrioritizesOfflineNeuralArabicVoicesOverBasicHuaweiAndPico() {
        fun buildVoice(
            pkg: String,
            label: String,
            rawName: String,
            localeTag: String,
            androidQ: Int
        ): com.example.domain.voice.LocalTtsVoiceInfo {
            val (score, isNeural) = com.example.domain.voice.LocalVoiceQualityRanker.scoreVoice(
                enginePackage = pkg,
                rawVoiceName = rawName,
                localeTag = localeTag,
                androidVoiceQuality = androidQ,
                isOfflineInstalled = true
            )
            return com.example.domain.voice.LocalTtsVoiceInfo(
                id = "$pkg|$rawName",
                rawVoiceName = rawName,
                displayName = label,
                enginePackage = pkg,
                engineLabel = label,
                localeTag = localeTag,
                language = AppLanguage.AR,
                qualityScore = score,
                isNeuralCandidate = isNeural,
                genderHint = "أكاديمي",
                isOfflineInstalled = true
            )
        }

        val huaweiBasic = buildVoice("com.huawei.hiai", "Huawei HiAI TTS", "ar-xa-huawei-default", "ar-SA", 300)
        val googleNeuralHq = buildVoice("com.google.android.tts", "Google Speech Services", "ar-xa-x-arz-local", "ar-EG", 500)
        val sherpaVits = buildVoice("com.k2fsa.sherpa.onnx.tts.engine", "Sherpa-ONNX Neural TTS", "ar_JO-kareem-medium-vits", "ar-JO", 500)
        val picoLegacy = buildVoice("com.svox.pico", "Pico TTS", "ar-basic", "ar", 200)

        val ranked = com.example.domain.voice.LocalVoiceQualityRanker.rankVoices(
            voices = listOf(picoLegacy, huaweiBasic, googleNeuralHq, sherpaVits),
            preferredLanguage = AppLanguage.AR
        )
        assertEquals("Sherpa-ONNX Neural VITS must rank #1", sherpaVits.id, ranked[0].id)
        assertTrue(ranked[0].isNeuralCandidate)
        assertTrue("Google HQ local must outrank basic Huawei HiAI", googleNeuralHq.qualityScore > huaweiBasic.qualityScore)
        assertTrue("Huawei HiAI must outrank legacy Pico", huaweiBasic.qualityScore > picoLegacy.qualityScore)
        assertEquals(picoLegacy.id, ranked.last().id)
    }

    @Test
    fun offlineOnlyModeInvokesOnSegmentCompletedForEveryFinishedSegment() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val driver = FakeHardwareDriver(localReady = true, localArabic = true, localEnglish = true)
        var cloudCalls = 0

        val engine = HybridProfessorAudioEngine(
            driver = driver,
            isOnlineProvider = { true },
            cloudTtsProvider = { _, _ ->
                cloudCalls++
                CloudTtsResult.Failure("Should never be called in offlineOnlyMode")
            },
            dispatcher = dispatcher,
            offlineOnlyMode = true
        )

        val completedIndices = mutableListOf<Int>()
        var allDone = false
        val segments = listOf(
            SpokenBoardSegment("seg_0", "الفقرة الأولى تشرح جزيء DNA.", "1"),
            SpokenBoardSegment("seg_1", "الفقرة الثانية تشرح طاقة ATP.", "2"),
            SpokenBoardSegment("seg_2", "الفقرة الثالثة تلخص الفكرة بالكامل.", "3")
        )

        engine.speakSegments(
            segments = segments,
            language = AppLanguage.AR,
            startIndex = 0,
            onSegmentCompleted = { idx -> completedIndices.add(idx) },
            onComplete = { allDone = true }
        )
        advanceUntilIdle()

        assertTrue(allDone)
        assertEquals(0, cloudCalls)
        assertEquals(listOf(0, 1, 2), completedIndices)
        engine.release()
    }

    @Test
    fun arabicDiacritizationRatioSpeechNormalizationAndStandardizedAuditionSampleWorkOfflineOnly() {
        val originalDisplay = "ضغط الدم 120/80 mmHg في الخلية وDNA"
        val spoken = com.example.domain.voice.ScientificSpeechNormalizer.normalizeForSpeech(
            raw = originalDisplay,
            language = AppLanguage.AR
        )
        // Original display string is untouched; spoken text expands ratios, units, and key academic diacritics
        assertEquals("ضغط الدم 120/80 mmHg في الخلية وDNA", originalDisplay)
        assertTrue("Expected numeric ratio spoken as 'على'", spoken.contains("120 على 80"))
        assertTrue("Expected selective Arabic diacritization on الخلية", spoken.contains("الخَلِيَّة"))

        val arSample = com.example.domain.voice.StandardizedAuditionSamples.forLanguage(AppLanguage.AR)
        val enSample = com.example.domain.voice.StandardizedAuditionSamples.forLanguage(AppLanguage.EN)
        assertTrue(arSample.contains("الميتوكوندريا") && arSample.contains("120/80"))
        assertTrue(enSample.contains("Mitochondria") && enSample.contains("120/80"))

        val labelAr = com.example.domain.voice.LocalVoiceQualityRanker.buildHumanVoiceLabel(
            engineLabel = "Google Speech Services",
            localeTag = "ar-EG",
            rawVoiceName = "ar-xa-x-arz-local",
            isNeural = true,
            isAr = true
        )
        assertTrue("Label should honestly mark HQ Candidate without claiming verified Gemini parity", labelAr.contains("مرشح عالي الجودة"))
    }

    @Test
    fun auditionVoiceUsesFixedComparisonSampleAndMarksVoiceVerifiedAfterPlayback() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val voice = com.example.domain.voice.LocalTtsVoiceInfo(
            id = "com.google.android.tts|ar-xa-x-arz-local",
            rawVoiceName = "ar-xa-x-arz-local",
            displayName = "العربية (مصر) — مرشح عالي الجودة",
            enginePackage = "com.google.android.tts",
            engineLabel = "Google Speech Services",
            localeTag = "ar-EG",
            language = AppLanguage.AR,
            qualityScore = 82,
            isNeuralCandidate = true,
            genderHint = "أكاديمي",
            isOfflineInstalled = true,
            isVerifiedByTest = false
        )
        val driver = object : ProfessorAudioHardwareDriver {
            val spokenTexts = mutableListOf<String>()
            private var catalogCallback: ((List<com.example.domain.voice.LocalTtsVoiceInfo>, List<com.example.domain.voice.LocalTtsEngineSummary>, String) -> Unit)? = null

            override fun setOnCatalogUpdated(callback: (List<com.example.domain.voice.LocalTtsVoiceInfo>, List<com.example.domain.voice.LocalTtsEngineSummary>, String) -> Unit) {
                catalogCallback = callback
            }

            override fun initialize(onInitialized: (Boolean, String, Boolean, Boolean, String?) -> Unit) {
                catalogCallback?.invoke(
                    listOf(voice),
                    listOf(com.example.domain.voice.LocalTtsEngineSummary(voice.enginePackage, voice.engineLabel, 1, 0, true)),
                    voice.id
                )
                onInitialized(true, voice.enginePackage, true, true, null)
            }

            override fun requestAudioFocus(onFocusLost: () -> Unit) = Unit
            override fun abandonAudioFocus() = Unit
            override fun speakLocal(
                text: String,
                language: AppLanguage,
                speechRate: Float,
                onStarted: () -> Unit,
                onRangeProgress: (Float) -> Unit,
                onDone: () -> Unit,
                onError: (String) -> Unit
            ): AudioPlaybackOutcome {
                spokenTexts.add(text)
                onStarted()
                onRangeProgress(1f)
                onDone()
                return AudioPlaybackOutcome(succeeded = true, initStatus = "Audition OK")
            }

            override suspend fun playCloudAudio(
                payload: CloudAudioPayload,
                classified: ClassifiedAudioPayload,
                speechRate: Float,
                onPlaybackStarted: (String) -> Unit,
                onPlaybackProgress: (Float, Float) -> Unit
            ): AudioPlaybackOutcome = AudioPlaybackOutcome(succeeded = false, initStatus = "Disabled")

            override fun pauseActivePlayback() = Unit
            override fun stopActivePlayback() = Unit
            override fun setLocalSpeechRate(rate: Float) = Unit
            override fun release() = Unit
        }

        var cloudCalls = 0
        val engine = HybridProfessorAudioEngine(
            driver = driver,
            isOnlineProvider = { true },
            cloudTtsProvider = { _, _ ->
                cloudCalls++
                CloudTtsResult.Failure("Cloud TTS forbidden")
            },
            dispatcher = dispatcher,
            offlineOnlyMode = true
        )

        // Initially unverified (estimated only)
        assertFalse(engine.availableVoices.value.first().isVerifiedByTest)

        // Run fixed standardized audition sample
        engine.auditionVoice(voice, AppLanguage.AR)
        advanceUntilIdle()

        assertEquals(0, cloudCalls)
        assertEquals(1, driver.spokenTexts.size)
        assertTrue(
            "Audition must speak normalized standardized Arabic comparison sample",
            driver.spokenTexts.first().contains("120 على 80")
        )
        val updatedVoice = engine.availableVoices.value.first { it.id == voice.id }
        assertTrue("Voice must be marked verified ONLY after real audition playback succeeds", updatedVoice.isVerifiedByTest)
        assertTrue(updatedVoice.lastAuditionStatus.contains("✓"))
        engine.release()
    }
}
