package com.example.domain.intelligence

import com.example.data.backup.BackupJsonCodec.intVal
import com.example.data.backup.BackupJsonCodec.strVal
import com.example.data.backup.MiniJsonParser
import com.example.data.local.DuplicateInfoCategory
import com.example.data.local.TeachingDuplicateInfoEntity
import com.example.data.local.TeachingLearningProgressEntity
import com.example.data.local.TeachingSectionProgressEntity
import com.example.data.local.TeachingSectionStatus
import com.example.data.local.TopicExplanationEntity
import com.example.domain.assistant.InteractivePracticeQuestion
import java.security.MessageDigest

/**
 * Deterministic parsed representation of a Deep Topic Teaching explanation.
 * Guarantees stable IDs (`sectionId`, `subsectionId`, `blockId`) across sessions
 * and NEVER modifies, strips, or deletes original generated markdown content.
 */
data class ParsedTeachingBlock(
    val blockId: String,
    val sectionId: String,
    val subsectionId: String,
    val blockIndex: Int,
    val globalOrder: Int,
    val markdown: String,
    val normalizedText: String,
    val blockHash: String
)

data class ParsedTeachingSubsection(
    val subsectionId: String,
    val sectionId: String,
    val subsectionIndex: Int,
    val title: String,
    val blocks: List<ParsedTeachingBlock>
)

internal object TopicPractice {
    private const val marker = "KNOWRA_CHECK"

    fun extract(raw: String, pages: List<Int>): Pair<String, String> {
        val lines = raw.lines()
        val checks = lines.filter { it.trimStart().startsWith(marker) }
        if (checks.isEmpty()) return raw to ""
        val lesson = lines.filterNot { it.trimStart().startsWith(marker) }.joinToString("\n").trim()
        val line = checks.singleOrNull()?.trim().orEmpty()
        val page = parse(line)?.sourcePage
        return lesson to if (page != null && page in pages) line else ""
    }

    fun parse(line: String): InteractivePracticeQuestion? {
        if (line.isBlank() || line.length > 1800) return null
        val parts = line.split('|').map { it.trim() }
        if (parts.size !in listOf(7, 9) || parts.first() != marker || parts.any { it.isBlank() }) return null
        val page = parts[1].toIntOrNull()?.takeIf { it > 0 } ?: return null
        val options = parts.subList(3, parts.size - 2)
        if (options.distinctBy { it.lowercase() }.size != options.size) return null
        if (options.size == 2 && options != listOf("صح", "خطأ") &&
            com.example.core.AppLanguage.entries.none {
                it != com.example.core.AppLanguage.SYSTEM &&
                    it.yes.equals(options[0], ignoreCase = true) && it.no.equals(options[1], ignoreCase = true)
            }) return null
        val correct = parts[parts.lastIndex - 1].toIntOrNull()?.takeIf { it in 1..options.size } ?: return null
        return InteractivePracticeQuestion("topic_${line.hashCode()}", parts[2], options, correct - 1, parts.last(), page)
    }
}

data class ParsedTeachingSection(
    val sectionId: String,
    val sectionIndex: Int,
    val title: String,
    val pageRangeLabel: String,
    val rawMarkdown: String,
    val subsections: List<ParsedTeachingSubsection>,
    val practice: InteractivePracticeQuestion? = null
) {
    val allBlocks: List<ParsedTeachingBlock>
        get() = subsections.flatMap { it.blocks }
}

data class ParsedDeepExplanation(
    val explanationId: String,
    val contentHash: String,
    val sections: List<ParsedTeachingSection>
) {
    val allBlocks: List<ParsedTeachingBlock>
        get() = sections.flatMap { it.allBlocks }
}

enum class EffectiveSectionState {
    NOT_STARTED,
    IN_PROGRESS,
    COMPLETED,
    LAST_STOPPING_POINT
}

data class TopicProgressSummary(
    val totalSections: Int,
    val completedSections: Int,
    val inProgressSections: Int,
    val activeStoppingPoint: TeachingLearningProgressEntity?
) {
    val completionPercent: Int
        get() = if (totalSections <= 0) 0 else ((completedSections * 100) / totalSections).coerceIn(0, 100)
}

/**
 * Parses a cached or freshly generated [TopicExplanationEntity] into stable sections,
 * subsections (`###` / `####`), and paragraph/list/formula blocks while keeping original
 * markdown content 100% intact. Pure Kotlin — works identically on Android and JVM tests.
 */
object DeepTeachingStructureParser {

    private val H2_REGEX = Regex("^##\\s+(.+)$")
    private val H3_OR_H4_REGEX = Regex("^#{3,4}\\s+(.+)$")

