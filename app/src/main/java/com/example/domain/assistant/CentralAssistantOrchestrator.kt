package com.example.domain.assistant

import com.example.core.AppLanguage
import com.example.domain.core.AnswerSourceProvenance
import com.example.domain.core.AssistantIntentKind
import com.example.domain.core.KnowledgeQueryScope
import com.example.domain.intelligence.QueryWorkflowIntent
import com.example.domain.intelligence.WorkflowIntentClassifier
import com.example.domain.rag.QueryIntent
import com.example.domain.rag.QueryUnderstandingEngine
import com.example.domain.rag.UnifiedKnowledgeSearchResult

/**
 * Contextual smart actions surfaced INSIDE a Central Assistant response.
 * Keeps Whiteboard, 3D Explanation, Autonomous Tutor, and Interactive Exam intact
 * without competing top-level tabs.
 */
enum class AssistantSmartActionKind(
    val labelAr: String,
    val labelEn: String
) {
    OPEN_WHITEBOARD("اشرح على السبورة", "Open Whiteboard"),
    OPEN_3D_SCENE("عرض ثلاثي الأبعاد", "View 3D Scene"),
    OPEN_AUTONOMOUS_TUTOR("ابدأ درساً تفاعلياً", "Start Interactive Lesson"),
    START_INTERACTIVE_EXAM("امتحان تفاعلي", "Interactive Exam"),
    OPEN_SOURCE_PAGE("افتح صفحة المصدر", "Open Source Page"),
    SAVE_AS_FLASHCARD("حفظ كبطاقة مراجعة", "Save as Flashcard");

    fun label(isArabic: Boolean): String = if (isArabic) labelAr else labelEn
}

data class CentralAssistantRequest(
    val query: String,
    val scope: KnowledgeQueryScope,
    val subjectTitle: String = "",
    val language: AppLanguage = AppLanguage.AR,
    val allowGeneralKnowledge: Boolean = true,
    val selectedText: String = "",
    val selectedPageNumber: Int? = null
)

data class EvidenceSufficiencyAssessment(
    val isSufficient: Boolean,
    val strongHitCount: Int,
    val averageScore: Double,
    val hasMixedSubjects: Boolean,
    val hasConflictSignal: Boolean = false,
    val missingReasonAr: String = "",
    val missingReasonEn: String = ""
) {
    fun missingReason(isArabic: Boolean): String = if (isArabic) missingReasonAr else missingReasonEn
}

data class CentralAssistantSourceCitation(
    val subjectId: String,
    val subjectTitle: String,
    val fileId: String,
    val fileName: String,
    val pageNumber: Int,
    val sectionTitle: String,
    val versionFingerprint: String,
    val snippet: String
) {
    val label: String
        get() = buildString {
            if (subjectTitle.isNotBlank()) append(subjectTitle).append(" • ")
            append(fileName).append(" (p.").append(pageNumber).append(")")
            if (sectionTitle.isNotBlank()) append(" — ").append(sectionTitle)
        }
}

data class StructuredComparisonTable(
    val title: String,
    val headers: List<String>,
    val rows: List<List<String>>,
    val summary: String = ""
)

data class StructuredEquationItem(
    val title: String,
    val formula: String,
    val symbolsExplanation: String,
    val units: String = "",
    val sourcePage: Int? = null,
    val sourceFileName: String = ""
)

data class StructuredQaItem(
    val question: String,
    val answer: String,
    val sourcePage: Int? = null,
    val sourceFileName: String = ""
)

data class CentralAssistantResponse(
    val id: String,
    val query: String,
    val intent: AssistantIntentKind,
    val provenance: AnswerSourceProvenance,
    val sufficiency: EvidenceSufficiencyAssessment,
    val title: String,
    val bodyMarkdown: String,
    val comparisonTable: StructuredComparisonTable? = null,
    val equations: List<StructuredEquationItem> = emptyList(),
    val qaItems: List<StructuredQaItem> = emptyList(),
    val citations: List<CentralAssistantSourceCitation> = emptyList(),
    val conflictNote: String = "",
    val smartActions: List<AssistantSmartActionKind> = emptyList(),
    val requestedExamQuestionCount: Int? = null,
    val generatedAtMillis: Long = System.currentTimeMillis()
)

