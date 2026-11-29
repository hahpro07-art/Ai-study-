package com.example.domain.rag

import com.example.data.remote.TutorChatMessage

/**
 * Semantic intent classification for academic RAG queries.
 * Drives retrieval depth, follow-up enrichment, and evidence-sufficiency thresholds.
 */
enum class QueryIntent {
    FACTUAL,
    DEFINITION,
    COMPARISON,
    WHY_HOW,
    MULTI_STEP,
    FOLLOW_UP,
    PAGE_SPECIFIC,
    MULTI_FILE
}

data class AnalyzedQuery(
    val originalQuery: String,
    val effectiveSearchQuery: String,
    val intent: QueryIntent,
    val pageHint: Int? = null,
    val expandedTerms: List<String> = emptyList(),
    val isFollowUp: Boolean = false,
    val followUpContextTerms: List<String> = emptyList(),
    val recommendedTopK: Int = 6
)

/**
 * Deterministic academic query understanding engine for bilingual (Arabic / English) study queries.
 * Classifies intent, extracts explicit page hints, resolves short follow-up turns from recent
 * conversation context, and supplies targeted scientific cross-language expansions without
 * distorting simple factual queries.
 */
object QueryUnderstandingEngine {

    private val pageHintRegex = Regex(
        """(?:صفحة|صفحه|ص\.?|page|pg\.?|p\.)\s*#?\s*(\d{1,4})""",
        RegexOption.IGNORE_CASE
    )

    private val definitionSignals = listOf(
        "ما هو", "ما هي", "ما المقصود", "عرّف", "عرف", "تعريف", "معنى",
        "what is", "what are", "define", "definition of", "meaning of", "what does"
    )

    private val comparisonSignals = listOf(
        "قارن", "مقارنة", "الفرق بين", "فرق بين", "أوجه الشبه", "مقابل",
        "compare", "comparison", "difference between", "differences between", "versus", " vs ", "contrast"
    )

    private val whyHowSignals = listOf(
        "لماذا", "كيف", "آلية", "الية", "سبب", "أسباب", "تفسير", "فسر", "علل",
        "why ", "how does", "how do", "how is", "mechanism", "explain how", "explain why", "cause of"
    )

    private val multiStepSignals = listOf(
        "خطوات", "مراحل", "مسار", "دورة", "بالتفصيل", "احسب", "أثبت", "اشتق", "معادلة",
        "steps", "stages", "pathway", "cycle", "step by step", "derive", "calculate", "solve", "process of"
    )

    private val multiFileSignals = listOf(
        "كل الملفات", "جميع الملفات", "جميع المحاضرات", "كل المحاضرات", "عبر الملفات", "في المنهج كله",
        "all files", "across files", "across lectures", "all lectures", "entire course", "both files"
    )

    private val followUpSignals = listOf(
        "اشرح أكثر", "اشرح اكثر", "وضح أكثر", "وضح اكثر", "وضحها", "وضح ذلك", "بسطها", "بسط ذلك",
        "أعطني مثال", "اعطني مثال", "مثال عليها", "وماذا عن", "طيب", "لماذا ذلك", "كيف ذلك", "أكمل", "اكمل",
        "explain more", "elaborate", "clarify", "simplify that", "give an example", "what about",
        "and why", "continue", "tell me more", "break it down", "what does it mean", "why is that"
    )

    /**
     * Curated bilingual university-science term equivalents (Arabic <-> English).
     * Used strictly as additive retrieval signals so Arabic queries match English textbooks and vice versa.
     */
    private val bilingualScienceGlossary: List<Pair<String, List<String>>> = listOf(
        "جهد الغشاء" to listOf("membrane potential", "resting potential", "action potential"),
        "جهد الفعل" to listOf("action potential", "depolarization", "repolarization"),
        "مضخة الصوديوم" to listOf("sodium potassium pump", "na+ k+ atpase", "na/k pump"),
        "النقل النشط" to listOf("active transport", "atp"),
        "النقل السلبي" to listOf("passive transport", "diffusion"),
        "الانتشار" to listOf("diffusion", "concentration gradient"),
        "التناضح" to listOf("osmosis", "osmotic pressure", "water potential"),
        "الاسموزية" to listOf("osmolarity", "osmosis", "tonicity"),
        "العصبون" to listOf("neuron", "axon", "dendrite"),
        "المشبك العصبي" to listOf("synapse", "neurotransmitter", "synaptic"),
        "الإنزيم" to listOf("enzyme", "catalyst", "active site", "substrate"),
        "الانزيم" to listOf("enzyme", "catalyst", "active site", "substrate"),
        "التحلل السكري" to listOf("glycolysis", "pyruvate", "atp"),
        "التنفس الخلوي" to listOf("cellular respiration", "krebs cycle", "oxidative phosphorylation"),
        "الميتوكوندريا" to listOf("mitochondria", "mitochondrion", "atp"),
        "التمثيل الضوئي" to listOf("photosynthesis", "chloroplast", "calvin cycle"),
        "الحمض النووي" to listOf("dna", "rna", "nucleotide", "transcription"),
        "النسخ الوراثي" to listOf("transcription", "mrna", "rna polymerase"),
        "الترجمة" to listOf("translation", "ribosome", "codon"),
        "الانقسام المتساوي" to listOf("mitosis", "cell cycle", "chromosome"),
        "الانقسام المنصف" to listOf("meiosis", "gametes", "crossing over"),
        "الأكسدة والاختزال" to listOf("oxidation", "reduction", "redox"),
        "الاكسدة والاختزال" to listOf("oxidation", "reduction", "redox"),
        "الاتزان الكيميائي" to listOf("chemical equilibrium", "le chatelier"),
        "الإنتروبيا" to listOf("entropy", "thermodynamics", "gibbs"),
        "الانتروبيا" to listOf("entropy", "thermodynamics", "gibbs"),
        "الديناميكا الحرارية" to listOf("thermodynamics", "enthalpy", "entropy"),
        "القوة الدافعة" to listOf("electromotive force", "emf", "voltage"),
        "المجال المغناطيسي" to listOf("magnetic field", "flux", "faraday"),
        "المجال الكهربائي" to listOf("electric field", "coulomb", "gauss"),
        "التفاضل" to listOf("derivative", "differentiation", "calculus"),
        "التكامل" to listOf("integral", "integration", "calculus"),
        "المصفوفات" to listOf("matrix", "matrices", "determinant", "eigenvalue"),
        "الخوارزمية" to listOf("algorithm", "complexity", "big o"),
        "هياكل البيانات" to listOf("data structure", "linked list", "tree", "graph"),
        "الضغط الدموي" to listOf("blood pressure", "systolic", "diastolic"),
        "الدورة الدموية" to listOf("circulation", "cardiac output", "artery", "vein"),
        "الترشيح الكبيبي" to listOf("glomerular filtration", "nephron", "gfr"),
        "المناعة" to listOf("immunity", "antibody", "antigen", "lymphocyte")
    )