    fun parse(explanation: TopicExplanationEntity): ParsedDeepExplanation {
        val rawSections = extractRawSections(explanation).let { sections ->
            // Old cached versions may carry the retired generated appendix.
            if (explanation.workflowType == "TOPIC" && sections.size > 1 &&
                sections.last().title.trim() == DeepTopicTeachingEngine.RELATED_TOPICS_SECTION_TITLE
            ) sections.dropLast(1) else sections
        }
        var globalBlockCounter = 0

        val parsedSections = rawSections.mapIndexed { sIdx, raw ->
            val sectionId = "sec_$sIdx"
            val lesson = if (explanation.workflowType == "TOPIC" || explanation.workflowType == "PAGE") {
                com.example.domain.assistant.AcademicResponseFormatter.directOpening(raw.contentMarkdown)
            } else raw.contentMarkdown
            val subsections = splitIntoSubsections(
                sectionId = sectionId,
                sectionMarkdown = lesson,
                nextGlobalOrder = { globalBlockCounter++ }
            )
            ParsedTeachingSection(
                sectionId = sectionId,
                sectionIndex = sIdx,
                title = raw.title.ifBlank { explanation.title },
                pageRangeLabel = raw.pageRangeLabel,
                rawMarkdown = lesson,
                subsections = subsections,
                practice = TopicPractice.parse(raw.practiceLine)
            )
        }

        val hashInput = buildString {
            append(explanation.explanationId).append('|')
            parsedSections.forEach { sec ->
                append(sec.sectionId).append(':').append(sec.title).append('|')
                sec.allBlocks.forEach { blk ->
                    append(blk.blockId).append('=').append(blk.blockHash).append(';')
                }
            }
        }

        return ParsedDeepExplanation(
            explanationId = explanation.explanationId,
            contentHash = sha256Short(hashInput),
            sections = parsedSections
        )
    }

    private data class RawSectionSpec(
        val title: String,
        val pageRangeLabel: String,
        val contentMarkdown: String,
        val practiceLine: String = ""
    )

    private fun extractRawSections(explanation: TopicExplanationEntity): List<RawSectionSpec> {
        val decoded = decodeSectionsPureKotlin(explanation.sectionsJson)
        if (decoded.size >= 2 || decoded.singleOrNull()?.practiceLine?.isNotBlank() == true) {
            return decoded.map { sec ->
                val cleanedBody = stripLeadingDuplicateH2(sec.contentMarkdown, sec.title)
                RawSectionSpec(
                    title = sec.title.ifBlank { extractFirstHeading(sec.contentMarkdown) ?: explanation.title },
                    pageRangeLabel = sec.pageRangeLabel,
                    contentMarkdown = cleanedBody,
                    practiceLine = sec.practiceLine
                )
            }
        }
        // Fallback: split fullMarkdown by `## ` headings (covers Workflow A pages or single-section legacy cache)
        val sourceMarkdown = if (decoded.size == 1 && decoded.first().contentMarkdown.isNotBlank()) {
            decoded.first().contentMarkdown
        } else {
            explanation.fullMarkdown
        }
        val splitByH2 = splitMarkdownByH2(sourceMarkdown, explanation.title)
        if (splitByH2.isNotEmpty()) return splitByH2

        return listOf(
            RawSectionSpec(
                title = explanation.title,
                pageRangeLabel = "",
                contentMarkdown = sourceMarkdown.trim()
            )
        )
    }

