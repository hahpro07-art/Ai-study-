package com.example.domain.language

import com.example.core.AppLanguage
import java.util.Locale

/**
 * Deterministic Arabic (MSA) and English spoken normalizer for:
 *  - Dates (DD/MM/YYYY, YYYY-MM-DD)
 *  - Blood pressure & clinical ratios (e.g., 120/80 mmHg)
 *  - Fractions (1/2, 3/4, general a/b)
 *  - Temperatures (°C, °F) & Percentages (%)
 *  - Scientific units (mmHg, mg/dL, mmol/L, mL, kg, cm, km, m/s, Hz, kHz, MHz, nm, μm)
 *  - Scientific abbreviations & chemical ions (CNS, DNA, mRNA, ATP, pH, CO2, H2O, Na+, Ca2+)
 *  - General integers (0..999,999) and decimals (e.g., 3.5, 98.6)
 *
 * Used strictly on SPOKEN text prepared for TTS (never alters clean displayed text).
 */
object ArabicEnglishNumberNormalizer {

    private val arabicMonths = mapOf(
        1 to "يناير", 2 to "فبراير", 3 to "مارس", 4 to "أبريل",
        5 to "مايو", 6 to "يونيو", 7 to "يوليو", 8 to "أغسطس",
        9 to "سبتمبر", 10 to "أكتوبر", 11 to "نوفمبر", 12 to "ديسمبر"
    )

    private val englishMonths = mapOf(
        1 to "January", 2 to "February", 3 to "March", 4 to "April",
        5 to "May", 6 to "June", 7 to "July", 8 to "August",
        9 to "September", 10 to "October", 11 to "November", 12 to "December"
    )

    private val scientificAbbreviationsAr = listOf(
        Regex("""(?<![A-Za-z0-9])mRNA(?![A-Za-z0-9])""") to "الحمض النووي الريبوزي الرسول",
        Regex("""(?<![A-Za-z0-9])tRNA(?![A-Za-z0-9])""") to "الحمض النووي الريبوزي الناقل",
        Regex("""(?<![A-Za-z0-9])rRNA(?![A-Za-z0-9])""") to "الحمض النووي الريبوزي الرايبوسومي",
        Regex("""(?<![A-Za-z0-9])DNA(?![A-Za-z0-9])""") to "دي إن إيه",
        Regex("""(?<![A-Za-z0-9])RNA(?![A-Za-z0-9])""") to "آر إن إيه",
        Regex("""(?<![A-Za-z0-9])ATP(?![A-Za-z0-9])""") to "إيه تي بي",
        Regex("""(?<![A-Za-z0-9])ADP(?![A-Za-z0-9])""") to "إيه دي بي",
        Regex("""(?<![A-Za-z0-9])CNS(?![A-Za-z0-9])""") to "الجهاز العصبي المركزي",
        Regex("""(?<![A-Za-z0-9])PNS(?![A-Za-z0-9])""") to "الجهاز العصبي المحيطي",
        Regex("""(?<![A-Za-z0-9])ANS(?![A-Za-z0-9])""") to "الجهاز العصبي الذاتي",
        Regex("""(?<![A-Za-z0-9])ECG(?![A-Za-z0-9])""") to "تخطيط القلب الكهربائي",
        Regex("""(?<![A-Za-z0-9])EKG(?![A-Za-z0-9])""") to "تخطيط القلب الكهربائي",
        Regex("""(?<![A-Za-z0-9])MRI(?![A-Za-z0-9])""") to "التصوير بالرنين المغناطيسي",
        Regex("""(?<![A-Za-z0-9])CT(?![A-Za-z0-9])""") to "التصوير المقطعي المحوسب",
        Regex("""(?<![A-Za-z0-9])pH(?![A-Za-z0-9])""") to "الرقم الهيدروجيني",
        Regex("""(?<![A-Za-z0-9])H2O(?![A-Za-z0-9])""") to "الماء إتش تو أو",
        Regex("""(?<![A-Za-z0-9])H₂O(?![A-Za-z0-9])""") to "الماء إتش تو أو",
        Regex("""(?<![A-Za-z0-9])CO2(?![A-Za-z0-9])""") to "ثاني أكسيد الكربون",
        Regex("""(?<![A-Za-z0-9])CO₂(?![A-Za-z0-9])""") to "ثاني أكسيد الكربون",
        Regex("""(?<![A-Za-z0-9])O2(?![A-Za-z0-9])""") to "الأكسجين",
        Regex("""(?<![A-Za-z0-9])O₂(?![A-Za-z0-9])""") to "الأكسجين",
        Regex("""(?<![A-Za-z0-9])Na\+(?!\w)""") to "أيون الصوديوم الموجب",
        Regex("""(?<![A-Za-z0-9])K\+(?!\w)""") to "أيون البوتاسيوم الموجب",
        Regex("""(?<![A-Za-z0-9])Ca2\+(?!\w)""") to "أيون الكالسيوم الثنائي",
        Regex("""(?<![A-Za-z0-9])Cl-(?!\w)""") to "أيون الكلور السالب"
    )

