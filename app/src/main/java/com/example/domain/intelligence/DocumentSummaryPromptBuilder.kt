package com.example.domain.intelligence

import com.example.core.AppLanguage
import com.example.data.local.DocumentBlockEntity
import com.example.data.local.KnowledgeMapEntity
import com.example.data.local.KnowledgeTopicEntity
import com.example.data.local.PdfPageEntity

/**
 * Pure-Kotlin structural analyzer, prompt builder, and deterministic quality validator
 * exclusively for ScholarAI's whole-document "Document Summary" ("ملخص الملف") feature.
 *
 * Scope boundary: Does NOT affect Deep Topic Explanations or single-topic summaries.
 */
data class DocumentTopicSignal(
    val title: String,
    val pageNumbers: List<Int>,
    val structuralScore: Int,
    val suggestedPriority: String,
    val reasons: List<String>
)

data class DocumentStructuralSignals(
    val totalPagesWithText: Int,
    val coveredPageRange: String,
    val rankedTopics: List<DocumentTopicSignal>,
    val pagesWithEquations: List<Int>,
    val pagesWithTables: List<Int>,
    val pagesWithFigures: List<Int>,
    val pagesWithDefinitions: List<Int>,
    val unmappedTextPages: List<Int>
) {
    fun formatForPrompt(language: AppLanguage): String {
        val sb = StringBuilder()
        sb.appendLine("STRUCTURAL EXAM-IMPORTANCE SIGNALS EXTRACTED ACROSS THE ENTIRE DOCUMENT:")
        sb.appendLine("- Pages with extracted text: $totalPagesWithText ($coveredPageRange)")
        if (pagesWithEquations.isNotEmpty()) {
            sb.appendLine("- Pages containing equations/formulas: ${pagesWithEquations.joinToString(", ")}")
        }
        if (pagesWithTables.isNotEmpty()) {
            sb.appendLine("- Pages containing tables/structured comparisons: ${pagesWithTables.joinToString(", ")}")
        }
        if (pagesWithFigures.isNotEmpty()) {
            sb.appendLine("- Pages containing figures/diagrams/charts: ${pagesWithFigures.joinToString(", ")}")
        }
        if (pagesWithDefinitions.isNotEmpty()) {
            sb.appendLine("- Pages containing explicit definitions/terminology: ${pagesWithDefinitions.joinToString(", ")}")
        }
        if (unmappedTextPages.isNotEmpty()) {
            sb.appendLine(
                "- Pages with text NOT covered by Knowledge Map topics (MUST still be analyzed directly from source text!): ${
                    unmappedTextPages.take(40).joinToString(", ")
                }"
            )
        }
        if (rankedTopics.isNotEmpty()) {
            sb.appendLine("- Structural Topic Ranking (use as guidance alongside full page text):")
            rankedTopics.take(25).forEach { signal ->
                val pagesLabel = if (signal.pageNumbers.isNotEmpty()) {
                    if (language == AppLanguage.AR) "صفحة ${signal.pageNumbers.joinToString(",")}"
                    else "pp. ${signal.pageNumbers.joinToString(",")}"
                } else {
                    ""
                }
                val reasonText = signal.reasons.joinToString("; ")
                sb.appendLine("  * ${signal.suggestedPriority} ${signal.title} [$pagesLabel] — $reasonText")
            }
        }
        return sb.toString().trim()
    }
}

data class DocumentSummaryQualityReport(
    val isAcceptable: Boolean,
    val score: Int,
    val issues: List<String>,
    val missingSections: List<String>,
    val detectedIntroFluff: Boolean,
    val priorityMarkerCount: Int,
    val citedPageCount: Int,
    val hasExamQuestionsWithAnswers: Boolean
)

object DocumentSummaryStructuralAnalyzer {