    private fun decodeSectionsPureKotlin(sectionsJson: String): List<DeepTeachingSection> {
        if (sectionsJson.isBlank() || sectionsJson == "[]") return emptyList()
        return runCatching {
            val arr = MiniJsonParser(sectionsJson).parseValue() as? List<*> ?: return emptyList()
            arr.mapIndexedNotNull { idx, item ->
                val m = item as? Map<*, *> ?: return@mapIndexedNotNull null
                val md = m.strVal("contentMarkdown")
                if (md.isBlank()) return@mapIndexedNotNull null
                DeepTeachingSection(
                    sectionIndex = m.intVal("sectionIndex", idx),
                    title = m.strVal("title"),
                    pageRangeLabel = m.strVal("pageRangeLabel"),
                    contentMarkdown = md,
                    practiceLine = m.strVal("practiceLine"),
                    coveredBlockIds = (m["coveredBlockIds"] as? List<*>)?.mapNotNull { it?.toString() }.orEmpty()
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun splitMarkdownByH2(markdown: String, fallbackTitle: String): List<RawSectionSpec> {
        val lines = markdown.replace("\r\n", "\n").lines()
        val result = mutableListOf<RawSectionSpec>()
        var currentTitle = ""
        val currentLines = mutableListOf<String>()
        var inFence = false

        fun flush() {
            val body = currentLines.joinToString("\n").trim()
            if (body.isNotEmpty() || currentTitle.isNotBlank()) {
                result.add(
                    RawSectionSpec(
                        title = currentTitle.ifBlank { fallbackTitle },
                        pageRangeLabel = "",
                        contentMarkdown = body
                    )
                )
            }
            currentLines.clear()
        }

        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.startsWith("```") || trimmed.startsWith("$$")) {
                if (trimmed.startsWith("```")) inFence = !inFence
                currentLines.add(line)
                continue
            }
            val h2Match = if (!inFence) H2_REGEX.matchEntire(trimmed) else null
            if (h2Match != null) {
                if (currentLines.any { it.isNotBlank() } || currentTitle.isNotBlank()) {
                    flush()
                }
                currentTitle = cleanHeadingLabel(h2Match.groupValues[1])
            } else {
                currentLines.add(line)
            }
        }
        flush()
        return result
    }

    private fun stripLeadingDuplicateH2(markdown: String, sectionTitle: String): String {
        val lines = markdown.replace("\r\n", "\n").lines()
        val firstNonBlankIdx = lines.indexOfFirst { it.isNotBlank() }
        if (firstNonBlankIdx < 0) return markdown.trim()
        val firstTrimmed = lines[firstNonBlankIdx].trim()
        val match = H2_REGEX.matchEntire(firstTrimmed)
        return if (match != null && sectionTitle.isNotBlank()) {
            lines.drop(firstNonBlankIdx + 1).joinToString("\n").trim()
        } else {
            markdown.trim()
        }
    }

    private fun extractFirstHeading(markdown: String): String? {
        return markdown.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.startsWith("#") }
            ?.trimStart('#')
            ?.trim()
            ?.takeIf { it.isNotBlank() }
    }

    private fun splitIntoSubsections(
        sectionId: String,
        sectionMarkdown: String,
        nextGlobalOrder: () -> Int
    ): List<ParsedTeachingSubsection> {
        val lines = sectionMarkdown.replace("\r\n", "\n").lines()
        val rawSubs = mutableListOf<Pair<String, String>>()
        var currentSubTitle = ""
        val buffer = mutableListOf<String>()
        var inFence = false

        fun flushSub() {
            val body = buffer.joinToString("\n").trim()
            if (body.isNotEmpty() || currentSubTitle.isNotBlank()) {
                rawSubs.add(currentSubTitle to body)
            }
            buffer.clear()
        }

        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.startsWith("```")) {
                inFence = !inFence
                buffer.add(line)
                continue
            }
            val h3Match = if (!inFence) H3_OR_H4_REGEX.matchEntire(trimmed) else null
            if (h3Match != null) {
                if (buffer.any { it.isNotBlank() } || currentSubTitle.isNotBlank()) {
                    flushSub()
                }
                currentSubTitle = cleanHeadingLabel(h3Match.groupValues[1])
            } else {
                buffer.add(line)
            }
        }
        flushSub()

        if (rawSubs.isEmpty()) {
            rawSubs.add("" to sectionMarkdown.trim())
        }

        return rawSubs.mapIndexed { subIdx, (subTitle, body) ->
            val subsectionId = "${sectionId}_sub_$subIdx"
            val blockMarkdowns = splitSubsectionBodyIntoBlocks(body)
            val blocks = blockMarkdowns.mapIndexed { blkIdx, md ->
                val blockId = "${subsectionId}_blk_$blkIdx"
                val norm = AdjacentSectionDuplicateDetector.normalizeForComparison(md)
                ParsedTeachingBlock(
                    blockId = blockId,
                    sectionId = sectionId,
                    subsectionId = subsectionId,
                    blockIndex = blkIdx,
                    globalOrder = nextGlobalOrder(),
                    markdown = md,
                    normalizedText = norm,
                    blockHash = sha256Short(md)
                )
            }
            ParsedTeachingSubsection(
                subsectionId = subsectionId,
                sectionId = sectionId,
                subsectionIndex = subIdx,
                title = subTitle,
                blocks = blocks
            )
        }
    }

    /**
     * Splits a subsection markdown string into logical educational blocks (paragraphs,
     * bullet lists, tables, standalone `$$...$$` formulas, fenced code blocks) without
     * ever breaking a table, formula, or code block in half.
     */
    private fun splitSubsectionBodyIntoBlocks(body: String): List<String> {
        if (body.isBlank()) return emptyList()
        val lines = body.lines()
        val blocks = mutableListOf<String>()
        val current = mutableListOf<String>()
        var inCodeFence = false
        var inMathBlock = false

        fun flushBlock() {
            val text = current.joinToString("\n").trim()
            val visible = text.filterNot { it.isWhitespace() || it.category == CharCategory.FORMAT }
            if (visible.isNotEmpty() && visible !in setOf("---", "***", "___", "**", "##", "###", "####")) blocks.add(text)
            current.clear()
        }

        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.startsWith("```")) {
                inCodeFence = !inCodeFence
                current.add(line)
                continue
            }
            if (!inCodeFence && trimmed == "$$") {
                inMathBlock = !inMathBlock
                current.add(line)
                continue
            }
            if (!inCodeFence && !inMathBlock && trimmed.isEmpty()) {
                flushBlock()
            } else {
                current.add(line)
            }
        }
        flushBlock()
        return blocks
    }

    private fun cleanHeadingLabel(raw: String): String =
        raw.replace("**", "").replace("__", "").trim()

    internal fun sha256Short(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }
}

