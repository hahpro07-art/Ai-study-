package com.example.domain.language

import com.example.core.AppLanguage
import java.security.MessageDigest
import java.util.Locale

/**
 * Dedicated Speech Text Preparation Engine for Sherpa-ONNX & Offline Neural TTS.
 *
 * Responsibilities:
 *  1. Strict separation between Displayed Academic Text and Spoken Audio Text.
 *  2. Automatic content language classification (`ARABIC`, `ENGLISH`, `MIXED`).
 *  3. Removal of Markdown, code fences, URLs, citations, emojis, and non-spoken formatting noise.
 *  4. Expansion of numbers, dates, fractions, percentages, temperatures, scientific units, and abbreviations.
 *  5. Controlled, selective MSA Arabic diacritization (التشكيل الانتقائي المنضبط) for Arabic TTS
 *     without corrupting already-diacritized words or injecting unsafe case endings.
 *  6. True bilingual ordered segmentation: routes Arabic spans to the Arabic Sherpa-ONNX model
 *     (`sherpa_ar_msa`) and English spans to the English Sherpa-ONNX model (`sherpa_en_academic`)
 *     — NEVER passing raw English sentences to an Arabic-only Sherpa-ONNX model!
 *     When English TTS is unavailable, gracefully renders recognized English terms using
 *     [ScientificGlossary] so Arabic-only neural TTS reads smoothly.
 *  7. LRU caching keyed by SHA-256 so replaying audio never re-prepares text.
 */
object SpeechTextPreparationEngine {

    const val MODEL_TARGET_AR_SHERPA = "sherpa_ar_msa"
    const val MODEL_TARGET_EN_SHERPA = "sherpa_en_academic"

    private const val MAX_CACHE_ENTRIES = 128