    fun analyze(
        pages: List<PdfPageEntity>,
        blocks: List<DocumentBlockEntity>,
        topics: List<KnowledgeTopicEntity>
    ): DocumentStructuralSignals {
        val textPages = (pages.filter { it.extractedText.trim().length >= 12 }.map { it.pageNumber } +
            blocks.filter { it.extractionStatus == BlockExtractionStatus.COMPLETED && it.content.isNotBlank() }
                .map { it.pageNumber })
            .filter { it > 0 }
            .distinct()
            .sorted()

        val completedBlocks = blocks.filter {
            it.extractionStatus == BlockExtractionStatus.COMPLETED && it.content.isNotBlank()
        }

        val eqPages = completedBlocks
            .filter { it.blockType == DocumentBlockType.EQUATION || looksLikeEquation(it.content) }
            .map { it.pageNumber }
            .distinct()
            .sorted()

        val tablePages = completedBlocks
            .filter { it.blockType == DocumentBlockType.TABLE || looksLikeTable(it.content) }
            .map { it.pageNumber }
            .distinct()
            .sorted()

        val figurePages = completedBlocks
            .filter {
                it.blockType == DocumentBlockType.FIGURE ||
                    it.blockType == DocumentBlockType.CAPTION
            }
            .map { it.pageNumber }
            .distinct()
            .sorted()

        val defPages = completedBlocks
            .filter { it.blockType == DocumentBlockType.DEFINITION || looksLikeDefinition(it.content) }
            .map { it.pageNumber }
            .distinct()
            .sorted()

        val mappedPages = mutableSetOf<Int>()
        val rawSignals = topics.map { topic ->
            val topicPages = DocumentStructureExtractor.parseJsonIntList(topic.pageNumbersJson)
                .filter { it > 0 }
                .distinct()
                .sorted()
            mappedPages.addAll(topicPages)

            val defsCount = DocumentStructureExtractor.parseJsonStringList(topic.definitionsJson).size
            val eqsCount = DocumentStructureExtractor.parseJsonStringList(topic.equationsJson).size
            val mechsCount = DocumentStructureExtractor.parseJsonStringList(topic.mechanismsJson).size
            val relCount = DocumentStructureExtractor.parseJsonStringList(topic.relatedTopicIdsJson).size
            val crossRefCount = DocumentStructureExtractor.parseJsonStringList(topic.crossReferencesJson).size

            val score = (topicPages.size * 3) +
                (defsCount * 2) +
                (eqsCount * 3) +
                (mechsCount * 3) +
                (relCount * 2) +
                crossRefCount +
                if (topic.level == 0) 2 else 0

            val reasons = buildList {
                if (topicPages.size >= 3) add("spans ${topicPages.size} pages")
                if (defsCount > 0) add("$defsCount key definition(s)")
                if (eqsCount > 0) add("$eqsCount formula(s)/law(s)")
                if (mechsCount > 0) add("$mechsCount mechanism(s)/process(es)")
                if (relCount + crossRefCount > 0) add("connected to ${relCount + crossRefCount} topic(s)")
                if (isEmpty()) add("core section in document")
            }
            Triple(topic, topicPages, score to reasons)
        }.sortedByDescending { it.third.first }

        val topScore = rawSignals.firstOrNull()?.third?.first?.coerceAtLeast(1) ?: 1
        val rankedTopics = rawSignals.mapIndexed { idx, (topic, topicPages, scorePair) ->
            val (score, reasons) = scorePair
            val ratio = score.toFloat() / topScore.toFloat()
            val priority = when {
                idx < 3 || ratio >= 0.72f -> "🔴"
                ratio >= 0.40f -> "🟡"
                else -> "🟢"
            }
            DocumentTopicSignal(
                title = topic.title,
                pageNumbers = topicPages,
                structuralScore = score,
                suggestedPriority = priority,
                reasons = reasons
            )
        }

        val unmappedPages = textPages.filter { it !in mappedPages }
        val rangeLabel = when {
            textPages.isEmpty() -> "none"
            textPages.size == 1 -> "p.${textPages.first()}"
            else -> "pp.${textPages.first()}–${textPages.last()}"
        }

        return DocumentStructuralSignals(
            totalPagesWithText = textPages.size,
            coveredPageRange = rangeLabel,
            rankedTopics = rankedTopics,
            pagesWithEquations = eqPages,
            pagesWithTables = tablePages,
            pagesWithFigures = figurePages,
            pagesWithDefinitions = defPages,
            unmappedTextPages = unmappedPages
        )
    }

    private fun looksLikeEquation(text: String): Boolean {
        return text.contains(" = ") && (
            text.contains("Δ") || text.contains("∑") || text.contains("∫") ||
                text.contains("^") || text.contains("/") || text.contains("×")
            )
    }

    private fun looksLikeTable(text: String): Boolean {
        return text.count { it == '|' } >= 4 || text.contains("vs.", ignoreCase = true) || text.contains("مقارنة")
    }

    private fun looksLikeDefinition(text: String): Boolean {
        val lower = text.lowercase()
        return lower.contains("defined as") ||
            lower.contains("is a process") ||
            lower.contains("refers to") ||
            text.contains("يُعرّف") ||
            text.contains("تعريف") ||
            text.contains("هو عملية")
    }
}

object DocumentSummaryPromptBuilder {

    const val SUMMARY_LOGIC_VERSION = "exam_summary_v2"

