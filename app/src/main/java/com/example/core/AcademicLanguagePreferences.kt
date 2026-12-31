package com.example.core

enum class AppLanguage(val code: String, val nativeName: String, val yes: String, val no: String) {
    AR("ar", "العربية", "صحيح", "خطأ"),
    EN("en", "English", "True", "False"),
    ZH_HANS("zh-Hans", "简体中文", "正确", "错误"),
    ZH_HANT("zh-Hant", "繁體中文", "正確", "錯誤"),
    TR("tr", "Türkçe", "Doğru", "Yanlış"),
    ES("es", "Español", "Verdadero", "Falso"),
    PT_BR("pt-BR", "Português brasileiro", "Verdadeiro", "Falso"),
    IT("it", "Italiano", "Vero", "Falso"),
    JA("ja", "日本語", "正しい", "誤り"),
    KO("ko", "한국어", "참", "거짓"),
    DE("de", "Deutsch", "Richtig", "Falsch"),
    TH("th", "ไทย", "จริง", "เท็จ"),
    FR("fr", "Français", "Vrai", "Faux"),
    VI("vi", "Tiếng Việt", "Đúng", "Sai"),
    PL("pl", "Polski", "Prawda", "Fałsz"),
    ID("id", "Bahasa Indonesia", "Benar", "Salah"),
    RU("ru", "Русский", "Верно", "Неверно"),
    HI("hi", "हिन्दी", "सही", "गलत"),
    MS("ms", "Bahasa Melayu", "Betul", "Salah"),
    CS("cs", "Čeština", "Pravda", "Nepravda"),
    NL("nl", "Nederlands", "Waar", "Onwaar"),
    UK("uk", "Українська", "Правда", "Неправда"),
    EL("el", "Ελληνικά", "Σωστό", "Λάθος"),
    DA("da", "Dansk", "Sandt", "Falsk"),
    HU("hu", "Magyar", "Igaz", "Hamis"),
    NB("nb", "Norsk bokmål", "Sant", "Usant"),
    SV("sv", "Svenska", "Sant", "Falskt"),
    FI("fi", "Suomi", "Tosi", "Epätosi"),
    RO("ro", "Română", "Adevărat", "Fals"),
    FIL("fil", "Filipino", "Tama", "Mali"),
    SYSTEM("system", "Follow system language", "", "");

    val isRtl: Boolean get() = resolved() == AR

    fun resolved(locale: java.util.Locale = java.util.Locale.getDefault()): AppLanguage {
        if (this != SYSTEM) return this
        return when (val language = locale.language) {
            "zh" -> if (locale.script == "Hant" ||
                (locale.script.isEmpty() && locale.country in setOf("TW", "HK", "MO"))) ZH_HANT else ZH_HANS
            "in" -> ID
            "tl" -> FIL
            "no" -> NB
            else -> entries.firstOrNull { it.code.substringBefore('-') == language && it != SYSTEM } ?: EN
        }
    }

    val promptName: String get() = "$nativeName ($code)"
}

/**
 * Independent 3-layer language configuration for KNOWRA / ScholarAI:
 * - Layer 1: [AppLanguage] controls UI chrome & layout direction.
 * - Layer 2: [LearningLanguage] controls Smart Teacher, summaries, and explanations.
 * - Layer 3: [ExamLanguage] + [ExamExplanationLanguage] control exam questions & answer rationales.
 *
 * Changing any academic language NEVER mutates [AppLanguage].
 */
enum class LearningLanguage(val code: String) {
    AR("ar"),
    EN("en"),
    BILINGUAL("bilingual"),
    ZH_HANS(AppLanguage.ZH_HANS.code),
    ZH_HANT(AppLanguage.ZH_HANT.code),
    TR(AppLanguage.TR.code),
    ES(AppLanguage.ES.code),
    PT_BR(AppLanguage.PT_BR.code),
    IT(AppLanguage.IT.code),
    JA(AppLanguage.JA.code),
    KO(AppLanguage.KO.code),
    DE(AppLanguage.DE.code),
    TH(AppLanguage.TH.code),
    FR(AppLanguage.FR.code),
    VI(AppLanguage.VI.code),
    PL(AppLanguage.PL.code),
    ID(AppLanguage.ID.code),
    RU(AppLanguage.RU.code),
    HI(AppLanguage.HI.code),
    MS(AppLanguage.MS.code),
    CS(AppLanguage.CS.code),
    NL(AppLanguage.NL.code),
    UK(AppLanguage.UK.code),
    EL(AppLanguage.EL.code),
    DA(AppLanguage.DA.code),
    HU(AppLanguage.HU.code),
    NB(AppLanguage.NB.code),
    SV(AppLanguage.SV.code),
    FI(AppLanguage.FI.code),
    RO(AppLanguage.RO.code),
    FIL(AppLanguage.FIL.code);