/**
 * Pure-Kotlin high-precision adjacent-section duplicate information detector.
 *
 * Strictly compares each block in `section[i]` ONLY against `section[i - 1]` (immediately preceding section).
 * Applies conservative scientific novelty safeguards so shared terminology paired with new mechanisms,
 * equations, clinical applications, or exceptions (e.g. Osmosis definition vs Osmosis in Red Blood Cells)
 * is classified as `NEW_INFORMATION` or `REFERENCE_ONLY` and NEVER flagged or hidden.
 */
object AdjacentSectionDuplicateDetector {

    private val CITATION_REGEX = Regex("\\[[^\\]]{2,90}\\]")
    private val MARKDOWN_DECORATION_REGEX = Regex("[*_`~>#]+")
    private val ARABIC_DIACRITICS_REGEX = Regex("[\\u064B-\\u065F\\u0670\\u0640]")
    private val NON_WORD_REGEX = Regex("[^\\p{L}\\p{Nd}\\s]")
    private val MULTISPACE_REGEX = Regex("\\s+")
    private val FORMULA_OR_NUMBER_REGEX = Regex("(\\${'$'}.*?\\${'$'}|\\b\\d+(?:[.,]\\d+)?\\s*(?:%|mg|ml|mmhg|mol|mM|kPa|°C|nm|µm|atm|mV|Hz|kg|g|L)?\\b|[A-Za-z0-9]+\\s*=\\s*[A-Za-z0-9]+)")

    private val STOP_WORDS = setOf(
        // English stop words
        "the", "a", "an", "is", "are", "was", "were", "be", "been", "being",
        "of", "in", "to", "for", "with", "on", "at", "from", "by", "about",
        "as", "into", "like", "through", "after", "over", "between", "out",
        "against", "during", "without", "before", "under", "around", "among",
        "and", "or", "but", "if", "then", "else", "when", "where", "while",
        "that", "this", "these", "those", "it", "its", "they", "their", "them",
        "we", "our", "you", "your", "can", "may", "might", "will", "would",
        "should", "could", "have", "has", "had", "do", "does", "did", "also",
        "very", "more", "most", "such", "than", "which", "who", "whom", "whose",
        "refers", "called", "known", "defined", "means", "process", "term",
        // Arabic stop words
        "في", "من", "على", "الي", "عن", "مع", "او", "و", "ان", "انها", "انه",
        "هو", "هي", "هم", "هن", "هذا", "هذه", "ذلك", "تلك", "التي", "الذي",
        "الذين", "اللواتي", "كما", "حيث", "بين", "خلال", "عند", "بعد", "قبل",
        "تحت", "فوق", "حول", "ضد", "دون", "غير", "كان", "كانت", "يكون", "تكون",
        "قد", "لقد", "لم", "لن", "لا", "ما", "ماذا", "كيف", "لماذا", "كل", "بعض",
        "اي", "ايضا", "جدا", "اكثر", "اقل", "مثل", "بشكل", "بطريقه", "يعرف", "تعرف",
        "يشير", "تشير", "يعني", "تعني", "عمليه", "بانه", "بانها", "بان"
    )

    private val EXTENSION_OR_CONTRAST_MARKERS = setOf(
        "however", "whereas", "although", "except", "exception", "unlike", "contrast",
        "clinical", "clinically", "pathology", "disease", "syndrome", "treatment",
        "hypotonic", "hypertonic", "isotonic", "hemolysis", "lysis", "crenation",
        "erythrocytes", "example", "for", "application", "equation", "formula",
        "باستثناء", "استثناء", "عكس", "مقارنه", "سريري", "سريريا", "مرض", "علاج",
        "انحلال", "انكماش", "تطبيق", "مثال", "معادله", "قانون", "بينما", "ولكن", "لكن"
    )

