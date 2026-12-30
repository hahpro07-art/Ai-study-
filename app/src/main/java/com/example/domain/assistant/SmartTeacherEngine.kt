package com.example.domain.assistant

import com.example.core.AppLanguage
import com.example.data.ai.TutorTeachingStyle
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.domain.core.AssistantIntentKind

/**
 * Coherent set of contextual learning actions integrated into Smart Teacher
 * (incorporating useful Study Methods capabilities without a separate top-level destination).
 */
enum class SmartTeacherAction(
    val labelAr: String,
    val labelEn: String,
    val intent: AssistantIntentKind,
    val preferredStyle: TutorTeachingStyle? = null
) {
    EXPLAIN_SIMPLE("شرح مبسّط", "Explain Simply", AssistantIntentKind.EXPLAIN, TutorTeachingStyle.SIMPLE),
    EXPLAIN_DEEP("شرح معمّق", "In Depth", AssistantIntentKind.EXPLAIN, TutorTeachingStyle.DETAILED_ACADEMIC),
    EXPLAIN_PAGE("اشرح الصفحة", "Current Page", AssistantIntentKind.EXPLAIN, null),
    SUMMARIZE("تلخيص", "Summarize", AssistantIntentKind.SUMMARIZE, TutorTeachingStyle.SIMPLE),
    ASK_QUESTIONS("أسئلة وأجوبة", "Q&A", AssistantIntentKind.QA, null),
    COMPARE("مقارنة", "Compare", AssistantIntentKind.COMPARE, null),
    PRACTICE_MCQ("أسئلة تدريب", "Practice Quiz", AssistantIntentKind.QA, null),
    CREATE_FLASHCARDS("بطاقات مراجعة", "Flashcards", AssistantIntentKind.QA, null),
    REVIEW_WEAK("نقاط الضعف", "Weak Topics", AssistantIntentKind.EXPLAIN, TutorTeachingStyle.STEP_BY_STEP),
    EXAM_PREP("تحضير للامتحان", "Exam Prep", AssistantIntentKind.EXAM, TutorTeachingStyle.EXAM_FOCUSED);

    fun label(isArabic: Boolean): String = if (isArabic) labelAr else labelEn
}

/**
 * Honest extraction/indexing coverage assessment for the currently active Smart Teacher scope.
 */
data class DocumentIndexCoverage(
    val scopedFileCount: Int,
    val totalPages: Int,
    val indexedPages: Int,
    val missingOrScannedPages: Int,
    val isEmpty: Boolean,
    val isPartial: Boolean,
    val noticeAr: String,
    val noticeEn: String
) {
    fun notice(isArabic: Boolean): String = if (isArabic) noticeAr else noticeEn
}

/**
 * Interactive multiple-choice practice question parsed deterministically from Smart Teacher output.
 */
data class InteractivePracticeQuestion(
    val id: String,
    val question: String,
    val options: List<String>,
    val correctOptionIndex: Int,
    val explanation: String,
    val sourcePage: Int? = null,
    val sourceFileName: String = ""
)

/**
 * Contextual follow-up suggestion tied to the current material and interaction.
 */
data class SmartTeacherFollowUp(
    val id: String,
    val label: String,
    val prompt: String,
    val intent: AssistantIntentKind = AssistantIntentKind.FREE_FORM,
    val styleOverride: TutorTeachingStyle? = null
)

/**
 * Pure domain helpers for Smart Teacher: strict file/subject scope isolation,
 * honest document indexing coverage, contextual prompt building, MCQ parsing,
 * flashcard extraction, and material-aware follow-up suggestions.
 */
object SmartTeacherEngine {
    fun pageQuestion(page: Int, language: AppLanguage): String =
        if (language == AppLanguage.AR) "اشرح صفحة $page" else "Explain page $page"

    // Match only generated page actions. Keep custom questions and selected quotations intact.
    private val pageActions = listOf(
        Regex("""اشرح صفحة ([0-9]+)[.]?"""),
        Regex("""اشرح محتوى الصفحة ([0-9]+) من .+ بالتفصيل (?:الأكاديمي المنهجي|المنظم دون اختصار مخل أو افتراض صفحات غير مفهرسة)[.]"""),
        Regex("""Explain page ([0-9]+)[.]?"""),
        Regex("""Explain the content of page ([0-9]+) (?:of .+ in structured academic detail|from .+ in structured detail without inventing unindexed content)[.]""")
    )