    fun buildWindowDistillationPrompt(
        documentName: String,
        windowIndex: Int,
        totalWindows: Int,
        pageRangeLabel: String,
        windowContent: String,
        language: AppLanguage,
        languageStandardsBlock: String
    ): String {
        val citationFmt = citationFormat(documentName, language)
        return """
            You are a University Professor preparing an EXAM-READY study sheet while dissecting Part ${windowIndex + 1} of $totalWindows ($pageRangeLabel) of "$documentName".
            $languageStandardsBlock

            STRICT EXTRACTION MANDATE (ZERO GENERIC INTRODUCTIONS!):
            Do NOT write a general description of what these pages are about ("هذه الصفحات تتحدث عن..." / "This section introduces...").
            Extract ONLY concrete, testable, exam-ready scientific study assets from $pageRangeLabel so they merge cleanly into the final 8-section Exam Study Summary:

            1. **TOPICS & STRUCTURAL IMPORTANCE**: List the specific topics/subtopics covered in $pageRangeLabel with exact page numbers and mark priority (`🔴` high-yield core / `🟡` important supporting / `🟢` supplementary).
            2. **CORE CONCEPTS TO UNDERSTAND**: Extract the real scientific ideas and brief causal explanations (WHY/HOW) preserving essential accuracy — cite $citationFmt.
            3. **MEMORIZATION FACTS**: Extract exact definitions & technical terms (keep English scientific terms in parentheses), classifications/types, functions, properties, exact numbers/values/thresholds/units, and ordered stages — tag each with `🔴`/`🟡`/`🟢` and $citationFmt.
            4. **COMPARISONS & CONFUSABLE PAIRS**: Extract any contrasting concepts, similar structures, or table rows that students confuse in exams — cite $citationFmt.
            5. **MECHANISMS, PATHWAYS, STEPS & EQUATIONS**: Preserve ordered steps (Step 1 → Step 2 → ...) and exact equations/laws with variable meanings — cite $citationFmt.
            6. **EXAM SIGNALS IN THIS WINDOW**: Flag repeated ideas, headings, tables, diagrams, exceptions, or subtle distinctions likely to be tested — cite $citationFmt.
            7. **GROUNDED CANDIDATE EXAM QUESTIONS (2–4 from this window)**: Write 2–4 concrete exam questions strictly answerable from $pageRangeLabel (mix of MCQ, True/False, Define, Compare, Explain, List/Short Answer) WITH exact correct/model answer AND supporting $citationFmt.

            HARD RULES:
            - 100% grounded in the source pages below — NEVER invent facts, numbers, or page numbers.
            - Preserve details from EVERY page in this window (including tables, diagrams, footnotes, and equations), not just the first page.

            SOURCE PAGES ($pageRangeLabel):
            $windowContent
        """.trimIndent()
    }