    fun analyze(
        parsed: ParsedDeepExplanation,
        subjectId: String,
        nowMillis: Long = System.currentTimeMillis()
    ): List<TeachingDuplicateInfoEntity> {
        if (parsed.sections.size < 2) return emptyList()

        val findings = mutableListOf<TeachingDuplicateInfoEntity>()

        for (sIdx in 1 until parsed.sections.size) {
            val prevSection = parsed.sections[sIdx - 1]
            val currSection = parsed.sections[sIdx]
            val prevBlocks = prevSection.allBlocks
            if (prevBlocks.isEmpty()) continue

            val prevSectionAllTokens = prevBlocks.flatMap { tokenizeSubstantive(it.normalizedText) }.toHashSet()
            val prevSectionFormulas = prevBlocks.flatMap { extractFormulaTokens(it.markdown) }.toHashSet()
            val prevBlockTokenCache = prevBlocks.map { blk ->
                Triple(blk, tokenizeSubstantive(blk.normalizedText), buildBigrams(tokenizeSubstantive(blk.normalizedText)))
            }

            for (currBlock in currSection.allBlocks) {
                val currTokens = tokenizeSubstantive(currBlock.normalizedText)
                // Do not flag headings, ultra-short labels, or bare equation tags
                if (currBlock.normalizedText.length < 28 || currTokens.size < 5) continue

                val currTokenSet = currTokens.toHashSet()
                val currBigrams = buildBigrams(currTokens)
                val currFormulas = extractFormulaTokens(currBlock.markdown)
                val hasNewFormulaOrQuantity = currFormulas.any { it !in prevSectionFormulas }

                // Find best matching block in the IMMEDIATELY PRECEDING section only
                var bestMatch: Triple<ParsedTeachingBlock, Float, MatchMetrics>? = null

                for ((prevBlk, prevTokens, prevBigrams) in prevBlockTokenCache) {
                    if (prevTokens.size < 4) continue
                    val metrics = computePairMetrics(
                        currNorm = currBlock.normalizedText,
                        prevNorm = prevBlk.normalizedText,
                        currTokens = currTokenSet,
                        prevTokens = prevTokens.toHashSet(),
                        currBigrams = currBigrams,
                        prevBigrams = prevBigrams,
                        prevSectionAllTokens = prevSectionAllTokens
                    )
                    val score = metrics.compositeScore
                    if (bestMatch == null || score > bestMatch.second) {
                        bestMatch = Triple(prevBlk, score, metrics)
                    }
                }

                val matched = bestMatch ?: continue
                val prevBlk = matched.first
                val m = matched.third

                val classification = classifyPair(
                    metrics = m,
                    currTokenSet = currTokenSet,
                    hasNewFormulaOrQuantity = hasNewFormulaOrQuantity
                ) ?: continue

                // Only persist visible indicator categories (EXACT, SEMANTIC, PARTIALLY_REPEATED)
                if (!DuplicateInfoCategory.isVisibleIndicator(classification.category)) continue

                findings.add(
                    TeachingDuplicateInfoEntity(
                        id = "${parsed.explanationId}::${currSection.sectionId}::${currBlock.blockId}",
                        explanationId = parsed.explanationId,
                        subjectId = subjectId,
                        contentHash = parsed.contentHash,
                        currentSectionId = currSection.sectionId,
                        currentSubsectionId = currBlock.subsectionId,
                        currentBlockId = currBlock.blockId,
                        originalSectionId = prevSection.sectionId,
                        originalSectionTitle = prevSection.title,
                        originalSubsectionId = prevBlk.subsectionId,
                        originalBlockId = prevBlk.blockId,
                        duplicateType = classification.category,
                        confidence = classification.confidence,
                        explanation = classification.reason,
                        matchedExcerpt = prevBlk.markdown.replace('\n', ' ').trim().take(160),
                        analysisSource = "HYBRID_LOCAL",
                        updatedAtMillis = nowMillis
                    )
                )
            }
        }
        return findings
    }

    private data class MatchMetrics(
        val exactNormalized: Boolean,
        val containment: Float,       // |curr ∩ prevBlk| / |curr|
        val jaccard: Float,           // |curr ∩ prevBlk| / |curr ∪ prevBlk|
        val bigramContainment: Float, // |currBi ∩ prevBi| / |currBi|
        val sectionNovelty: Float,    // |curr - prevSectionAll| / |curr|
        val sharedTokenCount: Int,
        val compositeScore: Float
    )

    private data class PairClassification(
        val category: String,
        val confidence: Float,
        val reason: String
    )