    fun needsPageSnapshot(page: PdfPageEntity?, hasEvidence: Boolean): Boolean =
        page == null || page.hasDiagramOrImage || !hasEvidence ||
            com.example.domain.intelligence.DocumentStructureExtractor.pageNeedsVisionOcr(page)

    fun pageActionLabel(content: String): String? {
        val prompt = content.substringBefore("\n\n> \"").trim()
        val number = pageActions.firstNotNullOfOrNull { it.matchEntire(prompt)?.groupValues?.get(1)?.toIntOrNull() }
            ?: return null
        return pageQuestion(number, if (prompt.startsWith("اشرح")) AppLanguage.AR else AppLanguage.EN)
    }


    /**
     * Resolves the authoritative file scope for Smart Teacher queries.
     * - Strictly isolates files to [subjectFileIds] (never accepts an ID from another subject).
     * - Returns `null` (All files in THIS subject) ONLY when [isExplicitAllFilesScope] is true
     *   or when the subject has no valid selected/scoped file.
     * - Otherwise defaults strictly to the active scoped file or currently open reader file.
     */
    fun resolveEffectiveScopeFileId(
        scopeFileId: String?,
        selectedPdfFileId: String?,
        isExplicitAllFilesScope: Boolean,
        subjectFileIds: Set<String>
    ): String? {
        if (subjectFileIds.isEmpty()) return null
        if (isExplicitAllFilesScope) return null
        val safeScope = scopeFileId?.takeIf { it.isNotBlank() && it in subjectFileIds }
        if (safeScope != null) return safeScope
        return selectedPdfFileId?.takeIf { it.isNotBlank() && it in subjectFileIds }
    }

    /**
     * Computes honest extraction/OCR coverage for the files inside the active subject scope.
     * Never pretends a partially extracted or scanned file was completely read.
     */
    fun assessDocumentIndexCoverage(
        files: List<PdfFileEntity>,
        pages: List<PdfPageEntity>,
        effectiveScopeFileId: String?,
        subjectId: String
    ): DocumentIndexCoverage {
        val subjectFiles = files.filter { it.subjectId == subjectId }
        val scopedFiles = if (!effectiveScopeFileId.isNullOrBlank()) {
            subjectFiles.filter { it.id == effectiveScopeFileId }
        } else {
            subjectFiles
        }
        if (scopedFiles.isEmpty()) {
            return DocumentIndexCoverage(
                scopedFileCount = 0,
                totalPages = 0,
                indexedPages = 0,
                missingOrScannedPages = 0,
                isEmpty = true,
                isPartial = false,
                noticeAr = "لا توجد ملفات مضافة في هذا النطاق بعد. قد يعتمد الشرح على المعرفة العامة.",
                noticeEn = "No files are indexed in this scope yet. Explanations may rely on general knowledge."
            )
        }

        val scopedIds = scopedFiles.map { it.id }.toSet()
        val scopedPages = pages.filter { it.subjectId == subjectId && it.pdfFileId in scopedIds }
        val totalPages = scopedFiles.sumOf { it.pageCount.coerceAtLeast(1) }
        val indexedPages = scopedPages.count { it.extractedText.isNotBlank() }
        val missingPages = (totalPages - indexedPages).coerceAtLeast(0)
        val hasScannedOrError = scopedPages.any {
            it.extractedText.isBlank() ||
                (it.hasDiagramOrImage && !it.ocrProcessed && it.extractedText.trim().length < 25)
        }

        val isEmpty = indexedPages == 0
        val isPartial = !isEmpty && (missingPages > 0 || hasScannedOrError)

        val label = if (scopedFiles.size == 1) scopedFiles.first().displayName else "${scopedFiles.size} files"
        val labelAr = if (scopedFiles.size == 1) scopedFiles.first().displayName else "${scopedFiles.size} ملفات"

        val noticeAr = when {
            isEmpty -> "لم يتم استخراج نص قابل للفهرسة من «$labelAr» بعد (قد يكون مصوّراً أو غير مكتمل). أي إجابة قد تستخدم معرفة عامة موضّحة."
            isPartial -> "تمت فهرسة $indexedPages من $totalPages صفحة في «$labelAr». الصفحات المصوّرة أو غير المفهرسة لم تُقرأ بالكامل."
            else -> ""
        }
        val noticeEn = when {
            isEmpty -> "No indexed text extracted from \"$label\" yet (may be scanned or pending). Answers may include clearly labeled general knowledge."
            isPartial -> "Indexed $indexedPages of $totalPages pages in \"$label\". Scanned or unindexed pages are not fully read."
            else -> ""
        }

        return DocumentIndexCoverage(
            scopedFileCount = scopedFiles.size,
            totalPages = totalPages,
            indexedPages = indexedPages,
            missingOrScannedPages = missingPages,
            isEmpty = isEmpty,
            isPartial = isPartial,
            noticeAr = noticeAr,
            noticeEn = noticeEn
        )
    }

