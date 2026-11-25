package com.example.domain.voice

import com.example.core.AppLanguage

/**
 * A single language-tagged speech run inside a mixed Arabic/English sentence.
 */
data class SpeechRun(
    val text: String,
    val language: AppLanguage
)

/**
 * Pure-Kotlin speech preprocessor strictly separate from displayed Smartboard text.
 * Transforms medical/scientific acronyms, chemical formulas, ions, units, mathematical
 * operators, and robotic punctuation into natural, smooth, human-sounding spoken Arabic
 * or English for offline local TTS engines.
 */
object ScientificSpeechNormalizer {

    private val CITATION_BRACKET_REGEX = Regex("\\[[^\\]]{2,80}\\]")
    private val MARKDOWN_CHARS_REGEX = Regex("[*_`#~|]")
    private val BLOCKQUOTE_PREFIX_REGEX = Regex("(?m)^\\s*>+\\s*")
    private val BULLET_PREFIX_REGEX = Regex("(?m)^\\s*[•▪▸▹◦●○■□◆◇★☆\\-–—]+\\s*")
    private val SUBSCRIPT_DIGITS = mapOf(
        '₀' to "0", '₁' to "1", '₂' to "2", '₃' to "3", '₄' to "4",
        '₅' to "5", '₆' to "6", '₇' to "7", '₈' to "8", '₉' to "9"
    )

    private val MEDICAL_ACRONYMS_AR: List<Pair<Regex, String>> = listOf(
        Regex("\\bmRNA\\b") to "إم آر إن إيه",
        Regex("\\btRNA\\b") to "تي آر إن إيه",
        Regex("\\brRNA\\b") to "آر آر إن إيه",
        Regex("\\bDNA\\b") to "دي إن إيه",
        Regex("\\bRNA\\b") to "آر إن إيه",
        Regex("\\bATP\\b") to "إيه تي بي",
        Regex("\\bADP\\b") to "إيه دي بي",
        Regex("\\bAMP\\b") to "إيه إم بي",
        Regex("\\bNADH\\b") to "إن إيه دي إتش",
        Regex("\\bNADPH\\b") to "إن إيه دي بي إتش",
        Regex("\\bFADH2\\b") to "إف إيه دي إتش تو",
        Regex("\\bECG\\b") to "إي سي جي تخطيط القلب",
        Regex("\\bEKG\\b") to "إي كي جي تخطيط القلب",
        Regex("\\bEEG\\b") to "إي إي جي تخطيط الدماغ",
        Regex("\\bMRI\\b") to "إم آر آي الرنين المغناطيسي",
        Regex("\\bCT\\b") to "سي تي التصوير المقطعي",
        Regex("\\bCNS\\b") to "الجهاز العصبي المركزي سي إن إس",
        Regex("\\bPNS\\b") to "الجهاز العصبي الطرفي بي إن إس",
        Regex("\\bANS\\b") to "الجهاز العصبي الذاتي",
        Regex("\\bRBCs?\\b") to "كريات الدم الحمراء",
        Regex("\\bWBCs?\\b") to "كريات الدم البيضاء",
        Regex("\\bHb\\b") to "الهيموغلوبين",
        Regex("\\bBP\\b") to "ضغط الدم",
        Regex("\\bHR\\b") to "معدل ضربات القلب",
        Regex("\\bGFR\\b") to "معدل الترشيح الكبيبي",
        Regex("\\bpH\\b") to "الأس الهيدروجيني بي إتش",
        Regex("\\bmmHg\\b") to "ملليمتر زئبق",
        Regex("\\bmg/dL\\b", RegexOption.IGNORE_CASE) to "ملليغرام لكل ديسيلتر",
        Regex("\\bmmol/L\\b", RegexOption.IGNORE_CASE) to "مللي مول لكل لتر",
        Regex("\\bmL\\b") to "ملليلتر",
        Regex("\\bμm\\b|\\bum\\b") to "ميكرومتر",
        Regex("\\bnm\\b") to "نانومتر",
        Regex("\\bHz\\b") to "هرتز",
        Regex("\\bkHz\\b") to "كيلوهرتز",
        Regex("\\bMHz\\b") to "ميغاهرتز",
        Regex("\\bNa\\+") to "أيون الصوديوم الموجب",
        Regex("\\bK\\+") to "أيون البوتاسيوم الموجب",
        Regex("\\bCa2\\+|\\bCa\\+\\+") to "أيون الكالسيوم الموجب",
        Regex("\\bCl-") to "أيون الكلوريد السالب",
        Regex("\\bH\\+") to "أيون الهيدروجين الموجب",
        Regex("\\bOH-") to "أيون الهيدروكسيد السالب",
        Regex("\\bH2O\\b") to "إتش تو أو الماء",
        Regex("\\bCO2\\b") to "سي أو تو ثاني أكسيد الكربون",
        Regex("\\bO2\\b") to "أو تو الأكسجين",
        Regex("\\bN2\\b") to "إن تو النيتروجين",
        Regex("\\bH2\\b") to "إتش تو الهيدروجين",
        Regex("\\bNH3\\b") to "إن إتش ثري الأمونيا",
        Regex("\\bNaCl\\b") to "كلوريد الصوديوم",
        Regex("\\bHCl\\b") to "حمض الهيدروكلوريك",
        Regex("\\bm/s\\b") to "متر لكل ثانية",
        Regex("\\bg/mol\\b", RegexOption.IGNORE_CASE) to "غرام لكل مول",
        Regex("\\bkg\\b") to "كيلوغرام",
        Regex("\\bmg\\b") to "ملليغرام",
        Regex("\\bcm\\b") to "سنتيمتر",
        Regex("\\bkm\\b") to "كيلومتر"
    )

