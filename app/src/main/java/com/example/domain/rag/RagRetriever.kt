package com.example.domain.rag

import com.example.data.local.PdfChunkEntity
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import kotlin.math.ln

/** A citation is a location in the user's imported material. */
data class PdfCitation(val fileName: String, val pageNumber: Int) {
    fun toStorageString(): String = "$fileName|$pageNumber"

    companion object {
        fun fromStorageString(raw: String): PdfCitation? {
            val page = raw.substringAfterLast('|', "").trim().toIntOrNull() ?: return null
            val name = raw.substringBeforeLast('|', "").trim()
            return name.takeIf { it.isNotBlank() }?.let { PdfCitation(it, page) }
        }
    }
}

data class RankedPdfChunk(val chunk: PdfChunkEntity, val score: Double, val matchedTerms: Int)

enum class EvidenceSufficiency {
    STRONG,
    PARTIAL,
    INSUFFICIENT
}

data class HybridRetrievalResult(
    val chunks: List<PdfChunkEntity>,
    val rankedChunks: List<RankedPdfChunk>,
    val sufficiency: EvidenceSufficiency,
    val usedSemanticEmbeddings: Boolean = false,
    val embeddingModelUsed: String = "",
    val analyzedQuery: AnalyzedQuery? = null,
    val insufficientReason: String? = null
)

/**
 * Production hybrid retrieval engine combining BM25 lexical scoring, Arabic normalization & stemming,
 * bilingual scientific query expansion, optional real Gemini semantic embeddings (via RRF),
 * near-duplicate suppression, evidence-sufficiency grading, and strict citation validation.
 */
object RagRetriever {
    private val diacritics = Regex("[\\u064B-\\u065F\\u0670\\u0640]")
    private val nonWord = Regex("[^\\p{L}\\p{N}\\s]+")
    private val whitespace = Regex("\\s+")
    private val sentenceBoundary = Regex("(?<=[.!?؟؛])\\s+|\\n+")
    private val stopWords = setOf(
        "ما", "ماذا", "كيف", "لماذا", "متى", "اين", "هل", "هو", "هي", "من", "في", "على", "عن", "الى", "مع", "هذا", "هذه", "ذلك", "تلك", "الذي", "التي", "ثم", "او", "و", "the", "a", "an", "is", "are", "was", "were", "what", "how", "why", "when", "where", "which", "who", "does", "do", "of", "in", "on", "for", "to", "and", "or"
    )

    fun chunkStableKey(chunk: PdfChunkEntity): String =
        "${chunk.pdfFileId}:p${chunk.pageNumber}:c${chunk.chunkIndex}"

    fun normalizeForSearch(text: String): String = text
        .replace(diacritics, "")
        .replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا')
        .replace('ى', 'ي').replace('ة', 'ه').replace('ؤ', 'و').replace('ئ', 'ي')
        .lowercase()
        .replace(nonWord, " ")
        .replace(whitespace, " ")
        .trim()

    fun stemArabicToken(token: String): String {
        val t = token.trim()
        if (t.length < 4 || t.none { it in '\u0600'..'\u06FF' }) return t
        val prefixes = listOf("وال", "بال", "كال", "فال", "لل", "ال", "و", "ف", "ب", "ك", "ل")
        val prefix = prefixes.firstOrNull { t.startsWith(it) && t.length - it.length >= 3 }
        val withoutPrefix = prefix?.let(t::removePrefix) ?: t
        val suffixes = listOf("يات", "ات", "ون", "ين", "ان", "ها", "هم", "ية", "ه", "ة")
        val suffix = suffixes.firstOrNull { withoutPrefix.endsWith(it) && withoutPrefix.length - it.length >= 3 }
        return suffix?.let(withoutPrefix::removeSuffix) ?: withoutPrefix
    }

    private fun tokens(text: String): List<String> = normalizeForSearch(text)
        .split(' ').filter { it.length >= 2 && it !in stopWords }

    private fun tokenForms(token: String): Set<String> = setOf(token, stemArabicToken(token)).filter { it.length >= 2 }.toSet()

    private fun hasHeading(chunk: PdfChunkEntity): Boolean {
        val first = chunk.text.lineSequence().map(String::trim).firstOrNull(String::isNotBlank).orEmpty()
        return first.startsWith("#") || first.endsWith(":") ||
            listOf("الفصل", "الوحدة", "الدرس", "Chapter", "Section", "Unit", "Topic").any { first.startsWith(it, true) } ||
            (first.length in 6..72 && !first.endsWith('.') && !first.endsWith('،'))
    }

