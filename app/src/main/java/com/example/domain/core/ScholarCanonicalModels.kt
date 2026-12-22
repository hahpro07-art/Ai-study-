package com.example.domain.core

/**
 * Canonical 8-state processing lifecycle for every uploaded document/page pipeline.
 * Ensures ScholarAI reports truthful progress (never claiming full completion when pages
 * are still pending, warned, or failed and resumable).
 */
enum class ProcessingLifecycleStatus(
    val storageKey: String,
    val labelAr: String,
    val labelEn: String,
    val isTerminal: Boolean,
    val isSearchable: Boolean
) {
    WAITING(
        storageKey = "WAITING",
        labelAr = "قيد الانتظار",
        labelEn = "Waiting",
        isTerminal = false,
        isSearchable = false
    ),
    EXTRACTING(
        storageKey = "EXTRACTING",
        labelAr = "جارٍ الاستخراج",
        labelEn = "Extracting",
        isTerminal = false,
        isSearchable = false
    ),
    ANALYZING(
        storageKey = "ANALYZING",
        labelAr = "جارٍ التحليل",
        labelEn = "Analyzing",
        isTerminal = false,
        isSearchable = true
    ),
    INDEXING(
        storageKey = "INDEXING",
        labelAr = "جارٍ الفهرسة",
        labelEn = "Indexing",
        isTerminal = false,
        isSearchable = true
    ),
    PARTIALLY_READY(
        storageKey = "PARTIALLY_READY",
        labelAr = "جاهز جزئياً",
        labelEn = "Partially Ready",
        isTerminal = false,
        isSearchable = true
    ),
    COMPLETED(
        storageKey = "COMPLETED",
        labelAr = "مكتمل",
        labelEn = "Complete",
        isTerminal = true,
        isSearchable = true
    ),
    COMPLETED_WITH_WARNINGS(
        storageKey = "COMPLETED_WITH_WARNINGS",
        labelAr = "مكتمل مع تحذيرات",
        labelEn = "Complete with Warnings",
        isTerminal = true,
        isSearchable = true
    ),
    FAILED_RESUMABLE(
        storageKey = "FAILED_RESUMABLE",
        labelAr = "فشل قابل للاستئناف",
        labelEn = "Resumable Failure",
        isTerminal = true,
        isSearchable = false
    );

    fun label(isArabic: Boolean): String = if (isArabic) labelAr else labelEn

    companion object {
        /**
         * Resolves a truthful status from raw stored stage string + page counts.
         * Never returns [COMPLETED] if any page failed or remains unprocessed.
         */
        fun resolveTruthfulStatus(
            rawStatus: String?,
            totalPages: Int,
            processedPages: Int,
            failedPages: Int,
            ocrPendingPages: Int
        ): ProcessingLifecycleStatus {
            val normalized = rawStatus?.trim()?.uppercase().orEmpty()
            return when {
                normalized in setOf("FAILED", "ERROR", "FAILED_RESUMABLE") -> FAILED_RESUMABLE
                normalized in setOf("PENDING", "QUEUED", "WAITING") -> {
                    if (processedPages > 0) PARTIALLY_READY else WAITING
                }
                normalized in setOf("EXTRACTING", "OCR", "READING") -> {
                    if (processedPages > 0) PARTIALLY_READY else EXTRACTING
                }
                normalized in setOf("ANALYZING", "MAPPING") -> ANALYZING
                normalized in setOf("INDEXING", "EMBEDDING", "CHUNKING") -> INDEXING
                normalized in setOf("PARTIAL", "PARTIALLY_READY", "IN_PROGRESS", "RUNNING") -> PARTIALLY_READY
                failedPages > 0 || ocrPendingPages > 0 -> {
                    if (processedPages > 0) COMPLETED_WITH_WARNINGS else FAILED_RESUMABLE
                }
                totalPages > 0 && processedPages in 1 until totalPages -> PARTIALLY_READY
                normalized in setOf("COMPLETED", "READY", "DONE") -> COMPLETED
                normalized == "COMPLETED_WITH_WARNINGS" -> COMPLETED_WITH_WARNINGS
                processedPages > 0 -> PARTIALLY_READY
                else -> WAITING
            }
        }
    }
}

