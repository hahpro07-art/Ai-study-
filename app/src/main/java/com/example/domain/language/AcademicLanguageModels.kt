package com.example.domain.language

import com.example.core.AppLanguage
import org.json.JSONArray
import org.json.JSONObject

/**
 * Automatic language classification for generated educational content.
 */
enum class DetectedContentLanguage(val code: String) {
    ARABIC("AR"),
    ENGLISH("EN"),
    MIXED("MIXED");

    companion object {
        fun fromCode(raw: String?): DetectedContentLanguage = when (raw?.trim()?.uppercase()) {
            "AR", "ARABIC" -> ARABIC
            "EN", "ENGLISH" -> ENGLISH
            "MIXED", "BILINGUAL" -> MIXED
            else -> ARABIC
        }
    }
}

/**
 * Transparent execution status of the independent Language Quality Control stage.
 * Never claims AI review succeeded when the AI call failed or was skipped.
 */
enum class LanguageQualityStatus(val code: String) {
    PASSED_AI_AND_RULES("PASSED_AI_AND_RULES"),
    PASSED_LOCAL_RULES_ONLY("PASSED_LOCAL_RULES_ONLY"),
    NEEDS_REVIEW("NEEDS_REVIEW"),
    FAILED_AI_UNAVAILABLE("FAILED_AI_UNAVAILABLE"),
    NOT_RUN("NOT_RUN");

    companion object {
        fun fromCode(raw: String?): LanguageQualityStatus =
            entries.firstOrNull { it.code.equals(raw?.trim(), ignoreCase = true) } ?: NOT_RUN
    }
}

enum class QualityIssueCategory(val code: String) {
    GRAMMAR("GRAMMAR"),
    SPELLING_PUNCTUATION("SPELLING_PUNCTUATION"),
    ACADEMIC_TERMINOLOGY("ACADEMIC_TERMINOLOGY"),
    LANGUAGE_CONSISTENCY("LANGUAGE_CONSISTENCY"),
    READ_ALOUD_FLOW("READ_ALOUD_FLOW"),
    SCIENTIFIC_REVIEW("SCIENTIFIC_REVIEW");

    companion object {
        fun fromCode(raw: String?): QualityIssueCategory =
            entries.firstOrNull { it.code.equals(raw?.trim(), ignoreCase = true) } ?: GRAMMAR
    }
}

enum class QualityIssueSeverity(val code: String) {
    INFO("INFO"),
    WARNING("WARNING"),
    BLOCKING("BLOCKING");

    companion object {
        fun fromCode(raw: String?): QualityIssueSeverity =
            entries.firstOrNull { it.code.equals(raw?.trim(), ignoreCase = true) } ?: WARNING
    }
}

data class LanguageQualityIssue(
    val category: QualityIssueCategory,
    val severity: QualityIssueSeverity,
    val message: String,
    val suggestion: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("category", category.code)
        put("severity", severity.code)
        put("message", message)
        put("suggestion", suggestion)
    }

    companion object {
        fun fromJson(obj: JSONObject): LanguageQualityIssue = LanguageQualityIssue(
            category = QualityIssueCategory.fromCode(obj.optString("category")),
            severity = QualityIssueSeverity.fromCode(obj.optString("severity")),
            message = obj.optString("message").trim(),
            suggestion = obj.optString("suggestion").trim()
        )
    }
}

/**
 * Extensible entry inside the Medical & Scientific Glossary.
 */
data class ScientificTermEntry(
    val originalTerm: String,
    val approvedArabicTranslation: String,
    val phoneticPronunciationAr: String,
    val language: DetectedContentLanguage = DetectedContentLanguage.ENGLISH,
    val usageContext: String,
    val category: String = "General Science",
    val aliases: List<String> = emptyList()
)

/**
 * Records how a recognized scientific/medical term was preserved in display text
 * and prepared for spoken synthesis.
 */
data class SpecialTermTreatment(
    val originalTerm: String,
    val approvedArabicTranslation: String,
    val spokenFormAr: String,
    val spokenFormEn: String,
    val usageContext: String
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("originalTerm", originalTerm)
        put("approvedArabicTranslation", approvedArabicTranslation)
        put("spokenFormAr", spokenFormAr)
        put("spokenFormEn", spokenFormEn)
        put("usageContext", usageContext)
    }

    companion object {
        fun fromJson(obj: JSONObject): SpecialTermTreatment = SpecialTermTreatment(
            originalTerm = obj.optString("originalTerm").trim(),
            approvedArabicTranslation = obj.optString("approvedArabicTranslation").trim(),
            spokenFormAr = obj.optString("spokenFormAr").trim(),
            spokenFormEn = obj.optString("spokenFormEn").trim(),
            usageContext = obj.optString("usageContext").trim()
        )
    }
}