/**
 * Single orchestration & routing layer for ScholarAI's Central Assistant.
 * Reuses [QueryUnderstandingEngine] and [WorkflowIntentClassifier] instead of duplicating NLP logic.
 */
object CentralAssistantOrchestrator {

    private val examCountRegex = Regex("""(\d{1,3})\s*(?:سؤال|سؤالا|سؤالاً|أسئلة|اسئلة|اسئله|questions?|qs?|items?)""", RegexOption.IGNORE_CASE)
    private val examKeywords = listOf(
        "امتحان", "اختبار", "كويز", "أسئلة اختيار", "اسئلة اختيار", "امتحني", "اختبرني",
        "exam", "quiz", "test me", "mock exam", "practice test", "mcq"
    )
    private val summaryKeywords = listOf(
        "لخص", "ملخص", "تلخيص", "أهم النقاط", "اهم النقاط", "باختصار",
        "summarize", "summary", "key points", "tl;dr", "overview", "recap"
    )
    private val equationKeywords = listOf(
        "معادلة", "معادلات", "قانون", "قوانين", "صيغة", "رموز", "وحدات", "اشتقاق",
        "equation", "equations", "formula", "formulas", "symbols", "units", "derive"
    )
    private val compareKeywords = listOf(
        "قارن", "مقارنة", "الفرق بين", "فرق بين", "أوجه الشبه", "جدول مقارنة",
        "compare", "comparison", "difference between", "differences between", " vs ", "versus", "contrast"
    )
    private val qaKeywords = listOf(
        "أسئلة وأجوبة", "اسئلة واجوبة", "سؤال وجواب", "بطاقات", "مراجعة سريعة",
        "q&a", "qa", "flashcard", "flashcards", "questions and answers"
    )
    private val fileAnalysisKeywords = listOf(
        "حلل الملف", "تحليل الملف", "فحص الملف", "محتوى الملف", "تغطية الملف", "ماذا في الملف",
        "analyze file", "file analysis", "document coverage", "inspect document", "what is in this file"
    )

    private const val STRONG_HIT_SCORE_THRESHOLD = 1.25
    private const val SUFFICIENT_AVG_SCORE_THRESHOLD = 1.05

    fun classifyIntent(query: String, hasSelectedText: Boolean = false): AssistantIntentKind {
        val clean = query.trim().lowercase()
        if (clean.isEmpty()) return AssistantIntentKind.FREE_FORM

        // 1. High-precision intent signals first
        if (examKeywords.any { clean.contains(it) }) return AssistantIntentKind.EXAM
        if (compareKeywords.any { clean.contains(it) }) return AssistantIntentKind.COMPARE
        if (equationKeywords.any { clean.contains(it) }) return AssistantIntentKind.EQUATIONS
        if (summaryKeywords.any { clean.contains(it) }) return AssistantIntentKind.SUMMARIZE
        if (qaKeywords.any { clean.contains(it) }) return AssistantIntentKind.QA
        if (fileAnalysisKeywords.any { clean.contains(it) }) return AssistantIntentKind.FILE_ANALYSIS

        // 2. Delegate to existing QueryUnderstandingEngine & WorkflowIntentClassifier
        val analyzed = QueryUnderstandingEngine.analyze(query)
        if (analyzed.intent == QueryIntent.COMPARISON) return AssistantIntentKind.COMPARE
        if (analyzed.intent == QueryIntent.PAGE_SPECIFIC || hasSelectedText) return AssistantIntentKind.EXPLAIN
        if (analyzed.intent == QueryIntent.DEFINITION || analyzed.intent == QueryIntent.WHY_HOW || analyzed.intent == QueryIntent.MULTI_STEP) {
            return AssistantIntentKind.EXPLAIN
        }

        return when (val wf = WorkflowIntentClassifier.classify(query)) {
            is QueryWorkflowIntent.PageRequest -> AssistantIntentKind.EXPLAIN
            is QueryWorkflowIntent.TopicRequest -> if (wf.isDeepRequest) AssistantIntentKind.EXPLAIN else AssistantIntentKind.FREE_FORM
        }
    }

    /**
     * Extracts explicit requested exam size (e.g., "امتحان من 100 سؤال" -> 100), clamped safely to 1..150.
     */
    fun extractRequestedExamQuestionCount(query: String): Int? {
        val match = examCountRegex.find(query) ?: return null
        val n = match.groupValues.getOrNull(1)?.toIntOrNull() ?: return null
        return n.coerceIn(1, 150)
    }

