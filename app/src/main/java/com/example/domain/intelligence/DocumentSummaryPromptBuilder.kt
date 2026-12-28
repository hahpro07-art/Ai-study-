package com.example.domain.intelligence

import com.example.core.AppLanguage

/**
 * Exam-oriented prompt builder for ScholarAI's standalone Document Summary ("ملخص الملف").
 * Instructs the AI to act as an experienced university professor preparing a high-yield,
 * exam-ready study summary grounded in ALL pages of the document, preserving tables,
 * equations, figures, exceptions, Priority tags, and exact verified page citations.
 */
object DocumentSummaryPromptBuilder {

    const val EXAM_SUMMARY_MAX_SECTIONS = 12

    fun priorityTagLegend(language: AppLanguage): String = if (language == AppLanguage.AR) {
        "- وسوم الأولوية الإلزامية في بداية كل نقطة مهمة:\n" +
            "  - `[أساسي]` (Essential) — معلومة جوهرية يرتكز عليها فهم الموضوع أو الامتحان.\n" +
            "  - `[أولوية عالية]` (High Priority) — تعريفات، فروقات، معادلات، استثناءات، أو نقاط عالية الورود في الأسئلة.\n" +
            "  - `[مهم]` (Important) — آليات أو تفاصيل أو تصنيفات مهمة للدراسة.\n" +
            "  - `[فهم إضافي]` (Additional Understanding) — سياق داعم أو ربط يساعد على الاستيعاب."
    } else {
        "- Mandatory Priority Tags at the start of key study bullets:\n" +
            "  - `[Essential]` — foundational concept required to master the topic or exam.\n" +
            "  - `[High Priority]` — high-yield definitions, contrasts, formulas, exceptions, or frequent exam targets.\n" +
            "  - `[Important]` — key mechanisms, steps, or classifications.\n" +
            "  - `[Additional Understanding]` — supporting intuition or cross-concept context."
    }

    fun buildWindowDistillationPrompt(
        documentName: String,
        windowIndex: Int,
        totalWindows: Int,
        pageRangeLabel: String,
        windowContent: String,
        language: AppLanguage,
        languagePromptHeader: String
    ): String {
        val citationFmt = if (language == AppLanguage.AR) {
            "[$documentName - صفحة X]"
        } else {
            "[$documentName - p. X]"
        }
        return """
            You are a university lecturer extracting EXAM-CRITICAL STUDY MATERIAL from Part ${windowIndex + 1} of $totalWindows ($pageRangeLabel) of "$documentName".
            $languagePromptHeader

            MISSION:
            Do NOT write a generic overview describing what the chapter is about. Extract concrete, high-yield academic content that a student actually studies and is tested on in university exams:
            1. Core concepts and underlying principles.
            2. Exact definitions & scientific terminology (keep English technical terms in parentheses).
            3. Classifications, types, subtypes, and criteria.
            4. Comparisons, contrasts, and easily confused concepts.
            5. Mechanisms, pathways, processes, stages, and ordered steps (Cause -> Mechanism -> Result).
            6. Structured table facts/metrics marked with `[TABLE]` and diagram/figure takeaways marked with `[FIGURE]`.
            7. Laws, rules, and formulas/equations marked with `[EQUATION]` (preserve exact symbols, units, and boundary conditions).
            8. Critical numbers, thresholds, exceptions ("except...", "only when..."), and potential exam question points.

            RULES:
            - Attach exact page citations using `$citationFmt` to EVERY extracted point (X must match the exact `[PAGE X]` header).
            - Tag each point with its study priority (`[أساسي]`/`[أولوية عالية]`/`[مهم]`/`[فهم إضافي]` for Arabic, or `[Essential]`/`[High Priority]`/`[Important]`/`[Additional Understanding]` for English).
            - Preserve distinct details concisely without dropping formulas, exceptions, or comparisons. Never invent facts not present below.

            SOURCE PAGES ($pageRangeLabel):
            $windowContent
        """.trimIndent()
    }