    private val scientificAbbreviationsEn = listOf(
        Regex("""(?<![A-Za-z0-9])mRNA(?![A-Za-z0-9])""") to "messenger R N A",
        Regex("""(?<![A-Za-z0-9])tRNA(?![A-Za-z0-9])""") to "transfer R N A",
        Regex("""(?<![A-Za-z0-9])DNA(?![A-Za-z0-9])""") to "D N A",
        Regex("""(?<![A-Za-z0-9])RNA(?![A-Za-z0-9])""") to "R N A",
        Regex("""(?<![A-Za-z0-9])ATP(?![A-Za-z0-9])""") to "A T P",
        Regex("""(?<![A-Za-z0-9])ADP(?![A-Za-z0-9])""") to "A D P",
        Regex("""(?<![A-Za-z0-9])CNS(?![A-Za-z0-9])""") to "central nervous system",
        Regex("""(?<![A-Za-z0-9])PNS(?![A-Za-z0-9])""") to "peripheral nervous system",
        Regex("""(?<![A-Za-z0-9])ECG(?![A-Za-z0-9])""") to "E C G",
        Regex("""(?<![A-Za-z0-9])MRI(?![A-Za-z0-9])""") to "M R I",
        Regex("""(?<![A-Za-z0-9])pH(?![A-Za-z0-9])""") to "p H",
        Regex("""(?<![A-Za-z0-9])H2O(?![A-Za-z0-9])""") to "H 2 O",
        Regex("""(?<![A-Za-z0-9])H₂O(?![A-Za-z0-9])""") to "H 2 O",
        Regex("""(?<![A-Za-z0-9])CO2(?![A-Za-z0-9])""") to "C O 2",
        Regex("""(?<![A-Za-z0-9])CO₂(?![A-Za-z0-9])""") to "C O 2",
        Regex("""(?<![A-Za-z0-9])O2(?![A-Za-z0-9])""") to "oxygen",
        Regex("""(?<![A-Za-z0-9])O₂(?![A-Za-z0-9])""") to "oxygen",
        Regex("""(?<![A-Za-z0-9])Na\+(?!\w)""") to "sodium ion",
        Regex("""(?<![A-Za-z0-9])K\+(?!\w)""") to "potassium ion",
        Regex("""(?<![A-Za-z0-9])Ca2\+(?!\w)""") to "calcium ion",
        Regex("""(?<![A-Za-z0-9])Cl-(?!\w)""") to "chloride ion"
    )

    private val unitMapAr = linkedMapOf(
        "mmHg" to "مليمتر زئبقي",
        "mg/dL" to "مليغرام لكل ديسيلتر",
        "mmol/L" to "مليمول لكل لتر",
        "mol/L" to "مول لكل لتر",
        "m/s²" to "متر لكل ثانية مربعة",
        "m/s^2" to "متر لكل ثانية مربعة",
        "m/s" to "متر في الثانية",
        "km/h" to "كيلومتر في الساعة",
        "kHz" to "كيلوهيرتز",
        "MHz" to "ميغاهيرتز",
        "GHz" to "غيغاهيرتز",
        "Hz" to "هيرتز",
        "mL" to "مليلتر",
        "dL" to "ديسيلتر",
        "kg" to "كيلوغرام",
        "mg" to "مليغرام",
        "μg" to "ميكروغرام",
        "ug" to "ميكروغرام",
        "km" to "كيلومتر",
        "cm" to "سنتيمتر",
        "mm" to "مليمتر",
        "nm" to "نانومتر",
        "μm" to "ميكرومتر",
        "kPa" to "كيلوباسكال",
        "bpm" to "نبضة في الدقيقة"
    )