    /** Split at paragraph/sentence boundaries first, then words; overlap preserves context. */
    fun chunkPageText(
        subjectId: String,
        pdfFileId: String,
        fileName: String,
        pageNumber: Int,
        pageText: String,
        maxChars: Int = 950,
        overlap: Int = 100
    ): List<PdfChunkEntity> {
        val clean = pageText.replace('\r', '\n').trim()
        if (clean.isBlank()) return emptyList()
        val limit = maxChars.coerceAtLeast(250)
        val overlapChars = overlap.coerceIn(0, limit / 3)
        val units = sentenceBoundary.split(clean).map(String::trim).filter(String::isNotBlank)
        val output = mutableListOf<String>()
        var current = StringBuilder()
        fun flush() {
            val value = current.toString().trim()
            if (value.isNotBlank()) output += value
            current = StringBuilder()
        }
        for (unit in units) {
            if (unit.length > limit) {
                flush()
                var pos = 0
                while (pos < unit.length) {
                    var end = (pos + limit).coerceAtMost(unit.length)
                    if (end < unit.length) {
                        val space = unit.lastIndexOf(' ', end)
                        if (space > pos + limit / 2) end = space
                    }
                    output += unit.substring(pos, end).trim()
                    if (end >= unit.length) break
                    pos = (end - overlapChars).coerceAtLeast(pos + 1)
                }
            } else if (current.isEmpty()) {
                current.append(unit)
            } else if (current.length + 1 + unit.length <= limit) {
                current.append(' ').append(unit)
            } else {
                val previous = current.toString()
                flush()
                val carry = previous.takeLast(overlapChars).substringAfter(' ', previous.takeLast(overlapChars))
                if (carry.isNotBlank()) current.append(carry).append(' ')
                if (current.length + unit.length <= limit) current.append(unit) else {
                    flush(); current.append(unit)
                }
            }
        }
        flush()
        return output.mapIndexed { index, text ->
            PdfChunkEntity(
                subjectId = subjectId, pdfFileId = pdfFileId, fileName = fileName,
                pageNumber = pageNumber, chunkIndex = index, text = text,
                normalizedText = normalizeForSearch(text)
            )
        }
    }