    fun label(isUiAr: Boolean): String = when (this) {
        AR -> if (isUiAr) "العربية" else "Arabic"
        EN -> if (isUiAr) "English" else "English"
        BILINGUAL -> if (isUiAr) "ثنائي اللغة (عربي + مصطلحات EN)" else "Bilingual (Arabic + EN Terms)"
        else -> AppLanguage.valueOf(name).nativeName
    }

    fun shortLabel(isUiAr: Boolean): String = when (this) {
        AR -> if (isUiAr) "عربي" else "AR"
        EN -> "EN"
        BILINGUAL -> if (isUiAr) "ثنائي" else "Bilingual"
        else -> AppLanguage.valueOf(name).nativeName
    }

    companion object {
        fun fromCode(raw: String?): LearningLanguage =
            entries.firstOrNull { it.code.equals(raw, ignoreCase = true) } ?: BILINGUAL
    }
}

enum class ExamLanguage(val code: String) {
    EN("en"),
    AR("ar"),
    BILINGUAL("bilingual"),
    SOURCE("source"),
    ZH_HANS(AppLanguage.ZH_HANS.code),
    ZH_HANT(AppLanguage.ZH_HANT.code),
    TR(AppLanguage.TR.code),
    ES(AppLanguage.ES.code),
    PT_BR(AppLanguage.PT_BR.code),
    IT(AppLanguage.IT.code),
    JA(AppLanguage.JA.code),
    KO(AppLanguage.KO.code),
    DE(AppLanguage.DE.code),
    TH(AppLanguage.TH.code),
    FR(AppLanguage.FR.code),
    VI(AppLanguage.VI.code),
    PL(AppLanguage.PL.code),
    ID(AppLanguage.ID.code),
    RU(AppLanguage.RU.code),
    HI(AppLanguage.HI.code),
    MS(AppLanguage.MS.code),
    CS(AppLanguage.CS.code),
    NL(AppLanguage.NL.code),
    UK(AppLanguage.UK.code),
    EL(AppLanguage.EL.code),
    DA(AppLanguage.DA.code),
    HU(AppLanguage.HU.code),
    NB(AppLanguage.NB.code),
    SV(AppLanguage.SV.code),
    FI(AppLanguage.FI.code),
    RO(AppLanguage.RO.code),
    FIL(AppLanguage.FIL.code);

    val locale: AppLanguage get() = when (this) { BILINGUAL -> AppLanguage.AR; SOURCE -> AppLanguage.EN; else -> AppLanguage.valueOf(name) }

    fun label(isUiAr: Boolean): String = when (this) {
        EN -> if (isUiAr) "English (أسئلة إنجليزية)" else "English"
        AR -> if (isUiAr) "العربية (أسئلة عربية)" else "Arabic"
        BILINGUAL -> if (isUiAr) "ثنائي اللغة" else "Bilingual"
        SOURCE -> if (isUiAr) "حسب لغة الملف" else "File language"
        else -> AppLanguage.valueOf(name).nativeName
    }

    fun shortLabel(isUiAr: Boolean): String = when (this) {
        EN -> "EN"
        AR -> if (isUiAr) "عربي" else "AR"
        BILINGUAL -> if (isUiAr) "ثنائي" else "Bilingual"
        SOURCE -> if (isUiAr) "لغة الملف" else "File language"
        else -> AppLanguage.valueOf(name).nativeName
    }

    companion object {
        fun fromCode(raw: String?): ExamLanguage =
            entries.firstOrNull { it.code.equals(raw, ignoreCase = true) } ?: EN
    }
}