/**
 * Language-tagged spoken chunk ready for sequential TTS playback
 * (routing Arabic segments to the Arabic voice and English segments to the English voice).
 */
data class PreparedSpeechSegment(
    val index: Int,
    val text: String,
    val language: AppLanguage,
    val modelTarget: String,
    val containsSpecialTerm: Boolean = false,
    val originalSpan: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("index", index)
        put("text", text)
        put("language", language.name)
        put("modelTarget", modelTarget)
        put("containsSpecialTerm", containsSpecialTerm)
        put("originalSpan", originalSpan)
    }

    companion object {
        fun fromJson(obj: JSONObject): PreparedSpeechSegment = PreparedSpeechSegment(
            index = obj.optInt("index", 0),
            text = obj.optString("text").trim(),
            language = if (obj.optString("language").equals("EN", ignoreCase = true)) AppLanguage.EN else AppLanguage.AR,
            modelTarget = obj.optString("modelTarget").trim(),
            containsSpecialTerm = obj.optBoolean("containsSpecialTerm", false),
            originalSpan = obj.optString("originalSpan").trim()
        )
    }
}

/**
 * Structured output of the Language Quality Control & Speech Text Preparation pipeline.
 * Strictly separates [displayedText] (clean academic reading text) from [preparedSpeechText]
 * and ordered bilingual [speechSegments] sent to TTS.
 */
data class AcademicQualityResult(
    val displayedText: String,
    val detectedLanguage: DetectedContentLanguage,
    val preparedSpeechText: String,
    val speechSegments: List<PreparedSpeechSegment> = emptyList(),
    val specialTerms: List<SpecialTermTreatment> = emptyList(),
    val qualityStatus: LanguageQualityStatus = LanguageQualityStatus.NOT_RUN,
    val qualityIssues: List<LanguageQualityIssue> = emptyList(),
    val scientificReviewNotes: List<String> = emptyList(),
    val wasModifiedByQc: Boolean = false,
    val fromCache: Boolean = false
) {
    val isSafeForTts: Boolean
        get() = preparedSpeechText.isNotBlank() &&
            speechSegments.isNotEmpty() &&
            qualityIssues.none { it.severity == QualityIssueSeverity.BLOCKING }

    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("displayedText", displayedText)
        put("detectedLanguage", detectedLanguage.code)
        put("preparedSpeechText", preparedSpeechText)
        put("speechSegments", JSONArray().apply { speechSegments.forEach { put(it.toJson()) } })
        put("specialTerms", JSONArray().apply { specialTerms.forEach { put(it.toJson()) } })
        put("qualityStatus", qualityStatus.code)
        put("qualityIssues", JSONArray().apply { qualityIssues.forEach { put(it.toJson()) } })
        put("scientificReviewNotes", JSONArray().apply { scientificReviewNotes.forEach { put(it) } })
        put("wasModifiedByQc", wasModifiedByQc)
        put("fromCache", fromCache)
    }

    fun toJsonString(): String {
        val nativeJson = runCatching { toJsonObject().toString() }.getOrNull()
        if (!nativeJson.isNullOrBlank() && nativeJson.startsWith("{")) {
            return nativeJson
        }
        val segsJson = speechSegments.joinToString(",") { seg ->
            """{"index":${seg.index},"text":"${escapeJson(seg.text)}","language":"${seg.language.name}","modelTarget":"${escapeJson(seg.modelTarget)}","containsSpecialTerm":${seg.containsSpecialTerm},"originalSpan":"${escapeJson(seg.originalSpan)}"}"""
        }
        val termsJson = specialTerms.joinToString(",") { t ->
            """{"originalTerm":"${escapeJson(t.originalTerm)}","approvedArabicTranslation":"${escapeJson(t.approvedArabicTranslation)}","spokenFormAr":"${escapeJson(t.spokenFormAr)}","spokenFormEn":"${escapeJson(t.spokenFormEn)}","usageContext":"${escapeJson(t.usageContext)}"}"""
        }
        val issuesJson = qualityIssues.joinToString(",") { iss ->
            """{"category":"${iss.category.code}","severity":"${iss.severity.code}","message":"${escapeJson(iss.message)}","suggestion":"${escapeJson(iss.suggestion)}"}"""
        }
        val notesJson = scientificReviewNotes.joinToString(",") { "\"${escapeJson(it)}\"" }
        return """{"displayedText":"${escapeJson(displayedText)}","detectedLanguage":"${detectedLanguage.code}","preparedSpeechText":"${escapeJson(preparedSpeechText)}","speechSegments":[$segsJson],"specialTerms":[$termsJson],"qualityStatus":"${qualityStatus.code}","qualityIssues":[$issuesJson],"scientificReviewNotes":[$notesJson],"wasModifiedByQc":$wasModifiedByQc,"fromCache":$fromCache}"""
    }

    companion object {
        private fun escapeJson(s: String): String = buildString(s.length + 8) {
            for (ch in s) {
                when (ch) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> append(ch)
                }
            }
        }

        fun fromJsonObject(obj: JSONObject): AcademicQualityResult {
            val segArr = obj.optJSONArray("speechSegments") ?: JSONArray()
            val termArr = obj.optJSONArray("specialTerms") ?: JSONArray()
            val issueArr = obj.optJSONArray("qualityIssues") ?: JSONArray()
            val noteArr = obj.optJSONArray("scientificReviewNotes") ?: JSONArray()
            return AcademicQualityResult(
                displayedText = obj.optString("displayedText"),
                detectedLanguage = DetectedContentLanguage.fromCode(obj.optString("detectedLanguage")),
                preparedSpeechText = obj.optString("preparedSpeechText"),
                speechSegments = (0 until segArr.length()).mapNotNull { i ->
                    segArr.optJSONObject(i)?.let { PreparedSpeechSegment.fromJson(it) }
                },
                specialTerms = (0 until termArr.length()).mapNotNull { i ->
                    termArr.optJSONObject(i)?.let { SpecialTermTreatment.fromJson(it) }
                },
                qualityStatus = LanguageQualityStatus.fromCode(obj.optString("qualityStatus")),
                qualityIssues = (0 until issueArr.length()).mapNotNull { i ->
                    issueArr.optJSONObject(i)?.let { LanguageQualityIssue.fromJson(it) }
                },
                scientificReviewNotes = (0 until noteArr.length()).mapNotNull { i ->
                    noteArr.optString(i).trim().takeIf { it.isNotEmpty() }
                },
                wasModifiedByQc = obj.optBoolean("wasModifiedByQc", false),
                fromCache = obj.optBoolean("fromCache", false)
            )
        }
    }
}

