package com.example.domain.language

import com.example.core.AppLanguage
import com.example.domain.text.EducationalTextFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

/**
 * Independent 4-Stage `Language Quality Control` Engine for ScholarAI.
 *
 * Runs AFTER content generation and BEFORE display or Sherpa-ONNX speech synthesis:
 *  - Stage A (`Grammar Check`): spelling, punctuation, spacing, duplicate words, structural cleanliness.
 *  - Stage B (`Academic Review`): scientific accuracy priority #1, terminology fidelity via [ScientificGlossary],
 *    meaning preservation, and detection of source ambiguity/contradiction notes.
 *  - Stage C (`Language Consistency`): automatic AR/EN/MIXED classification, preserving original scientific terms
 *    without distorting or mistranslating them.
 *  - Stage D (`Final Review & TTS Gate`): prepares separated spoken text & ordered bilingual segments
 *    via [SpeechTextPreparationEngine] and blocks obviously corrupted text from being read aloud.
 *
 * Guarantees:
 *  - Never blocks the main UI thread (runs on [Dispatchers.Default]).
 *  - Caches QC results by SHA-256 content hash so replaying audio or revisiting a lesson NEVER
 *    re-triggers redundant AI QC requests.
 *  - Strictly honest about execution state: if AI contextual review fails or is offline, returns
 *    [LanguageQualityStatus.FAILED_AI_UNAVAILABLE] or [LanguageQualityStatus.PASSED_LOCAL_RULES_ONLY]
 *    and NEVER claims [LanguageQualityStatus.PASSED_AI_AND_RULES].
 */
object LanguageQualityControlEngine {

    private const val MAX_QC_CACHE_ENTRIES = 96

