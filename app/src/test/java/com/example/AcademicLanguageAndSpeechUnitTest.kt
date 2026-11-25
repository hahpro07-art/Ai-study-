package com.example

import com.example.core.AppLanguage
import com.example.data.ai.SpokenBoardSegment
import com.example.domain.language.AcademicQualityResult
import com.example.domain.language.ArabicEnglishNumberNormalizer
import com.example.domain.language.DetectedContentLanguage
import com.example.domain.language.LanguageQualityControlEngine
import com.example.domain.language.LanguageQualityStatus
import com.example.domain.language.QualityIssueSeverity
import com.example.domain.language.ScientificGlossary
import com.example.domain.language.ScientificTermEntry
import com.example.domain.language.SpeechTextPreparationEngine
import com.example.domain.voice.AudioPlaybackOutcome
import com.example.domain.voice.AudioPlaybackState
import com.example.domain.voice.ClassifiedAudioPayload
import com.example.domain.voice.CloudAudioPayload
import com.example.domain.voice.CloudTtsResult
import com.example.domain.voice.HybridProfessorAudioEngine
import com.example.domain.voice.ProfessorAudioHardwareDriver
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AcademicLanguageAndSpeechUnitTest {

    @Before
    fun setUp() {
        LanguageQualityControlEngine.clearCache()
        SpeechTextPreparationEngine.clearCache()
        ScientificGlossary.clearCustomTerms()
    }

    // -------------------------------------------------------------------------
    // 1. Mandatory Arabic Test Sentence
    // -------------------------------------------------------------------------
    @Test
    fun mandatoryArabicSentenceDetectsArabicAndPreparesCleanDisplayVsVocalizedSpeech() {
        val arabicSentence =
            "يتكون الجهاز العصبي المركزي من الدماغ والحبل الشوكي، ويؤدي دوراً أساسياً في استقبال المعلومات ومعالجتها وإصدار الاستجابات المناسبة."

        val qc = LanguageQualityControlEngine.reviewLocally(
            rawText = arabicSentence,
            preferredLanguage = AppLanguage.AR,
            hasEnglishTtsAvailable = true
        )

        assertEquals(DetectedContentLanguage.ARABIC, qc.detectedLanguage)
        assertEquals(LanguageQualityStatus.PASSED_LOCAL_RULES_ONLY, qc.qualityStatus)
        assertTrue("Display text should stay clean and readable", qc.displayedText.contains("الجهاز العصبي المركزي"))
        assertTrue("Speech text must be non-empty", qc.preparedSpeechText.isNotBlank())
        assertTrue(
            "Arabic speech text should include selective MSA vocalization for neural TTS",
            qc.preparedSpeechText.any { it in '\u064B'..'\u065F' }
        )
        assertTrue(
            "Pure Arabic sentence must route all segments exclusively to Arabic Sherpa target",
            qc.speechSegments.isNotEmpty() && qc.speechSegments.all {
                it.language == AppLanguage.AR && it.modelTarget == SpeechTextPreparationEngine.MODEL_TARGET_AR_SHERPA
            }
        )
        assertTrue(
            "Glossary should recognize Central Nervous System via its Arabic equivalent",
            qc.specialTerms.any { it.originalTerm == "Central Nervous System" }
        )
        assertTrue(qc.isSafeForTts)
    }

    // -------------------------------------------------------------------------
    // 2. Mandatory English Test Sentence
    // -------------------------------------------------------------------------
    @Test
    fun mandatoryEnglishSentenceDetectsEnglishAndRoutesToEnglishSherpaTarget() {
        val englishSentence =
            "The central nervous system consists of the brain and spinal cord. It receives, processes, and integrates information to coordinate the body's responses."

        val qc = LanguageQualityControlEngine.reviewLocally(
            rawText = englishSentence,
            preferredLanguage = AppLanguage.EN,
            hasEnglishTtsAvailable = true
        )

        assertEquals(DetectedContentLanguage.ENGLISH, qc.detectedLanguage)
        assertEquals(LanguageQualityStatus.PASSED_LOCAL_RULES_ONLY, qc.qualityStatus)
        assertTrue(qc.displayedText.contains("central nervous system"))
        assertTrue(
            "English sentence must route all segments exclusively to English Sherpa target",
            qc.speechSegments.isNotEmpty() && qc.speechSegments.all {
                it.language == AppLanguage.EN && it.modelTarget == SpeechTextPreparationEngine.MODEL_TARGET_EN_SHERPA
            }
        )
        assertTrue(qc.specialTerms.any { it.originalTerm == "Central Nervous System" })
        assertTrue(qc.specialTerms.any { it.originalTerm == "Brain" })
        assertTrue(qc.specialTerms.any { it.originalTerm == "Spinal Cord" })
        assertTrue(qc.isSafeForTts)
    }

    // -------------------------------------------------------------------------
    // 3. Mandatory Mixed Arabic + English Sentence
    // -------------------------------------------------------------------------
    @Test
    fun mandatoryMixedSentencePreservesTermsInDisplayAndSplitsBilingualSegmentsInOrder() {
        val mixedSentence =
            "يتكون Central Nervous System من Brain وSpinal Cord، ويعمل على تنظيم وتنسيق وظائف الجسم."

        // Case A: Both Arabic and English TTS available -> strict ordered AR/EN segmentation
        val qcBilingual = LanguageQualityControlEngine.reviewLocally(
            rawText = mixedSentence,
            preferredLanguage = AppLanguage.AR,
            hasEnglishTtsAvailable = true
        )

        assertEquals(DetectedContentLanguage.MIXED, qcBilingual.detectedLanguage)
        // Display text MUST preserve original English terms verbatim (never overwrite!)
        assertTrue(qcBilingual.displayedText.contains("Central Nervous System"))
        assertTrue(qcBilingual.displayedText.contains("Brain"))
        assertTrue(qcBilingual.displayedText.contains("Spinal Cord"))

        val enSegments = qcBilingual.speechSegments.filter { it.language == AppLanguage.EN }
        val arSegments = qcBilingual.speechSegments.filter { it.language == AppLanguage.AR }

        assertEquals(
            "Expected exact 3 English term segments in order",
            listOf("Central Nervous System", "Brain", "Spinal Cord"),
            enSegments.map { it.text }
        )
        assertTrue(
            "All English segments must target English Sherpa model",
            enSegments.all { it.modelTarget == SpeechTextPreparationEngine.MODEL_TARGET_EN_SHERPA }
        )
        assertTrue(
            "No Arabic segment may contain raw Latin English letters",
            arSegments.none { seg -> seg.text.any { it in 'A'..'Z' || it in 'a'..'z' } }
        )
        // Verify exact sequential ordering: AR -> EN(CNS) -> AR -> EN(Brain) -> AR -> EN(Spinal Cord) -> AR
        val indices = qcBilingual.speechSegments.map { it.index }
        assertEquals((0 until qcBilingual.speechSegments.size).toList(), indices)
        val cnsIdx = qcBilingual.speechSegments.indexOfFirst { it.text == "Central Nervous System" }
        val brainIdx = qcBilingual.speechSegments.indexOfFirst { it.text == "Brain" }
        val spinalIdx = qcBilingual.speechSegments.indexOfFirst { it.text == "Spinal Cord" }
        assertTrue("English segments must appear in original order", cnsIdx in 1 until brainIdx && brainIdx < spinalIdx)

        // Case B: Arabic-only Sherpa model (English TTS unavailable) -> NO raw English sent to Arabic model!
        val qcArabicOnly = LanguageQualityControlEngine.reviewLocally(
            rawText = mixedSentence,
            preferredLanguage = AppLanguage.AR,
            hasEnglishTtsAvailable = false
        )
        assertTrue(
            "Arabic-only fallback must resolve English terms via glossary so zero Latin text hits Arabic Sherpa model: ${qcArabicOnly.preparedSpeechText}",
            qcArabicOnly.speechSegments.all { seg ->
                seg.language == AppLanguage.AR && seg.text.none { it in 'A'..'Z' || it in 'a'..'z' }
            }
        )
        assertTrue(qcArabicOnly.preparedSpeechText.contains("الجِهَازُ العَصَبِيُّ المَرْكَزِيُّ") || qcArabicOnly.preparedSpeechText.contains("الجهاز العصبي المركزي"))
    }

    // -------------------------------------------------------------------------
    // 4. Numbers, Fractions, Dates, Percentages, Temperatures & Units
    // -------------------------------------------------------------------------
    @Test
    fun normalizesNumbersFractionsDatesPercentagesTemperaturesAndUnitsInArabicAndEnglish() {
        val arRaw = "في تاريخ 15/03/2024 بلغ ضغط الدم 120/80 mmHg ودرجة الحرارة 37.5°C بنسبة 75% ومقدار 3/4 في عام 2025."
        val arSpoken = ArabicEnglishNumberNormalizer.normalizeNumbersUnitsAndAbbreviations(arRaw, AppLanguage.AR)

        assertTrue("Expected spoken Arabic date (مارس), got: $arSpoken", arSpoken.contains("مارس"))
        assertTrue("Expected spoken year 2025, got: $arSpoken", arSpoken.contains("ألفان وخمسة وعشرون"))
        assertTrue("Expected mmHg spoken unit, got: $arSpoken", arSpoken.contains("مليمتر زئبقي"))
        assertTrue("Expected Celsius spoken unit, got: $arSpoken", arSpoken.contains("درجة مئوية"))
        assertTrue("Expected percentage spoken, got: $arSpoken", arSpoken.contains("بالمئة"))
        assertTrue("Expected 3/4 Arabic fraction, got: $arSpoken", arSpoken.contains("ثلاثة أرباع"))
        assertFalse("Digits should be expanded for clean neural TTS: $arSpoken", arSpoken.any { it.isDigit() })

        val enRaw = "On 15/03/2024, blood pressure was 120/80 mmHg, temperature 98.6°F, concentration 3.5 mg/dL, 3/4 full, 50%."
        val enSpoken = ArabicEnglishNumberNormalizer.normalizeNumbersUnitsAndAbbreviations(enRaw, AppLanguage.EN)

        assertTrue("Expected March in English date: $enSpoken", enSpoken.contains("March"))
        assertTrue("Expected millimeters of mercury: $enSpoken", enSpoken.contains("millimeters of mercury"))
        assertTrue("Expected degrees Fahrenheit: $enSpoken", enSpoken.contains("degrees Fahrenheit"))
        assertTrue("Expected milligrams per deciliter: $enSpoken", enSpoken.contains("milligrams per deciliter"))
        assertTrue("Expected three quarters: $enSpoken", enSpoken.contains("three quarters"))
        assertTrue("Expected fifty percent: $enSpoken", enSpoken.contains("fifty percent"))
        assertFalse("Digits should be expanded in English speech: $enSpoken", enSpoken.any { it.isDigit() })
    }

    // -------------------------------------------------------------------------
    // 5. Long Medical Terms & Extensible Scientific Glossary
    // -------------------------------------------------------------------------
    @Test
    fun scientificGlossaryCoversCoreMedicalTermsAndSupportsRuntimeExtension() {
        assertEquals("الجهاز العصبي المركزي", ScientificGlossary.lookup("Central Nervous System")?.approvedArabicTranslation)
        assertEquals("النواقل العصبية", ScientificGlossary.lookup("Neurotransmitters")?.approvedArabicTranslation)
        assertEquals("الاستتباب", ScientificGlossary.lookup("Homeostasis")?.approvedArabicTranslation)
        assertEquals("الميتوكوندريا", ScientificGlossary.lookup("Mitochondria")?.approvedArabicTranslation)
        assertEquals("الشبكة الإندوبلازمية", ScientificGlossary.lookup("Endoplasmic Reticulum")?.approvedArabicTranslation)

        // Runtime extensibility
        ScientificGlossary.registerTerm(
            ScientificTermEntry(
                originalTerm = "Glomerular Filtration Rate",
                approvedArabicTranslation = "معدل الترشيح الكبيبي",
                phoneticPronunciationAr = "غلوميرولار فلتريشن ريت",
                usageContext = "Renal Physiology: volume filtered by kidneys per minute",
                category = "Nephrology",
                aliases = listOf("GFR")
            )
        )
        val lookupByAlias = ScientificGlossary.lookup("GFR")
        assertNotNull(lookupByAlias)
        assertEquals("معدل الترشيح الكبيبي", lookupByAlias?.approvedArabicTranslation)
    }

    // -------------------------------------------------------------------------
    // 6. Already-Diacritized Arabic Sentence Preservation
    // -------------------------------------------------------------------------
    @Test
    fun alreadyDiacritizedArabicSentenceIsPreservedWithoutDoubleDiacriticCorruption() {
        val preVocalized = "يُعَدُّ الدِّمَاغُ مَرْكَزَ التَّحَكُّمِ الرَّئِيسَ فِي الجِسْمِ."
        val vocalizedResult = SpeechTextPreparationEngine.applySelectiveArabicDiacritization(preVocalized)

        assertEquals(
            "Already-diacritized words must be preserved verbatim without stacking duplicate harakat",
            preVocalized,
            vocalizedResult
        )
    }

    // -------------------------------------------------------------------------
    // 7. Long Paragraphs, Punctuation, Markdown, Code & Citation Stripping
    // -------------------------------------------------------------------------
    @Test
    fun longParagraphsStripMarkdownAndCitationsAndChunkSafely() {
        val dirtyParagraph = buildString {
            append("## **آلية النقل العصبي** [neuro_lecture.pdf - p. 12]\n\n")
            append("```kotlin\nval ignoreMe = 42\n```\n")
            repeat(12) { idx ->
                append("تنتقل الإشارة العصبية عبر المحور العصبي بدقة عالية في المرحلة رقم ${idx + 1} , ثم تصل إلى المشبك العصبي لتنقل المعلومة؟ ")
            }
        }

        val qc = LanguageQualityControlEngine.reviewLocally(
            rawText = dirtyParagraph,
            preferredLanguage = AppLanguage.AR,
            hasEnglishTtsAvailable = true,
            maxChunkChars = 220
        )

        assertFalse("Speech must strip Markdown hashes/asterisks", qc.preparedSpeechText.contains("##") || qc.preparedSpeechText.contains("**"))
        assertFalse("Speech must strip code fences", qc.preparedSpeechText.contains("ignoreMe"))
        assertFalse("Speech must strip PDF citations", qc.preparedSpeechText.contains("neuro_lecture.pdf"))
        assertTrue("Displayed text must normalize Arabic comma", qc.displayedText.contains("،"))
        assertTrue("Long paragraph must be split into multiple safe chunks", qc.speechSegments.size >= 4)
        assertTrue("Every speech chunk must respect maxChunkChars", qc.speechSegments.all { it.text.length <= 220 && it.text.isNotBlank() })
    }

    // -------------------------------------------------------------------------
    // 8. Scientific Abbreviations & Chemical Ions
    // -------------------------------------------------------------------------
    @Test
    fun scientificAbbreviationsAndIonsExpandCleanly() {
        val arAbbrev = "ينسخ DNA إلى mRNA لإنتاج الطاقة عبر ATP مع تنظيم pH وأيونات Na+ و Ca2+ و CO2 و H2O."
        val arSpoken = ArabicEnglishNumberNormalizer.normalizeNumbersUnitsAndAbbreviations(arAbbrev, AppLanguage.AR)
        assertTrue(arSpoken.contains("دي إن إيه"))
        assertTrue(arSpoken.contains("الحمض النووي الريبوزي الرسول"))
        assertTrue(arSpoken.contains("إيه تي بي"))
        assertTrue(arSpoken.contains("الرقم الهيدروجيني"))
        assertTrue(arSpoken.contains("أيون الصوديوم"))
        assertTrue(arSpoken.contains("أيون الكالسيوم"))
        assertTrue(arSpoken.contains("ثاني أكسيد الكربون"))

        val enAbbrev = "DNA transcribes into mRNA while ATP and pH regulate CO2 and Na+."
        val enSpoken = ArabicEnglishNumberNormalizer.normalizeNumbersUnitsAndAbbreviations(enAbbrev, AppLanguage.EN)
        assertTrue(enSpoken.contains("D N A"))
        assertTrue(enSpoken.contains("messenger R N A"))
        assertTrue(enSpoken.contains("A T P"))
        assertTrue(enSpoken.contains("p H"))
        assertTrue(enSpoken.contains("sodium ion"))
    }

    // -------------------------------------------------------------------------
    // 9. Independent 4-Stage LQC: AI Success, Caching, Honest Failure & TTS Gate
    // -------------------------------------------------------------------------
    @Test
    fun independentLqcCachesAiResultsReportsHonestFailureAndBlocksCorruptedOutput() = runTest {
        var aiCalls = 0
        val input = "تعمل الميتوكوندريا على على إنتاج الطاقة داخل الخلية ,"

        val first = LanguageQualityControlEngine.reviewWithAiAndRules(
            rawText = input,
            preferredLanguage = AppLanguage.AR,
            hasEnglishTtsAvailable = true,
            aiJsonExecutor = {
                aiCalls++
                """
                {
                  "reviewedDisplayText": "تعمل الميتوكوندريا على إنتاج الطاقة داخل الخلية.",
                  "preparedSpeechHint": "تَعْمَلُ المِيتُوكُونْدْرِيَا عَلَى إِنْتَاجِ الطَّاقَةِ دَاخِلَ الخَلِيَّةِ.",
                  "issues": [
                    {
                      "category": "GRAMMAR",
                      "severity": "INFO",
                      "message": "Removed repeated preposition 'على'.",
                      "suggestion": ""
                    }
                  ],
                  "scientificNotes": []
                }
                """.trimIndent()
            }
        )

        assertEquals(1, aiCalls)
        assertEquals(LanguageQualityStatus.PASSED_AI_AND_RULES, first.qualityStatus)
        assertFalse(first.fromCache)
        assertEquals("تعمل الميتوكوندريا على إنتاج الطاقة داخل الخلية.", first.displayedText)
        assertTrue(first.wasModifiedByQc)

        // Second identical call MUST hit SHA-256 cache with 0 extra AI invocations!
        val second = LanguageQualityControlEngine.reviewWithAiAndRules(
            rawText = input,
            preferredLanguage = AppLanguage.AR,
            hasEnglishTtsAvailable = true,
            aiJsonExecutor = {
                aiCalls++
                error("Should never be invoked on cached text")
            }
        )
        assertEquals(1, aiCalls)
        assertTrue(second.fromCache)
        assertEquals(first.displayedText, second.displayedText)

        // Honest failure reporting: if AI throws, status MUST be FAILED_AI_UNAVAILABLE (NEVER PASSED_AI_AND_RULES!)
        val failedAi = LanguageQualityControlEngine.reviewWithAiAndRules(
            rawText = "الجهاز العصبي المركزي ينسق استجابات الجسم.",
            preferredLanguage = AppLanguage.AR,
            hasEnglishTtsAvailable = true,
            aiJsonExecutor = { throw IllegalStateException("Offline / HTTP 503") }
        )
        assertEquals(LanguageQualityStatus.FAILED_AI_UNAVAILABLE, failedAi.qualityStatus)
        assertTrue(failedAi.qualityIssues.any { it.message.contains("AI Language Quality Control") })

        // Blocking TTS gate on raw JSON dump
        val corrupted = LanguageQualityControlEngine.reviewLocally(
            rawText = """{"action":"EXPLAIN","segments":[{"spokenText":"broken"}]}""",
            preferredLanguage = AppLanguage.AR
        )
        assertEquals(LanguageQualityStatus.NEEDS_REVIEW, corrupted.qualityStatus)
        assertFalse("Corrupted JSON payload must be blocked from TTS", corrupted.isSafeForTts)
        assertTrue(corrupted.qualityIssues.any { it.severity == QualityIssueSeverity.BLOCKING })

        // Structured JSON output contract verification
        val jsonStr = first.toJsonString()
        assertTrue(jsonStr.contains("\"displayedText\""))
        assertTrue(jsonStr.contains("\"detectedLanguage\":\"AR\""))
        assertTrue(jsonStr.contains("\"preparedSpeechText\""))
        assertTrue(jsonStr.contains("\"speechSegments\":["))
        assertTrue(jsonStr.contains("\"specialTerms\":["))
        assertTrue(jsonStr.contains("\"qualityStatus\":\"PASSED_AI_AND_RULES\""))
    }

    // -------------------------------------------------------------------------
    // 10. End-to-End HybridProfessorAudioEngine Bilingual Sherpa-ONNX Routing
    // -------------------------------------------------------------------------
    @Test
    fun hybridAudioEngineRoutesMixedSentenceSeparatelyToArabicAndEnglishSherpaModels() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val mixedSentence =
            "يتكون Central Nervous System من Brain وSpinal Cord، ويعمل على تنظيم وتنسيق وظائف الجسم."

        // Case A: Both Arabic & English Sherpa-ONNX models installed
        val recordedCallsBoth = mutableListOf<Pair<AppLanguage, String>>()
        val bilingualDriver = RecordingSherpaDriver(
            arSherpaReady = true,
            enSherpaReady = true,
            onSherpaPlay = { lang, txt -> recordedCallsBoth.add(lang to txt) }
        )
        val engineBoth = HybridProfessorAudioEngine(
            driver = bilingualDriver,
            isOnlineProvider = { false },
            cloudTtsProvider = { _, _ -> CloudTtsResult.Failure("Offline") },
            dispatcher = dispatcher,
            offlineOnlyMode = true
        )
        advanceUntilIdle()

        engineBoth.speakSegments(
            segments = listOf(SpokenBoardSegment("mix_1", mixedSentence, mixedSentence)),
            language = AppLanguage.AR
        )
        advanceUntilIdle()

        val enCalls = recordedCallsBoth.filter { it.first == AppLanguage.EN }.map { it.second }
        val arCalls = recordedCallsBoth.filter { it.first == AppLanguage.AR }.map { it.second }

        assertEquals(
            "English Sherpa-ONNX model must receive the 3 English terms in exact order",
            listOf("Central Nervous System", "Brain", "Spinal Cord"),
            enCalls
        )
        assertTrue("Arabic Sherpa-ONNX model must receive the Arabic chunks", arCalls.isNotEmpty())
        assertTrue(
            "Arabic Sherpa-ONNX model must NEVER receive raw English Latin words",
            arCalls.none { txt -> txt.any { it in 'A'..'Z' || it in 'a'..'z' } }
        )
        assertEquals(AudioPlaybackState.IDLE, engineBoth.playbackState.value)
        engineBoth.release()

        // Case B: ONLY Arabic Sherpa-ONNX installed (no English model, offline)
        val recordedCallsArOnly = mutableListOf<Pair<AppLanguage, String>>()
        val arOnlyDriver = RecordingSherpaDriver(
            arSherpaReady = true,
            enSherpaReady = false,
            onSherpaPlay = { lang, txt -> recordedCallsArOnly.add(lang to txt) }
        )
        val engineArOnly = HybridProfessorAudioEngine(
            driver = arOnlyDriver,
            isOnlineProvider = { false },
            cloudTtsProvider = { _, _ -> CloudTtsResult.Failure("Offline") },
            dispatcher = dispatcher,
            offlineOnlyMode = true
        )
        advanceUntilIdle()

        engineArOnly.speakSegments(
            segments = listOf(SpokenBoardSegment("mix_2", mixedSentence, mixedSentence)),
            language = AppLanguage.AR
        )
        advanceUntilIdle()

        assertTrue("Arabic-only playback must succeed via glossary adaptation", recordedCallsArOnly.isNotEmpty())
        assertTrue(
            "Arabic-only Sherpa model must NEVER receive raw English Latin strings: $recordedCallsArOnly",
            recordedCallsArOnly.all { (lang, txt) ->
                lang == AppLanguage.AR && txt.none { it in 'A'..'Z' || it in 'a'..'z' }
            }
        )
        engineArOnly.release()
    }

    private class RecordingSherpaDriver(
        private val arSherpaReady: Boolean,
        private val enSherpaReady: Boolean,
        private val onSherpaPlay: (AppLanguage, String) -> Unit
    ) : ProfessorAudioHardwareDriver {
        override fun initialize(
            onInitialized: (Boolean, String, Boolean, Boolean, String?) -> Unit
        ) {
            onInitialized(false, "", false, false, null)
        }

        override fun setOnSherpaModelsChanged(callback: (Boolean, Boolean, String) -> Unit) {
            callback(arSherpaReady, enSherpaReady, "Sherpa-ONNX Kareem")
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
        ): AudioPlaybackOutcome = AudioPlaybackOutcome(false, "Local disabled", "Local disabled")

        override suspend fun playCloudAudio(
            payload: CloudAudioPayload,
            classified: ClassifiedAudioPayload,
            speechRate: Float,
            onPlaybackStarted: (String) -> Unit,
            onPlaybackProgress: (Float, Float) -> Unit
        ): AudioPlaybackOutcome = AudioPlaybackOutcome(false, "Cloud disabled", "Cloud disabled")

        override suspend fun playSherpaNeuralAudio(
            text: String,
            language: AppLanguage,
            speechRate: Float,
            onPlaybackStarted: (String) -> Unit,
            onPlaybackProgress: (Float, Float) -> Unit
        ): AudioPlaybackOutcome {
            onSherpaPlay(language, text)
            onPlaybackStarted("Sherpa-ONNX (${language.name})")
            onPlaybackProgress(1f, 0.5f)
            return AudioPlaybackOutcome(true, "Sherpa-ONNX (${language.name}) completed")
        }

        override fun pauseActivePlayback() = Unit
        override fun stopActivePlayback() = Unit
        override fun setLocalSpeechRate(rate: Float) = Unit
        override fun release() = Unit
    }
}