    private val preparationCache = object : LinkedHashMap<String, SpeechPreparationPlan>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SpeechPreparationPlan>?): Boolean =
            size > MAX_CACHE_ENTRIES
    }

    data class SpeechPreparationPlan(
        val detectedLanguage: DetectedContentLanguage,
        val preparedSpeechText: String,
        val segments: List<PreparedSpeechSegment>,
        val specialTerms: List<SpecialTermTreatment>,
        val fromCache: Boolean = false
    )

    private val arabicLetterRegex = Regex("""[\u0621-\u064A\u0671]""")
    private val arabicDiacriticRegex = Regex("""[\u064B-\u065F\u0670]""")
    private val latinLetterRegex = Regex("""[A-Za-z]""")
    private val codeFenceRegex = Regex("""```[\s\S]*?```""")
    private val inlineCodeRegex = Regex("""`([^`]+)`""")
    private val markdownLinkRegex = Regex("""\[([^\]]+)\]\((?:https?://[^)]+)\)""")
    private val urlRegex = Regex("""https?://\S+|www\.\S+""")
    private val citationBracketRegex = Regex(
        """\[(?:[^\]]*(?:\.pdf|\bص\.?|\bصفحة|\bp\.?\s*\d+|\bpage\s*\d+)[^\]]*)\]""",
        RegexOption.IGNORE_CASE
    )
    private val htmlTagRegex = Regex("""</?[A-Za-z][^>]*>""")
    private val markdownNoiseRegex = Regex("""[*_~#>|]+""")
    private val bidiControlRegex = Regex("""[\u2066\u2067\u2068\u2069\u200E\u200F\u202A-\u202E]""")
    private val emojiSymbolRegex = Regex("""[\uD83C-\uDBFF\uDC00-\uDFFF\u2600-\u27BF]+""")

    // Captures multi-word or single-word English scientific phrases embedded inside Arabic prose
    // (including abbreviations/hyphens like "Central Nervous System", "Spinal Cord", "Brain", "mRNA", "pH").
    private val embeddedEnglishRunRegex = Regex(
        """(?<![A-Za-z0-9])[A-Za-z][A-Za-z0-9\-]*(?:\s+[A-Za-z][A-Za-z0-9\-]*)*"""
    )

    /**
     * Selective, linguistically safe MSA vocalization table for high-frequency academic words
     * and common homographs in Arabic science education.
     * Only applied to unvocalized Arabic tokens; already-diacritized words are left untouched.
     */
    private val selectiveMsaDiacritics: Map<String, String> = mapOf(
        "يتكون" to "يَتَكَوَّنُ",
        "تتكون" to "تَتَكَوَّنُ",
        "الجهاز" to "الجِهَازُ",
        "العصبي" to "العَصَبِيُّ",
        "المركزي" to "المَرْكَزِيُّ",
        "المحيطي" to "المُحِيطِيُّ",
        "الدماغ" to "الدِّمَاغِ",
        "الحبل" to "الحَبْلِ",
        "الشوكي" to "الشَّوْكِيِّ",
        "ويؤدي" to "وَيُؤَدِّي",
        "دورا" to "دَوْراً",
        "دوراً" to "دَوْراً",
        "أساسيا" to "أَسَاسِيّاً",
        "أساسياً" to "أَسَاسِيّاً",
        "استقبال" to "اسْتِقْبَالِ",
        "المعلومات" to "المَعْلُومَاتِ",
        "ومعالجتها" to "وَمُعَالَجَتِهَا",
        "وإصدار" to "وَإِصْدَارِ",
        "الاستجابات" to "الاسْتِجَابَاتِ",
        "المناسبة" to "المُنَاسِبَةِ",
        "ويعمل" to "وَيَعْمَلُ",
        "تنظيم" to "تَنْظِيمِ",
        "وتنسيق" to "وَتَنْسِيقِ",
        "وظائف" to "وَظَائِفِ",
        "الجسم" to "الجِسْمِ",
        "النواقل" to "النَّوَاقِلُ",
        "العصبية" to "العَصَبِيَّةُ",
        "الاستتباب" to "الاسْتِتْبَابُ",
        "الميتوكوندريا" to "المِيتُوكُونْدْرِيَا",
        "الخلية" to "الخَلِيَّةِ",
        "الطاقة" to "الطَّاقَةِ",
        "التنفس" to "التَّنَفُّسُ",
        "الخلوي" to "الخَلَوِيُّ",
        "البناء" to "البِنَاءُ",
        "الضوئي" to "الضَّوْئِيُّ",
        "المعادلة" to "المُعَادَلَةُ",
        "القانون" to "القَانُونُ",
        "القاعدة" to "القَاعِدَةُ",
        "التعريف" to "التَّعْرِيفُ",
        "المرحلة" to "المَرْحَلَةُ",
        "النتيجة" to "النَّتِيجَةُ",
        "التفاعل" to "التَّفَاعُلُ",
        "الكيميائي" to "الكِيمْيَائِيُّ",
        "الفيزيائي" to "الفِيزْيَائِيُّ",
        "الموجب" to "المُوجَبُ",
        "السالب" to "السَّالِبُ",
        "متساو" to "مُتَسَاوٍ",
        "متغير" to "مُتَغَيِّرٌ",
        "مجهول" to "مَجْهُولٌ",
        "الحل" to "الحَلُّ",
        "الشرح" to "الشَّرْحُ",
        "المثال" to "المِثَالُ"
    )

    /**
     * Automatically detects whether [text] is pure Arabic, pure English, or Mixed Arabic+English.
     */
    fun detectContentLanguage(text: String): DetectedContentLanguage {
        if (text.isBlank()) return DetectedContentLanguage.ARABIC
        val stripped = stripNonSpokenArtifacts(text)
        var arCount = 0
        var enCount = 0
        for (ch in stripped) {
            if (ch in '\u0621'..'\u064A' || ch == '\u0671') arCount++
            else if (ch in 'A'..'Z' || ch in 'a'..'z') enCount++
        }
        return when {
            arCount == 0 && enCount == 0 -> DetectedContentLanguage.ARABIC
            arCount > 0 && enCount == 0 -> DetectedContentLanguage.ARABIC
            enCount > 0 && arCount == 0 -> DetectedContentLanguage.ENGLISH
            arCount >= 3 && enCount >= 3 -> DetectedContentLanguage.MIXED
            arCount >= enCount -> DetectedContentLanguage.ARABIC
            else -> DetectedContentLanguage.ENGLISH
        }
    }

    /**
     * Strips Markdown syntax, code blocks, URLs, bracketed PDF citations, HTML, emojis, and BiDi markers
     * while preserving meaningful scientific expressions and punctuation.
     */
    fun stripNonSpokenArtifacts(raw: String): String {
        if (raw.isBlank()) return ""
        var text = raw.replace("\r\n", "\n").replace("\r", "\n")
        text = bidiControlRegex.replace(text, "")
        text = codeFenceRegex.replace(text, " ")
        text = markdownLinkRegex.replace(text, "$1")
        text = urlRegex.replace(text, " ")
        text = citationBracketRegex.replace(text, " ")
        text = htmlTagRegex.replace(text, " ")
        text = inlineCodeRegex.replace(text, "$1")
        text = emojiSymbolRegex.replace(text, " ")
        // Clean bullet prefixes at line starts
        text = text.lines().joinToString("\n") { line ->
            line.trim().replace(Regex("""^(?:[-*•●▪▸]+|\d+[.)])\s+"""), "")
        }
        text = markdownNoiseRegex.replace(text, " ")
        text = text.replace("$$", " ").replace("$", " ")
        text = text.replace(Regex("""\n{2,}"""), ". ")
        text = text.replace("\n", " ")
        return text.replace(Regex("""\s+"""), " ").trim()
    }

    /**
     * Prepares clean, cached, language-segmented spoken output from [displayText].
     *
     * @param displayText The clean academic text shown to the student (never mutated).
     * @param preferredLanguage Fallback language when text contains only numbers/symbols.
     * @param hasEnglishTtsAvailable True when Sherpa-ONNX English model or English TTS is available
     *   so mixed English spans are routed natively to the English model instead of Arabic-only TTS.
     * @param maxChunkChars Maximum chunk length for natural neural TTS synthesis.
     */
    fun prepareForSpeech(
        displayText: String,
        preferredLanguage: AppLanguage = AppLanguage.AR,
        hasEnglishTtsAvailable: Boolean = true,
        maxChunkChars: Int = 240
    ): SpeechPreparationPlan {
        if (displayText.isBlank()) {
            return SpeechPreparationPlan(
                detectedLanguage = if (preferredLanguage == AppLanguage.EN) DetectedContentLanguage.ENGLISH else DetectedContentLanguage.ARABIC,
                preparedSpeechText = "",
                segments = emptyList(),
                specialTerms = emptyList(),
                fromCache = false
            )
        }

        val cacheKey = buildCacheKey(displayText, preferredLanguage, hasEnglishTtsAvailable, maxChunkChars)
        synchronized(preparationCache) {
            preparationCache[cacheKey]?.let { cached ->
                return cached.copy(fromCache = true)
            }
        }

        val specialTerms = ScientificGlossary.findTermsInText(displayText)
        val cleaned = stripNonSpokenArtifacts(displayText)
        val detected = detectContentLanguage(cleaned)

        val rawSegments: List<PreparedSpeechSegment> = when (detected) {
            DetectedContentLanguage.ENGLISH -> {
                val spokenEn = normalizeEnglishSpokenSpan(cleaned)
                splitSafeChunks(spokenEn, maxChunkChars).mapIndexed { idx, chunk ->
                    PreparedSpeechSegment(
                        index = idx,
                        text = chunk,
                        language = AppLanguage.EN,
                        modelTarget = MODEL_TARGET_EN_SHERPA,
                        containsSpecialTerm = specialTerms.any {
                            chunk.contains(it.originalTerm, ignoreCase = true)
                        },
                        originalSpan = chunk
                    )
                }
            }

            DetectedContentLanguage.ARABIC -> {
                val spokenAr = normalizeArabicSpokenSpan(cleaned)
                splitSafeChunks(spokenAr, maxChunkChars).mapIndexed { idx, chunk ->
                    PreparedSpeechSegment(
                        index = idx,
                        text = chunk,
                        language = AppLanguage.AR,
                        modelTarget = MODEL_TARGET_AR_SHERPA,
                        containsSpecialTerm = specialTerms.any {
                            chunk.contains(it.approvedArabicTranslation, ignoreCase = true)
                        },
                        originalSpan = chunk
                    )
                }
            }

            DetectedContentLanguage.MIXED -> {
                buildMixedOrderedSegments(
                    cleanedText = cleaned,
                    preferredLanguage = preferredLanguage,
                    hasEnglishTtsAvailable = hasEnglishTtsAvailable,
                    maxChunkChars = maxChunkChars
                )
            }
        }

        val indexedSegments = rawSegments
            .filter { it.text.isNotBlank() }
            .mapIndexed { idx, seg -> seg.copy(index = idx) }

        val combinedSpeech = indexedSegments.joinToString(" ") { it.text }
            .replace(Regex("""\s+([،؛؟.!,:;])"""), "$1")
            .replace(Regex("""\s+"""), " ")
            .trim()

        val plan = SpeechPreparationPlan(
            detectedLanguage = detected,
            preparedSpeechText = combinedSpeech,
            segments = indexedSegments,
            specialTerms = specialTerms,
            fromCache = false
        )

        synchronized(preparationCache) {
            preparationCache[cacheKey] = plan
        }
        return plan
    }

    fun clearCache() {
        synchronized(preparationCache) {
            preparationCache.clear()
        }
    }

    /**
     * Splits mixed Arabic + English prose into exact ordered bilingual segments.
     *
     * Example:
     *   "يتكون Central Nervous System من Brain وSpinal Cord، ويعمل على تنظيم وتنسيق وظائف الجسم."
     * When [hasEnglishTtsAvailable] is true:
     *   [AR: "يَتَكَوَّنُ"] -> [EN: "Central Nervous System"] -> [AR: "مِن"] -> [EN: "Brain"]
     *   -> [AR: "وَ"] -> [EN: "Spinal Cord"] -> [AR: "وَيَعْمَلُ عَلَى تَنْظِيمِ وَتَنْسِيقِ وَظَائِفِ الجِسْمِ."]
     * When [hasEnglishTtsAvailable] is false:
     *   Resolves English spans through [ScientificGlossary] into natural Arabic so an Arabic-only
     *   Sherpa-ONNX model never receives raw English Latin strings!
     */
    private fun buildMixedOrderedSegments(
        cleanedText: String,
        preferredLanguage: AppLanguage,
        hasEnglishTtsAvailable: Boolean,
        maxChunkChars: Int
    ): List<PreparedSpeechSegment> {
        // First detach glued Arabic single-letter prefixes (e.g. "وSpinal Cord", "بBrain", "الـDNA")
        // so English terms always sit cleanly on their own token boundary.
        val boundarySeparated = detachGluedArabicPrefixes(cleanedText)

        // If English TTS is NOT available, convert embedded English terms using ScientificGlossary
        // (approvedArabicTranslation / phoneticPronunciationAr) and keep everything in clean Arabic!
        if (!hasEnglishTtsAvailable) {
            val arabicAdapted = replaceEnglishSpansForArabicOnlyModel(boundarySeparated)
            val normalizedAr = normalizeArabicSpokenSpan(arabicAdapted)
            return splitSafeChunks(normalizedAr, maxChunkChars).mapIndexed { idx, chunk ->
                PreparedSpeechSegment(
                    index = idx,
                    text = chunk,
                    language = AppLanguage.AR,
                    modelTarget = MODEL_TARGET_AR_SHERPA,
                    containsSpecialTerm = true,
                    originalSpan = chunk
                )
            }
        }

        // English TTS IS available -> produce ordered AR / EN segments preserving exact sequence!
        // First expand scientific units/abbreviations attached to numbers before splitting runs
        // (keep standalone English scientific phrases intact for the English Sherpa-ONNX model).
        val result = mutableListOf<PreparedSpeechSegment>()
        var cursor = 0

        for (match in embeddedEnglishRunRegex.findAll(boundarySeparated)) {
            val start = match.range.first
            val end = match.range.last + 1
            val enToken = match.value.trim()

            // Skip if this English token is actually a scientific unit immediately after a number
            // (e.g., "120/80 mmHg" or "98.6°C") — let the Arabic span keep & normalize it smoothly.
            val beforeSlice = boundarySeparated.substring(cursor, start)
            if (isUnitAttachedToPrecedingNumber(beforeSlice, enToken)) {
                continue
            }

            if (beforeSlice.isNotBlank()) {
                val normAr = normalizeArabicSpokenSpan(beforeSlice)
                if (normAr.isNotBlank() && hasSpeakableLettersOrDigits(normAr)) {
                    splitSafeChunks(normAr, maxChunkChars).forEach { chunk ->
                        result.add(
                            PreparedSpeechSegment(
                                index = result.size,
                                text = chunk,
                                language = AppLanguage.AR,
                                modelTarget = MODEL_TARGET_AR_SHERPA,
                                containsSpecialTerm = false,
                                originalSpan = beforeSlice.trim()
                            )
                        )
                    }
                }
            }

            val glossaryHit = ScientificGlossary.lookup(enToken)
            val spokenEn = normalizeEnglishSpokenSpan(enToken)
            if (spokenEn.isNotBlank()) {
                splitSafeChunks(spokenEn, maxChunkChars).forEach { chunk ->
                    result.add(
                        PreparedSpeechSegment(
                            index = result.size,
                            text = chunk,
                            language = AppLanguage.EN,
                            modelTarget = MODEL_TARGET_EN_SHERPA,
                            containsSpecialTerm = glossaryHit != null || enToken.any { it.isUpperCase() },
                            originalSpan = enToken
                        )
                    )
                }
            }
            cursor = end
        }

        if (cursor < boundarySeparated.length) {
            val tail = boundarySeparated.substring(cursor)
            val normTail = normalizeArabicSpokenSpan(tail)
            if (normTail.isNotBlank() && hasSpeakableLettersOrDigits(normTail)) {
                splitSafeChunks(normTail, maxChunkChars).forEach { chunk ->
                    result.add(
                        PreparedSpeechSegment(
                            index = result.size,
                            text = chunk,
                            language = AppLanguage.AR,
                            modelTarget = MODEL_TARGET_AR_SHERPA,
                            containsSpecialTerm = false,
                            originalSpan = tail.trim()
                        )
                    )
                }
            }
        }

        // If somehow no segments survived (punctuation-only edge case), fall back gracefully
        if (result.isEmpty()) {
            val fallbackLang = preferredLanguage
            val fallbackText = if (fallbackLang == AppLanguage.AR) {
                normalizeArabicSpokenSpan(boundarySeparated)
            } else {
                normalizeEnglishSpokenSpan(boundarySeparated)
            }
            if (fallbackText.isNotBlank()) {
                result.add(
                    PreparedSpeechSegment(
                        index = 0,
                        text = fallbackText,
                        language = fallbackLang,
                        modelTarget = if (fallbackLang == AppLanguage.AR) MODEL_TARGET_AR_SHERPA else MODEL_TARGET_EN_SHERPA,
                        containsSpecialTerm = false,
                        originalSpan = boundarySeparated
                    )
                )
            }
        }
        return result
    }

    private fun isUnitAttachedToPrecedingNumber(beforeSlice: String, enToken: String): Boolean {
        val units = setOf("mmhg", "mg", "ml", "dl", "kg", "cm", "mm", "km", "nm", "hz", "khz", "mhz", "ghz", "kpa", "bpm", "c", "f", "k")
        if (enToken.lowercase(Locale.ROOT) !in units) return false
        val trimmedBefore = beforeSlice.trimEnd()
        return trimmedBefore.lastOrNull()?.let { it.isDigit() || it == '°' } == true
    }

    private fun detachGluedArabicPrefixes(text: String): String {
        // Detach "والـDNA" / "الـATP" / "وSpinal" / "بBrain" / "لHomeostasis"
        var out = Regex("""([\u0621-\u064A]+ـ?)([A-Za-z])""").replace(text) { m ->
            val arPrefix = m.groupValues[1].trimEnd('ـ')
            val enFirst = m.groupValues[2]
            "$arPrefix $enFirst"
        }
        // Detach Latin immediately glued to Arabic ("Cord،ويعمل" -> "Cord، ويعمل", "Brainمن" -> "Brain من")
        out = Regex("""([A-Za-z])([\u0621-\u064A])""").replace(out, "$1 $2")
        return out.replace(Regex("""\s+"""), " ").trim()
    }

    private fun replaceEnglishSpansForArabicOnlyModel(text: String): String {
        return embeddedEnglishRunRegex.replace(text) { match ->
            val token = match.value.trim()
            val hit = ScientificGlossary.lookup(token)
            when {
                hit != null && hit.approvedArabicTranslation.isNotBlank() -> hit.approvedArabicTranslation
                hit != null && hit.phoneticPronunciationAr.isNotBlank() -> hit.phoneticPronunciationAr
                else -> {
                    // Check if a known glossary term is inside this longer Latin span
                    var partial = token
                    for (entry in ScientificGlossary.allEntries().sortedByDescending { it.originalTerm.length }) {
                        val rx = Regex("""(?i)(?<![A-Za-z0-9])${Regex.escape(entry.originalTerm)}(?![A-Za-z0-9])""")
                        if (rx.containsMatchIn(partial)) {
                            partial = rx.replace(partial, entry.approvedArabicTranslation)
                        }
                    }
                    // Expand abbreviations if still Latin
                    ArabicEnglishNumberNormalizer.normalizeNumbersUnitsAndAbbreviations(partial, AppLanguage.AR)
                }
            }
        }
    }

    /**
     * Normalizes an Arabic span for Sherpa-ONNX Arabic MSA playback:
     * - Expands math operators, numbers, dates, fractions, units, and scientific abbreviations.
     * - Normalizes punctuation to clean Arabic punctuation (`،`, `؛`, `؟`).
     * - Applies selective, safe MSA diacritization ONLY to unvocalized Arabic words
     *   (never double-stacking or corrupting already-diacritized words).
     */
    fun normalizeArabicSpokenSpan(raw: String): String {
        if (raw.isBlank()) return ""
        var text = expandMathOperators(raw, AppLanguage.AR)
        text = ArabicEnglishNumberNormalizer.normalizeNumbersUnitsAndAbbreviations(text, AppLanguage.AR)
        text = text.replace(',', '،').replace('?', '؟').replace(';', '؛')
        // Remove empty parentheses or stray brackets
        text = text.replace(Regex("""\(\s*\)"""), " ")
        text = text.replace(Regex("""[\[\]{}]"""), " ")
        text = text.replace(Regex("""\s+([،؛؟.!:])"""), "$1")
        text = text.replace(Regex("""^[،؛:\-—\s]+"""), "")
        text = applySelectiveArabicDiacritization(text)
        return text.replace(Regex("""\s+"""), " ").trim()
    }

    /**
     * Normalizes an English span for Sherpa-ONNX English academic playback.
     */
    fun normalizeEnglishSpokenSpan(raw: String): String {
        if (raw.isBlank()) return ""
        var text = expandMathOperators(raw, AppLanguage.EN)
        text = ArabicEnglishNumberNormalizer.normalizeNumbersUnitsAndAbbreviations(text, AppLanguage.EN)
        text = text.replace('،', ',').replace('؟', '?').replace('؛', ';')
        text = text.replace(Regex("""\(\s*\)"""), " ")
        text = text.replace(Regex("""[\[\]{}]"""), " ")
        text = text.replace(Regex("""\s+([,.;:?!])"""), "$1")
        return text.replace(Regex("""\s+"""), " ").trim()
    }

    /**
     * Applies selective, meaning-preserving MSA diacritization ONLY to unvocalized words
     * in [selectiveMsaDiacritics]. Any word that already contains Arabic diacritics is preserved
     * verbatim so already-vocalized text is never corrupted or double-diacritized.
     */
    fun applySelectiveArabicDiacritization(text: String): String {
        if (text.isBlank()) return ""
        return text.split(Regex("""\s+""")).joinToString(" ") { rawToken ->
            // Preserve token verbatim if it already carries Arabic harakat
            if (arabicDiacriticRegex.containsMatchIn(rawToken)) {
                rawToken
            } else {
                val leadPunct = rawToken.takeWhile { !isArabicLetter(it) }
                val rest = rawToken.drop(leadPunct.length)
                val core = rest.takeWhile { isArabicLetter(it) }
                val trailPunct = rest.drop(core.length)
                val vocalized = selectiveMsaDiacritics[core] ?: core
                "$leadPunct$vocalized$trailPunct"
            }
        }
    }

    private fun isArabicLetter(ch: Char): Boolean =
        ch in '\u0621'..'\u064A' || ch == '\u0671'

    private fun hasSpeakableLettersOrDigits(text: String): Boolean =
        text.any { isArabicLetter(it) || it in 'A'..'Z' || it in 'a'..'z' || it.isDigit() }

    private fun expandMathOperators(raw: String, language: AppLanguage): String {
        var text = raw
        if (language == AppLanguage.AR) {
            text = text
                .replace("⇌", " في اتزان مع ")
                .replace("→", " يؤدي إلى ")
                .replace("->", " يؤدي إلى ")
                .replace("≠", " لا يساوي ")
                .replace("≈", " يساوي تقريباً ")
                .replace("≤", " أصغر من أو يساوي ")
                .replace("≥", " أكبر من أو يساوي ")
                .replace("±", " زائد أو ناقص ")
                .replace("=", " يساوي ")
                .replace("+", " زائد ")
                .replace("×", " ضرب ")
                .replace("÷", " قسمة ")
        } else {
            text = text
                .replace("⇌", " is in equilibrium with ")
                .replace("→", " yields ")
                .replace("->", " yields ")
                .replace("≠", " is not equal to ")
                .replace("≈", " is approximately equal to ")
                .replace("≤", " is less than or equal to ")
                .replace("≥", " is greater than or equal to ")
                .replace("±", " plus or minus ")
                .replace("=", " equals ")
                .replace("+", " plus ")
                .replace("×", " times ")
                .replace("÷", " divided by ")
        }
        return text
    }

    /**
     * Splits long prose into natural sentence/clause-aligned chunks <= [maxChunkChars]
     * without breaking words or truncating content.
     */
    fun splitSafeChunks(text: String, maxChunkChars: Int = 240): List<String> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return emptyList()
        if (trimmed.length <= maxChunkChars) return listOf(trimmed)

        val sentences = trimmed
            .split(Regex("""(?<=[.!؟?؛:])\s+"""))
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val chunks = mutableListOf<String>()
        val buffer = StringBuilder()

        fun flushBuffer() {
            val s = buffer.toString().trim()
            if (s.isNotEmpty()) chunks.add(s)
            buffer.clear()
        }

        for (sentence in sentences) {
            if (sentence.length > maxChunkChars) {
                flushBuffer()
                // Split overly long sentence on commas/conjunctions first
                val clauses = sentence.split(Regex("""(?<=[،,])\s+"""))
                val clauseBuf = StringBuilder()
                for (clause in clauses) {
                    if (clause.length > maxChunkChars) {
                        if (clauseBuf.isNotEmpty()) {
                            chunks.add(clauseBuf.toString().trim())
                            clauseBuf.clear()
                        }
                        // Word-level safe wrap
                        val wordBuf = StringBuilder()
                        for (word in clause.split(Regex("""\s+"""))) {
                            if (wordBuf.isNotEmpty() && wordBuf.length + word.length + 1 > maxChunkChars) {
                                chunks.add(wordBuf.toString().trim())
                                wordBuf.clear()
                            }
                            if (wordBuf.isNotEmpty()) wordBuf.append(' ')
                            wordBuf.append(word)
                        }
                        if (wordBuf.isNotEmpty()) chunks.add(wordBuf.toString().trim())
                    } else if (clauseBuf.length + clause.length + 1 > maxChunkChars) {
                        chunks.add(clauseBuf.toString().trim())
                        clauseBuf.clear()
                        clauseBuf.append(clause)
                    } else {
                        if (clauseBuf.isNotEmpty()) clauseBuf.append(' ')
                        clauseBuf.append(clause)
                    }
                }
                if (clauseBuf.isNotEmpty()) chunks.add(clauseBuf.toString().trim())
            } else if (buffer.length + sentence.length + 1 > maxChunkChars) {
                flushBuffer()
                buffer.append(sentence)
            } else {
                if (buffer.isNotEmpty()) buffer.append(' ')
                buffer.append(sentence)
            }
        }
        flushBuffer()
        return chunks
    }

    private fun buildCacheKey(
        displayText: String,
        preferredLanguage: AppLanguage,
        hasEnglishTtsAvailable: Boolean,
        maxChunkChars: Int
    ): String {
        val raw = "${preferredLanguage.name}|$hasEnglishTtsAvailable|$maxChunkChars|$displayText"
        return runCatching {
            MessageDigest.getInstance("SHA-256")
                .digest(raw.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
        }.getOrElse { raw.hashCode().toString() }
    }
}
