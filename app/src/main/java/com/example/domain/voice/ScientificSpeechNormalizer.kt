package com.example.domain.voice

import com.example.core.AppLanguage

/**
 * Pure-Kotlin speech normalizer that transforms scientific equations, chemical formulas,
 * mathematical operators, markdown formatting, and mixed Arabic/English academic prose into
 * natural, crystal-clear spoken text for Android TTS and Gemini Cloud TTS.
 */
object ScientificSpeechNormalizer {

    private val CITATION_BRACKET_REGEX = Regex("\\[[^\\]]{2,80}\\]")
    private val MARKDOWN_CHARS_REGEX = Regex("[*_`#~|]")
    private val BLOCKQUOTE_PREFIX_REGEX = Regex("(?m)^\\s*>+\\s*")
    private val SUBSCRIPT_DIGITS = mapOf(
        '₀' to "0", '₁' to "1", '₂' to "2", '₃' to "3", '₄' to "4",
        '₅' to "5", '₆' to "6", '₇' to "7", '₈' to "8", '₉' to "9"
    )

    fun normalizeForSpeech(raw: String, language: AppLanguage): String {
        if (raw.isBlank()) return ""
        val isAr = language == AppLanguage.AR

        var text = raw
            .replace(CITATION_BRACKET_REGEX, " ")
            .replace(BLOCKQUOTE_PREFIX_REGEX, " ")
            .replace(MARKDOWN_CHARS_REGEX, " ")

        // Replace chemical formulas with clean spaced reading (e.g., H₂O -> H 2 O, CO₂ -> C O 2)
        text = Regex("([A-Z][a-z]?)([₀-₉]+)").replace(text) { m ->
            val elem = m.groupValues[1]
            val digits = m.groupValues[2].map { SUBSCRIPT_DIGITS[it] ?: it.toString() }.joinToString("")
            "$elem $digits "
        }
        text = Regex("\\b(H2O|CO2|O2|N2|H2|NH3|CH4|HCl|NaCl|H2SO4|NaOH|CaCO3)\\b").replace(text) { m ->
            m.value.replace(Regex("([A-Za-z])([0-9])"), "$1 $2 ")
        }

        // Exponents & powers
        text = text
            .replace("²", if (isAr) " تربيع " else " squared ")
            .replace("³", if (isAr) " تكعيب " else " cubed ")
            .replace(Regex("\\^2\\b"), if (isAr) " تربيع " else " squared ")
            .replace(Regex("\\^3\\b"), if (isAr) " تكعيب " else " cubed ")
            .replace(Regex("\\^([0-9n-]+)"), if (isAr) " أس $1 " else " to the power of $1 ")

        // Mathematical & scientific symbols (multi-character ASCII operators before single characters)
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
            .replace("°C", if (isAr) " درجة مئوية " else " degrees Celsius ")
            .replace("°", if (isAr) " درجة " else " degrees ")
            .replace("%", if (isAr) " بالمئة " else " percent ")

        return text
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    /**
     * Splits long narration safely into sentence-aligned chunks well below Android's
     * TextToSpeech.getMaxSpeechInputLength() limit (default 280 chars) so playback never
     * truncates or fails on OEM Android TTS engines.
     */
    fun splitIntoSafeSpeechChunks(text: String, maxChunkChars: Int = 280): List<String> {
        val clean = text.replace(Regex("\\s+"), " ").trim()
        if (clean.isEmpty()) return emptyList()
        if (clean.length <= maxChunkChars) return listOf(clean)

        val sentences = clean.split(Regex("(?<=[.!؟?؛;:])\\s+"))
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
                val words = sentence.split(" ")
                val sub = StringBuilder()
                for (w in words) {
                    if (sub.length + w.length + 1 > maxChunkChars && sub.isNotEmpty()) {
                        chunks.add(sub.toString().trim())
                        sub.clear()
                    }
                    if (sub.isNotEmpty()) sub.append(' ')
                    sub.append(w)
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