    private val qcCache = object : LinkedHashMap<String, AcademicQualityResult>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, AcademicQualityResult>?): Boolean =
            size > MAX_QC_CACHE_ENTRIES
    }

    private val repeatedArabicWordRegex = Regex("""(?<![\u0621-\u064A])([\u0621-\u064A]{2,})\s+\1(?![\u0621-\u064A])""")
    private val repeatedEnglishWordRegex = Regex("""(?i)\b([A-Za-z]{2,})\s+\1\b""")
    private val rawJsonLeakRegex = Regex("""\{\s*"(?:action|segments|boardOperations|spokenText|displayCaption)"\s*:""")
    private val fencedCodeBlockRegex = Regex("""```[\s\S]*?```""")
    private val uncertaintyMarkerRegex = Regex(
        """(?i)(?:يحتاج\s+مراجعة\s+علمية|تعارض\s+في\s+المصدر|غير\s+مؤكد\s+في\s+المصدر|needs\s+scientific\s+review|conflicting\s+source|ambiguous\s+in\s+source)"""
    )
    private val mojibakeRegex = Regex("""[\uFFFD]{2,}""")

    /**
     * Fast, deterministic, offline-capable 4-stage quality audit and repair.
     * Safe to invoke on any generated summary, explanation, quiz item, or spoken segment.
     */
    fun reviewLocally(
        rawText: String,
        preferredLanguage: AppLanguage = AppLanguage.AR,
        hasEnglishTtsAvailable: Boolean = true,
        maxChunkChars: Int = 240
    ): AcademicQualityResult {
        val cacheKey = buildCacheKey("LOCAL", rawText, preferredLanguage, hasEnglishTtsAvailable)
        synchronized(qcCache) {
            qcCache[cacheKey]?.let { return it.copy(fromCache = true) }
        }

        val result = runLocalFourStageAudit(
            rawText = rawText,
            preferredLanguage = preferredLanguage,
            hasEnglishTtsAvailable = hasEnglishTtsAvailable,
            maxChunkChars = maxChunkChars,
            aiAttempted = false,
            aiSucceeded = false,
            aiErrorNote = null,
            aiPreparedArabicSpeech = null,
            aiIssues = emptyList(),
            aiScientificNotes = emptyList()
        )
        synchronized(qcCache) {
            qcCache[cacheKey] = result
        }
        return result
    }

    /**
     * Full independent 4-stage `Language Quality Control` pipeline combining:
     *  1. Deterministic local rules (always runs, fast, zero network required).
     *  2. Optional AI-assisted contextual review via [aiJsonExecutor] (checks Arabic grammar/morphology,
     *     gender/number agreement, verb-subject agreement, academic terminology, and meaning fidelity).
     *  3. Structured Speech Text Preparation for Sherpa-ONNX.
     *
     * Results are cached by content hash; repeated calls return immediately with `fromCache = true`
     * and 0 AI invocations.
     */
    suspend fun reviewWithAiAndRules(
        rawText: String,
        preferredLanguage: AppLanguage = AppLanguage.AR,
        hasEnglishTtsAvailable: Boolean = true,
        sourceContextHint: String = "",
        maxChunkChars: Int = 240,
        aiJsonExecutor: (suspend (prompt: String) -> String?)? = null
    ): AcademicQualityResult = withContext(Dispatchers.Default) {
        if (rawText.isBlank()) {
            return@withContext AcademicQualityResult(
                displayedText = "",
                detectedLanguage = if (preferredLanguage == AppLanguage.EN) DetectedContentLanguage.ENGLISH else DetectedContentLanguage.ARABIC,
                preparedSpeechText = "",
                speechSegments = emptyList(),
                specialTerms = emptyList(),
                qualityStatus = LanguageQualityStatus.NEEDS_REVIEW,
                qualityIssues = listOf(
                    LanguageQualityIssue(
                        category = QualityIssueCategory.READ_ALOUD_FLOW,
                        severity = QualityIssueSeverity.BLOCKING,
                        message = "Generated text is empty and cannot be sent to TTS."
                    )
                )
            )
        }

        val modeTag = if (aiJsonExecutor != null) "AI_AND_RULES" else "LOCAL"
        val cacheKey = buildCacheKey(modeTag, rawText, preferredLanguage, hasEnglishTtsAvailable)
        synchronized(qcCache) {
            qcCache[cacheKey]?.let { return@withContext it.copy(fromCache = true) }
        }

        // Pre-sanitize obvious structural artifacts before sending to contextual AI QC
        val preCleaned = EducationalTextFormatter.sanitizeStudentText(rawText)
        val detectedBeforeAi = SpeechTextPreparationEngine.detectContentLanguage(preCleaned)

        var textAfterAi = preCleaned
        var aiPreparedSpeech: String? = null
        var aiSucceeded = false
        var aiErrorNote: String? = null
        val aiIssues = mutableListOf<LanguageQualityIssue>()
        val aiScientificNotes = mutableListOf<String>()

        if (aiJsonExecutor != null && preCleaned.length in 12..6_000) {
            val prompt = buildContextualQualityControlPrompt(
                candidateText = preCleaned,
                detectedLanguage = detectedBeforeAi,
                preferredLanguage = preferredLanguage,
                sourceContextHint = sourceContextHint
            )
            val rawAiResponse = runCatching { aiJsonExecutor(prompt) }
                .onFailure { err ->
                    aiErrorNote = "AI Language Quality Control could not execute (${err.localizedMessage ?: err.javaClass.simpleName}); applied local deterministic rules only."
                }
                .getOrNull()

            if (!rawAiResponse.isNullOrBlank()) {
                val parsed = parseAiQcJson(rawAiResponse)
                if (parsed != null) {
                    val candidateDisplay = parsed.reviewedDisplayText.trim()
                    // Safety guard: never accept an AI rewrite that accidentally empties or truncates >55% of content
                    if (candidateDisplay.isNotBlank() && candidateDisplay.length >= (preCleaned.length * 0.45).toInt()) {
                        textAfterAi = candidateDisplay
                        aiPreparedSpeech = parsed.preparedSpeechHint.takeIf { it.isNotBlank() }
                        aiIssues.addAll(parsed.issues)
                        aiScientificNotes.addAll(parsed.scientificNotes)
                        aiSucceeded = true
                    } else {
                        aiErrorNote = "AI Language Quality Control returned a truncated rewrite; preserved original meaning and applied local rules."
                    }
                } else {
                    aiErrorNote = "AI Language Quality Control returned invalid JSON; applied local deterministic rules only."
                }
            } else if (aiErrorNote == null) {
                aiErrorNote = "AI Language Quality Control returned an empty response; applied local deterministic rules only."
            }
        }

        val finalResult = runLocalFourStageAudit(
            rawText = textAfterAi,
            preferredLanguage = preferredLanguage,
            hasEnglishTtsAvailable = hasEnglishTtsAvailable,
            maxChunkChars = maxChunkChars,
            aiAttempted = aiJsonExecutor != null,
            aiSucceeded = aiSucceeded,
            aiErrorNote = aiErrorNote,
            aiPreparedArabicSpeech = aiPreparedSpeech,
            aiIssues = aiIssues,
            aiScientificNotes = aiScientificNotes,
            originalInputForDiff = rawText
        )

        synchronized(qcCache) {
            qcCache[cacheKey] = finalResult
        }
        finalResult
    }

    fun clearCache() {
        synchronized(qcCache) {
            qcCache.clear()
        }
    }

    private fun runLocalFourStageAudit(
        rawText: String,
        preferredLanguage: AppLanguage,
        hasEnglishTtsAvailable: Boolean,
        maxChunkChars: Int,
        aiAttempted: Boolean,
        aiSucceeded: Boolean,
        aiErrorNote: String?,
        aiPreparedArabicSpeech: String?,
        aiIssues: List<LanguageQualityIssue>,
        aiScientificNotes: List<String>,
        originalInputForDiff: String = rawText
    ): AcademicQualityResult {
        val issues = mutableListOf<LanguageQualityIssue>()
        issues.addAll(aiIssues)
        val scientificNotes = mutableListOf<String>()
        scientificNotes.addAll(aiScientificNotes)

        // Check for blocking corruption before repairing
        if (rawJsonLeakRegex.containsMatchIn(rawText)) {
            issues.add(
                LanguageQualityIssue(
                    category = QualityIssueCategory.READ_ALOUD_FLOW,
                    severity = QualityIssueSeverity.BLOCKING,
                    message = "Raw JSON protocol object detected in educational text; blocked from TTS.",
                    suggestion = "Regenerate structured response cleanly."
                )
            )
        }
        if (mojibakeRegex.containsMatchIn(rawText)) {
            issues.add(
                LanguageQualityIssue(
                    category = QualityIssueCategory.SPELLING_PUNCTUATION,
                    severity = QualityIssueSeverity.BLOCKING,
                    message = "Corrupted Unicode replacement characters detected; blocked from TTS.",
                    suggestion = "Re-extract source text with valid UTF-8 encoding."
                )
            )
        }

        // STAGE A: Grammar, Spelling & Punctuation Local Cleanup (preserves scientific meaning!)
        var cleaned = EducationalTextFormatter.sanitizeStudentText(rawText)
        val detected = SpeechTextPreparationEngine.detectContentLanguage(cleaned)

        // Remove accidental immediate duplicate words (e.g., "من من" or "the the")
        val beforeDedup = cleaned
        cleaned = repeatedArabicWordRegex.replace(cleaned, "$1")
        cleaned = repeatedEnglishWordRegex.replace(cleaned, "$1")
        if (cleaned != beforeDedup) {
            issues.add(
                LanguageQualityIssue(
                    category = QualityIssueCategory.GRAMMAR,
                    severity = QualityIssueSeverity.INFO,
                    message = "Removed accidental consecutive duplicate word(s) during Stage A grammar check."
                )
            )
        }

        // Normalize punctuation per detected language without touching equations or URLs
        cleaned = normalizeDisplayPunctuation(cleaned, detected)

        // Check unbalanced parentheses / brackets
        val openParen = cleaned.count { it == '(' }
        val closeParen = cleaned.count { it == ')' }
        if (openParen != closeParen) {
            issues.add(
                LanguageQualityIssue(
                    category = QualityIssueCategory.SPELLING_PUNCTUATION,
                    severity = QualityIssueSeverity.WARNING,
                    message = "Unbalanced parentheses detected in displayed text ($openParen open vs $closeParen closed)."
                )
            )
        }

        // STAGE B: Academic Review & Scientific Accuracy Check
        val specialTerms = ScientificGlossary.findTermsInText(cleaned)
        if (uncertaintyMarkerRegex.containsMatchIn(cleaned)) {
            scientificNotes.add("Source ambiguity or scientific review flag detected in content; verify against primary curriculum reference.")
            issues.add(
                LanguageQualityIssue(
                    category = QualityIssueCategory.SCIENTIFIC_REVIEW,
                    severity = QualityIssueSeverity.WARNING,
                    message = "Content contains a scientific uncertainty marker and was flagged for review."
                )
            )
        }

        // STAGE C: Language Consistency Check
        if (detected == DetectedContentLanguage.MIXED && specialTerms.isEmpty()) {
            // Mixed content with English terms outside our glossary is still valid — note for transparency
            issues.add(
                LanguageQualityIssue(
                    category = QualityIssueCategory.LANGUAGE_CONSISTENCY,
                    severity = QualityIssueSeverity.INFO,
                    message = "Mixed Arabic/English text detected; original English terms preserved in display and segmented by language for TTS."
                )
            )
        }

        // STAGE D: Final Review & Speech Text Preparation (strict separation display vs speech)
        // Strip fenced code blocks from the original input BEFORE EducationalTextFormatter removes
        // fence markers so source code lines never leak into spoken Sherpa-ONNX narration.
        val codeFreeForSpeech = normalizeDisplayPunctuation(
            EducationalTextFormatter.sanitizeStudentText(fencedCodeBlockRegex.replace(rawText, " ")),
            detected
        )
        val speechSource = if (!aiPreparedArabicSpeech.isNullOrBlank() && detected == DetectedContentLanguage.ARABIC) {
            // Preserve AI's accurate contextual Arabic vocalization when pure Arabic passed AI review
            aiPreparedArabicSpeech
        } else {
            codeFreeForSpeech
        }
        val speechPlan = SpeechTextPreparationEngine.prepareForSpeech(
            displayText = speechSource,
            preferredLanguage = preferredLanguage,
            hasEnglishTtsAvailable = hasEnglishTtsAvailable,
            maxChunkChars = maxChunkChars
        )

        if (speechPlan.preparedSpeechText.isBlank()) {
            issues.add(
                LanguageQualityIssue(
                    category = QualityIssueCategory.READ_ALOUD_FLOW,
                    severity = QualityIssueSeverity.BLOCKING,
                    message = "Prepared speech text is empty after normalization."
                )
            )
        }

        if (!aiErrorNote.isNullOrBlank()) {
            issues.add(
                LanguageQualityIssue(
                    category = QualityIssueCategory.ACADEMIC_TERMINOLOGY,
                    severity = QualityIssueSeverity.INFO,
                    message = aiErrorNote
                )
            )
        }

        val hasBlocking = issues.any { it.severity == QualityIssueSeverity.BLOCKING }
        val status = when {
            hasBlocking -> LanguageQualityStatus.NEEDS_REVIEW
            aiAttempted && aiSucceeded -> LanguageQualityStatus.PASSED_AI_AND_RULES
            aiAttempted && !aiSucceeded -> LanguageQualityStatus.FAILED_AI_UNAVAILABLE
            else -> LanguageQualityStatus.PASSED_LOCAL_RULES_ONLY
        }

        return AcademicQualityResult(
            displayedText = cleaned,
            detectedLanguage = detected,
            preparedSpeechText = speechPlan.preparedSpeechText,
            speechSegments = speechPlan.segments,
            specialTerms = specialTerms.ifEmpty { speechPlan.specialTerms },
            qualityStatus = status,
            qualityIssues = issues,
            scientificReviewNotes = scientificNotes.distinct(),
            wasModifiedByQc = cleaned.trim() != originalInputForDiff.trim(),
            fromCache = false
        )
    }

    private fun normalizeDisplayPunctuation(text: String, detected: DetectedContentLanguage): String {
        var out = text.replace(Regex("""[ \t]{2,}"""), " ")
        if (detected == DetectedContentLanguage.ARABIC || detected == DetectedContentLanguage.MIXED) {
            // Convert ASCII comma/question/semicolon adjacent to Arabic letters (either before or after, e.g. after digits/parens)
            out = Regex("""([\u0621-\u064A\u064B-\u065F0-9)])\s*,\s*(?=[\u0621-\u064A])""").replace(out, "$1، ")
            out = Regex("""([\u0621-\u064A\u064B-\u065F])\s*,\s*""").replace(out, "$1، ")
            out = Regex("""([\u0621-\u064A\u064B-\u065F0-9)])\s*\?""").replace(out, "$1؟")
            out = Regex("""([\u0621-\u064A\u064B-\u065F0-9)])\s*;\s*(?=[\u0621-\u064A])""").replace(out, "$1؛ ")
            out = Regex("""([\u0621-\u064A\u064B-\u065F])\s*;\s*""").replace(out, "$1؛ ")
            // Fix space before Arabic punctuation
            out = out.replace(Regex("""\s+([،؛؟.!])"""), "$1")
            // Ensure space after Arabic comma/semicolon when followed by a letter
            out = Regex("""([،؛])(?=[\u0621-\u064AA-Za-z])""").replace(out, "$1 ")
        } else {
            out = out.replace(Regex("""\s+([,.;:?!])"""), "$1")
            out = Regex("""([,;:])(?=[A-Za-z])""").replace(out, "$1 ")
        }
        return out.lines().joinToString("\n") { it.trimEnd() }.trim()
    }

    /**
     * Builds the independent 4-stage AI Language Quality Control prompt (Stages A–D).
     */
    fun buildContextualQualityControlPrompt(
        candidateText: String,
        detectedLanguage: DetectedContentLanguage,
        preferredLanguage: AppLanguage,
        sourceContextHint: String = ""
    ): String {
        val glossaryHint = ScientificGlossary.buildPromptGlossaryHint(candidateText)
        val sourceBlock = if (sourceContextHint.isNotBlank()) {
            "SOURCE GROUNDING SNIPPET (NEVER alter scientific facts from this):\n${sourceContextHint.take(900)}\n"
        } else ""

        return """
            You are an independent Academic Language Quality Control Editor for ScholarAI.
            Review and refine the candidate educational text below across 4 stages BEFORE display or neural TTS playback:
            - Stage A (Grammar Check): Fix grammar, morphology, spelling, hamzas, taa marbuta, gender/number agreement, verb-subject agreement, punctuation, and awkward phrasing.
            - Stage B (Academic Review): Preserve scientific accuracy as Priority #1 and original meaning as Priority #2. NEVER invent facts or alter scientific meaning. Flag any ambiguity or contradiction in `scientificNotes`.
            - Stage C (Language Consistency): Detected language is ${detectedLanguage.code} (app preference: ${preferredLanguage.name}). Keep Arabic in fluent Modern Standard Arabic, English in clear academic English, and in Mixed text preserve original English scientific/medical terms accurately without mistranslation or forced phonetic distortion.
            - Stage D (Final Read-Aloud Review): Ensure clean, natural read-aloud flow. For pure Arabic text, you may also provide `preparedSpeechHint` with clean, accurate selective Arabic diacritics (التشكيل الصحيح المنضبط) ready for Arabic neural TTS (leave empty for English or Mixed text).

            $glossaryHint
            $sourceBlock
            CANDIDATE EDUCATIONAL TEXT:
            $candidateText

            RETURN ONLY VALID RAW JSON (no markdown fences):
            {
              "reviewedDisplayText": "clean grammatically accurate display text preserving all original scientific terms",
              "preparedSpeechHint": "optional accurately vocalized Arabic speech text for pure Arabic only, or empty string",
              "issues": [
                {
                  "category": "GRAMMAR|SPELLING_PUNCTUATION|ACADEMIC_TERMINOLOGY|LANGUAGE_CONSISTENCY|READ_ALOUD_FLOW|SCIENTIFIC_REVIEW",
                  "severity": "INFO|WARNING|BLOCKING",
                  "message": "brief description of fix or issue",
                  "suggestion": ""
                }
              ],
              "scientificNotes": ["optional note if source ambiguity/contradiction needs review"]
            }
        """.trimIndent()
    }

    private data class ParsedAiQcResponse(
        val reviewedDisplayText: String,
        val preparedSpeechHint: String,
        val issues: List<LanguageQualityIssue>,
        val scientificNotes: List<String>
    )

    private fun parseAiQcJson(raw: String): ParsedAiQcResponse? {
        val trimmed = raw.trim()
        val start = trimmed.indexOf('{')
        val end = trimmed.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val jsonSlice = trimmed.substring(start, end + 1)

        // Primary Android runtime path via org.json.JSONObject
        val orgJsonParsed = runCatching {
            val obj = JSONObject(jsonSlice)
            val display = obj.optString("reviewedDisplayText").trim()
            if (display.isBlank()) return@runCatching null
            val speechHint = obj.optString("preparedSpeechHint").trim()
            val issuesArr = obj.optJSONArray("issues") ?: JSONArray()
            val issues = (0 until issuesArr.length()).mapNotNull { i ->
                issuesArr.optJSONObject(i)?.let { LanguageQualityIssue.fromJson(it) }
            }
            val notesArr = obj.optJSONArray("scientificNotes") ?: JSONArray()
            val notes = (0 until notesArr.length()).mapNotNull { i ->
                notesArr.optString(i).trim().takeIf { it.isNotEmpty() }
            }
            ParsedAiQcResponse(display, speechHint, issues, notes)
        }.getOrNull()
        if (orgJsonParsed != null) return orgJsonParsed

        // Pure-Kotlin resilient JSON extractor fallback (also supports plain JVM unit tests where android.jar stubs org.json)
        val display = extractJsonStringField(jsonSlice, "reviewedDisplayText")?.trim().orEmpty()
        if (display.isBlank()) return null
        val speechHint = extractJsonStringField(jsonSlice, "preparedSpeechHint")?.trim().orEmpty()
        val issues = extractIssuesFallback(jsonSlice)
        val notes = extractStringArrayFallback(jsonSlice, "scientificNotes")
        return ParsedAiQcResponse(display, speechHint, issues, notes)
    }

    private fun extractJsonStringField(json: String, key: String): String? {
        val pattern = Regex(""""${Regex.escape(key)}"\s*:\s*"((?:\\.|[^"\\])*)"""")
        val rawVal = pattern.find(json)?.groupValues?.getOrNull(1) ?: return null
        return unescapeJsonString(rawVal)
    }

    private fun extractStringArrayFallback(json: String, key: String): List<String> {
        val arrayMatch = Regex(""""${Regex.escape(key)}"\s*:\s*\[([\s\S]*?)\]""").find(json) ?: return emptyList()
        return Regex(""""((?:\\.|[^"\\])*)"""").findAll(arrayMatch.groupValues[1])
            .map { unescapeJsonString(it.groupValues[1]).trim() }
            .filter { it.isNotEmpty() }
            .toList()
    }

    private fun extractIssuesFallback(json: String): List<LanguageQualityIssue> {
        val arrayMatch = Regex(""""issues"\s*:\s*\[([\s\S]*?)\]""").find(json) ?: return emptyList()
        return Regex("""\{([\s\S]*?)\}""").findAll(arrayMatch.groupValues[1]).mapNotNull { objMatch ->
            val body = "{${objMatch.groupValues[1]}}"
            val msg = extractJsonStringField(body, "message")?.trim().orEmpty()
            if (msg.isBlank()) return@mapNotNull null
            LanguageQualityIssue(
                category = QualityIssueCategory.fromCode(extractJsonStringField(body, "category")),
                severity = QualityIssueSeverity.fromCode(extractJsonStringField(body, "severity")),
                message = msg,
                suggestion = extractJsonStringField(body, "suggestion")?.trim().orEmpty()
            )
        }.toList()
    }

    private fun unescapeJsonString(s: String): String =
        s.replace("\\n", "\n")
            .replace("\\r", "\r")
            .replace("\\t", "\t")
            .replace("\\\"", "\"")
            .replace("\\\\", "\\")

    private fun buildCacheKey(
        modeTag: String,
        rawText: String,
        preferredLanguage: AppLanguage,
        hasEnglishTtsAvailable: Boolean
    ): String {
        val key = "$modeTag|${preferredLanguage.name}|$hasEnglishTtsAvailable|$rawText"
        return runCatching {
            MessageDigest.getInstance("SHA-256")
                .digest(key.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
        }.getOrElse { key.hashCode().toString() }
    }
}