    fun buildMasterExamSummaryPrompt(
        documentName: String,
        totalPages: Int,
        structuralSignals: DocumentStructuralSignals,
        knowledgeMapBlueprint: String,
        documentSourceMaterial: String,
        language: AppLanguage,
        languageStandardsBlock: String,
        regenerationReason: String = ""
    ): String {
        val citationFmt = citationFormat(documentName, language)
        val regenDirective = if (regenerationReason.isNotBlank()) {
            "\nUSER SPECIFIC REFINEMENT REQUEST (PRIORITIZE THIS): $regenerationReason\n"
        } else {
            ""
        }

        val structureSpec = if (language == AppLanguage.AR) {
            """
            البنية الإلزامية للملخص (التزم بجميع الأقسام الثمانية التالية بالعناوين الدقيقة نفسها، مع تكييف المحتوى لطبيعة المادة وحذف الفرعيات غير الموجودة فعلياً فقط دون اختلاق):

            ## أولاً: خريطة المواضيع المهمة
            - اعرض جميع المواضيع الأساسية والفرعية في كامل الملف مرتبة تنازلياً حسب أهميتها الدراسية والامتحانية.
            - أمام كل موضوع ضع رمز الأولوية (`🔴` عالي الأهمية / `🟡` متوسط الأهمية / `🟢` داعم) + أرقام الصفحات المرتبطة بصيغة $citationFmt + سطر واحد يوضح لماذا هذا الموضوع محوري في المادة.

            ## ثانياً: أهم الأفكار التي يجب فهمها
            - استخرج الأفكار والمفاهيم الجوهرية التي تحتاج إلى فهم عميق (وليس مجرد سرد عناوين).
            - اشرح كل فكرة باختصار علمي دقيق يحفظ المعنى الكامل (السبب والنتيجة والعلاقة العلمية) مع رمز الأولوية (`🔴`/`🟡`/`🟢`) والمصطلح الإنجليزي بين قوسين ومرجع الصفحة $citationFmt.

            ## ثالثاً: معلومات مهمة للحفظ
            - استخرج المعلومات القابلة للحفظ المباشر والمراجعة السريعة مرتبة بوضوح:
              - **التعريفات والمصطلحات العلمية** (مع المصطلح الإنجليزي الدقيق بين قوسين).
              - **التصنيفات والأنواع والأسماء**.
              - **الوظائف والخصائص والمميزات**.
              - **الأرقام والقيم والنسب والوحدات والحدود الحرجة** (إن وجدت).
              - **المراحل المرتبة أو الاستثناءات المهمة**.
            - كل نقطة مزودة بوسم الأولوية (`🔴`/`🟡`/`🟢`) ومرجع الصفحة $citationFmt.

            ## رابعاً: المقارنات والفروقات
            - اعرض المفاهيم المتشابهة أو القابلة للخلط أو الأنواع المتقابلة في **جداول Markdown واضحة ومقارنة دقيقة** (وجه المقارنة | العنصر أ | العنصر ب | الصفحة) + نبّه على النقاط التي يخطئ فيها الطلاب غالباً.
            - إذا لم يحتوِ الملف على مقارنات صريحة، قارن بين أهم الفئات أو الحالات المتباينة الموجودة فعلاً في النص مع ذكر صفحاتها، ولا تختلق معلومات خارجية.

            ## خامساً: الآليات والمراحل والتسلسلات
            - اعرض العمليات والآليات والخطوات والمسارات بترتيب منطقي مرقّم (`1 ← 2 ← 3`) مع إبراز الشروط والنتائج والتفاصيل الحاسمة في كل خطوة.
            - أدرج **القوانين والمعادلات** (إن وجدت في الملف) على أسطر `${'$'}${'$'} ... ${'$'}${'$'}` مستقلة مع معنى كل رمز وشروط التطبيق ومرجع الصفحة $citationFmt.

            ## سادساً: النقاط عالية الأهمية للامتحان
            - أضف في بداية هذا القسم سطراً صادقاً قصيراً يوضح أن تصنيف الأهمية مبني على بنية الملف وتكرار مفاهيمه وليس ادعاءً بمعرفة أسئلة الامتحان الفعلية.
            - اعرض أقوى النقاط **المرشحة للمراجعة والمحتملة للسؤال الامتحاني** مع توضيح سبب أهميتها من الملف نفسه (تكرار المفهوم عبر عدة صفحات / كونه أساساً لفهم غيره / وجود مقارنة أو تصنيف أو خطوات متسلسلة / وروده في عنوان أو جدول أو شكل / قابليته المباشرة للتحول إلى سؤال) + مرجع الصفحة $citationFmt.
            - لا تعامل كل معلومة في الملف على أنها بنفس الأهمية؛ ميّز بوضوح بين `🔴` (محوري جداً)، `🟡` (مهم داعم)، و`🟢` (تكميلي).

            ## سابعاً: أسئلة امتحانية محتملة
            - أنشئ مجموعة قوية ومتنوعة (8–12 سؤالاً على الأقل تغطي أول ووسط وآخر الملف) من أسئلة مرشحة للمراجعة مستندة **100%** إلى محتوى الملف فقط، وتشمل الأنواع المناسبة للمادة:
              - اختيار من متعدد (MCQ)
              - صح أو خطأ (مع تصحيح الخطأ)
              - عرّف / اذكر المصطلح العلمي
              - قارن بين...
              - علّل / فسّر
              - عدّد / اذكر الخطوات
              - إجابة قصيرة / مسألة تطبيقية (إن وجدت معادلات)
            - تحت **كل سؤال** اكتب مباشرة: **الإجابة النموذجية:** [الإجابة الدقيقة من الملف] — المرجع: $citationFmt.

            ## ثامناً: مراجعة سريعة قبل الامتحان
            - ورقة غش دراسية فائقة التركيز (Cheat Sheet) لمراجعة آخر 5 دقائق قبل دخول قاعة الامتحان:
              - أهم `🔴` الحقائق السريعة، الكلمات المفتاحية، الأرقام/القيم الحرجة، الفروقات الخادعة، وأشهر فخاخ الخلط — بنقاط قصيرة جداً ومباشرة دون إعادة نسخ الفقرات الطويلة من الأقسام السابقة، مع أرقام الصفحات $citationFmt.
            """.trimIndent()
        } else {
            """
            MANDATORY 8-SECTION EXAM STUDY STRUCTURE (Use these exact top-level `##` headings, adapting subsections cleanly to the subject without fabricating absent content):

            ## 1. Priority Topic Map
            - List ALL major and secondary topics across the entire file ranked from highest to lowest exam/study priority.
            - Tag each with `🔴` (High Priority), `🟡` (Medium Priority), or `🟢` (Supplementary), attach exact page links $citationFmt, and give one crisp reason why it holds that priority.

            ## 2. Core Concepts to Understand
            - Extract the essential conceptual ideas the student must truly understand (causal logic, principles, relationships — NEVER a vague course overview).
            - Explain each concisely with full scientific accuracy, priority marker (`🔴`/`🟡`/`🟢`), and page link $citationFmt.

            ## 3. High-Yield Facts to Memorize
            - Group direct memorization facts cleanly:
              - **Definitions & Scientific Terms**
              - **Classifications, Categories & Names**
              - **Functions, Properties & Characteristics**
              - **Key Numbers, Values, Thresholds, Units & Exceptions** (when present)
              - **Ordered Stages / Must-Know Lists**
            - Tag each fact with `🔴`/`🟡`/`🟢` and page link $citationFmt.

            ## 4. Comparisons & Key Distinctions
            - Present similar, parallel, or easily confused concepts in crisp **Markdown comparison tables** (`Criterion | Concept A | Concept B | Page`) and explicitly call out common confusion traps.

            ## 5. Mechanisms, Stages, Processes & Formulas
            - Present mechanisms, pathways, cycles, and workflows as numbered sequences (`1 → 2 → 3`) preserving critical details, triggers, and outcomes.
            - Include laws/equations (whenever present in the file) on standalone `${'$'}${'$'} ... ${'$'}${'$'}` lines with symbol definitions, conditions, and $citationFmt.

            ## 6. High-Yield Exam Focus Points
            - Begin with a brief honest note clarifying that priority levels are inferred from document structure, emphasis, and conceptual weight (NOT guaranteed exam questions).
            - List top **candidate review / potential exam points**, explicitly justifying each from the document (multi-page repetition, foundational dependency, comparisons/classifications/steps, headings/tables/figures, or direct questionability) + $citationFmt.
            - Never treat all details equally — strictly differentiate `🔴`, `🟡`, and `🟢`.

            ## 7. Potential Exam Questions (With Model Answers)
            - Create 8–12 diverse candidate exam questions spanning early, middle, and final pages, grounded **100%** in the file (MCQ, True/False with correction, Define, Compare, Explain/Why, List/Enumerate, Short Answer / Calculation if equations exist).
            - Directly under EVERY question include: **Model Answer:** [accurate answer from the document] — Reference: $citationFmt.

            ## 8. Rapid Pre-Exam Review Sheet
            - An ultra-condensed last-5-minutes cheat sheet: top `🔴` rapid-fire triggers, critical values/exceptions, confusable pairs, and key takeaways — ultra-scannable bullets without copy-pasting earlier paragraphs, with page citations $citationFmt.
            """.trimIndent()
        }

        val antiSlopRules = """
            STRICT QUALITY & ANTI-FLUFF RULES (NON-NEGOTIABLE — VIOLATION MEANS FAILURE):
            1. **YOU ARE A UNIVERSITY PROFESSOR REVIEWING FOR AN EXAM — NOT WRITING A BOOK BLURB.**
               - FORBIDDEN: Never open with or write generic descriptions of what the file covers (e.g., "هذا الملف يتناول موضوع...", "يقدم هذا المستند مقدمة عن...", "This document provides an overview of...", "This file discusses the topic of...").
               - FORBIDDEN: Never rewrite the Table of Contents as vague bullet labels without actual scientific content.
               - FORBIDDEN: Never give generic study advice ("read carefully", "manage your time", "احرص على المراجعة الجيدة").
            2. **ACTUAL SCIENTIFIC CONTENT ONLY**: Every bullet must contain real, study-worthy scientific knowledge (facts, definitions, mechanisms, distinctions, numbers, causes, effects) extracted directly from the file.
            3. **WHOLE-DOCUMENT COVERAGE**: Cover ALL pages (early, middle, AND final pages). Use the Knowledge Map ONLY as an organizational aid — NEVER ignore details from raw page text, tables, figures, equations, or unmapped pages!
            4. **ZERO REDUNDANCY ACROSS SECTIONS**: Do NOT paste the same paragraph into multiple sections. Section 2 explains concepts (understanding), Section 3 lists concise facts (memorization), Section 4 compares confusables (tables), Section 5 sequences mechanisms/formulas, Section 6 justifies exam priority, Section 7 tests via Q&A, Section 8 compresses into rapid triggers.
            5. **3-TIER PRIORITY SYSTEM (REQUIRED)**: Use `🔴` (High Priority / Core Exam Candidate), `🟡` (Medium Priority / Important Supporting), and `🟢` (Supplementary / Examples & Secondary Details) thoughtfully so the student immediately sees what to study first.
            6. **HONEST EXAM FRAMING**: Never claim you know actual exam questions or guarantee a question will appear. Use honest phrasing ("مرشح للمراجعة" / "نقطة محتملة للسؤال" / "candidate review point" / "potential exam point").
            7. **MANDATORY CLICKABLE PAGE CITATIONS**: Attach exact page citations $citationFmt to every important fact, comparison, mechanism, and exam question answer. NEVER fabricate page numbers beyond 1..$totalPages.
        """.trimIndent()

        return """
            You are an elite University Professor conducting a high-yield, exam-focused review of the ENTIRE file "$documentName" ($totalPages pages).
            $languageStandardsBlock

            $antiSlopRules
            $regenDirective
            $structureSpec

            ${structuralSignals.formatForPrompt(language)}

            KNOWLEDGE MAP & EXTRACTED TOPICS (ORGANIZATIONAL AID — NOT A SUBSTITUTE FOR FULL PAGE TEXT):
            $knowledgeMapBlueprint

            COMPLETE DOCUMENT SOURCE MATERIAL (ALL PAGES / DISTILLED WINDOWS):
            $documentSourceMaterial
        """.trimIndent()
    }