    /**
     * Builds a grounded, concise, structured prompt for a contextual Smart Teacher action.
     */
    fun buildActionPrompt(
        action: SmartTeacherAction,
        language: AppLanguage,
        activeFileName: String?,
        currentPageNumber: Int,
        isExplicitAllFiles: Boolean,
        weakTopicsHint: List<String> = emptyList()
    ): String {
        val isAr = language == AppLanguage.AR
        val scopePhrase = when {
            isExplicitAllFiles -> if (isAr) "جميع ملفات هذه المادة" else "all files in this subject"
            !activeFileName.isNullOrBlank() -> if (isAr) "ملف «$activeFileName»" else "file \"$activeFileName\""
            else -> if (isAr) "مواد هذه المادة" else "this subject's materials"
        }

        return when (action) {
            SmartTeacherAction.EXPLAIN_SIMPLE -> if (isAr) {
                "اشرح المفاهيم الرئيسية في $scopePhrase (بدءاً من الصفحة $currentPageNumber) بأسلوب مبسّط وواضح مع عناوين قصيرة ومثال تطبيقي واحد."
            } else {
                "Explain the key concepts in $scopePhrase (starting from page $currentPageNumber) simply and clearly using short headings and one practical example."
            }

            SmartTeacherAction.EXPLAIN_DEEP -> if (isAr) {
                "قدّم شرحاً أكاديمياً معمّقاً ومنظماً لأهم الموضوعات في $scopePhrase (الصفحة $currentPageNumber)، مع خطوات مرتّبة، أمثلة، واستشهادات بالصفحات المتوفرة فقط."
            } else {
                "Provide a deep, structured academic explanation of the main concepts in $scopePhrase (page $currentPageNumber), with ordered steps, examples, and only verified page citations."
            }

            SmartTeacherAction.EXPLAIN_PAGE -> pageQuestion(currentPageNumber, language)

            SmartTeacherAction.SUMMARIZE -> if (isAr) {
                "لخّص أهم النقاط والمصطلحات في $scopePhrase في نقاط مركّزة وعناوين واضحة مع ذكر أي ملاحظات مهمة."
            } else {
                "Summarize the essential points and key terms in $scopePhrase with clear headings and concise bullets."
            }

            SmartTeacherAction.ASK_QUESTIONS -> if (isAr) {
                "أنشئ 5 أسئلة وأجوبة للمراجعة من $scopePhrase بالصيغة:\nس1: ...\nج1: ...\nواذكر رقم الصفحة إن وُجد في المصدر فقط."
            } else {
                "Create 5 review Q&A pairs from $scopePhrase using the exact format:\nQ1: ...\nA1: ...\nCite page numbers only when present in the source."
            }

            SmartTeacherAction.COMPARE -> if (isAr) {
                "استخرج أهم مفهومين مترابطين في $scopePhrase وقارن بينهما في جدول Markdown واضح مع معايير المقارنة وأوجه الشبه والاختلاف وخلاصة قصيرة."
            } else {
                "Identify two closely related key concepts in $scopePhrase and compare them in a clean Markdown table with criteria, similarities, differences, and a brief summary."
            }

            SmartTeacherAction.PRACTICE_MCQ -> if (isAr) {
                "أنشئ 3 أسئلة اختيار من متعدد للتدريب من $scopePhrase بالصيغة الدقيقة التالية:\nس1: نص السؤال\nأ) خيار 1\nب) خيار 2\nج) خيار 3\nد) خيار 4\nالإجابة: أ\nالتفسير: سبب صحة الإجابة باختصار"
            } else {
                "Create 3 multiple-choice practice questions from $scopePhrase using this exact format:\nQ1: question text\nA) option 1\nB) option 2\nC) option 3\nD) option 4\nAnswer: A\nExplanation: concise reason why this answer is correct"
            }

            SmartTeacherAction.CREATE_FLASHCARDS -> if (isAr) {
                "أنشئ 5 بطاقات مراجعة مركّزة (سؤال/إجابة قصيرة) من $scopePhrase بالصيغة:\nس1: ...\nج1: ..."
            } else {
                "Create 5 concise active-recall flashcards from $scopePhrase using the format:\nQ1: ...\nA1: ..."
            }

            SmartTeacherAction.REVIEW_WEAK -> {
                val topics = weakTopicsHint.filter { it.isNotBlank() }.take(4)
                if (topics.isNotEmpty()) {
                    val joined = topics.joinToString(if (isAr) "، " else ", ")
                    if (isAr) {
                        "راجع معي نقاط الضعف التالية استناداً إلى $scopePhrase: $joined. اشرح كل نقطة باختصار وقدّم سؤال تحقق سريع."
                    } else {
                        "Help me review these weak topics using $scopePhrase: $joined. Explain each briefly and include a quick check question."
                    }
                } else {
                    if (isAr) {
                        "حدّد أصعب المفاهيم والنقاط التي يكثر فيها الخطأ في $scopePhrase واشرحها ببساطة مع سؤال تحقق لكل نقطة."
                    } else {
                        "Identify the trickiest, most error-prone concepts in $scopePhrase and explain each simply with a quick check question."
                    }
                }
            }

            SmartTeacherAction.EXAM_PREP -> if (isAr) {
                "جهّز خطة مراجعة سريعة للامتحان من $scopePhrase تشمل أهم المفاهيم المتوقعة، الأخطاء الشائعة، ونموذج أسئلة تدريب مركّز."
            } else {
                "Prepare a focused exam-prep review from $scopePhrase covering high-yield concepts, common pitfalls, and sample practice questions."
            }
        }
    }