    /**
     * Evaluates whether retrieved chunks from [UnifiedKnowledgeSearchEngine] give sufficient
     * grounded evidence before calling the model (never fabricating citations when missing).
     */
    fun evaluateEvidenceSufficiency(
        searchResult: UnifiedKnowledgeSearchResult,
        minStrongHits: Int = 1
    ): EvidenceSufficiencyAssessment {
        if (searchResult.isEmpty) {
            return EvidenceSufficiencyAssessment(
                isSufficient = false,
                strongHitCount = 0,
                averageScore = 0.0,
                hasMixedSubjects = false,
                missingReasonAr = "لم يتم العثور على مقاطع مطابقة في الملفات المفهرسة ضمن هذا النطاق.",
                missingReasonEn = "No matching excerpts were found in indexed files within this scope."
            )
        }
        val strongHits = searchResult.items.filter { it.score >= STRONG_HIT_SCORE_THRESHOLD }
        val avgScore = searchResult.items.map { it.score }.average()
        val sufficient = strongHits.size >= minStrongHits && avgScore >= SUFFICIENT_AVG_SCORE_THRESHOLD
        return EvidenceSufficiencyAssessment(
            isSufficient = sufficient,
            strongHitCount = strongHits.size,
            averageScore = avgScore,
            hasMixedSubjects = searchResult.hasMixedSubjects,
            missingReasonAr = if (sufficient) "" else "الأدلة المسترجعة من الملفات غير كافية أو منخفضة الصلة.",
            missingReasonEn = if (sufficient) "" else "Retrieved excerpts are sparse or have low relevance."
        )
    }

    /**
     * Enforces ScholarAI's strict source provenance policy:
     * never attributes general model knowledge to user study files, and never hides detected conflicts.
     */
    fun resolveProvenance(
        sufficiency: EvidenceSufficiencyAssessment,
        usedGeneralKnowledge: Boolean,
        hasConflict: Boolean = false
    ): AnswerSourceProvenance = when {
        hasConflict -> AnswerSourceProvenance.CONFLICT_DETECTED
        sufficiency.isSufficient && usedGeneralKnowledge -> AnswerSourceProvenance.MIXED_CONTENT
        sufficiency.isSufficient -> AnswerSourceProvenance.DOCUMENT_GROUNDED
        else -> AnswerSourceProvenance.GENERAL_MODEL_KNOWLEDGE
    }

    /**
     * Lightweight deterministic heuristic flagging explicit polarity/numeric contradictions
     * between grounded document text and generated response text.
     */
    fun detectPotentialConflict(
        documentSnippets: List<String>,
        generatedAnswer: String
    ): Boolean {
        val answerLower = generatedAnswer.lowercase()
        val explicitConflictMarkers = listOf(
            "تعارض", "يتعارض", "يختلف عن الملف", "غير صحيح في الملف", "على عكس ما ورد",
            "conflict", "contradicts", "discrepancy", "differs from the file", "contrary to the document"
        )
        if (explicitConflictMarkers.any { answerLower.contains(it) }) return true

        val docCombined = documentSnippets.joinToString(" ").lowercase()
        if (docCombined.isBlank() || answerLower.isBlank()) return false

        val negPairs = listOf(
            ("always" to "never"),
            ("increases" to "decreases"),
            ("يزيد" to "يقلل"),
            ("مطلوب" to "غير مطلوب"),
            ("صحيح" to "خطأ")
        )
        return negPairs.any { (a, b) ->
            (docCombined.contains(a) && answerLower.contains(b)) ||
                (docCombined.contains(b) && answerLower.contains(a))
        }
    }

    fun buildCitations(searchResult: UnifiedKnowledgeSearchResult, maxCitations: Int = 8): List<CentralAssistantSourceCitation> =
        searchResult.items
            .take(maxCitations)
            .map { item ->
                CentralAssistantSourceCitation(
                    subjectId = item.subjectId,
                    subjectTitle = item.subjectTitle,
                    fileId = item.fileId,
                    fileName = item.fileName,
                    pageNumber = item.pageNumber,
                    sectionTitle = item.sectionTitle,
                    versionFingerprint = item.versionFingerprint,
                    snippet = item.snippet
                )
            }