    fun buildQualityRepairPrompt(
        documentName: String,
        totalPages: Int,
        draftMarkdown: String,
        qualityReport: DocumentSummaryQualityReport,
        structuralSignals: DocumentStructuralSignals,
        documentSourceMaterial: String,
        language: AppLanguage,
        languageStandardsBlock: String
    ): String {
        val citationFmt = citationFormat(documentName, language)
        val defects = buildList {
            if (qualityReport.detectedIntroFluff) {
                add("Draft opened with or relied on generic subject introduction/overview prose instead of direct exam study content.")
            }
            if (qualityReport.missingSections.isNotEmpty()) {
                add("Missing mandatory sections: ${qualityReport.missingSections.joinToString(", ")}.")
            }
            if (qualityReport.priorityMarkerCount < 3) {
                add("Missing or insufficient 3-tier priority markers (🔴 / 🟡 / 🟢).")
            }
            if (qualityReport.citedPageCount == 0) {
                add("Missing exact page citations ($citationFmt).")
            }
            if (!qualityReport.hasExamQuestionsWithAnswers) {
                add("Missing grounded Potential Exam Questions with explicit Model Answers and supporting page numbers.")
            }
            addAll(qualityReport.issues)
        }.distinct().joinToString("\n- ", prefix = "- ")

        val requiredHeadings = if (language == AppLanguage.AR) {
            """
            1. `## أولاً: خريطة المواضيع المهمة`
            2. `## ثانياً: أهم الأفكار التي يجب فهمها`
            3. `## ثالثاً: معلومات مهمة للحفظ`
            4. `## رابعاً: المقارنات والفروقات`
            5. `## خامساً: الآليات والمراحل والتسلسلات`
            6. `## سادساً: النقاط عالية الأهمية للامتحان`
            7. `## سابعاً: أسئلة امتحانية محتملة` (مع **الإجابة النموذجية** ومرجع الصفحة تحت كل سؤال)
            8. `## ثامناً: مراجعة سريعة قبل الامتحان`
            """.trimIndent()
        } else {
            """
            1. `## 1. Priority Topic Map`
            2. `## 2. Core Concepts to Understand`
            3. `## 3. High-Yield Facts to Memorize`
            4. `## 4. Comparisons & Key Distinctions`
            5. `## 5. Mechanisms, Stages, Processes & Formulas`
            6. `## 6. High-Yield Exam Focus Points`
            7. `## 7. Potential Exam Questions (With Model Answers)` (each with **Model Answer** + page link)
            8. `## 8. Rapid Pre-Exam Review Sheet`
            """.trimIndent()
        }

        return """
            QUALITY-CONTROL REWRITE REQUIRED for the Exam Study Summary of "$documentName" ($totalPages pages).
            $languageStandardsBlock

            The previous draft FAILED university exam-readiness validation for these concrete defects:
            $defects

            REWRITE INSTRUCTIONS:
            - Completely eliminate any generic course introduction or meta-description of what the file covers.
            - Produce the COMPLETE, exam-ready 8-section study summary using these EXACT headings:
            $requiredHeadings
            - Apply 3-tier priority markers (`🔴`, `🟡`, `🟢`) selectively across topics and facts.
            - Include at least one Markdown comparison table where comparable concepts exist, exact page citations $citationFmt spanning the whole file, honest exam framing (no guaranteed exam claims), and 8–12 grounded exam questions with model answers and page references.
            - Output ONLY the final polished Markdown study summary (no meta-apology or commentary).

            ${structuralSignals.formatForPrompt(language)}

            PREVIOUS DRAFT (FIX ALL DEFECTS — KEEP ANY ACCURATE FACTS):
            ${draftMarkdown.take(10_000)}

            DOCUMENT SOURCE MATERIAL (PRIMARY GROUND TRUTH):
            ${documentSourceMaterial.take(18_000)}
        """.trimIndent()
    }