    /**
     * Parses interactive multiple-choice questions emitted by Gemini in English or Arabic.
     */
    fun parseInteractiveMcqFromMarkdown(
        markdown: String,
        citations: List<CentralAssistantSourceCitation> = emptyList()
    ): List<InteractivePracticeQuestion> {
        if (markdown.isBlank()) return emptyList()
        val primaryCite = citations.firstOrNull()
        val lines = markdown.lines().map { it.trim().replace("**", "") }

        val qRegex = Regex("""^(?:س\d*|سؤال\s*\d*|Q\d*|Question\s*\d*)[:.)\-]\s*(.+)$""", RegexOption.IGNORE_CASE)
        val optRegex = Regex("""^([A-Da-dأبجدهـ])[\).:\-]\s*(.+)$""")
        val ansRegex = Regex("""^(?:Answer|Correct(?:\s+Answer)?|الإجابة(?:\s+الصحيحة)?|الجواب)[:.\-\s]+([A-Da-dأبجد]).*$""", RegexOption.IGNORE_CASE)
        val expRegex = Regex("""^(?:Explanation|Why|Reason|التفسير|السبب|الشرح)[:.\-]\s*(.+)$""", RegexOption.IGNORE_CASE)

        fun letterToIndex(ch: String): Int = when (ch.lowercase()) {
            "a", "أ" -> 0
            "b", "ب" -> 1
            "c", "ج" -> 2
            "d", "د" -> 3
            else -> -1
        }

        val results = mutableListOf<InteractivePracticeQuestion>()
        var currentQ = ""
        val currentOptions = mutableListOf<String>()
        var currentAnsIdx = -1
        val currentExp = StringBuilder()

        fun flush() {
            if (currentQ.isNotBlank() && currentOptions.size >= 2 && currentAnsIdx in currentOptions.indices) {
                results += InteractivePracticeQuestion(
                    id = "mcq_${results.size}_${currentQ.hashCode()}",
                    question = currentQ.trim(),
                    options = currentOptions.toList(),
                    correctOptionIndex = currentAnsIdx,
                    explanation = currentExp.toString().trim(),
                    sourcePage = primaryCite?.pageNumber,
                    sourceFileName = primaryCite?.fileName.orEmpty()
                )
            }
            currentQ = ""
            currentOptions.clear()
            currentAnsIdx = -1
            currentExp.clear()
        }

        for (line in lines) {
            if (line.isBlank()) continue
            val qm = qRegex.matchEntire(line)
            val am = ansRegex.matchEntire(line)
            val em = expRegex.matchEntire(line)
            val om = if (qm == null && am == null && em == null) optRegex.matchEntire(line) else null

            when {
                qm != null -> {
                    flush()
                    currentQ = qm.groupValues[1].trim()
                }
                am != null && currentQ.isNotBlank() -> {
                    currentAnsIdx = letterToIndex(am.groupValues[1])
                }
                em != null && currentQ.isNotBlank() -> {
                    if (currentExp.isNotEmpty()) currentExp.append(' ')
                    currentExp.append(em.groupValues[1].trim())
                }
                om != null && currentQ.isNotBlank() && currentOptions.size < 4 -> {
                    currentOptions += om.groupValues[2].trim()
                }
                currentExp.isNotEmpty() && currentQ.isNotBlank() -> {
                    currentExp.append(' ').append(line)
                }
            }
        }
        flush()
        return results.take(10)
    }