    /**
     * Picks contextual smart actions (Whiteboard / 3D / Autonomous Tutor / Exam / Source Jump)
     * so advanced engines remain seamlessly reachable inside the Central Assistant output.
     */
    fun suggestSmartActions(
        intent: AssistantIntentKind,
        hasDocumentCitations: Boolean
    ): List<AssistantSmartActionKind> = buildList {
        if (hasDocumentCitations) add(AssistantSmartActionKind.OPEN_SOURCE_PAGE)
        when (intent) {
            AssistantIntentKind.EXPLAIN, AssistantIntentKind.EQUATIONS -> {
                add(AssistantSmartActionKind.OPEN_WHITEBOARD)
                add(AssistantSmartActionKind.OPEN_3D_SCENE)
                add(AssistantSmartActionKind.OPEN_AUTONOMOUS_TUTOR)
            }
            AssistantIntentKind.COMPARE, AssistantIntentKind.SUMMARIZE -> {
                add(AssistantSmartActionKind.START_INTERACTIVE_EXAM)
                add(AssistantSmartActionKind.OPEN_WHITEBOARD)
            }
            AssistantIntentKind.QA -> {
                add(AssistantSmartActionKind.SAVE_AS_FLASHCARD)
                add(AssistantSmartActionKind.START_INTERACTIVE_EXAM)
            }
            AssistantIntentKind.EXAM -> {
                add(AssistantSmartActionKind.START_INTERACTIVE_EXAM)
            }
            AssistantIntentKind.FILE_ANALYSIS, AssistantIntentKind.FREE_FORM -> {
                add(AssistantSmartActionKind.OPEN_AUTONOMOUS_TUTOR)
                add(AssistantSmartActionKind.START_INTERACTIVE_EXAM)
            }
        }
    }.distinct()

    /**
     * Builds the strict grounding prompt sent to the existing AI gateway (`StudyAiService`).
     */
    fun buildGroundedPrompt(
        request: CentralAssistantRequest,
        intent: AssistantIntentKind,
        sufficiency: EvidenceSufficiencyAssessment,
        searchResult: UnifiedKnowledgeSearchResult
    ): String = buildString {
        val isAr = request.language == AppLanguage.AR
        appendLine(
            if (isAr) {
                "أنت المساعد الأكاديمي المركزي في ScholarAI. التزم بالدقة العلمية الصارمة."
            } else {
                "You are ScholarAI's Central Academic Assistant. Enforce strict scientific grounding."
            }
        )
        appendLine("INTENT: ${intent.storageKey}")
        appendLine("SUBJECT: ${request.subjectTitle.ifBlank { "Global" }}")
        appendLine("ALLOW_GENERAL_KNOWLEDGE: ${request.allowGeneralKnowledge}")
        appendLine("EVIDENCE_SUFFICIENT: ${sufficiency.isSufficient}")
        appendLine("RULES:")
        appendLine("1. Never fabricate page numbers, quotes, or file references.")
        appendLine("2. Clearly separate document-grounded facts from general model knowledge.")
        appendLine("3. If document evidence conflicts with established general knowledge, explicitly state the conflict — never blend silently.")
        appendLine("4. Preserve exact mathematical formulas, units, and Arabic/English terminology.")
        if (intent == AssistantIntentKind.COMPARE) {
            appendLine("5. Format output as a clean Markdown comparison table with clear criteria rows and a concise summary.")
        } else if (intent == AssistantIntentKind.EQUATIONS) {
            appendLine("5. List each equation cleanly, defining every symbol, unit, and its source page if available.")
        } else if (intent == AssistantIntentKind.SUMMARIZE) {
            appendLine("5. Present structured headings and concise bullet points without losing important caveats.")
        }
        if (request.selectedText.isNotBlank()) {
            appendLine("\nSELECTED_EXCERPT (Page ${request.selectedPageNumber ?: "?"}):")
            appendLine(request.selectedText.take(1600))
        }
        if (searchResult.items.isNotEmpty()) {
            appendLine("\nRETRIEVED_SOURCE_EXCERPTS:")
            searchResult.items.take(8).forEachIndexed { idx, hit ->
                appendLine("[S${idx + 1}] ${hit.citationLabel}")
                appendLine(hit.snippet)
                appendLine()
            }
        }
        appendLine("\nUSER_REQUEST:")
        appendLine(request.query.trim())
    }