    /** Returns scored results for diagnostics/tests. A low-confidence match is rejected. */
    fun retrieveRankedChunks(
        allChunks: List<PdfChunkEntity>,
        query: String,
        scopeFileId: String? = null,
        topK: Int = 5,
        minScore: Double = 0.55,
        expandedTerms: List<String> = emptyList()
    ): List<RankedPdfChunk> {
        val pool = allChunks.filter { (scopeFileId.isNullOrBlank() || it.pdfFileId == scopeFileId) && it.text.isNotBlank() }
        if (pool.isEmpty()) return emptyList()
        val queryTokens = tokens(query).distinct()
        val queryTokenSet = queryTokens.toHashSet()
        val expandedTokens = expandedTerms.flatMap(::tokens).distinct().filter { it !in queryTokenSet }
        if (queryTokens.isEmpty() && expandedTokens.isEmpty()) return emptyList()

        val queryTokenFormsMap = queryTokens.associateWith { tokenForms(it) }
        val expandedTokenFormsMap = expandedTokens.associateWith { tokenForms(it) }
        val qForms = queryTokenFormsMap.values.flatten().toHashSet()
        val expForms = expandedTokenFormsMap.values.flatten().toHashSet()
        val allSearchForms = HashSet<String>(qForms.size + expForms.size).apply {
            addAll(qForms)
            addAll(expForms)
        }
        val queryNorm = normalizeForSearch(query)
        val normalizedExpandedTerms = expandedTerms.map(::normalizeForSearch).filter { it.length >= 4 }

        // Precompute normalized text, tokens, and form-frequency maps ONCE per chunk (O(N * words))
        val docCount = pool.size
        val docNorms = Array(docCount) { i ->
            val chunk = pool[i]
            chunk.normalizedText.ifBlank { normalizeForSearch(chunk.text) }
        }
        val docLengths = IntArray(docCount)
        val docFormFreqs = arrayOfNulls<Map<String, Int>>(docCount)
        val dfCounts = HashMap<String, Int>(allSearchForms.size * 2)
        var totalWords = 0

        for (i in 0 until docCount) {
            val rawTokens = docNorms[i].split(' ').filter { it.length >= 2 && it !in stopWords }
            docLengths[i] = rawTokens.size
            totalWords += rawTokens.size
            if (rawTokens.isEmpty()) continue

            val formFreq = HashMap<String, Int>(rawTokens.size * 2)
            for (word in rawTokens) {
                formFreq[word] = (formFreq[word] ?: 0) + 1
                val stem = stemArabicToken(word)
                if (stem.length >= 2 && stem != word) {
                    formFreq[stem] = (formFreq[stem] ?: 0) + 1
                }
            }
            docFormFreqs[i] = formFreq
            for (term in allSearchForms) {
                if (formFreq.containsKey(term)) {
                    dfCounts[term] = (dfCounts[term] ?: 0) + 1
                }
            }
        }

        val docCountDouble = docCount.toDouble()
        val avgLength = (totalWords.toDouble() / docCountDouble).coerceAtLeast(1.0)
        val idfByTerm = HashMap<String, Double>(allSearchForms.size * 2)
        for (term in allSearchForms) {
            val documentFrequency = (dfCounts[term] ?: 0).toDouble()
            idfByTerm[term] = ln(1.0 + (docCountDouble - documentFrequency + 0.5) / (documentFrequency + 0.5))
        }

        val pageNumber = Regex("(?:صفحة|ص\\.?|page|p\\.?)\\s*(\\d+)", RegexOption.IGNORE_CASE)
            .find(query)?.groupValues?.getOrNull(1)?.toIntOrNull()
        val queryCoverageMinimum = when {
            queryTokens.size <= 2 -> 1
            queryTokens.size <= 5 -> 2
            else -> (queryTokens.size * 0.25).toInt().coerceAtLeast(2)
        }

        val k1 = 1.35
        val b = 0.72
        val ranked = ArrayList<RankedPdfChunk>(docCount.coerceAtMost(64))
        for (index in 0 until docCount) {
            val formFreq = docFormFreqs[index] ?: continue
            val docLen = docLengths[index]
            if (docLen == 0) continue

            val matchedPrimary = queryTokens.count { token ->
                queryTokenFormsMap[token]?.any { it in formFreq } == true
            }
            val matchedExpanded = expandedTokens.count { token ->
                expandedTokenFormsMap[token]?.any { it in formFreq } == true
            }
            val totalMatched = matchedPrimary + matchedExpanded
            if (totalMatched == 0) continue

            val lengthNormFactor = k1 * (1.0 - b + b * docLen / avgLength)
            var score = 0.0
            for (term in qForms) {
                val tf = formFreq[term] ?: continue
                val idf = idfByTerm[term] ?: 0.0
                val normTf = tf * (k1 + 1.0) / (tf + lengthNormFactor)
                score += idf * normTf
            }
            // Cross-language scientific term expansions contribute gently (0.70x weight) without diluting exact matches
            for (term in expForms) {
                val tf = formFreq[term] ?: continue
                val idf = idfByTerm[term] ?: 0.0
                val normTf = tf * (k1 + 1.0) / (tf + lengthNormFactor)
                score += 0.70 * idf * normTf
            }

            val chunk = pool[index]
            val docNorm = docNorms[index]
            if (queryNorm.length >= 5 && docNorm.contains(queryNorm)) score += 2.5
            for (expNorm in normalizedExpandedTerms) {
                if (docNorm.contains(expNorm)) {
                    score += 1.6
                    break
                }
            }
            if (hasHeading(chunk)) score += 0.14
            if (pageNumber != null && chunk.pageNumber == pageNumber) score += 1.25

            val effectiveDenom = queryTokens.size.coerceAtLeast(1)
            val coverage = (matchedPrimary.toDouble() / effectiveDenom).coerceIn(0.0, 1.0)
            val expCoverageBoost = if (matchedPrimary == 0 && matchedExpanded > 0) 0.55 else 0.0
            score *= (0.65 + 0.35 * maxOf(coverage, expCoverageBoost))

            val passesCoverage = matchedPrimary >= queryCoverageMinimum ||
                (matchedExpanded >= 1 && score >= minScore + 0.35)
            if (passesCoverage && score >= minScore) {
                ranked.add(RankedPdfChunk(chunk, score, totalMatched))
            }
        }
        return deduplicateNearIdenticalChunks(
            ranked.sortedWith(
                compareByDescending<RankedPdfChunk> { it.score }
                    .thenByDescending { it.matchedTerms }
                    .thenBy { it.chunk.pageNumber }
                    .thenBy { it.chunk.chunkIndex }
            )
        ).take(topK.coerceIn(1, 30))
    }