    fun analyze(
        rawQuery: String,
        recentHistory: List<TutorChatMessage> = emptyList()
    ): AnalyzedQuery {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) {
            return AnalyzedQuery(
                originalQuery = "",
                effectiveSearchQuery = "",
                intent = QueryIntent.FACTUAL,
                recommendedTopK = 5
            )
        }

        val lower = trimmed.lowercase()
        val norm = RagRetriever.normalizeForSearch(trimmed)
        val pageHint = pageHintRegex.find(trimmed)?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?.takeIf { it > 0 }

        val wordsCount = norm.split(' ').count { it.length >= 2 }
        val isShortPronounFollowUp = recentHistory.isNotEmpty() &&
            wordsCount <= 5 &&
            (followUpSignals.any { lower.contains(it) || norm.contains(RagRetriever.normalizeForSearch(it)) } ||
                lower.startsWith("why") || lower.startsWith("how") || lower.startsWith("لماذا") || lower.startsWith("كيف"))

        val intent = when {
            pageHint != null -> QueryIntent.PAGE_SPECIFIC
            multiFileSignals.any { lower.contains(it) } -> QueryIntent.MULTI_FILE
            comparisonSignals.any { lower.contains(it) } -> QueryIntent.COMPARISON
            isShortPronounFollowUp -> QueryIntent.FOLLOW_UP
            multiStepSignals.any { lower.contains(it) } -> QueryIntent.MULTI_STEP
            definitionSignals.any { lower.contains(it) } -> QueryIntent.DEFINITION
            whyHowSignals.any { lower.contains(it) } -> QueryIntent.WHY_HOW
            else -> QueryIntent.FACTUAL
        }

        val followUpContextTerms = if (intent == QueryIntent.FOLLOW_UP) {
            extractFollowUpAnchorTerms(recentHistory)
        } else {
            emptyList()
        }

        val expandedTerms = extractBilingualExpansions(trimmed, norm)

        val effectiveQuery = buildString {
            append(trimmed)
            if (followUpContextTerms.isNotEmpty()) {
                append(' ')
                append(followUpContextTerms.joinToString(" "))
            }
        }.trim()

        val recommendedTopK = when (intent) {
            QueryIntent.COMPARISON -> 8
            QueryIntent.MULTI_STEP -> 7
            QueryIntent.MULTI_FILE -> 9
            QueryIntent.PAGE_SPECIFIC -> 6
            QueryIntent.WHY_HOW -> 6
            QueryIntent.DEFINITION -> 5
            QueryIntent.FOLLOW_UP -> 6
            QueryIntent.FACTUAL -> 5
        }

        return AnalyzedQuery(
            originalQuery = trimmed,
            effectiveSearchQuery = effectiveQuery,
            intent = intent,
            pageHint = pageHint,
            expandedTerms = expandedTerms,
            isFollowUp = intent == QueryIntent.FOLLOW_UP,
            followUpContextTerms = followUpContextTerms,
            recommendedTopK = recommendedTopK
        )
    }

    private fun extractFollowUpAnchorTerms(recentHistory: List<TutorChatMessage>): List<String> {
        val lastUser = recentHistory.lastOrNull { it.senderRole == "USER" }?.content.orEmpty()
        val lastTutor = recentHistory.lastOrNull { it.senderRole == "TUTOR" }?.content.orEmpty()
        val source = if (lastUser.isNotBlank()) lastUser else lastTutor.take(240)
        if (source.isBlank()) return emptyList()
        return RagRetriever.normalizeForSearch(source)
            .split(' ')
            .filter { it.length >= 3 }
            .distinct()
            .take(6)
    }

    private fun extractBilingualExpansions(rawQuery: String, normalizedQuery: String): List<String> {
        val expansions = linkedSetOf<String>()
        val lower = rawQuery.lowercase()
        for ((arTerm, enEquivalents) in bilingualScienceGlossary) {
            val arNorm = RagRetriever.normalizeForSearch(arTerm)
            val matchesArabic = arNorm.isNotBlank() && normalizedQuery.contains(arNorm)
            val matchesEnglish = enEquivalents.any { eq -> lower.contains(eq.lowercase()) }
            if (matchesArabic) {
                expansions.addAll(enEquivalents)
            } else if (matchesEnglish) {
                expansions.add(arTerm)
            }
        }
        return expansions.take(8)
    }
}