    /**
     * Parses a real Markdown comparison table (`| col1 | col2 |` + separator row + data rows)
     * into a [StructuredComparisonTable] so comparison requests render actual structured tables.
     */
    fun parseComparisonTableFromMarkdown(
        markdown: String,
        fallbackTitle: String
    ): StructuredComparisonTable? {
        val lines = markdown.lines().map { it.trim() }
        val tableStart = lines.indexOfFirst { line ->
            line.startsWith("|") && line.endsWith("|") && line.count { it == '|' } >= 3
        }
        if (tableStart < 0 || tableStart + 2 >= lines.size) return null
        val sepLine = lines[tableStart + 1]
        if (!sepLine.contains("---")) return null

        fun splitRow(raw: String): List<String> =
            raw.trim().removePrefix("|").removeSuffix("|").split("|").map { it.trim() }

        val headers = splitRow(lines[tableStart]).filter { it.isNotBlank() }
        if (headers.size < 2) return null

        val rows = mutableListOf<List<String>>()
        var i = tableStart + 2
        while (i < lines.size) {
            val l = lines[i]
            if (!l.startsWith("|") || !l.endsWith("|")) break
            val cells = splitRow(l)
            if (cells.any { it.isNotBlank() }) {
                rows += headers.indices.map { col -> cells.getOrNull(col).orEmpty() }
            }
            i++
        }
        if (rows.isEmpty()) return null

        val afterTable = lines.drop(i).joinToString(" ").trim().take(280)
        return StructuredComparisonTable(
            title = fallbackTitle.ifBlank { "Comparison" },
            headers = headers,
            rows = rows,
            summary = afterTable
        )
    }

    /**
     * Extracts structured mathematical equations (block `$$...$$`, inline labeled formulas, or `LHS = RHS` lines)
     * when the user asks for equations/formulas/laws.
     */
    fun parseEquationsFromMarkdown(
        markdown: String,
        citations: List<CentralAssistantSourceCitation>
    ): List<StructuredEquationItem> {
        val primaryCite = citations.firstOrNull()
        val items = mutableListOf<StructuredEquationItem>()
        val blockRegex = Regex("""\$\$(.+?)\$\$""", RegexOption.DOT_MATCHES_ALL)
        blockRegex.findAll(markdown).forEachIndexed { idx, match ->
            val formula = match.groupValues[1].trim()
            if (formula.isNotBlank() && formula.length <= 240) {
                items += StructuredEquationItem(
                    title = "Equation ${idx + 1}",
                    formula = formula,
                    symbolsExplanation = "",
                    sourcePage = primaryCite?.pageNumber,
                    sourceFileName = primaryCite?.fileName.orEmpty()
                )
            }
        }
        if (items.isEmpty()) {
            val eqLineRegex = Regex("""^[-*\d.)\s]*([^=\n]{1,36}=\s*[^=\n]{2,120})$""")
            markdown.lines().forEach { rawLine ->
                if (items.size >= 8) return@forEach
                val cleaned = rawLine.trim().removeSurrounding("`")
                val m = eqLineRegex.matchEntire(cleaned) ?: return@forEach
                val candidate = m.groupValues[1].trim()
                if (candidate.any { it.isDigit() || it in "+-*/^√∑∫()" }) {
                    items += StructuredEquationItem(
                        title = "Equation ${items.size + 1}",
                        formula = candidate,
                        symbolsExplanation = "",
                        sourcePage = primaryCite?.pageNumber,
                        sourceFileName = primaryCite?.fileName.orEmpty()
                    )
                }
            }
        }
        return items.take(8)
    }

