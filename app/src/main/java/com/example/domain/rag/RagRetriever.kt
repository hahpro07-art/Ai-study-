package com.example.domain.rag

import com.example.data.local.PdfChunkEntity
import kotlin.math.ln
import kotlin.math.sqrt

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

/**
 * Offline hybrid lexical retrieval. This deliberately does NOT pretend to be a vector
 * embedding search: it combines BM25, exact phrase, Arabic normalization/stemming,
 * title/file hints, and a strict no-match threshold. No-match returns an empty list.
 */
object RagRetriever {
    private val diacritics = Regex("[\\u064B-\\u065F\\u0670\\u0640]")
    private val nonWord = Regex("[^\\p{L}\\p{N}\\s]+")
    private val whitespace = Regex("\\s+")
    private val sentenceBoundary = Regex("(?<=[.!?؟؛])\\s+|\\n+")
    private val stopWords = setOf(
        "ما", "ماذا", "كيف", "لماذا", "متى", "اين", "هل", "هو", "هي", "من", "في", "على", "عن", "الى", "مع", "هذا", "هذه", "ذلك", "تلك", "الذي", "التي", "ثم", "او", "و", "the", "a", "an", "is", "are", "was", "were", "what", "how", "why", "when", "where", "which", "who", "does", "do", "of", "in", "on", "for", "to", "and", "or"
    )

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
        allChunks: List<PdfChunkEntity>, query: String, scopeFileId: String? = null,
        topK: Int = 5, minScore: Double = 0.55
    ): List<RankedPdfChunk> {
        val pool = allChunks.filter { scopeFileId.isNullOrBlank() || it.pdfFileId == scopeFileId }
            .filter { it.text.isNotBlank() }
        if (pool.isEmpty()) return emptyList()
        val queryTokens = tokens(query).distinct()
        if (queryTokens.isEmpty()) return emptyList()
        val qForms = queryTokens.flatMap(::tokenForms).toSet()
        val queryNorm = normalizeForSearch(query)
        val docs = pool.map { tokens(it.normalizedText) }
        val docCount = pool.size.toDouble()
        val avgLength = docs.sumOf { it.size }.toDouble() / docCount
        val df = qForms.associateWith { term -> docs.count { doc -> doc.any { term in tokenForms(it) } } }
        val pageNumber = Regex("(?:صفحة|ص\\.?|page|p\\.?)\\s*(\\d+)", RegexOption.IGNORE_CASE)
            .find(query)?.groupValues?.getOrNull(1)?.toIntOrNull()
        val queryCoverageMinimum = when {
            queryTokens.size <= 2 -> 1
            queryTokens.size <= 5 -> 2
            else -> (queryTokens.size * 0.25).toInt().coerceAtLeast(2)
        }

        val ranked = pool.mapIndexedNotNull { index, chunk ->
            val doc = docs[index]
            if (doc.isEmpty()) return@mapIndexedNotNull null
            val docForms = doc.flatMap(::tokenForms).toSet()
            val matched = queryTokens.count { token -> tokenForms(token).any { it in docForms } }
            if (matched == 0) return@mapIndexedNotNull null
            val frequencies = doc.groupingBy { it }.eachCount()
            val k1 = 1.35
            val b = 0.72
            var score = 0.0
            for (term in qForms) {
                val tf = frequencies.entries.sumOf { (word, count) -> if (term in tokenForms(word)) count else 0 }
                if (tf == 0) continue
                val documentFrequency = (df[term] ?: 0).toDouble()
                val idf = ln(1.0 + (docCount - documentFrequency + 0.5) / (documentFrequency + 0.5))
                val normTf = tf * (k1 + 1.0) / (tf + k1 * (1.0 - b + b * doc.size / avgLength.coerceAtLeast(1.0)))
                score += idf * normTf
            }
            val docNorm = normalizeForSearch(chunk.text)
            if (queryNorm.length >= 5 && docNorm.contains(queryNorm)) score += 2.5
            if (hasHeading(chunk)) score += 0.12
            if (pageNumber != null && chunk.pageNumber == pageNumber) score += 1.25
            val coverage = matched.toDouble() / queryTokens.size
            score *= (0.65 + 0.35 * coverage)
            if (matched < queryCoverageMinimum || score < minScore) null
            else RankedPdfChunk(chunk, score, matched)
        }
        return ranked.sortedWith(compareByDescending<RankedPdfChunk> { it.score }
            .thenByDescending { it.matchedTerms }
            .thenBy { it.chunk.pageNumber }
            .thenBy { it.chunk.chunkIndex }).take(topK.coerceIn(1, 30))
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
}