    private fun computePairMetrics(
        currNorm: String,
        prevNorm: String,
        currTokens: Set<String>,
        prevTokens: Set<String>,
        currBigrams: Set<String>,
        prevBigrams: Set<String>,
        prevSectionAllTokens: Set<String>
    ): MatchMetrics {
        val exactNorm = currNorm == prevNorm ||
            (currNorm.length >= 40 && prevNorm.contains(currNorm))
        val intersection = currTokens.count { it in prevTokens }
        val union = (currTokens.size + prevTokens.size - intersection).coerceAtLeast(1)
        val containment = intersection.toFloat() / currTokens.size.coerceAtLeast(1).toFloat()
        val jaccard = intersection.toFloat() / union.toFloat()
        val bigramInter = if (currBigrams.isEmpty()) 0 else currBigrams.count { it in prevBigrams }
        val bigramContainment = if (currBigrams.isEmpty()) 0f else bigramInter.toFloat() / currBigrams.size.toFloat()
        val novelInSection = currTokens.count { it !in prevSectionAllTokens }
        val sectionNovelty = novelInSection.toFloat() / currTokens.size.coerceAtLeast(1).toFloat()
        val composite = (0.48f * containment) + (0.28f * jaccard) + (0.24f * bigramContainment)

        return MatchMetrics(
            exactNormalized = exactNorm,
            containment = containment,
            jaccard = jaccard,
            bigramContainment = bigramContainment,
            sectionNovelty = sectionNovelty,
            sharedTokenCount = intersection,
            compositeScore = composite
        )
    }

    private fun classifyPair(
        metrics: MatchMetrics,
        currTokenSet: Set<String>,
        hasNewFormulaOrQuantity: Boolean
    ): PairClassification? {
        // 1. Exact duplicate (verbatim or near-verbatim repeat with virtually zero new content)
        if (metrics.exactNormalized ||
            (metrics.containment >= 0.88f && metrics.bigramContainment >= 0.68f && metrics.sectionNovelty <= 0.12f && !hasNewFormulaOrQuantity)
        ) {
            val conf = if (metrics.exactNormalized) 0.98f else (0.86f + 0.12f * metrics.containment).coerceIn(0.88f, 0.97f)
            return PairClassification(
                category = DuplicateInfoCategory.EXACT_DUPLICATE,
                confidence = conf,
                reason = "Exact or near-verbatim repetition of an explanation from the immediately preceding section."
            )
        }

        val hasContrastOrExtension = currTokenSet.any { it in EXTENSION_OR_CONTRAST_MARKERS }

        // Scientific novelty safeguard: if the block introduces substantial new concepts, equations,
        // quantitative data, or clinical/mechanistic extensions, NEVER treat it as a full duplicate!
        if (metrics.sectionNovelty >= 0.55f) {
            return null // NEW_INFORMATION or REFERENCE_ONLY
        }
        if (hasNewFormulaOrQuantity && metrics.sectionNovelty >= 0.25f) {
            return null // Introduces new quantitative/mathematical content
        }
        if (hasContrastOrExtension && metrics.sectionNovelty >= 0.35f) {
            return null // Introduces new exception/clinical application/mechanism
        }

        // 2. High-confidence Semantic Duplicate (same definition/mechanism/explanation paraphrased)
        if (!hasNewFormulaOrQuantity &&
            metrics.sharedTokenCount >= 4 &&
            metrics.sectionNovelty <= 0.28f &&
            (
                (metrics.containment >= 0.70f && (metrics.jaccard >= 0.42f || metrics.bigramContainment >= 0.36f)) ||
                    (metrics.containment >= 0.78f && metrics.jaccard >= 0.36f)
                )
        ) {
            val conf = (0.64f + 0.32f * metrics.containment + 0.12f * metrics.bigramContainment - 0.30f * metrics.sectionNovelty)
                .coerceIn(0.78f, 0.94f)
            return PairClassification(
                category = DuplicateInfoCategory.SEMANTIC_DUPLICATE,
                confidence = conf,
                reason = "Semantically repeats the same definition or explanation already covered in the immediately preceding section."
            )
        }

        // 3. Partially Repeated (mix of repeated background + new details -> show indicator ONLY, never auto-hide)
        if (metrics.sharedTokenCount >= 4 &&
            metrics.containment >= 0.45f &&
            metrics.jaccard >= 0.26f &&
            metrics.sectionNovelty <= 0.52f
        ) {
            val conf = (0.48f + 0.28f * metrics.containment - 0.15f * metrics.sectionNovelty)
                .coerceIn(0.54f, 0.74f)
            return PairClassification(
                category = DuplicateInfoCategory.PARTIALLY_REPEATED,
                confidence = conf,
                reason = "Repeats background context from the preceding section while adding additional detail."
            )
        }

        return null
    }

    fun normalizeForComparison(raw: String): String {
        var text = CITATION_REGEX.replace(raw, " ")
        text = MARKDOWN_DECORATION_REGEX.replace(text, " ")
        text = ARABIC_DIACRITICS_REGEX.replace(text, "")
        text = text.lowercase()
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('آ', 'ا')
            .replace('ة', 'ه')
            .replace('ى', 'ي')
            .replace('ؤ', 'و')
            .replace('ئ', 'ي')
        text = NON_WORD_REGEX.replace(text, " ")
        return MULTISPACE_REGEX.replace(text, " ").trim()
    }