    /**
     * Extracts Q&A pairs from generated text for interactive expand/collapse and Save-as-Flashcard actions.
     */
    fun parseQaFromMarkdown(
        markdown: String,
        citations: List<CentralAssistantSourceCitation>
    ): List<StructuredQaItem> {
        val primaryCite = citations.firstOrNull()
        val pairs = mutableListOf<StructuredQaItem>()
        val lines = markdown.lines()
        var currentQ = ""
        val currentA = StringBuilder()

        fun flushPair() {
            if (currentQ.isNotBlank() && currentA.isNotBlank()) {
                pairs += StructuredQaItem(
                    question = currentQ.trim(),
                    answer = currentA.toString().trim(),
                    sourcePage = primaryCite?.pageNumber,
                    sourceFileName = primaryCite?.fileName.orEmpty()
                )
            }
            currentQ = ""
            currentA.clear()
        }

        val qPrefix = Regex("""^(?:\*{0,2})(?:س|سؤال|Q\d*|Question\s*\d*)[:.)\-]\s*(.+)$""", RegexOption.IGNORE_CASE)
        val aPrefix = Regex("""^(?:\*{0,2})(?:ج|إجابة|جواب|A\d*|Answer\s*\d*)[:.)\-]\s*(.+)$""", RegexOption.IGNORE_CASE)

        for (raw in lines) {
            val line = raw.trim().replace("**", "")
            val qm = qPrefix.matchEntire(line)
            val am = aPrefix.matchEntire(line)
            when {
                qm != null -> {
                    flushPair()
                    currentQ = qm.groupValues[1]
                }
                am != null && currentQ.isNotBlank() -> {
                    if (currentA.isNotEmpty()) currentA.append('\n')
                    currentA.append(am.groupValues[1])
                }
                currentQ.isNotBlank() && currentA.isNotEmpty() && line.isNotBlank() -> {
                    currentA.append(' ').append(line)
                }
            }
        }
        flushPair()
        return pairs.take(10)
    }

    /**
     * Assembles a complete [CentralAssistantResponse] from live retrieval + AI output,
     * applying strict provenance, conflict disclosure, structured extraction, and smart actions.
     */
    fun buildStructuredResponse(
        id: String,
        request: CentralAssistantRequest,
        intent: AssistantIntentKind,
        sufficiency: EvidenceSufficiencyAssessment,
        citations: List<CentralAssistantSourceCitation>,
        generatedMarkdown: String
    ): CentralAssistantResponse {
        val isAr = request.language == AppLanguage.AR
        val hasConflict = detectPotentialConflict(citations.map { it.snippet }, generatedMarkdown)
        val usedGeneral = !sufficiency.isSufficient ||
            generatedMarkdown.contains("معرفة عامة", ignoreCase = true) ||
            generatedMarkdown.contains("external knowledge", ignoreCase = true) ||
            generatedMarkdown.contains("general knowledge", ignoreCase = true)
        val provenance = resolveProvenance(
            sufficiency = sufficiency,
            usedGeneralKnowledge = usedGeneral,
            hasConflict = hasConflict
        )
        val table = if (intent == AssistantIntentKind.COMPARE || generatedMarkdown.contains("|---")) {
            parseComparisonTableFromMarkdown(
                markdown = generatedMarkdown,
                fallbackTitle = if (isAr) "جدول المقارنة" else "Comparison Table"
            )
        } else null
        val equations = if (intent == AssistantIntentKind.EQUATIONS) {
            parseEquationsFromMarkdown(generatedMarkdown, citations)
        } else emptyList()
        val qaItems = if (intent == AssistantIntentKind.QA) {
            parseQaFromMarkdown(generatedMarkdown, citations)
        } else emptyList()
        val requestedExamCount = if (intent == AssistantIntentKind.EXAM) {
            extractRequestedExamQuestionCount(request.query)
        } else null
        val conflictNote = if (hasConflict) {
            if (isAr) {
                "تم رصد اختلاف أو تعارض محتمل بين النص الوارد في الملفات والمعرفة العامة. يرجى مراجعة الاستشهادات أدناه."
            } else {
                "A potential discrepancy was detected between your source files and general knowledge. Please verify using the citations below."
            }
        } else ""

        val title = request.query.trim().take(72).ifBlank { intent.label(isAr) }
        return CentralAssistantResponse(
            id = id,
            query = request.query,
            intent = intent,
            provenance = provenance,
            sufficiency = sufficiency.copy(hasConflictSignal = hasConflict),
            title = title,
            bodyMarkdown = generatedMarkdown,
            comparisonTable = table,
            equations = equations,
            qaItems = qaItems,
            citations = citations,
            conflictNote = conflictNote,
            smartActions = suggestSmartActions(intent = intent, hasDocumentCitations = citations.isNotEmpty()),
            requestedExamQuestionCount = requestedExamCount
        )
    }
}