    private val unitMapEn = linkedMapOf(
        "mmHg" to "millimeters of mercury",
        "mg/dL" to "milligrams per deciliter",
        "mmol/L" to "millimoles per liter",
        "mol/L" to "moles per liter",
        "m/s²" to "meters per second squared",
        "m/s^2" to "meters per second squared",
        "m/s" to "meters per second",
        "km/h" to "kilometers per hour",
        "kHz" to "kilohertz",
        "MHz" to "megahertz",
        "GHz" to "gigahertz",
        "Hz" to "hertz",
        "mL" to "milliliters",
        "dL" to "deciliters",
        "kg" to "kilograms",
        "mg" to "milligrams",
        "μg" to "micrograms",
        "ug" to "micrograms",
        "km" to "kilometers",
        "cm" to "centimeters",
        "mm" to "millimeters",
        "nm" to "nanometers",
        "μm" to "micrometers",
        "kPa" to "kilopascals",
        "bpm" to "beats per minute"
    )

    fun normalizeNumbersUnitsAndAbbreviations(text: String, language: AppLanguage): String {
        if (text.isBlank()) return ""
        var out = normalizeIndicDigitsToAscii(text)

        // 1. Expand dates first (DD/MM/YYYY or DD-MM-YYYY) before generic fractions
        out = Regex("""\b(\d{1,2})[/\-](\d{1,2})[/\-](\d{4})\b""").replace(out) { m ->
            val day = m.groupValues[1].toIntOrNull() ?: return@replace m.value
            val month = m.groupValues[2].toIntOrNull() ?: return@replace m.value
            val year = m.groupValues[3].toIntOrNull() ?: return@replace m.value
            if (day in 1..31 && month in 1..12) {
                formatDateSpoken(day, month, year, language)
            } else {
                m.value
            }
        }
        // ISO date YYYY-MM-DD
        out = Regex("""\b(\d{4})-(\d{1,2})-(\d{1,2})\b""").replace(out) { m ->
            val year = m.groupValues[1].toIntOrNull() ?: return@replace m.value
            val month = m.groupValues[2].toIntOrNull() ?: return@replace m.value
            val day = m.groupValues[3].toIntOrNull() ?: return@replace m.value
            if (day in 1..31 && month in 1..12) {
                formatDateSpoken(day, month, year, language)
            } else {
                m.value
            }
        }

        // 2. Temperatures (e.g., 98.6°C, 37 °C, 98.6°F)
        out = Regex("""(\d+(?:\.\d+)?)\s*°\s*([CcFfKk])\b""").replace(out) { m ->
            val numSpoken = numberOrDecimalToWords(m.groupValues[1], language)
            val unit = m.groupValues[2].uppercase(Locale.ROOT)
            if (language == AppLanguage.AR) {
                when (unit) {
                    "C" -> "$numSpoken درجة مئوية"
                    "F" -> "$numSpoken درجة فهرنهايت"
                    else -> "$numSpoken كلفن"
                }
            } else {
                when (unit) {
                    "C" -> "$numSpoken degrees Celsius"
                    "F" -> "$numSpoken degrees Fahrenheit"
                    else -> "$numSpoken kelvin"
                }
            }
        }

        // 3. Percentages (e.g., 75%, 12.5%)
        out = Regex("""(\d+(?:\.\d+)?)\s*%""").replace(out) { m ->
            val numSpoken = numberOrDecimalToWords(m.groupValues[1], language)
            if (language == AppLanguage.AR) "$numSpoken بالمئة" else "$numSpoken percent"
        }

        // 4. Fractions & ratios (e.g., 3/4, 1/2, 120/80)
        out = Regex("""\b(\d{1,4})\s*/\s*(\d{1,4})\b""").replace(out) { m ->
            val num = m.groupValues[1].toIntOrNull() ?: return@replace m.value
            val den = m.groupValues[2].toIntOrNull() ?: return@replace m.value
            if (den == 0) return@replace m.value
            formatFractionSpoken(num, den, language)
        }

        // 5. Scientific units attached to or following numbers
        val unitMap = if (language == AppLanguage.AR) unitMapAr else unitMapEn
        for ((unitSymbol, spokenUnit) in unitMap) {
            val escaped = Regex.escape(unitSymbol)
            out = Regex("""(\d+(?:\.\d+)?)\s*$escaped(?![A-Za-z0-9])""").replace(out) { m ->
                val numSpoken = numberOrDecimalToWords(m.groupValues[1], language)
                "$numSpoken $spokenUnit"
            }
            // Standalone unit after a spoken fraction (e.g. "مئة وعشرون على ثمانين mmHg")
            out = Regex("""(?<![A-Za-z0-9])$escaped(?![A-Za-z0-9])""").replace(out, spokenUnit)
        }

        // 6. Scientific abbreviations & ions
        val abbrevList = if (language == AppLanguage.AR) scientificAbbreviationsAr else scientificAbbreviationsEn
        for ((regex, replacement) in abbrevList) {
            out = regex.replace(out, replacement)
        }

        // 7. Remaining decimals (e.g. 3.5, 98.6)
        out = Regex("""\b(\d+)\.(\d+)\b""").replace(out) { m ->
            numberOrDecimalToWords(m.value, language)
        }

        // 8. Remaining integers up to 999,999 (including years like 2025 or counts like 120)
        out = Regex("""\b(\d{1,6})\b""").replace(out) { m ->
            val n = m.groupValues[1].toIntOrNull() ?: return@replace m.value
            if (language == AppLanguage.AR) intToArabicWords(n) else intToEnglishWords(n)
        }

        return out.replace(Regex("\\s+"), " ").trim()
    }