enum class ExamExplanationLanguage(val code: String) {
    AR("ar"),
    EN("en"),
    BILINGUAL("bilingual"),
    MATCH_EXAM("match_exam"),
    ZH_HANS(AppLanguage.ZH_HANS.code),
    ZH_HANT(AppLanguage.ZH_HANT.code),
    TR(AppLanguage.TR.code),
    ES(AppLanguage.ES.code),
    PT_BR(AppLanguage.PT_BR.code),
    IT(AppLanguage.IT.code),
    JA(AppLanguage.JA.code),
    KO(AppLanguage.KO.code),
    DE(AppLanguage.DE.code),
    TH(AppLanguage.TH.code),
    FR(AppLanguage.FR.code),
    VI(AppLanguage.VI.code),
    PL(AppLanguage.PL.code),
    ID(AppLanguage.ID.code),
    RU(AppLanguage.RU.code),
    HI(AppLanguage.HI.code),
    MS(AppLanguage.MS.code),
    CS(AppLanguage.CS.code),
    NL(AppLanguage.NL.code),
    UK(AppLanguage.UK.code),
    EL(AppLanguage.EL.code),
    DA(AppLanguage.DA.code),
    HU(AppLanguage.HU.code),
    NB(AppLanguage.NB.code),
    SV(AppLanguage.SV.code),
    FI(AppLanguage.FI.code),
    RO(AppLanguage.RO.code),
    FIL(AppLanguage.FIL.code);

    fun label(isUiAr: Boolean): String = when (this) {
        AR -> if (isUiAr) "العربية" else "Arabic"
        EN -> "English"
        BILINGUAL -> if (isUiAr) "ثنائي اللغة (عربي + EN)" else "Bilingual (AR + EN Terms)"
        MATCH_EXAM -> if (isUiAr) "مطابقة لغة الامتحان" else "Match Exam Language"
        else -> AppLanguage.valueOf(name).nativeName
    }

    fun shortLabel(isUiAr: Boolean): String = when (this) {
        AR -> if (isUiAr) "عربي" else "AR"
        EN -> "EN"
        BILINGUAL -> if (isUiAr) "ثنائي" else "Bilingual"
        MATCH_EXAM -> if (isUiAr) "مطابق" else "Match"
        else -> AppLanguage.valueOf(name).nativeName
    }

    fun resolveEffective(examLanguage: ExamLanguage): ExamLanguage = when (this) {
        AR -> ExamLanguage.AR
        EN -> ExamLanguage.EN
        BILINGUAL -> ExamLanguage.BILINGUAL
        MATCH_EXAM -> examLanguage
        else -> ExamLanguage.valueOf(name)
    }

    companion object {
        fun fromCode(raw: String?): ExamExplanationLanguage =
            entries.firstOrNull { it.code.equals(raw, ignoreCase = true) } ?: AR
    }
}

data class BilingualLanguagePair(val primary: AppLanguage = AppLanguage.AR, val secondary: AppLanguage = AppLanguage.EN) {
    init { require(primary != secondary && primary != AppLanguage.SYSTEM && secondary != AppLanguage.SYSTEM) }
    val code: String get() = "${primary.code}|${secondary.code}"
    companion object {
        fun fromCode(raw: String?): BilingualLanguagePair {
            val codes = raw.orEmpty().split('|')
            val a = AppLanguage.entries.firstOrNull { it.code == codes.getOrNull(0) && it != AppLanguage.SYSTEM }
            val b = AppLanguage.entries.firstOrNull { it.code == codes.getOrNull(1) && it != AppLanguage.SYSTEM }
            return if (a != null && b != null && a != b) BilingualLanguagePair(a, b) else BilingualLanguagePair()
        }
    }
}