    /**
     * Merges BM25 lexical rankings with optional real semantic embedding cosine similarities using
     * Reciprocal Rank Fusion (RRF), removes near-duplicate chunks, and enforces strict document scope.
     */
    fun mergeHybridRrf(
        lexicalRanked: List<RankedPdfChunk>,
        semanticScoresByChunkKey: Map<String, Double>,
        allPool: List<PdfChunkEntity>,
        topK: Int = 6,
        rrfK: Double = 60.0
    ): List<RankedPdfChunk> {
        if (semanticScoresByChunkKey.isEmpty()) {
            return deduplicateNearIdenticalChunks(lexicalRanked).take(topK.coerceIn(1, 30))
        }

        val chunkByKey = allPool.associateBy { chunkStableKey(it) }
        val lexicalByKey = lexicalRanked.associateBy { chunkStableKey(it.chunk) }
        val lexicalRankMap = lexicalRanked.mapIndexed { idx, item -> chunkStableKey(item.chunk) to (idx + 1) }.toMap()

        val semanticOrdered = semanticScoresByChunkKey.entries
            .filter { it.value >= 0.42 && it.key in chunkByKey }
            .sortedByDescending { it.value }
        val semanticRankMap = semanticOrdered.mapIndexed { idx, entry -> entry.key to (idx + 1) }.toMap()

        val candidateKeys = (lexicalRankMap.keys + semanticRankMap.keys).distinct()
        val fused = candidateKeys.mapNotNull { key ->
            val chunk = chunkByKey[key] ?: lexicalByKey[key]?.chunk ?: return@mapNotNull null
            val lexRank = lexicalRankMap[key]
            val semRank = semanticRankMap[key]
            val semCosine = semanticScoresByChunkKey[key] ?: 0.0
            val rrfScore = (if (lexRank != null) 1.0 / (rrfK + lexRank) else 0.0) +
                (if (semRank != null) 1.15 / (rrfK + semRank) else 0.0)
            val lexicalScaleBonus = (lexicalByKey[key]?.score ?: 0.0) * 0.02
            val headingBonus = if (hasHeading(chunk)) 0.002 else 0.0
            // Scale RRF into human-interpretable score range (~1.0..4.0) for sufficiency assessment
            val combinedScore = rrfScore * 85.0 + lexicalScaleBonus + (semCosine * 0.65) + headingBonus
            val matched = lexicalByKey[key]?.matchedTerms ?: if (semCosine >= 0.55) 1 else 0
            RankedPdfChunk(chunk = chunk, score = combinedScore, matchedTerms = matched)
        }

        return deduplicateNearIdenticalChunks(
            fused.sortedWith(
                compareByDescending<RankedPdfChunk> { it.score }
                    .thenByDescending { it.matchedTerms }
                    .thenBy { it.chunk.pageNumber }
                    .thenBy { it.chunk.chunkIndex }
            )
        ).take(topK.coerceIn(1, 30))
    }