    /**
     * Selective Arabic vocalization (التشكيل العربي الانتقائي) applied ONLY to the spoken TTS stream
     * (never altering displayed Smartboard text) so local Android TTS engines pronounce ambiguous
     * medical, biological, physical, and mathematical words naturally instead of flat monotone guesses.
     */
    private val ARABIC_ACADEMIC_DIACRITICS: List<Pair<Regex, String>> = listOf(
        Regex("(?<![\\u0600-\\u06FF])الخلية(?![\\u0600-\\u06FF])") to "الخَلِيَّة",
        Regex("(?<![\\u0600-\\u06FF])خلية(?![\\u0600-\\u06FF])") to "خَلِيَّة",
        Regex("(?<![\\u0600-\\u06FF])النواة(?![\\u0600-\\u06FF])") to "النَّوَاة",
        Regex("(?<![\\u0600-\\u06FF])الغشاء(?![\\u0600-\\u06FF])") to "الغِشَاء",
        Regex("(?<![\\u0600-\\u06FF])الجهاز العصبي(?![\\u0600-\\u06FF])") to "الجِهَاز العَصَبِي",
        Regex("(?<![\\u0600-\\u06FF])التنفس الخلوي(?![\\u0600-\\u06FF])") to "التَّنَفُّس الخَلَوِي",
        Regex("(?<![\\u0600-\\u06FF])المعادلة(?![\\u0600-\\u06FF])") to "المُعَادَلَة",
        Regex("(?<![\\u0600-\\u06FF])الشرايين(?![\\u0600-\\u06FF])") to "الشَّرَايِين",
        Regex("(?<![\\u0600-\\u06FF])الأوردة(?![\\u0600-\\u06FF])") to "الأَوْرِدَة",
        Regex("(?<![\\u0600-\\u06FF])العضلات(?![\\u0600-\\u06FF])") to "العَضَلَات",
        Regex("(?<![\\u0600-\\u06FF])الإنزيمات(?![\\u0600-\\u06FF])") to "الإِنْزِيمَات",
        Regex("(?<![\\u0600-\\u06FF])البروتينات(?![\\u0600-\\u06FF])") to "البُرُوتِينَات",
        Regex("(?<![\\u0600-\\u06FF])الذرة(?![\\u0600-\\u06FF])") to "الذَّرَّة",
        Regex("(?<![\\u0600-\\u06FF])الإلكترونات(?![\\u0600-\\u06FF])") to "الإِلِكْتْرُونَات",
        Regex("(?<![\\u0600-\\u06FF])الخلوي(?![\\u0600-\\u06FF])") to "الخَلَوِي",
        Regex("(?<![\\u0600-\\u06FF])العصبية(?![\\u0600-\\u06FF])") to "العَصَبِيَّة",
        Regex("(?<![\\u0600-\\u06FF])السيال العصبي(?![\\u0600-\\u06FF])") to "السَّيَّال العَصَبِي",
        Regex("(?<![\\u0600-\\u06FF])المحور العصبي(?![\\u0600-\\u06FF])") to "المِحْوَر العَصَبِي"
    )