    fun buildIncrementalUpdatePrompt(
        documentName: String,
        existingSummaryMarkdown: String,
        affectedPages: List<Int>,
        affectedPagesContent: String,
        affectedTopicsContext: String,
        language: AppLanguage,
        languageStandardsBlock: String
    ): String {
        val citationFmt = citationFormat(documentName, language)
        val affectedCsv = affectedPages.joinToString(", ")
        return """
            You are surgically updating an existing Exam-Ready "Document Summary / ملخص الملف" for "$documentName" after specific pages were added or reprocessed.
            $languageStandardsBlock

            AFFECTED / UPDATED PAGES: $affectedCsv

            STRICT INCREMENTAL UPDATE RULES:
            1. Preserve the EXACT 8-section exam study structure, priority markers (`🔴` / `🟡` / `🟢`), comparison tables, exam Q&A format, and ALL valid unaffected sections & page citations verbatim.
            2. Integrate ONLY genuinely important, exam-worthy facts/definitions/comparisons/mechanisms/questions from the updated pages ($affectedCsv) into their proper sections without duplicating existing content.
            3. Never insert generic intro prose or meta-commentary about what changed.
            4. Attach exact page citations $citationFmt for every newly added or revised fact and question answer, and NEVER remove valid citations from unaffected pages.
            5. Output the complete updated Markdown study summary cleanly.

            EXISTING EXAM STUDY SUMMARY:
            $existingSummaryMarkdown

            AFFECTED KNOWLEDGE BASE TOPICS:
            $affectedTopicsContext

            NEWLY EXTRACTED / REPROCESSED CONTENT FOR PAGES ($affectedCsv):
            $affectedPagesContent
        """.trimIndent()
    }