    /**
     * Full hybrid retrieval pipeline with query understanding, optional real embeddings,
     * deduplication, and explicit evidence-sufficiency assessment.
     */
    fun retrieveHybrid(
        allChunks: List<PdfChunkEntity>,
        analyzedQuery: AnalyzedQuery,
        scopeFileId: String? = null,
        semanticScoresByChunkKey: Map<String, Double> = emptyMap(),
        embeddingModelUsed: String = "",
        topK: Int = analyzedQuery.recommendedTopK
    ): HybridRetrievalResult {
        val scopedPool = allChunks
            .filter { scopeFileId.isNullOrBlank() || it.pdfFileId == scopeFileId }
            .filter { it.text.isNotBlank() }

        if (scopedPool.isEmpty()) {
            return HybridRetrievalResult(
                chunks = emptyList(),
                rankedChunks = emptyList(),
                sufficiency = EvidenceSufficiency.INSUFFICIENT,
                usedSemanticEmbeddings = false,
                analyzedQuery = analyzedQuery,
                insufficientReason = "No indexed text chunks exist in the selected document scope."
            )
        }

        val lexicalRanked = retrieveRankedChunks(
            allChunks = scopedPool,
            query = analyzedQuery.effectiveSearchQuery,
            scopeFileId = scopeFileId,
            topK = (topK * 2).coerceIn(8, 24),
            expandedTerms = analyzedQuery.expandedTerms
        )

        val usedSemantic = semanticScoresByChunkKey.isNotEmpty()
        val finalRanked = if (usedSemantic) {
            mergeHybridRrf(
                lexicalRanked = lexicalRanked,
                semanticScoresByChunkKey = semanticScoresByChunkKey,
                allPool = scopedPool,
                topK = topK
            )
        } else {
            lexicalRanked.take(topK.coerceIn(1, 30))
        }

        val sufficiency = assessEvidenceSufficiency(finalRanked, analyzedQuery)
        val reason = when (sufficiency) {
            EvidenceSufficiency.STRONG -> null
            EvidenceSufficiency.PARTIAL -> if (analyzedQuery.pageHint != null && finalRanked.none { it.chunk.pageNumber == analyzedQuery.pageHint }) {
                "Requested page ${analyzedQuery.pageHint} had sparse/missing text; showing closest matching sections."
            } else {
                "Only partial evidence was found in the selected material; answer should acknowledge gaps clearly."
            }
            EvidenceSufficiency.INSUFFICIENT -> "No sufficiently grounded evidence matched the query in the selected study material."
        }

        return HybridRetrievalResult(
            chunks = finalRanked.map { it.chunk },
            rankedChunks = finalRanked,
            sufficiency = sufficiency,
            usedSemanticEmbeddings = usedSemantic,
            embeddingModelUsed = if (usedSemantic) embeddingModelUsed else "",
            analyzedQuery = analyzedQuery,
            insufficientReason = reason
        )
    }

    fun assessEvidenceSufficiency(
        ranked: List<RankedPdfChunk>,
        analyzedQuery: AnalyzedQuery
    ): EvidenceSufficiency {
        if (ranked.isEmpty()) return EvidenceSufficiency.INSUFFICIENT
        val top = ranked.first()
        if (top.score < 0.70 && top.matchedTerms == 0) return EvidenceSufficiency.INSUFFICIENT
        if (analyzedQuery.pageHint != null && ranked.none { it.chunk.pageNumber == analyzedQuery.pageHint }) {
            return EvidenceSufficiency.PARTIAL
        }
        if (analyzedQuery.intent == QueryIntent.COMPARISON && ranked.size < 2) {
            return EvidenceSufficiency.PARTIAL
        }
        if (top.score < 1.25 && ranked.size == 1) {
            return EvidenceSufficiency.PARTIAL
        }
        return EvidenceSufficiency.STRONG
    }

    private fun deduplicateNearIdenticalChunks(ranked: List<RankedPdfChunk>): List<RankedPdfChunk> {
        if (ranked.size <= 1) return ranked
        val kept = mutableListOf<RankedPdfChunk>()
        val keptSignatures = mutableListOf<Pair<String, Set<String>>>()
        for (item in ranked) {
            val norm = item.chunk.normalizedText.ifBlank { normalizeForSearch(item.chunk.text) }
            val prefix = norm.take(140)
            val tokenSet = norm.split(' ').filter { it.length >= 3 }.toSet()
            val isDuplicate = keptSignatures.any { (prevPrefix, prevTokens) ->
                (prefix.length >= 40 && prefix == prevPrefix) ||
                    (tokenSet.isNotEmpty() && prevTokens.isNotEmpty() && jaccard(tokenSet, prevTokens) >= 0.84)
            }
            if (!isDuplicate) {
                kept += item
                keptSignatures += (prefix to tokenSet)
            }
        }
        return kept
    }

    private fun jaccard(a: Set<String>, b: Set<String>): Double {
        val intersection = a.count { it in b }
        val union = a.size + b.size - intersection
        return if (union <= 0) 0.0 else intersection.toDouble() / union.toDouble()
    }

    /** No unrelated representative-chunk fallback: no evidence means no retrieval result. */
    fun retrieveRelevantChunks(
        allChunks: List<PdfChunkEntity>, query: String, scopeFileId: String? = null, topK: Int = 5
    ): List<PdfChunkEntity> = retrieveRankedChunks(allChunks, query, scopeFileId, topK)
        .map { it.chunk }