/**
 * Explicit source provenance badge contract for every Central Assistant response.
 * Prevents silently blending model general knowledge with user-uploaded study files.
 */
enum class AnswerSourceProvenance(
    val storageKey: String,
    val badgeAr: String,
    val badgeEn: String,
    val disclosureAr: String,
    val disclosureEn: String
) {
    DOCUMENT_GROUNDED(
        storageKey = "DOCUMENT_GROUNDED",
        badgeAr = "مستند إلى ملفاتك",
        badgeEn = "From Your Files",
        disclosureAr = "هذه الإجابة مبنية على المقاطع المستخرجة من موادك المرفوعة.",
        disclosureEn = "Grounded in excerpts extracted from your uploaded materials."
    ),
    GENERAL_MODEL_KNOWLEDGE(
        storageKey = "GENERAL_MODEL_KNOWLEDGE",
        badgeAr = "معرفة عامة من Gemini",
        badgeEn = "General AI Knowledge",
        disclosureAr = "لم تتوفر أدلة كافية في ملفاتك؛ هذا الشرح من المعرفة العامة للنموذج ولا يُنسب إلى مقررك.",
        disclosureEn = "Sufficient evidence was not found in your files; this comes from general model knowledge."
    ),
    MIXED_CONTENT(
        storageKey = "MIXED_CONTENT",
        badgeAr = "محتوى مختلط (ملفات + عامة)",
        badgeEn = "Mixed (Files + General)",
        disclosureAr = "تجمع هذه الإجابة بين مراجع من ملفاتك وإضافات توضيحية من المعرفة العامة.",
        disclosureEn = "Combines citations from your files with supplementary general knowledge."
    ),
    CONFLICT_DETECTED(
        storageKey = "CONFLICT_DETECTED",
        badgeAr = "تعارض مرصود",
        badgeEn = "Conflict Detected",
        disclosureAr = "رُصد اختلاف بين ما ورد في ملفك والمعرفة العامة؛ تم عرض الطرفين بوضوح دون دمجهما صامتاً.",
        disclosureEn = "A discrepancy was found between your file and general knowledge; both are shown explicitly."
    );

    fun badge(isArabic: Boolean): String = if (isArabic) badgeAr else badgeEn
    fun disclosure(isArabic: Boolean): String = if (isArabic) disclosureAr else disclosureEn
}

/**
 * Unified intent kinds routed by the Central Assistant (Phase 4 & Phase 5).
 */
enum class AssistantIntentKind(
    val storageKey: String,
    val labelAr: String,
    val labelEn: String
) {
    EXPLAIN("EXPLAIN", "شرح تفصيلي", "Detailed Explanation"),
    COMPARE("COMPARE", "مقارنة", "Comparison Table"),
    EXAM("EXAM", "امتحان تفاعلي", "Interactive Exam"),
    SUMMARIZE("SUMMARIZE", "تلخيص", "Summary"),
    EQUATIONS("EQUATIONS", "معادلات ورموز", "Equations & Symbols"),
    QA("QA", "أسئلة وأجوبة", "Q&A"),
    FILE_ANALYSIS("FILE_ANALYSIS", "تحليل ملف", "File Analysis"),
    FREE_FORM("FREE_FORM", "طلب حر", "General Request");

    fun label(isArabic: Boolean): String = if (isArabic) labelAr else labelEn
}

/**
 * Logical query scope preventing cross-subject contamination while enabling unified global search.
 */
sealed class KnowledgeQueryScope {
    data class SubjectOnly(val subjectId: String, val scopeFileId: String? = null) : KnowledgeQueryScope()
    data class SpecificFile(val subjectId: String, val fileId: String, val sectionId: String? = null) : KnowledgeQueryScope()
    data object AllSubjectsGlobal : KnowledgeQueryScope()
}