    private val MEDICAL_ACRONYMS_EN: List<Pair<Regex, String>> = listOf(
        Regex("\\bmRNA\\b") to "messenger R N A",
        Regex("\\btRNA\\b") to "transfer R N A",
        Regex("\\brRNA\\b") to "ribosomal R N A",
        Regex("\\bDNA\\b") to "D N A",
        Regex("\\bRNA\\b") to "R N A",
        Regex("\\bATP\\b") to "A T P",
        Regex("\\bADP\\b") to "A D P",
        Regex("\\bECG\\b") to "E C G",
        Regex("\\bEEG\\b") to "E E G",
        Regex("\\bMRI\\b") to "M R I",
        Regex("\\bCNS\\b") to "central nervous system",
        Regex("\\bPNS\\b") to "peripheral nervous system",
        Regex("\\bpH\\b") to "p H",
        Regex("\\bmmHg\\b") to "millimeters of mercury",
        Regex("\\bmg/dL\\b", RegexOption.IGNORE_CASE) to "milligrams per deciliter",
        Regex("\\bmmol/L\\b", RegexOption.IGNORE_CASE) to "millimoles per liter",
        Regex("\\bNa\\+") to "sodium ion",
        Regex("\\bK\\+") to "potassium ion",
        Regex("\\bCa2\\+|\\bCa\\+\\+") to "calcium ion",
        Regex("\\bCl-") to "chloride ion",
        Regex("\\bH\\+") to "hydrogen ion",
        Regex("\\bH2O\\b") to "H 2 O",
        Regex("\\bCO2\\b") to "C O 2",
        Regex("\\bO2\\b") to "O 2"
    )