    /** Used only for whole-course tasks (overview/knowledge base), never as QA fallback. */
    fun selectRepresentativeChunks(
        allChunks: List<PdfChunkEntity>, scopeFileId: String? = null, maxTotalChars: Int = 11_000
    ): List<PdfChunkEntity> {
        val pool = allChunks.filter { scopeFileId.isNullOrBlank() || it.pdfFileId == scopeFileId }
            .filter { it.text.trim().length >= 16 }
            .distinctBy { "${it.pdfFileId}:${normalizeForSearch(it.text).take(240)}" }
        if (pool.sumOf { it.text.length } <= maxTotalChars) return pool
        val groups = pool.groupBy { it.pdfFileId }
        val budget = (maxTotalChars / groups.size.coerceAtLeast(1)).coerceAtLeast(500)
        return groups.values.flatMap { fileChunks ->
            val sorted = fileChunks.sortedWith(compareBy({ it.pageNumber }, { it.chunkIndex }))
            val count = (budget / (sorted.sumOf { it.text.length } / sorted.size.coerceAtLeast(1)).coerceAtLeast(1)).coerceAtLeast(1)
            val step = sorted.size.toDouble() / count
            (0 until count).mapNotNull { i -> sorted[(i * step).toInt().coerceIn(sorted.indices)] }
        }.distinctBy { it.id }
    }

    fun formatChunksForPrompt(chunks: List<PdfChunkEntity>): String {
        if (chunks.isEmpty()) return "(No verified text excerpts were retrieved from the imported material.)"
        return chunks.joinToString("\n\n---\n\n") { chunk ->
            val text = chunk.text.replace(Regex("[ \\t]+"), " ")
                .replace(Regex("\\n{3,}"), "\n\n").trim()
            "[DOC_ID: ${chunk.pdfFileId} | SOURCE: ${chunk.fileName} | PAGE: ${chunk.pageNumber}]\n$text"
        }
    }

    /**
     * Formats strictly scoped evidence chunks alongside explicit anti-fabrication and
     * external-context labeling instructions so answers cite exact `[fileName - p.N]` pages
     * and never attribute outside knowledge to the uploaded file.
     */
    fun formatGroundedContextWithCitations(
        chunks: List<PdfChunkEntity>,
        includeExternalContext: Boolean = false,
        isArabic: Boolean = true
    ): String {
        val header = if (isArabic) {
            buildString {
                appendLine("=== قواعد الاعتماد على المصدر (ملزمة) ===")
                appendLine("1. استند في جميع الحقائق إلى المقاطع المسترجعة أدناه فقط، واذكر المصدر بصيغة [اسم الملف - ص رقم] لكل فكرة رئيسية.")
                appendLine("2. لا تخترع أو تنسب للملف أي معلومة أو رقم أو صفحة غير موجودة صراحةً في المقاطع المسترجعة.")
                if (includeExternalContext) {
                    appendLine("3. إذا أضفت شرحاً أو مثالاً توضيحياً من خارج الملف، افصله صراحةً تحت الوسم: [معلومة إضافية من خارج المصدر].")
                } else {
                    appendLine("3. إذا كانت المعلومة غير موجودة في المقاطع المسترجعة، صرّح بوضوح أنها غير مذكورة في هذا الملف.")
                }
            }
        } else {
            buildString {
                appendLine("=== MANDATORY SOURCE-GROUNDING RULES ===")
                appendLine("1. Ground all file-attributed facts strictly in the retrieved excerpts below and cite [fileName - p.N] for key points.")
                appendLine("2. NEVER fabricate or attribute facts, numbers, or pages to the file that are not present in the excerpts.")
                if (includeExternalContext) {
                    appendLine("3. Clearly separate any helpful external background under: [Additional Context Outside Source].")
                } else {
                    appendLine("3. If an answer is not covered by the retrieved excerpts, explicitly state that it is not found in this file.")
                }
            }
        }
        return "$header\n${formatChunksForPrompt(chunks)}"
    }

    fun extractCitationsFromText(text: String, knownFileNames: List<String>): List<PdfCitation> {
        val results = linkedSetOf<PdfCitation>()
        val bracketRegex = Regex("\\[([^\\]]+?)\\]")
        val pageRegex = Regex("(?:صفحة|ص\\.?|page|p\\.?|PAGE:)\\s*(\\d+)", RegexOption.IGNORE_CASE)
        for (match in bracketRegex.findAll(text)) {
            val inside = match.groupValues[1]
            val page = pageRegex.find(inside)?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?: Regex("\\|\\s*(\\d+)").find(inside)?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?: continue
            val file = knownFileNames.firstOrNull { inside.contains(it, true) || inside.contains(it.removeSuffix(".pdf"), true) }
                ?: continue
            results += PdfCitation(file, page)
        }
        return results.take(20)
    }