/**
 * Centralized academic writing, linguistic accuracy, and scientific-fidelity directives
 * shared across summaries, explanations, quizzes, autonomous tutor turns, and smartboard lessons.
 */
object AcademicWritingDirectives {

    fun buildPromptStandards(
        preferredLanguage: AppLanguage,
        sourceExcerptSample: String = ""
    ): String {
        val glossaryHint = ScientificGlossary.buildPromptGlossaryHint(sourceExcerptSample)
        val langBlock = when (preferredLanguage) {
            AppLanguage.AR -> """
                ACADEMIC RULES (AR/BILINGUAL):
                - Language: Use pristine Modern Standard Arabic (الفصحى السليمة). Keep mixed English scientific/medical terms accurate alongside Arabic equivalents (e.g., الجهاز العصبي المركزي (Central Nervous System)); never mistranslate or awkwardly transliterate.
                - Accuracy: Enforce correct Arabic grammar (النحو والصرف والإملاء), hamzas, gender/number agreement, punctuation (، ؛ ؟ .). Avoid literal translation calques.
                - Delivery: Clean readable displayed text (minimal diacritics); zero Markdown symbols inside spoken audio scripts.
            """.trimIndent()

            AppLanguage.EN -> """
                ACADEMIC RULES (EN/BILINGUAL):
                - Language: Clear, accurate university-level English; preserve any Arabic terms cleanly.
                - Accuracy: Exact grammar, tense, agreement, punctuation, and scientific/medical terminology; zero Markdown/JSON inside spoken scripts.
            """.trimIndent()
            else -> "Use natural academic ${preferredLanguage.resolved().promptName} and preserve scientific notation."
        }

        val scientificPriorityBlock = """
            PRIORITY: 1. Scientific accuracy > 2. Source fidelity > 3. Grammar > 4. Natural speech flow.
            Never fabricate facts, formulas, or citations; distinguish source facts from brief clarification and flag source ambiguities.
            ZERO AI-INTERNAL SYMBOLS IN PROSE: Never echo internal prompt metadata tags ([B:p2_1|...], [BLOCK:...], [DOC_ID:...], p2_1, [MAIN_TOPIC], [SUBTOPIC], STATUS:COMPLETED) into student-facing explanations, overviews, titles, or summaries. Inside normal prose sentences, write clean human-readable Unicode scientific notation (→, ⇌, ±, ×, ÷, ≈, ≤, ≥, Δ, α, β, Na⁺, K⁺, Ca²⁺, Cl⁻, H₂O) instead of raw LaTeX backslashes (\rightarrow, \text{...}).
        """.trimIndent()

        return buildString {
            appendLine(langBlock)
            append(scientificPriorityBlock)
            if (glossaryHint.isNotBlank()) {
                appendLine()
                append(glossaryHint)
            }
        }.trim()
    }
}