    fun normalizeForSpeech(raw: String, language: AppLanguage): String {
        if (raw.isBlank()) return ""
        val isAr = language == AppLanguage.AR

        var text = raw
            .replace(CITATION_BRACKET_REGEX, " ")
            .replace(BLOCKQUOTE_PREFIX_REGEX, " ")
            .replace(BULLET_PREFIX_REGEX, " ")
            .replace(MARKDOWN_CHARS_REGEX, " ")

        // Convert Unicode subscript digits before acronym/formula expansion
        text = Regex("([A-Z][a-z]?)([₀-₉]+)").replace(text) { m ->
            val elem = m.groupValues[1]
            val digits = m.groupValues[2].map { SUBSCRIPT_DIGITS[it] ?: it.toString() }.joinToString("")
            "$elem$digits"
        }

        // Medical & scientific acronyms, ions, and units
        val acronymRules = if (isAr) MEDICAL_ACRONYMS_AR else MEDICAL_ACRONYMS_EN
        for ((regex, replacement) in acronymRules) {
            text = text.replace(regex, " $replacement ")
        }

        // Remaining general chemical formulas (e.g. CH4 -> C H 4, H2SO4 -> H 2 S O 4)
        text = Regex("\\b(CH4|H2SO4|NaOH|CaCO3|C6H12O6)\\b").replace(text) { m ->
            m.value.replace(Regex("([A-Za-z])([0-9])"), "$1 $2 ")
        }

        // Exponents & powers
        text = text
            .replace("²", if (isAr) " تربيع " else " squared ")
            .replace("³", if (isAr) " تكعيب " else " cubed ")
            .replace(Regex("\\^2\\b"), if (isAr) " تربيع " else " squared ")
            .replace(Regex("\\^3\\b"), if (isAr) " تكعيب " else " cubed ")
            .replace(Regex("\\^([0-9n-]+)"), if (isAr) " أس $1 " else " to the power of $1 ")

        // Mathematical & scientific operators
        text = text
            .replace("<=>", if (isAr) " في توازن عكسي مع " else " in reversible equilibrium with ")
            .replace("<->", if (isAr) " في توازن عكسي مع " else " in reversible equilibrium with ")
            .replace("⇌", if (isAr) " في توازن عكسي مع " else " in reversible equilibrium with ")
            .replace("→", if (isAr) " يؤدي إلى " else " yields ")
            .replace("->", if (isAr) " يؤدي إلى " else " yields ")
            .replace(">=", if (isAr) " أكبر من أو يساوي " else " greater than or equal to ")
            .replace("<=", if (isAr) " أصغر من أو يساوي " else " less than or equal to ")
            .replace("!=", if (isAr) " لا يساوي " else " not equal to ")
            .replace("≥", if (isAr) " أكبر من أو يساوي " else " greater than or equal to ")
            .replace("≤", if (isAr) " أصغر من أو يساوي " else " less than or equal to ")
            .replace("≠", if (isAr) " لا يساوي " else " not equal to ")
            .replace("≈", if (isAr) " يساوي تقريباً " else " approximately equals ")
            .replace("±", if (isAr) " موجب أو سالب " else " plus or minus ")
            .replace("√", if (isAr) " الجذر التربيعي لـ " else " square root of ")
            .replace("÷", if (isAr) " مقسوماً على " else " divided by ")
            .replace("×", if (isAr) " ضرب " else " times ")
            .replace("=", if (isAr) " يساوي " else " equals ")
            .replace("+", if (isAr) " زائد " else " plus ")
            .replace("Δ", if (isAr) " التغير في " else " delta ")
            .replace("Σ", if (isAr) " مجموع " else " sum of ")
            .replace("π", if (isAr) " باي " else " pi ")
            .replace("∞", if (isAr) " ما لا نهاية " else " infinity ")
            .replace("∫", if (isAr) " تكامل " else " integral of ")
            .replace("Ω", if (isAr) " أوم " else " ohm ")
            .replace("°C", if (isAr) " درجة مئوية " else " degrees Celsius ")
            .replace("°", if (isAr) " درجة " else " degrees ")
            .replace("%", if (isAr) " بالمئة " else " percent ")

        // Convert numeric ratios/fractions (e.g., 120/80 -> 120 على 80) BEFORE generic word slash handling
        text = Regex("(\\d+(?:\\.\\d+)?)\\s*/\\s*(\\d+(?:\\.\\d+)?)").replace(text) { m ->
            val num = m.groupValues[1]
            val den = m.groupValues[2]
            if (isAr) "$num على $den" else "$num over $den"
        }

        // Remove robotic punctuation & symbols that cause OEM TTS engines to stutter or read symbol names aloud
        text = text
            .replace("<", " ")
            .replace(">", " ")
            .replace("«", " ")
            .replace("»", " ")
            .replace("\"", " ")
            .replace("“", " ")
            .replace("”", " ")
            .replace("(", if (isAr) "، " else ", ")
            .replace(")", if (isAr) "، " else ", ")
            .replace("[", " ")
            .replace("]", " ")
            .replace("•", if (isAr) "، " else ", ")
            .replace("—", if (isAr) "، " else ", ")
            .replace("–", if (isAr) "، " else ", ")
            .replace(Regex("(?<=\\S)/(?=\\S)"), if (isAr) " أو " else " or ")
            .replace(Regex("\\s*:\\s*"), if (isAr) "، " else ", ")
            .replace(Regex("[،,]{2,}"), if (isAr) "،" else ",")
            .replace(Regex("\\s+([.!؟?،,])"), "$1")
            .replace(Regex("\\s+"), " ")
            .trim()

        // Apply selective Arabic academic diacritization to improve offline pronunciation clarity
        if (isAr) {
            for ((regex, vocalized) in ARABIC_ACADEMIC_DIACRITICS) {
                text = text.replace(regex, vocalized)
            }
        }

        return text
    }