    fun normalizeIndicDigitsToAscii(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text) {
            when (ch) {
                in '٠'..'٩' -> sb.append(('0'.code + (ch.code - '٠'.code)).toChar())
                in '۰'..'۹' -> sb.append(('0'.code + (ch.code - '۰'.code)).toChar())
                '٫' -> sb.append('.')
                '٪' -> sb.append('%')
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun numberOrDecimalToWords(raw: String, language: AppLanguage): String {
        val clean = normalizeIndicDigitsToAscii(raw).trim()
        if (!clean.contains('.')) {
            val n = clean.toIntOrNull() ?: return clean
            return if (language == AppLanguage.AR) intToArabicWords(n) else intToEnglishWords(n)
        }
        val parts = clean.split('.', limit = 2)
        val intPart = parts[0].toIntOrNull() ?: return clean
        val fracRaw = parts.getOrNull(1).orEmpty()
        val intWords = if (language == AppLanguage.AR) intToArabicWords(intPart) else intToEnglishWords(intPart)
        if (fracRaw.isEmpty()) return intWords

        val fracWords = if (fracRaw.length <= 2 && !fracRaw.startsWith("0")) {
            val f = fracRaw.toIntOrNull()
            if (f != null) {
                if (language == AppLanguage.AR) intToArabicWords(f) else intToEnglishWords(f)
            } else {
                spellDigits(fracRaw, language)
            }
        } else {
            spellDigits(fracRaw, language)
        }
        return if (language == AppLanguage.AR) "$intWords فاصلة $fracWords" else "$intWords point $fracWords"
    }

    private fun spellDigits(digits: String, language: AppLanguage): String =
        digits.mapNotNull { ch ->
            ch.digitToIntOrNull()?.let { d ->
                if (language == AppLanguage.AR) intToArabicWords(d) else intToEnglishWords(d)
            }
        }.joinToString(" ")

    private fun formatDateSpoken(day: Int, month: Int, year: Int, language: AppLanguage): String {
        return if (language == AppLanguage.AR) {
            val mName = arabicMonths[month] ?: intToArabicWords(month)
            "${intToArabicWords(day)} $mName ${intToArabicWords(year)}"
        } else {
            val mName = englishMonths[month] ?: intToEnglishWords(month)
            "$mName ${intToEnglishWords(day)}, ${intToEnglishWords(year)}"
        }
    }

    private fun formatFractionSpoken(num: Int, den: Int, language: AppLanguage): String {
        if (language == AppLanguage.AR) {
            return when {
                num == 1 && den == 2 -> "نصف"
                num == 1 && den == 3 -> "ثلث"
                num == 2 && den == 3 -> "ثلثان"
                num == 1 && den == 4 -> "ربع"
                num == 3 && den == 4 -> "ثلاثة أرباع"
                num == 1 && den == 5 -> "خمس"
                else -> "${intToArabicWords(num)} على ${intToArabicWords(den)}"
            }
        }
        return when {
            num == 1 && den == 2 -> "one half"
            num == 1 && den == 3 -> "one third"
            num == 2 && den == 3 -> "two thirds"
            num == 1 && den == 4 -> "one quarter"
            num == 3 && den == 4 -> "three quarters"
            else -> "${intToEnglishWords(num)} over ${intToEnglishWords(den)}"
        }
    }

    fun intToArabicWords(n: Int): String {
        if (n == 0) return "صفر"
        if (n < 0) return "سالب ${intToArabicWords(-n)}"
        if (n >= 1_000_000) return n.toString()

        val thousands = n / 1000
        val remainder = n % 1000
        val parts = mutableListOf<String>()

        if (thousands > 0) {
            parts.add(
                when (thousands) {
                    1 -> "ألف"
                    2 -> "ألفان"
                    in 3..10 -> "${underThousandArabic(thousands)} آلاف"
                    else -> "${underThousandArabic(thousands)} ألف"
                }
            )
        }
        if (remainder > 0) {
            parts.add(underThousandArabic(remainder))
        }
        return parts.joinToString(" و")
    }

    private fun underThousandArabic(n: Int): String {
        val ones = arrayOf(
            "", "واحد", "اثنان", "ثلاثة", "أربعة", "خمسة", "ستة", "سبعة", "ثمانية", "تسعة",
            "عشرة", "أحد عشر", "اثنا عشر", "ثلاثة عشر", "أربعة عشر", "خمسة عشر",
            "ستة عشر", "سبعة عشر", "ثمانية عشر", "تسعة عشر"
        )
        val tens = arrayOf(
            "", "", "عشرون", "ثلاثون", "أربعون", "خمسون", "ستون", "سبعون", "ثمانون", "تسعون"
        )
        val hundreds = arrayOf(
            "", "مئة", "مئتان", "ثلاثمئة", "أربعمئة", "خمسمئة", "ستمئة", "سبعمئة", "ثمانمئة", "تسعمئة"
        )

        val h = n / 100
        val rem = n % 100
        val parts = mutableListOf<String>()
        if (h > 0) parts.add(hundreds[h])
        if (rem > 0) {
            if (rem < 20) {
                parts.add(ones[rem])
            } else {
                val u = rem % 10
                val t = rem / 10
                if (u > 0) parts.add("${ones[u]} و${tens[t]}") else parts.add(tens[t])
            }
        }
        return parts.joinToString(" و")
    }

    fun intToEnglishWords(n: Int): String {
        if (n == 0) return "zero"
        if (n < 0) return "minus ${intToEnglishWords(-n)}"
        if (n >= 1_000_000) return n.toString()

        val thousands = n / 1000
        val rem = n % 1000
        val parts = mutableListOf<String>()
        if (thousands > 0) parts.add("${underThousandEnglish(thousands)} thousand")
        if (rem > 0) parts.add(underThousandEnglish(rem))
        return parts.joinToString(" ")
    }

    private fun underThousandEnglish(n: Int): String {
        val ones = arrayOf(
            "", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine",
            "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen",
            "seventeen", "eighteen", "nineteen"
        )
        val tens = arrayOf(
            "", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety"
        )
        val h = n / 100
        val rem = n % 100
        val parts = mutableListOf<String>()
        if (h > 0) parts.add("${ones[h]} hundred")
        if (rem > 0) {
            if (rem < 20) {
                parts.add(ones[rem])
            } else {
                val t = rem / 10
                val u = rem % 10
                parts.add(if (u > 0) "${tens[t]}-${ones[u]}" else tens[t])
            }
        }
        return parts.joinToString(" ")
    }
}