    fun buildMasterExamSummaryPrompt(
        documentName: String,
        totalPages: Int,
        coveredPageNumbers: List<Int>,
        unprocessedPageNumbers: List<Int>,
        ocrPendingPageNumbers: List<Int>,
        hasTables: Boolean,
        hasEquations: Boolean,
        hasFigures: Boolean,
        knowledgeMapBlueprint: String,
        documentSourceMaterial: String,
        language: AppLanguage,
        languagePromptHeader: String,
        regenerationReason: String = ""
    ): String {
        val citationFmt = if (language == AppLanguage.AR) {
            "[$documentName - صفحة X]"
        } else {
            "[$documentName - p. X]"
        }
        val incompleteNotice = if (unprocessedPageNumbers.isNotEmpty() || ocrPendingPageNumbers.isNotEmpty()) {
            val missingCsv = (unprocessedPageNumbers + ocrPendingPageNumbers).distinct().sorted().joinToString(", ")
            "COVERAGE HONESTY CONSTRAINT: Pages [$missingCsv] are blank, scanned/image-based, or pending OCR. Do NOT claim 100% coverage or that all $totalPages pages were analyzed."
        } else {
            "COVERAGE NOTE: Processed pages ${coveredPageNumbers.size}/$totalPages are supplied below. Cite exact page numbers within 1..$totalPages."
        }

        val specialElementsDirective = buildString {
            if (hasTables) appendLine("- DOCUMENT CONTAINS TABLES: You MUST extract and preserve important table comparisons, parameters, and numeric values under the Tables section (omit empty filler).")
            if (hasEquations) appendLine("- DOCUMENT CONTAINS EQUATIONS/FORMULAS: You MUST preserve exact equations on standalone `$$ ... $$` lines with variable meanings and conditions under Equations & Formulas.")
            if (hasFigures) appendLine("- DOCUMENT CONTAINS FIGURES/DIAGRAMS: Incorporate explanatory information and relationships conveyed in figure blocks/captions where extracted.")
        }.trim()

        val sectionGuide = if (language == AppLanguage.AR) {
            """
            نظّم الملخص في ما يصل إلى 12 قسماً علمياً امتحانياً (استخدم فقط الأقسام التي لها محتوى حقيقي في الملف واحذف أي قسم غير منطبق بدلاً من كتابة حشو فارغ):
            1. `## 🧭 المفاهيم الأساسية` (Core Concepts) — الأفكار الجوهرية والقواعد العلمية التي يقوم عليها الملف (ابدأ مباشرة بالمحتوى العلمي لا بمقدمة إنشائية عامة عن المادة).
            2. `## 📘 التعريفات المهمة` (Important Definitions) — التعريفات الدقيقة المطلوب حفظها وفهمها حرفياً أو علمياً.
            3. `## 🔬 المصطلحات العلمية الرئيسية` (Key Terminology) — أهم المصطلحات مع إبقاء المصطلح الإنجليزي بين قوسين وشرح دلالته الدقيقة.
            4. `## 🗂️ التصنيفات والأنواع` (Classifications & Types) — التقسيمات والفئات والمعايير الفارقة بينها.
            5. `## ⚖️ المقارنات والفروقات` (Comparisons & Differences) — الفروقات الجوهرية والنقاط التي يسهل الخلط بينها في الاختبارات (بجداول Markdown أو نقاط مقابلة واضحة).
            6. `## ⚙️ الآليات والعمليات` (Processes & Mechanisms) — شرح كيف تعمل العمليات الحيوية/الفيزيائية/العملية (السبب ← الآلية ← النتيجة).
            7. `## 🔄 المراحل والتسلسلات` (Stages & Sequences) — الخطوات المرتبة زمنياً أو منطقياً.
            8. `## 📊 الجداول والبيانات المهمة` (Important Tables) — فقط إذا احتوى الملف على جداول أو قيم مرجعية مهمة، لخّص معطياتها الدقيقة وأرقامها الحاسمة.
            9. `## 📐 القوانين والمعادلات` (Equations & Formulas) — فقط إذا احتوى الملف على قوانين/معادلات؛ اكتبها في سطر `$$ ... $$` مستقل مع معنى الرموز وشروط التطبيق والوحدات.
            10. `## 🎯 نقاط المذاكرة والامتحان عالية الأهمية` (High-Priority Study & Exam Points) — الاستثناءات الحرجة، الأرقام والنسب المهمة، القواعد الحاكمة، وأفخاخ الأسئلة الشائعة.
            11. `## 📝 أسئلة امتحانية متوقعة للتدريب مع الإجابات` (Potential Exam Questions with Answers) — صُمم 4 إلى 8 أسئلة تدريبية ذكية مبنية حصرياً على محتوى الملف مع الإجابة النموذجية المختصرة وسبب الصواب والاستشهاد بالصفحة، مع التصريح بأنها **أسئلة تدريبية مقترحة للمراجعة الذاتية وليست أسئلة رسمية مسربة**.
            12. `## ⚡ المراجعة السريعة النهائية` (Final Quick Revision) — كبسولة مركزة من نقاط التحقق السريع لليلة الامتحان دون تكرار حرفي للأقسام السابقة.
            """.trimIndent()
        } else {
            """
            Organize the summary into up to 12 focused exam-study sections (include ONLY sections backed by real material in this file — omit empty or inapplicable sections):
            1. `## 🧭 Core Concepts` — foundational ideas and scientific principles students must understand deeply (start directly with substance, NO generic course-description intro).
            2. `## 📘 Important Definitions` — exact, exam-ready definitions of core entities and terms.
            3. `## 🔬 Key Terminology` — essential technical vocabulary with precise scientific meanings.
            4. `## 🗂️ Classifications & Types` — categories, subtypes, and classifying criteria.
            5. `## ⚖️ Comparisons & Differences` — decisive contrasts and commonly confused pairs using crisp Markdown tables or side-by-side bullets.
            6. `## ⚙️ Processes & Mechanisms` — how mechanisms work (Cause -> Mechanism -> Outcome).
            7. `## 🔄 Stages & Sequences` — ordered steps, phases, or timelines.
            8. `## 📊 Important Tables` — key quantitative/comparative table data (only when tables exist in the file).
            9. `## 📐 Equations & Formulas` — key laws/formulas on standalone `$$ ... $$` lines with variable definitions and applicability conditions (only when equations exist).
            10. `## 🎯 High-Priority Study & Exam Points` — critical exceptions, numbers, edge cases, and frequent exam traps.
            11. `## 📝 Potential Exam Questions with Answers` — 4 to 8 targeted practice questions strictly derived from the document with concise model answers and page citations, explicitly labeled as **AI-generated study practice questions only**.
            12. `## ⚡ Final Quick Revision` — compact last-minute exam checklist synthesizing high-yield anchors without repeating earlier prose verbatim.
            """.trimIndent()
        }

        val regenLine = if (regenerationReason.isNotBlank()) {
            "\nUSER REFINEMENT REQUEST: $regenerationReason\n"
        } else {
            ""
        }

        return """
            You are an experienced university professor reviewing "$documentName" ($totalPages pages total) with your students right before their final exam.
            $languagePromptHeader

            PEDAGOGICAL MANDATE (CRITICAL — STRICTLY FOLLOW):
            1. Do NOT write a generic book-blurbs / course-introduction ("This file discusses...", "هذا الملف يتحدث عن..."). Teach and condense the ACTUAL testable facts, concepts, mechanisms, comparisons, formulas, numbers, and exceptions so the student can study directly from this summary for an exam.
            2. ${priorityTagLegend(language)}
            3. EXACT CLICKABLE PAGE CITATIONS: Attach `$citationFmt` to every important claim, definition, comparison, table fact, formula, and practice answer so tapping opens that exact PDF page. Every cited page number MUST be between 1 and $totalPages.
            4. SEPARATE SOURCE FROM EXAMPLES: Stay 100% faithful to the source material. If you ever add a brief clarifying external example, explicitly tag it `[مثال توضيحي خارجي]` / `[External Example]`.
            5. AVOID REPETITION: Do not duplicate identical bullet lines across different sections; cross-reference cleanly instead.
            6. $incompleteNotice
            7. When combining notes, merge only equivalent claims. Preserve the exact pages for each,
               and keep different conditions, units and exceptions distinct. Flag conflicting figures with
               their respective pages instead of guessing. Connect concepts only through supported relationships.
            ${if (specialElementsDirective.isNotBlank()) "\n$specialElementsDirective\n" else ""}
            $regenLine
            $sectionGuide

            KNOWLEDGE MAP, EXTRACTED TOPICS & RELATIONSHIPS:
            $knowledgeMapBlueprint

            COMPLETE DOCUMENT SOURCE MATERIAL (${coveredPageNumbers.size} processed pages / distilled windows):
            $documentSourceMaterial
        """.trimIndent()
    }
}