    /**
     * Generates concise, non-generic follow-up suggestions tied to the current file,
     * active interaction intent, indexing coverage, and due review state.
     */
    fun buildContextualFollowUps(
        language: AppLanguage,
        lastIntent: AssistantIntentKind?,
        activeFileName: String?,
        currentPageNumber: Int,
        isPartialCoverage: Boolean,
        dueFlashcardsCount: Int,
        weakTopicsCount: Int
    ): List<SmartTeacherFollowUp> {
        val isAr = language == AppLanguage.AR
        val fileRef = activeFileName?.take(22)
        val out = mutableListOf<SmartTeacherFollowUp>()

        when (lastIntent) {
            AssistantIntentKind.EXPLAIN -> {
                out += SmartTeacherFollowUp(
                    id = "fu_deeper",
                    label = if (isAr) "اشرح بعمق أكثر" else "Go deeper",
                    prompt = if (isAr) {
                        "اشرح النقطة السابقة بعمق أكبر مع مثال واضح${if (fileRef != null) " من $fileRef ص $currentPageNumber" else ""}."
                    } else {
                        "Explain the previous point in greater depth with a concrete example${if (fileRef != null) " from $fileRef p.$currentPageNumber" else ""}."
                    },
                    intent = AssistantIntentKind.EXPLAIN,
                    styleOverride = TutorTeachingStyle.DETAILED_ACADEMIC
                )
                out += SmartTeacherFollowUp(
                    id = "fu_quiz_prev",
                    label = if (isAr) "اختبرني في هذه الفكرة" else "Quiz me on this",
                    prompt = if (isAr) {
                        "أنشئ سؤالي اختيار من متعدد حول الفكرة التي شرحتها للتو مع الإجابة والتفسير بالصيغة:\nس1: ...\nأ) ...\nب) ...\nج) ...\nد) ...\nالإجابة: أ\nالتفسير: ..."
                    } else {
                        "Create 2 multiple-choice questions on what you just explained using:\nQ1: ...\nA) ...\nB) ...\nC) ...\nD) ...\nAnswer: A\nExplanation: ..."
                    },
                    intent = AssistantIntentKind.QA
                )
            }
            AssistantIntentKind.SUMMARIZE -> {
                out += SmartTeacherFollowUp(
                    id = "fu_flashcards_sum",
                    label = if (isAr) "حوّل الملخص لبطاقات" else "Turn into flashcards",
                    prompt = if (isAr) {
                        "حوّل النقاط الرئيسية في الملخص السابق إلى 4 بطاقات مراجعة:\nس1: ...\nج1: ..."
                    } else {
                        "Turn the key points from that summary into 4 flashcards:\nQ1: ...\nA1: ..."
                    },
                    intent = AssistantIntentKind.QA
                )
                out += SmartTeacherFollowUp(
                    id = "fu_compare_sum",
                    label = if (isAr) "قارن المفاهيم الأساسية" else "Compare key concepts",
                    prompt = if (isAr) {
                        "قارن أهم مفهومين في الملخص السابق داخل جدول Markdown مختصر."
                    } else {
                        "Compare the two most important concepts from that summary in a concise Markdown table."
                    },
                    intent = AssistantIntentKind.COMPARE
                )
            }
            AssistantIntentKind.COMPARE -> {
                out += SmartTeacherFollowUp(
                    id = "fu_mcq_compare",
                    label = if (isAr) "سؤال تطبيقي عن الفرق" else "Practice the difference",
                    prompt = if (isAr) {
                        "أنشئ سؤالين اختيار من متعدد يختبران فهم الفرق بين المفهومين السابقين بالصيغة:\nس1: ...\nأ) ...\nب) ...\nج) ...\nد) ...\nالإجابة: أ\nالتفسير: ..."
                    } else {
                        "Create 2 MCQ questions testing the difference between those concepts using:\nQ1: ...\nA) ...\nB) ...\nC) ...\nD) ...\nAnswer: A\nExplanation: ..."
                    },
                    intent = AssistantIntentKind.QA
                )
            }
            AssistantIntentKind.QA -> {
                out += SmartTeacherFollowUp(
                    id = "fu_exam_prep_qa",
                    label = if (isAr) "ركز على أسئلة الامتحان" else "Focus on exam traps",
                    prompt = if (isAr) {
                        "اذكر أهم الأخطاء الشائعة التي قد يقع فيها الطالب في هذه الأسئلة مع نصيحة سريعة لكل منها."
                    } else {
                        "Highlight the most common exam traps related to those questions with a quick tip for each."
                    },
                    intent = AssistantIntentKind.EXAM,
                    styleOverride = TutorTeachingStyle.EXAM_FOCUSED
                )
            }
            else -> {
                if (fileRef != null) {
                    out += SmartTeacherFollowUp(
                        id = "fu_page_explain",
                        label = if (isAr) "اشرح ص $currentPageNumber" else "Explain p.$currentPageNumber",
                        prompt = buildActionPrompt(
                            action = SmartTeacherAction.EXPLAIN_PAGE,
                            language = language,
                            activeFileName = activeFileName,
                            currentPageNumber = currentPageNumber,
                            isExplicitAllFiles = false
                        ),
                        intent = AssistantIntentKind.EXPLAIN
                    )
                }
            }
        }

        if (weakTopicsCount > 0 && out.size < 3) {
            out += SmartTeacherFollowUp(
                id = "fu_weak",
                label = if (isAr) "راجع نقاط الضعف ($weakTopicsCount)" else "Review weak topics ($weakTopicsCount)",
                prompt = buildActionPrompt(
                    action = SmartTeacherAction.REVIEW_WEAK,
                    language = language,
                    activeFileName = activeFileName,
                    currentPageNumber = currentPageNumber,
                    isExplicitAllFiles = false
                ),
                intent = AssistantIntentKind.EXPLAIN,
                styleOverride = TutorTeachingStyle.SIMPLE
            )
        } else if (isPartialCoverage && out.size < 3) {
            out += SmartTeacherFollowUp(
                id = "fu_indexed_summary",
                label = if (isAr) "ملخص الصفحات المفهرسة فقط" else "Summarize indexed pages",
                prompt = if (isAr) {
                    "لخّص فقط المحتوى المتوفر والمفهرس حالياً مع توضيح ما لم يُقرأ بعد."
                } else {
                    "Summarize only the currently indexed content and note clearly what has not been extracted yet."
                },
                intent = AssistantIntentKind.SUMMARIZE,
                styleOverride = TutorTeachingStyle.SIMPLE
            )
        } else if (dueFlashcardsCount == 0 && out.size < 3 && fileRef != null) {
            out += SmartTeacherFollowUp(
                id = "fu_cards",
                label = if (isAr) "بطاقات من ص $currentPageNumber" else "Flashcards from p.$currentPageNumber",
                prompt = if (isAr) {
                    "أنشئ 3 بطاقات مراجعة من الصفحة $currentPageNumber في $fileRef بالصيغة:\nس1: ...\nج1: ..."
                } else {
                    "Create 3 flashcards from page $currentPageNumber in $fileRef using:\nQ1: ...\nA1: ..."
                },
                intent = AssistantIntentKind.QA
            )
        }

        return out.distinctBy { it.id }.take(3)
    }

    /**
     * Formats an honest source label for saved flashcards scoped to the active file/page.
     * Never fabricates a page number when none is verified.
     */
    fun formatFlashcardSourceLabel(
        citationFileName: String?,
        citationPage: Int?,
        activeScopeFileName: String?,
        isExplicitAllFiles: Boolean,
        language: AppLanguage = AppLanguage.EN
    ): String = when {
        !citationFileName.isNullOrBlank() && citationPage != null && citationPage > 0 ->
            if (language == AppLanguage.AR) "$citationFileName (ص $citationPage)" else "$citationFileName (p.$citationPage)"
        !citationFileName.isNullOrBlank() -> citationFileName
        !isExplicitAllFiles && !activeScopeFileName.isNullOrBlank() -> activeScopeFileName
        isExplicitAllFiles -> if (language == AppLanguage.AR) "كل الملفات" else "All Files"
        else -> ""
    }
}