data class AcademicLanguageConfig(
    val learningLanguage: LearningLanguage = LearningLanguage.BILINGUAL,
    val examLanguage: ExamLanguage = ExamLanguage.EN,
    val examExplanationLanguage: ExamExplanationLanguage = ExamExplanationLanguage.AR,
    val bilingualPair: BilingualLanguagePair = BilingualLanguagePair()
) {
    val effectiveExplanationLanguage: ExamLanguage
        get() = examExplanationLanguage.resolveEffective(examLanguage)

    fun buildLearningPromptDirective(): String = when (learningLanguage) {
        LearningLanguage.AR ->
            "LEARNING LANGUAGE RULE: Write all explanations, headings, definitions, and examples in clear, natural academic Arabic. Keep exact scientific symbols, equations, and abbreviations standard."
        LearningLanguage.EN ->
            "LEARNING LANGUAGE RULE: Write ALL explanations, headings, definitions, tables, and examples strictly in clear academic English."
        LearningLanguage.BILINGUAL ->
            "BILINGUAL LEARNING LANGUAGE RULE (CRITICAL): Use ${bilingualPair.primary.promptName} as the primary explanation language and integrate exact ${bilingualPair.secondary.nativeName} scientific terminology smoothly inline. NEVER translate every sentence twice or produce mirrored Arabic/English paragraphs when using the default pair; never duplicate paragraphs for any pair."
        else -> "LEARNING LANGUAGE RULE: Write all teaching content in ${AppLanguage.valueOf(learningLanguage.name).promptName}. Keep technical notation and JSON keys unchanged."
    } + " Apply the chosen language to every title, caption, definition, table, example, summary, warning and self-check. Preserve source names, exact quotations and required machine tokens. Never switch languages because of interface text or example labels."

    fun buildExamPromptDirective(): String {
        val questionRule = when (examLanguage) {
            ExamLanguage.EN ->
                "Write ALL question stems ('question'), answer choices ('options'), 'correctAnswer', and 'topicTag' strictly in clear university-level ENGLISH."
            ExamLanguage.AR ->
                "Write ALL question stems ('question'), answer choices ('options'), 'correctAnswer', and 'topicTag' strictly in clear university-level ARABIC."
            ExamLanguage.BILINGUAL ->
                "Write question stems ('question'), options, correct answers, matching pairs and topic tags naturally in ${bilingualPair.primary.promptName} integrating exact ${bilingualPair.secondary.promptName} scientific terms inline (no duplicated double-translated sentences)."
            ExamLanguage.SOURCE ->
                "Detect the predominant natural language of the actual source content for each question and use it for the stem, options, answers and topic tag. Never infer the language from UI text, filenames or user settings."
            else -> "Write all question text, options, matching pairs, topic tags and answers in ${examLanguage.locale.promptName}. Preserve JSON keys and enum tokens."
        }
        val explainRule = when (effectiveExplanationLanguage) {
            ExamLanguage.AR ->
                "Write the 'explanation' field strictly in clear, insightful ACADEMIC ARABIC explaining why the answer is right and why distractors fail (preserving exact English scientific terms in parentheses where helpful)."
            ExamLanguage.EN ->
                "Write the 'explanation' field strictly in clear, insightful ACADEMIC ENGLISH explaining why the answer is right and why distractors fail."
            ExamLanguage.BILINGUAL ->
                "Write the 'explanation' field in natural ${bilingualPair.primary.promptName} academic prose integrating exact ${bilingualPair.secondary.promptName} scientific terms inline (never duplicate full sentences in both languages)."
            ExamLanguage.SOURCE ->
                "Write the explanation in the predominant language of the source content for that question."
            else -> "Write the explanation field in ${effectiveExplanationLanguage.locale.promptName}. Explain the correct reasoning and refute the most plausible distractor when one exists."
        }
        return "EXAM LANGUAGE RULES (MUST OBEY INDEPENDENTLY OF UI LANGUAGE):\n- Questions & Options: $questionRule\n- Explanations: $explainRule"
    }
}

/**
 * Lightweight process-wide cache synced from [PreferencesRepository] so deep AI helpers
 * (Smart Teacher, Summarizer, Page Explainer, Quiz Generator) always obey the latest
 * independent learning and exam language settings without threading extra params everywhere.
 */
object AcademicLanguageRuntime {
    @Volatile
    var currentLearningLanguage: LearningLanguage = LearningLanguage.BILINGUAL

    @Volatile
    var currentExamLanguage: ExamLanguage = ExamLanguage.EN

    @Volatile
    var currentExamExplanationLanguage: ExamExplanationLanguage = ExamExplanationLanguage.AR

    @Volatile var currentBilingualPair = BilingualLanguagePair()

    fun update(config: AcademicLanguageConfig) {
        currentBilingualPair = config.bilingualPair
        currentLearningLanguage = config.learningLanguage
        currentExamLanguage = config.examLanguage
        currentExamExplanationLanguage = config.examExplanationLanguage
    }
}

internal val LearningLanguage.proseLanguage: AppLanguage
    get() = if (this == LearningLanguage.BILINGUAL) AcademicLanguageRuntime.currentBilingualPair.primary else AppLanguage.valueOf(name)

internal val LearningLanguage.cacheCode: String
    get() = "learning-v2-" + code

internal val AcademicLanguageConfig.learningCacheCode: String
    get() = learningLanguage.cacheCode + if (learningLanguage == LearningLanguage.BILINGUAL &&
        bilingualPair != BilingualLanguagePair()) "-${bilingualPair.code}" else ""

internal val learningCacheCode: String
    get() = AcademicLanguageConfig(learningLanguage = AcademicLanguageRuntime.currentLearningLanguage,
        bilingualPair = AcademicLanguageRuntime.currentBilingualPair).learningCacheCode