    internal fun tokenizeSubstantive(normalized: String): List<String> {
        if (normalized.isBlank()) return emptyList()
        return normalized.split(' ').mapNotNull { rawTok ->
            val tok = stemLight(rawTok.trim())
            if (tok.length <= 2 || tok in STOP_WORDS) null else tok
        }
    }

    private fun stemLight(token: String): String {
        if (token.length <= 3) return token
        // Light Arabic definite-article & proclitic normalization
        if (token.any { it in '\u0600'..'\u06FF' }) {
            val stripped = when {
                token.length > 5 && (token.startsWith("وال") || token.startsWith("بال") || token.startsWith("كال") || token.startsWith("فال")) ->
                    token.substring(3)
                token.length > 4 && (token.startsWith("ال") || token.startsWith("لل")) ->
                    token.substring(2)
                else -> token
            }
            return stripped
        }
        // Light English comparative & plural/participle normalization
        when (token) {
            "lower" -> return "low"
            "higher" -> return "high"
            "greater" -> return "great"
            "smaller" -> return "small"
            "larger" -> return "large"
            "stronger" -> return "strong"
            "weaker" -> return "weak"
            "faster" -> return "fast"
            "slower" -> return "slow"
        }
        return when {
            token.length > 5 && token.endsWith("ies") -> token.dropLast(3) + "y"
            token.length > 5 && token.endsWith("ing") -> token.dropLast(3)
            token.length > 4 && token.endsWith("ed") -> token.dropLast(2)
            token.length > 4 && token.endsWith("es") -> token.dropLast(2)
            token.length > 4 && token.endsWith("s") && !token.endsWith("ss") && !token.endsWith("is") -> token.dropLast(1)
            else -> token
        }
    }

    private fun buildBigrams(tokens: List<String>): Set<String> {
        if (tokens.size < 2) return emptySet()
        val set = HashSet<String>(tokens.size)
        for (i in 0 until tokens.size - 1) {
            set.add("${tokens[i]}_${tokens[i + 1]}")
        }
        return set
    }

    private fun extractFormulaTokens(markdown: String): Set<String> {
        return FORMULA_OR_NUMBER_REGEX.findAll(markdown)
            .map { it.value.lowercase().replace(Regex("\\s+"), "") }
            .filter { it.length >= 2 }
            .toHashSet()
    }
}

/**
 * Pure-Kotlin state transitions for Learning Progress Tags and Section Completion states.
 * Guarantees:
 * - Only ONE active stopping point per explanation.
 * - Opening/visiting a section NEVER auto-marks it as COMPLETED.
 * - Manually marking a section COMPLETED persists explicitly and survives stopping-point moves.
 */
object TeachingProgressResolver {

    fun sectionProgressId(explanationId: String, sectionId: String): String =
        "${explanationId}::${sectionId}"

    fun resolveEffectiveSectionState(
        sectionId: String,
        sectionProgress: TeachingSectionProgressEntity?,
        activeStoppingPoint: TeachingLearningProgressEntity?
    ): EffectiveSectionState {
        if (activeStoppingPoint != null && activeStoppingPoint.lastSectionId == sectionId) {
            return EffectiveSectionState.LAST_STOPPING_POINT
        }
        return when (sectionProgress?.status) {
            TeachingSectionStatus.COMPLETED -> EffectiveSectionState.COMPLETED
            TeachingSectionStatus.IN_PROGRESS -> EffectiveSectionState.IN_PROGRESS
            else -> EffectiveSectionState.NOT_STARTED
        }
    }

    fun computeSummary(
        sections: List<ParsedTeachingSection>,
        sectionProgressById: Map<String, TeachingSectionProgressEntity>,
        activeStoppingPoint: TeachingLearningProgressEntity?
    ): TopicProgressSummary {
        var completed = 0
        var inProgress = 0
        for (sec in sections) {
            when (sectionProgressById[sec.sectionId]?.status) {
                TeachingSectionStatus.COMPLETED -> completed++
                TeachingSectionStatus.IN_PROGRESS -> inProgress++
                else -> {
                    if (activeStoppingPoint?.lastSectionId == sec.sectionId) {
                        inProgress++
                    }
                }
            }
        }
        return TopicProgressSummary(
            totalSections = sections.size,
            completedSections = completed,
            inProgressSections = inProgress,
            activeStoppingPoint = activeStoppingPoint
        )
    }

