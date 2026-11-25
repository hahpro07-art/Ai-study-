package com.example.domain.voice

import com.example.core.AppLanguage

/**
 * Metadata for a REAL offline local Android TTS voice discovered on the user's device.
 * NEVER fabricated — populated strictly from Android TextToSpeech engines & Voice objects.
 */
data class LocalTtsVoiceInfo(
    val id: String,
    val rawVoiceName: String,
    val displayName: String,
    val enginePackage: String,
    val engineLabel: String,
    val localeTag: String,
    val language: AppLanguage,
    val qualityScore: Int,
    val isNeuralCandidate: Boolean,
    val genderHint: String,
    val isOfflineInstalled: Boolean = true,
    val isVerifiedByTest: Boolean = false,
    val lastAuditionStatus: String = ""
)

object StandardizedAuditionSamples {
    /**
     * Fixed standardized Arabic academic comparison sample used identically across EVERY
     * discovered voice so the student can fairly compare pronunciation, pacing, and naturalness.
     */
    const val ARABIC_COMPARISON_SAMPLE =
        "أهلاً بكم في الفصل الدراسي الذكي. تقوم الميتوكوندريا بإنتاج طاقة ATP عبر التنفس الخلوي، ويبلغ ضغط الدم الطبيعي 120/80 mmHg."

    const val ENGLISH_COMPARISON_SAMPLE =
        "Welcome to the smart virtual classroom. Mitochondria produce ATP energy through cellular respiration, while normal blood pressure is 120/80 mmHg."

    fun forLanguage(language: AppLanguage): String =
        if (language == AppLanguage.AR) ARABIC_COMPARISON_SAMPLE else ENGLISH_COMPARISON_SAMPLE
}

/**
 * Summary of an installed local Android TTS engine discovered via `TextToSpeech.engines`.
 */
data class LocalTtsEngineSummary(
    val packageName: String,
    val label: String,
    val arabicVoiceCount: Int,
    val englishVoiceCount: Int,
    val hasNeuralCandidate: Boolean
)

/**
 * Pure, deterministic, unit-testable ranker that scores and sorts ALL real offline voices
 * discovered across every installed Android TTS engine on the device, automatically favoring
 * Neural / High-Quality offline engines (e.g., Sherpa-ONNX / Piper, Google Speech Services
 * high-quality offline voices, Acapela, Samsung SMT, RHVoice) over basic robotic engines
 * like legacy Huawei HiAI / Pico / eSpeak.
 */
object LocalVoiceQualityRanker {

    /**
     * Computes a normalized quality score (0..100) and neural candidacy flag for a real voice.
     * @param androidVoiceQuality standard Android Voice.QUALITY_* integer (100..500, default 300)
     */
    fun scoreVoice(
        enginePackage: String,
        rawVoiceName: String,
        localeTag: String,
        androidVoiceQuality: Int = 300,
        isOfflineInstalled: Boolean = true
    ): Pair<Int, Boolean> {
        val pkg = enginePackage.lowercase()
        val vName = rawVoiceName.lowercase()
        val loc = localeTag.lowercase()

        var score = 35
        var isNeural = false

        when {
            pkg.contains("sherpa") || pkg.contains("piper") || pkg.contains("vits") || pkg.contains("kokoro") -> {
                score += 46
                isNeural = true
            }
            pkg.contains("com.google.android.tts") -> {
                score += 34
                if (androidVoiceQuality >= 400 || vName.contains("local") || vName.contains("neural") || vName.contains("wavenet")) {
                    isNeural = true
                    score += 8
                }
            }
            pkg.contains("acapela") || pkg.contains("ivona") || pkg.contains("vocalizer") || pkg.contains("cereproc") || pkg.contains("microsoft") -> {
                score += 30
                if (androidVoiceQuality >= 400 || vName.contains("neural") || vName.contains("hq")) {
                    isNeural = true
                    score += 6
                }
            }
            pkg.contains("samsung") -> {
                score += 24
                if (androidVoiceQuality >= 400) {
                    isNeural = true
                    score += 4
                }
            }
            pkg.contains("rhvoice") -> {
                score += 20
            }
            pkg.contains("huawei") || pkg.contains("hiai") -> {
                // Functional Huawei HarmonyOS/EMUI fallback, ranked below dedicated Neural engines
                score += 10
            }
            pkg.contains("espeak") || pkg.contains("pico") -> {
                score -= 22
            }
        }

        // Android Voice.QUALITY_* tier (VERY_HIGH=500, HIGH=400, NORMAL=300, LOW=200)
        score += when {
            androidVoiceQuality >= 500 -> 14
            androidVoiceQuality >= 400 -> 9
            androidVoiceQuality >= 300 -> 3
            else -> -8
        }

        if (vName.contains("neural") || vName.contains("vits") || vName.contains("piper") || vName.contains("hq")) {
            isNeural = true
            score += 6
        }

        // Regional Arabic clarity preferences
        if (loc.startsWith("ar")) {
            score += when {
                loc.contains("sa") || loc.contains("xa") -> 4
                loc.contains("eg") || loc.contains("ae") || loc.contains("jo") -> 3
                else -> 1
            }
        }

        if (!isOfflineInstalled) {
            score -= 40
        }

        return score.coerceIn(5, 100) to isNeural
    }