    /**
     * Splits a mixed Arabic/English sentence into smooth language-tagged runs when
     * an embedded English technical phrase (>= 2 Latin words or >= 8 Latin chars)
     * appears inside Arabic prose, allowing bilingual offline TTS switching.
     */
    fun splitBilingualSpeechRuns(text: String, primaryLanguage: AppLanguage): List<SpeechRun> {
        val clean = text.trim()
        if (clean.isEmpty()) return emptyList()
        if (primaryLanguage == AppLanguage.EN) {
            return listOf(SpeechRun(clean, AppLanguage.EN))
        }

        // Match substantial embedded English scientific phrases (e.g. "action potential" or "mitochondrial matrix")
        val enPhraseRegex = Regex("[A-Za-z][A-Za-z0-9\\-']*(?:\\s+[A-Za-z][A-Za-z0-9\\-']*)+|[A-Za-z]{8,}")
        val matches = enPhraseRegex.findAll(clean).toList()
        if (matches.isEmpty()) {
            return listOf(SpeechRun(clean, detectPrimaryLocaleLanguage(clean, primaryLanguage)))
        }

        val runs = mutableListOf<SpeechRun>()
        var cursor = 0
        for (m in matches) {
            if (m.range.first > cursor) {
                val before = clean.substring(cursor, m.range.first).trim().trim('،', ',')
                if (before.isNotEmpty()) {
                    runs.add(SpeechRun(before, detectPrimaryLocaleLanguage(before, primaryLanguage)))
                }
            }
            val enPart = m.value.trim()
            if (enPart.isNotEmpty()) {
                runs.add(SpeechRun(enPart, AppLanguage.EN))
            }
            cursor = m.range.last + 1
        }
        if (cursor < clean.length) {
            val tail = clean.substring(cursor).trim().trim('،', ',')
            if (tail.isNotEmpty()) {
                runs.add(SpeechRun(tail, detectPrimaryLocaleLanguage(tail, primaryLanguage)))
            }
        }
        return runs.ifEmpty { listOf(SpeechRun(clean, primaryLanguage)) }
    }

    /**
     * Splits long narration safely into sentence-aligned chunks well below Android's
     * TextToSpeech.getMaxSpeechInputLength() limit (default 280 chars) so playback never
     * truncates or cuts mid-phrase on OEM Android TTS engines.
     */
    fun splitIntoSafeSpeechChunks(text: String, maxChunkChars: Int = 280): List<String> {
        val clean = text.replace(Regex("\\s+"), " ").trim()
        if (clean.isEmpty()) return emptyList()
        if (clean.length <= maxChunkChars) return listOf(clean)

        val sentences = clean.split(Regex("(?<=[.!؟?؛;])\\s+"))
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
                // Split long sentences on Arabic/English commas first before breaking by words
                val clauses = sentence.split(Regex("(?<=[،,])\\s+"))
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                val sub = StringBuilder()
                for (clause in clauses) {
                    if (clause.length > maxChunkChars) {
                        if (sub.isNotEmpty()) {
                            chunks.add(sub.toString().trim())
                            sub.clear()
                        }
                        val words = clause.split(" ")
                        for (w in words) {
                            if (sub.length + w.length + 1 > maxChunkChars && sub.isNotEmpty()) {
                                chunks.add(sub.toString().trim())
                                sub.clear()
                            }
                            if (sub.isNotEmpty()) sub.append(' ')
                            sub.append(w)
                        }
                    } else {
                        if (sub.length + clause.length + 1 > maxChunkChars && sub.isNotEmpty()) {
                            chunks.add(sub.toString().trim())
                            sub.clear()
                        }
                        if (sub.isNotEmpty()) sub.append(' ')
                        sub.append(clause)
                    }
                }
                if (sub.isNotEmpty()) chunks.add(sub.toString().trim())
            } else {
                if (buffer.length + sentence.length + 1 > maxChunkChars && buffer.isNotEmpty()) {
                    flushBuffer()
                }
                if (buffer.isNotEmpty()) buffer.append(' ')
                buffer.append(sentence)
            }
        }
        flushBuffer()
        return chunks
    }

    /**
     * Detects whether a speech segment is primarily Arabic or English so bilingual lessons
     * pronounce Arabic and English terms cleanly.
     */
    fun detectPrimaryLocaleLanguage(text: String, fallback: AppLanguage): AppLanguage {
        var ar = 0
        var en = 0
        for (ch in text) {
            if (ch in '\u0600'..'\u06FF' || ch in '\u0750'..'\u077F') ar++
            else if (ch in 'A'..'Z' || ch in 'a'..'z') en++
        }
        return when {
            ar >= 3 && ar * 3 >= en -> AppLanguage.AR
            en >= 6 && en > ar * 2 -> AppLanguage.EN
            else -> fallback
        }
    }
}