    /** Only allow citations whose file/page pair was actually present in supplied evidence. */
    fun validateCitations(citations: List<PdfCitation>, evidence: List<PdfChunkEntity>): List<PdfCitation> {
        val allowed = evidence.map { it.fileName.lowercase() to it.pageNumber }.toSet()
        return citations.distinct().filter { (it.fileName.lowercase() to it.pageNumber) in allowed }
    }

    /**
     * Strict end-to-end citation verification for [PdfSourceAnchor] objects before saving/rendering.
     * Rejects:
     * - unknown or out-of-scope documents
     * - out-of-range page numbers (< 1 or > pageCount)
     * - fabricated citations not backed by the supplied [evidenceChunks] (or verified verbatim page text)
     * Enriches surviving anchors with canonical documentId, documentName, documentFingerprint, and chunkId.
     */
    fun validateSourceAnchors(
        anchors: List<PdfSourceAnchor>,
        files: List<PdfFileEntity>,
        pages: List<PdfPageEntity>,
        evidenceChunks: List<PdfChunkEntity>,
        scopeFileId: String? = null
    ): List<PdfSourceAnchor> {
        if (anchors.isEmpty() || files.isEmpty()) return emptyList()
        val filesById = files.associateBy { it.id }
        val maxPageByFileId = files.associate { f ->
            val maxFromPages = pages.filter { it.pdfFileId == f.id }.maxOfOrNull { it.pageNumber } ?: 0
            f.id to maxOf(f.pageCount, maxFromPages)
        }
        val evidenceByDocAndPage = evidenceChunks.groupBy { it.pdfFileId to it.pageNumber }
        val pagesByDocAndPage = pages.associateBy { it.pdfFileId to it.pageNumber }

        val verified = mutableListOf<PdfSourceAnchor>()
        val seenKeys = hashSetOf<String>()

        for (anchor in anchors) {
            val matchedFile = filesById[anchor.documentId]
                ?: files.firstOrNull { f ->
                    f.displayName.equals(anchor.documentName, ignoreCase = true) ||
                        f.displayName.removeSuffix(".pdf").equals(anchor.documentName.removeSuffix(".pdf"), ignoreCase = true)
                }
                ?: continue

            if (!scopeFileId.isNullOrBlank() && matchedFile.id != scopeFileId) continue

            val maxPage = maxPageByFileId[matchedFile.id] ?: 0
            if (anchor.pageNumber < 1 || (maxPage > 0 && anchor.pageNumber > maxPage)) continue

            val matchingEvidence = evidenceByDocAndPage[matchedFile.id to anchor.pageNumber].orEmpty()
            val pageEntity = pagesByDocAndPage[matchedFile.id to anchor.pageNumber]

            val isGrounded = when {
                matchingEvidence.isNotEmpty() -> true
                evidenceChunks.isEmpty() && pageEntity != null && pageEntity.extractedText.isNotBlank() -> true
                pageEntity != null && anchor.exactQuote.length >= 12 -> {
                    val quoteNorm = normalizeForSearch(anchor.exactQuote)
                    val pageNorm = normalizeForSearch(pageEntity.extractedText)
                    quoteNorm.isNotBlank() && pageNorm.contains(quoteNorm.take(60))
                }
                else -> false
            }
            if (!isGrounded) continue

            val bestChunk = matchingEvidence.firstOrNull { c ->
                anchor.exactQuote.isNotBlank() &&
                    normalizeForSearch(c.text).contains(normalizeForSearch(anchor.exactQuote).take(40))
            } ?: matchingEvidence.firstOrNull()

            val dedupKey = "${matchedFile.id}:${anchor.pageNumber}:${normalizeForSearch(anchor.exactQuote).take(32)}"
            if (!seenKeys.add(dedupKey)) continue

            verified += anchor.copy(
                documentId = matchedFile.id,
                documentName = matchedFile.displayName,
                documentFingerprint = matchedFile.contentHash,
                chunkId = bestChunk?.let { chunkStableKey(it) } ?: anchor.chunkId,
                extractedText = anchor.extractedText.ifBlank { bestChunk?.text?.take(220).orEmpty() }
            )
        }
        return verified
    }
}