    fun rankVoices(
        voices: List<LocalTtsVoiceInfo>,
        preferredLanguage: AppLanguage
    ): List<LocalTtsVoiceInfo> {
        return voices.sortedWith(
            compareByDescending<LocalTtsVoiceInfo> { it.language == preferredLanguage }
                .thenByDescending { it.isOfflineInstalled }
                .thenByDescending { it.isNeuralCandidate }
                .thenByDescending { it.qualityScore }
                .thenBy { it.displayName }
        )
    }

    fun buildHumanEngineLabel(enginePackage: String, rawLabel: String = ""): String {
        val pkg = enginePackage.lowercase()
        return when {
            pkg.contains("sherpa") -> "Sherpa-ONNX Neural TTS"
            pkg.contains("piper") -> "Piper Neural TTS"
            pkg.contains("com.google.android.tts") -> "Google Speech Services"
            pkg.contains("com.huawei.hiai") || pkg.contains("huawei") -> "Huawei HiAI TTS"
            pkg.contains("samsung") -> "Samsung TTS"
            pkg.contains("acapela") -> "Acapela TTS"
            pkg.contains("rhvoice") -> "RHVoice Offline"
            pkg.contains("microsoft") -> "Microsoft TTS"
            pkg.contains("espeak") -> "eSpeak NG"
            rawLabel.isNotBlank() -> rawLabel.trim()
            else -> enginePackage.substringAfterLast('.').replaceFirstChar { it.uppercase() }
        }
    }

    fun inferGenderHint(rawVoiceName: String, isAr: Boolean): String {
        val v = rawVoiceName.lowercase()
        val maleTokens = listOf("male", "_m_", "-m-", "ard", "arb", "tariq", "maged", "kareem", "hamed", "shakir", "omar", "fahad", "male1", "male2")
        val femaleTokens = listOf("female", "_f_", "-f-", "ara", "arc", "laila", "salma", "mariam", "zariyah", "fatima", "amira", "female1", "female2")
        return when {
            maleTokens.any { v.contains(it) } -> if (isAr) "رجالي" else "Male"
            femaleTokens.any { v.contains(it) } -> if (isAr) "نسائي" else "Female"
            else -> if (isAr) "أكاديمي" else "Standard"
        }
    }

    fun buildHumanVoiceLabel(
        engineLabel: String,
        localeTag: String,
        rawVoiceName: String,
        isNeural: Boolean,
        isAr: Boolean
    ): String {
        val region = when (localeTag.lowercase()) {
            "ar-sa" -> if (isAr) "العربية (السعودية)" else "Arabic (Saudi)"
            "ar-eg" -> if (isAr) "العربية (مصر)" else "Arabic (Egypt)"
            "ar-ae" -> if (isAr) "العربية (الإمارات)" else "Arabic (UAE)"
            "ar-jo" -> if (isAr) "العربية (الأردن)" else "Arabic (Jordan)"
            "ar-xa" -> if (isAr) "العربية الفصحى" else "Modern Standard Arabic"
            "en-us" -> if (isAr) "الإنجليزية (أمريكا)" else "English (US)"
            "en-gb" -> if (isAr) "الإنجليزية (بريطانيا)" else "English (UK)"
            else -> if (localeTag.lowercase().startsWith("ar")) {
                if (isAr) "العربية ($localeTag)" else "Arabic ($localeTag)"
            } else {
                localeTag
            }
        }
        val shortCode = rawVoiceName
            .substringAfterLast('-')
            .substringAfterLast('#')
            .take(12)
            .takeIf { it.isNotBlank() && !it.equals("local", ignoreCase = true) && !it.equals("network", ignoreCase = true) }
        val neuralTag = if (isNeural) {
            if (isAr) "مرشح عالي الجودة" else "HQ Candidate"
        } else {
            if (isAr) "محلي" else "Offline"
        }
        return buildString {
            append(region)
            if (!shortCode.isNullOrBlank()) {
                append(" • ")
                append(shortCode)
            }
            append(" — ")
            append(engineLabel)
            append(" (")
            append(neuralTag)
            append(")")
        }
    }
}