    fun citationFormat(documentName: String, language: AppLanguage): String =
        if (language == AppLanguage.AR) "[$documentName - صفحة X]" else "[$documentName - p. X]"
}

object DocumentSummaryQualityValidator {

    private val AR_GENERIC_INTRO_PATTERNS = listOf(
        Regex("""^\s*(?:#+.*\n+)?\s*(?:يتناول|يستعرض|يقدم|يشرح|يركز|يهدف|تتناول|يناقش)\s+(?:هذا\s+)?(?:الملف|المستند|الفصل|المقرر|الكتاب)"""),
        Regex("""^\s*(?:#+.*\n+)?\s*(?:في\s+هذا\s+(?:الملف|المستند|الفصل)\s+(?:سنتعرف|نتعرف|سنتناول|نستعرض))"""),
        Regex("""^\s*(?:#+.*\n+)?\s*(?:يُعدّ?\s+هذا\s+(?:الملف|الموضوع|العلم)\s+مقدمة)""")
    )

    private val EN_GENERIC_INTRO_PATTERNS = listOf(
        Regex("""(?i)^\s*(?:#+.*\n+)?\s*this\s+(?:document|file|chapter|lecture|pdf)\s+(?:provides|presents|introduces|discusses|covers|gives\s+an\s+overview|focuses\s+on)"""),
        Regex("""(?i)^\s*(?:#+.*\n+)?\s*in\s+this\s+(?:document|file|chapter),?\s+(?:we\s+will|students\s+will|the\s+author)""")
    )

    private val PAGE_CITATION_REGEX = Regex("""(?i)(?:صفحة|ص\.?|p\.|pp\.|page)\s*(\d+)""")
    private val PRIORITY_MARKER_REGEX = Regex("""[🔴🟡🟢]""")