    /**
     * Builds the single active [TeachingLearningProgressEntity] for [explanation] along with
     * updated [TeachingSectionProgressEntity] rows:
     * - The target section transitions to `IN_PROGRESS` unless already manually marked `COMPLETED`.
     * - Existing completion statuses of previous/other sections are preserved untouched.
     */
    fun buildStoppingPointUpdate(
        explanation: TopicExplanationEntity,
        sectionId: String,
        sectionTitle: String,
        sectionIndex: Int,
        subsectionId: String,
        subsectionTitle: String,
        contentBlockId: String,
        positionLabel: String,
        positionIndex: Int,
        existingSectionProgress: Map<String, TeachingSectionProgressEntity>,
        nowMillis: Long = System.currentTimeMillis()
    ): Pair<TeachingLearningProgressEntity, TeachingSectionProgressEntity> {
        val stoppingPoint = TeachingLearningProgressEntity(
            progressKey = explanation.explanationId,
            explanationId = explanation.explanationId,
            subjectId = explanation.subjectId,
            documentId = explanation.documentId,
            topicId = explanation.topicId,
            topicTitle = explanation.title,
            lastSectionId = sectionId,
            lastSectionTitle = sectionTitle,
            lastSectionIndex = sectionIndex,
            lastSubsectionId = subsectionId,
            lastSubsectionTitle = subsectionTitle,
            lastContentBlockId = contentBlockId,
            lastPositionLabel = positionLabel.ifBlank { subsectionTitle.ifBlank { sectionTitle } },
            lastPositionIndex = positionIndex,
            updatedAtMillis = nowMillis
        )

        val currentSecProg = existingSectionProgress[sectionId]
        val preservedStatus = if (currentSecProg?.status == TeachingSectionStatus.COMPLETED) {
            TeachingSectionStatus.COMPLETED
        } else {
            TeachingSectionStatus.IN_PROGRESS
        }
        val updatedSectionProgress = TeachingSectionProgressEntity(
            id = sectionProgressId(explanation.explanationId, sectionId),
            explanationId = explanation.explanationId,
            subjectId = explanation.subjectId,
            topicId = explanation.topicId,
            sectionId = sectionId,
            sectionTitle = sectionTitle,
            sectionIndex = sectionIndex,
            status = preservedStatus,
            completedAtMillis = currentSecProg?.completedAtMillis ?: 0L,
            lastVisitedAtMillis = nowMillis,
            updatedAtMillis = nowMillis
        )

        return stoppingPoint to updatedSectionProgress
    }

    /**
     * Manual toggle for marking a section as COMPLETED or reverting back to IN_PROGRESS.
     */
    fun buildManualSectionCompletionToggle(
        explanation: TopicExplanationEntity,
        sectionId: String,
        sectionTitle: String,
        sectionIndex: Int,
        completed: Boolean,
        existing: TeachingSectionProgressEntity?,
        nowMillis: Long = System.currentTimeMillis()
    ): TeachingSectionProgressEntity {
        return TeachingSectionProgressEntity(
            id = sectionProgressId(explanation.explanationId, sectionId),
            explanationId = explanation.explanationId,
            subjectId = explanation.subjectId,
            topicId = explanation.topicId,
            sectionId = sectionId,
            sectionTitle = sectionTitle,
            sectionIndex = sectionIndex,
            status = if (completed) TeachingSectionStatus.COMPLETED else TeachingSectionStatus.IN_PROGRESS,
            completedAtMillis = if (completed) nowMillis else 0L,
            lastVisitedAtMillis = maxOf(existing?.lastVisitedAtMillis ?: 0L, nowMillis),
            updatedAtMillis = nowMillis
        )
    }

    /**
     * Records that a student visited a section.
     * STRICT RULE: NEVER auto-completes a section on visit; only promotes `NOT_STARTED -> IN_PROGRESS`.
     */
    fun buildSectionVisitUpdate(
        explanation: TopicExplanationEntity,
        sectionId: String,
        sectionTitle: String,
        sectionIndex: Int,
        existing: TeachingSectionProgressEntity?,
        nowMillis: Long = System.currentTimeMillis()
    ): TeachingSectionProgressEntity {
        val nextStatus = when (existing?.status) {
            TeachingSectionStatus.COMPLETED -> TeachingSectionStatus.COMPLETED
            else -> TeachingSectionStatus.IN_PROGRESS
        }
        return TeachingSectionProgressEntity(
            id = sectionProgressId(explanation.explanationId, sectionId),
            explanationId = explanation.explanationId,
            subjectId = explanation.subjectId,
            topicId = explanation.topicId,
            sectionId = sectionId,
            sectionTitle = sectionTitle,
            sectionIndex = sectionIndex,
            status = nextStatus,
            completedAtMillis = existing?.completedAtMillis ?: 0L,
            lastVisitedAtMillis = nowMillis,
            updatedAtMillis = nowMillis
        )
    }
}
