package com.example.core

enum class AppLanguage(val code: String) {
    AR("ar"),
    EN("en");

    val isRtl: Boolean get() = this == AR
}

/**
 * Independent 3-layer language configuration for KNOWRA / ScholarAI:
 * - Layer 1: [AppLanguage] controls UI chrome & layout direction (AR/EN).
 * - Layer 2: [LearningLanguage] controls Smart Teacher, summaries, and explanations.
 * - Layer 3: [ExamLanguage] + [ExamExplanationLanguage] control exam questions & answer rationales.
 *
 * Changing any academic language NEVER mutates [AppLanguage].
 */
enum class LearningLanguage(val code: String) {
    AR("ar"),
    EN("en"),
    BILINGUAL("bilingual");

    fun label(isUiAr: Boolean): String = when (this) {
        AR -> if (isUiAr) "العربية" else "Arabic"
        EN -> if (isUiAr) "English" else "English"
        BILINGUAL -> if (isUiAr) "ثنائي اللغة (عربي + مصطلحات EN)" else "Bilingual (Arabic + EN Terms)"
    }

    fun shortLabel(isUiAr: Boolean): String = when (this) {
        AR -> if (isUiAr) "عربي" else "AR"
        EN -> "EN"
        BILINGUAL -> if (isUiAr) "ثنائي" else "Bilingual"
    }

    companion object {
        fun fromCode(raw: String?): LearningLanguage =
            entries.firstOrNull { it.code.equals(raw, ignoreCase = true) } ?: BILINGUAL
    }
}

enum class ExamLanguage(val code: String) {
    EN("en"),
    AR("ar"),
    BILINGUAL("bilingual");

    fun label(isUiAr: Boolean): String = when (this) {
        EN -> if (isUiAr) "English (أسئلة إنجليزية)" else "English"
        AR -> if (isUiAr) "العربية (أسئلة عربية)" else "Arabic"
        BILINGUAL -> if (isUiAr) "ثنائي اللغة" else "Bilingual"
    }

    fun shortLabel(isUiAr: Boolean): String = when (this) {
        EN -> "EN"
        AR -> if (isUiAr) "عربي" else "AR"
        BILINGUAL -> if (isUiAr) "ثنائي" else "Bilingual"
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
    MATCH_EXAM("match_exam");

    fun label(isUiAr: Boolean): String = when (this) {
        AR -> if (isUiAr) "العربية" else "Arabic"
        EN -> "English"
        BILINGUAL -> if (isUiAr) "ثنائي اللغة (عربي + EN)" else "Bilingual (AR + EN Terms)"
        MATCH_EXAM -> if (isUiAr) "مطابقة لغة الامتحان" else "Match Exam Language"
    }

    fun shortLabel(isUiAr: Boolean): String = when (this) {
        AR -> if (isUiAr) "عربي" else "AR"
        EN -> "EN"
        BILINGUAL -> if (isUiAr) "ثنائي" else "Bilingual"
        MATCH_EXAM -> if (isUiAr) "مطابق" else "Match"
    }

    fun resolveEffective(examLanguage: ExamLanguage): ExamLanguage = when (this) {
        AR -> ExamLanguage.AR
        EN -> ExamLanguage.EN
        BILINGUAL -> ExamLanguage.BILINGUAL
        MATCH_EXAM -> examLanguage
    }

    companion object {
        fun fromCode(raw: String?): ExamExplanationLanguage =
            entries.firstOrNull { it.code.equals(raw, ignoreCase = true) } ?: AR
    }
}

data class AcademicLanguageConfig(
    val learningLanguage: LearningLanguage = LearningLanguage.BILINGUAL,
    val examLanguage: ExamLanguage = ExamLanguage.EN,
    val examExplanationLanguage: ExamExplanationLanguage = ExamExplanationLanguage.AR
) {
    val effectiveExplanationLanguage: ExamLanguage
        get() = examExplanationLanguage.resolveEffective(examLanguage)

    fun buildLearningPromptDirective(): String = when (learningLanguage) {
        LearningLanguage.AR ->
            "LEARNING LANGUAGE RULE: Write all explanations, headings, definitions, and examples in clear, natural academic Arabic. Keep exact scientific symbols, equations, and abbreviations standard."
        LearningLanguage.EN ->
            "LEARNING LANGUAGE RULE: Write ALL explanations, headings, definitions, tables, and examples strictly in clear academic English."
        LearningLanguage.BILINGUAL ->
            "BILINGUAL LEARNING LANGUAGE RULE (CRITICAL): Use clear, natural Arabic as the primary explanation language and integrate exact English scientific terminology smoothly inline (e.g., «تحدث عملية الفسفرة التأكسدية (Oxidative Phosphorylation) داخل الـ inner mitochondrial membrane...»). NEVER translate every sentence twice or produce mirrored Arabic/English paragraphs."
    }

    fun buildExamPromptDirective(): String {
        val questionRule = when (examLanguage) {
            ExamLanguage.EN ->
                "Write ALL question stems ('question'), answer choices ('options'), 'correctAnswer', and 'topicTag' strictly in clear university-level ENGLISH."
            ExamLanguage.AR ->
                "Write ALL question stems ('question'), answer choices ('options'), 'correctAnswer', and 'topicTag' strictly in clear university-level ARABIC."
            ExamLanguage.BILINGUAL ->
                "Write question stems ('question') and choices ('options') naturally in Arabic integrating exact English scientific terms inline (no duplicated double-translated sentences)."
        }
        val explainRule = when (effectiveExplanationLanguage) {
            ExamLanguage.AR ->
                "Write the 'explanation' field strictly in clear, insightful ACADEMIC ARABIC explaining why the answer is right and why distractors fail (preserving exact English scientific terms in parentheses where helpful)."
            ExamLanguage.EN ->
                "Write the 'explanation' field strictly in clear, insightful ACADEMIC ENGLISH explaining why the answer is right and why distractors fail."
            ExamLanguage.BILINGUAL ->
                "Write the 'explanation' field in natural Arabic-led bilingual academic prose integrating exact English scientific terms inline (never duplicate full sentences in both languages)."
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

    fun update(config: AcademicLanguageConfig) {
        currentLearningLanguage = config.learningLanguage
        currentExamLanguage = config.examLanguage
        currentExamExplanationLanguage = config.examExplanationLanguage
    }
}

internal val LearningLanguage.proseLanguage: AppLanguage
    get() = if (this == LearningLanguage.EN) AppLanguage.EN else AppLanguage.AR

internal val LearningLanguage.cacheCode: String
    get() = "learning-v2-" + code

internal val learningCacheCode: String
    get() = AcademicLanguageRuntime.currentLearningLanguage.cacheCode