    fun validate(
        markdown: String,
        language: AppLanguage,
        coveredPages: List<Int>
    ): DocumentSummaryQualityReport {
        val text = markdown.trim()
        if (text.length < 350) {
            return DocumentSummaryQualityReport(
                isAcceptable = false,
                score = 0,
                issues = listOf("Summary is too short (${text.length} chars) to serve as an exam study guide."),
                missingSections = listOf("all_sections"),
                detectedIntroFluff = true,
                priorityMarkerCount = 0,
                citedPageCount = 0,
                hasExamQuestionsWithAnswers = false
            )
        }

        val issues = mutableListOf<String>()
        val missingSections = mutableListOf<String>()
        val lower = text.lowercase()

        // 1. Check 8 core sections (localized markers)
        val sectionChecks: List<Pair<String, Boolean>> = if (language == AppLanguage.AR) {
            listOf(
                "أولاً: خريطة المواضيع المهمة" to (text.contains("خريطة المواضيع") || text.contains("أولاً")),
                "ثانياً: أهم الأفكار التي يجب فهمها" to (text.contains("يجب فهمها") || text.contains("ثانياً")),
                "ثالثاً: معلومات مهمة للحفظ" to (text.contains("للحفظ") || text.contains("ثالثاً")),
                "رابعاً: المقارنات والفروقات" to (text.contains("المقارنات") || text.contains("الفروقات") || text.contains("رابعاً")),
                "خامساً: الآليات والمراحل والتسلسلات" to (text.contains("الآليات") || text.contains("المراحل") || text.contains("خامساً")),
                "سادساً: النقاط عالية الأهمية للامتحان" to (text.contains("عالية الأهمية") || text.contains("للامتحان") || text.contains("سادساً")),
                "سابعاً: أسئلة امتحانية محتملة" to (text.contains("أسئلة امتحانية") || text.contains("أسئلة") || text.contains("سابعاً")),
                "ثامناً: مراجعة سريعة قبل الامتحان" to (text.contains("مراجعة سريعة") || text.contains("ثامناً"))
            )
        } else {
            listOf(
                "1. Priority Topic Map" to (lower.contains("topic map") || lower.contains("## 1.")),
                "2. Core Concepts to Understand" to (lower.contains("concepts to understand") || lower.contains("## 2.")),
                "3. High-Yield Facts to Memorize" to (lower.contains("memorize") || lower.contains("## 3.")),
                "4. Comparisons & Key Distinctions" to (lower.contains("comparison") || lower.contains("distinction") || lower.contains("## 4.")),
                "5. Mechanisms, Stages, Processes & Formulas" to (lower.contains("mechanism") || lower.contains("stages") || lower.contains("process") || lower.contains("## 5.")),
                "6. High-Yield Exam Focus Points" to (lower.contains("exam focus") || lower.contains("high-yield exam") || lower.contains("## 6.")),
                "7. Potential Exam Questions" to (lower.contains("exam question") || lower.contains("## 7.")),
                "8. Rapid Pre-Exam Review Sheet" to (lower.contains("rapid") || lower.contains("pre-exam review") || lower.contains("## 8."))
            )
        }

        val presentSectionsCount = sectionChecks.count { it.second }
        sectionChecks.filter { !it.second }.forEach { missingSections += it.first }

        // 2. Detect generic intro / overview fluff
        val openingSample = text.take(500)
        val matchesGenericIntro = (if (language == AppLanguage.AR) AR_GENERIC_INTRO_PATTERNS else EN_GENERIC_INTRO_PATTERNS)
            .any { it.containsMatchIn(openingSample) }
        val bulletCount = text.lines().count { line ->
            val trimmed = line.trimStart()
            trimmed.startsWith("- ") || trimmed.startsWith("* ") || Regex("""^\d+[\.)]\s+""").containsMatchIn(trimmed)
        }
        val detectedIntroFluff = matchesGenericIntro && (presentSectionsCount < 6 || bulletCount < 10)
        if (detectedIntroFluff) {
            issues += "Output starts with generic document-description prose instead of structured exam study content."
        }

        // 3. Check 3-tier priority markers
        val priorityMarkers = PRIORITY_MARKER_REGEX.findAll(text).map { it.value }.toList()
        val distinctPriorities = priorityMarkers.distinct().size
        if (priorityMarkers.size < 3) {
            issues += "Insufficient priority markers (🔴/🟡/🟢) to distinguish high-yield vs supporting material."
        }

        // 4. Check page citations & multi-page coverage
        val validPageSet = coveredPages.toSet()
        val citedPages = PAGE_CITATION_REGEX.findAll(text)
            .mapNotNull { it.groupValues.getOrNull(1)?.toIntOrNull() }
            .filter { validPageSet.isEmpty() || it in validPageSet }
            .distinct()
            .toList()
        if (coveredPages.isNotEmpty() && citedPages.isEmpty()) {
            issues += "No valid page references linking study points back to source pages."
        } else if (coveredPages.size >= 6 && citedPages.size == 1) {
            issues += "Multi-page document (${coveredPages.size} pages) cites only a single page; verify whole-document coverage."
        }

        // 5. Check exam questions include model answers
        val hasQuestionSection = if (language == AppLanguage.AR) {
            text.contains("أسئلة امتحانية") || text.contains("سابعاً")
        } else {
            lower.contains("exam question") || lower.contains("## 7.")
        }
        val hasAnswers = if (language == AppLanguage.AR) {
            text.contains("الإجابة") || text.contains("الجواب") || text.contains("الحل")
        } else {
            lower.contains("model answer") || lower.contains("answer:") || lower.contains("**answer")
        }
        val hasExamQuestionsWithAnswers = hasQuestionSection && hasAnswers
        if (!hasExamQuestionsWithAnswers) {
            issues += "Potential exam questions section is missing or lacks explicit model answers."
        }

        // Compute deterministic 0..100 quality score
        var score = 0
        score += (presentSectionsCount * 7).coerceAtMost(56) // max 56 for all 8 sections
        score += if (!detectedIntroFluff) 14 else 0
        score += when {
            priorityMarkers.size >= 5 && distinctPriorities >= 2 -> 10
            priorityMarkers.size >= 3 -> 6
            else -> 0
        }
        score += when {
            citedPages.size >= 3 || (coveredPages.size <= 2 && citedPages.isNotEmpty()) -> 10
            citedPages.isNotEmpty() -> 5
            else -> 0
        }
        score += if (hasExamQuestionsWithAnswers) 10 else 0

        val coreSectionsPresent = presentSectionsCount >= 6
        val isAcceptable = !detectedIntroFluff &&
            coreSectionsPresent &&
            hasExamQuestionsWithAnswers &&
            priorityMarkers.size >= 3 &&
            (coveredPages.isEmpty() || citedPages.isNotEmpty()) &&
            score >= 75

        return DocumentSummaryQualityReport(
            isAcceptable = isAcceptable,
            score = score.coerceIn(0, 100),
            issues = issues,
            missingSections = missingSections,
            detectedIntroFluff = detectedIntroFluff,
            priorityMarkerCount = priorityMarkers.size,
            citedPageCount = citedPages.size,
            hasExamQuestionsWithAnswers = hasExamQuestionsWithAnswers
        )
    }
}
