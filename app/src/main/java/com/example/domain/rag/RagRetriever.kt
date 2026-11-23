package com.example.domain.rag

import com.example.data.local.PdfChunkEntity
import kotlin.math.ln

data class PdfCitation(
    val fileName: String,
    val pageNumber: Int
) {
    fun toStorageString(): String = "$fileName|$pageNumber"

    companion object {
        fun fromStorageString(raw: String): PdfCitation? {
            val parts = raw.split("|")
            if (parts.size < 2) return null
            val page = parts.last().trim().toIntOrNull() ?: return null
            val name = parts.dropLast(1).joinToString("|").trim()
            if (name.isBlank()) return null
            return PdfCitation(name, page)
        }
    }
}

object RagRetriever {
    private val arabicDiacritics = Regex("[\u064B-\u065F\u0670\u0640]")
    private val nonWordRegex = Regex("[^\\p{L}\\p{N}\\s]+")

    fun normalizeForSearch(text: String): String {
        return text
            .replace(arabicDiacritics, "")
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('آ', 'ا')
            .replace('ى', 'ي')
            .replace('ة', 'ه')
            .replace('ؤ', 'و')
            .replace('ئ', 'ي')
            .lowercase()
            .replace(nonWordRegex, " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun chunkPageText(
        subjectId: String,
        pdfFileId: String,
        fileName: String,
        pageNumber: Int,
        pageText: String,
        maxChars: Int = 950,
        overlap: Int = 150
    ): List<PdfChunkEntity> {
        val clean = pageText.trim()
        if (clean.isEmpty()) return emptyList()
        if (clean.length <= maxChars) {
            return listOf(
                PdfChunkEntity(
                    subjectId = subjectId,
                    pdfFileId = pdfFileId,
                    fileName = fileName,
                    pageNumber = pageNumber,
                    chunkIndex = 0,
                    text = clean,
                    normalizedText = normalizeForSearch(clean)
                )
            )
        }

        val chunks = mutableListOf<PdfChunkEntity>()
        var start = 0
        var index = 0
        while (start < clean.length) {
            var end = (start + maxChars).coerceAtMost(clean.length)
            if (end < clean.length) {
                val breakPos = clean.lastIndexOf('\n', end).takeIf { it > start + maxChars / 2 }
                    ?: clean.lastIndexOf(' ', end).takeIf { it > start + maxChars / 2 }
                if (breakPos != null) end = breakPos
            }
            val slice = clean.substring(start, end).trim()
            if (slice.isNotEmpty()) {
                chunks.add(
                    PdfChunkEntity(
                        subjectId = subjectId,
                        pdfFileId = pdfFileId,
                        fileName = fileName,
                        pageNumber = pageNumber,
                        chunkIndex = index++,
                        text = slice,
                        normalizedText = normalizeForSearch(slice)
                    )
                )
            }
            if (end >= clean.length) break
            start = (end - overlap).coerceAtLeast(start + 1)
        }
        return chunks
    }

    /**
     * Retrieves the top-K relevant chunks across the subject (or scoped to a single PDF)
     * using bilingual BM25/TF-IDF token matching.
     */
    fun retrieveRelevantChunks(
        allChunks: List<PdfChunkEntity>,
        query: String,
        scopeFileId: String? = null,
        topK: Int = 10
    ): List<PdfChunkEntity> {
        val pool = if (scopeFileId.isNullOrBlank()) allChunks else allChunks.filter { it.pdfFileId == scopeFileId }
        if (pool.isEmpty()) return emptyList()

        val queryTokens = normalizeForSearch(query)
            .split(" ")
            .filter { it.length >= 2 }
            .distinct()

        if (queryTokens.isEmpty()) {
            return selectRepresentativeChunks(pool, scopeFileId = null, maxTotalChars = 12_000)
        }

        val docCount = pool.size.toDouble()
        val dfMap = queryTokens.associateWith { token ->
            pool.count { it.normalizedText.contains(token) }.coerceAtLeast(1)
        }

        val scored = pool.map { chunk ->
            var score = 0.0
            val text = chunk.normalizedText
            val fileNameNorm = normalizeForSearch(chunk.fileName)
            for (token in queryTokens) {
                val idf = ln((docCount + 1.0) / (dfMap[token] ?: 1)) + 1.0
                val occurrences = countOccurrences(text, token)
                if (occurrences > 0) {
                    score += (1.0 + ln(occurrences.toDouble())) * idf
                }
                if (fileNameNorm.contains(token)) {
                    score += 1.5 * idf
                }
            }
            // Page number hint in query (e.g. "صفحة 5" or "page 5")
            val pageMention = Regex("(?:صفحة|ص|page|p\\.?)\\s*(\\d+)", RegexOption.IGNORE_CASE)
                .find(query)?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (pageMention != null && chunk.pageNumber == pageMention) {
                score += 8.0
            }
            chunk to score
        }

        val positive = scored.filter { it.second > 0.0 }
            .sortedByDescending { it.second }
            .take(topK)
            .map { it.first }

        return if (positive.isNotEmpty()) {
            positive
        } else {
            selectRepresentativeChunks(pool, scopeFileId = null, maxTotalChars = 10_000)
        }
    }

    /**
     * Evenly samples representative chunks across ALL files and pages for large subjects
     * so whole-subject summaries, knowledge bases, and quizzes cover every uploaded file
     * without overflowing model context limits.
     */
    fun selectRepresentativeChunks(
        allChunks: List<PdfChunkEntity>,
        scopeFileId: String? = null,
        maxTotalChars: Int = 18_000
    ): List<PdfChunkEntity> {
        val pool = if (scopeFileId.isNullOrBlank()) allChunks else allChunks.filter { it.pdfFileId == scopeFileId }
        if (pool.isEmpty()) return emptyList()

        val totalChars = pool.sumOf { it.text.length }
        if (totalChars <= maxTotalChars) return pool

        // Group by file so every file gets fair coverage
        val byFile = pool.groupBy { it.pdfFileId }
        val perFileBudget = (maxTotalChars / byFile.size.coerceAtLeast(1)).coerceAtLeast(1500)
        val selected = mutableListOf<PdfChunkEntity>()

        for ((_, fileChunks) in byFile) {
            val sorted = fileChunks.sortedWith(compareBy({ it.pageNumber }, { it.chunkIndex }))
            val avgChunk = (sorted.sumOf { it.text.length } / sorted.size.coerceAtLeast(1)).coerceAtLeast(300)
            val targetCount = (perFileBudget / avgChunk).coerceIn(2, sorted.size)
            val step = sorted.size.toDouble() / targetCount.toDouble()
            var used = 0
            for (i in 0 until targetCount) {
                val idx = (i * step).toInt().coerceIn(0, sorted.lastIndex)
                val c = sorted[idx]
                if (used + c.text.length <= perFileBudget + 600) {
                    selected.add(c)
                    used += c.text.length
                }
            }
        }
        return selected.distinctBy { it.id }
    }

    fun formatChunksForPrompt(chunks: List<PdfChunkEntity>): String {
        if (chunks.isEmpty()) return "(No extracted PDF text available yet.)"
        return chunks.joinToString("\n\n---\n\n") { chunk ->
            "[SOURCE: ${chunk.fileName} | PAGE: ${chunk.pageNumber}]\n${chunk.text}"
        }
    }

    /**
     * Parses citations embedded in AI responses such as:
     * [lecture1.pdf - صفحة 4], [lecture1.pdf - p. 4], [lecture1.pdf | 4]
     */
    fun extractCitationsFromText(
        text: String,
        knownFileNames: List<String>
    ): List<PdfCitation> {
        val results = linkedSetOf<PdfCitation>()
        val bracketRegex = Regex("\\[([^\\]]+?)\\]")
        val pageRegex = Regex("(?:صفحة|ص\\.?|page|p\\.?|PAGE:)\\s*(\\d+)", RegexOption.IGNORE_CASE)

        for (match in bracketRegex.findAll(text)) {
            val inside = match.groupValues[1]
            val pageNum = pageRegex.find(inside)?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?: Regex("\\|\\s*(\\d+)").find(inside)?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?: continue

            val matchedFile = knownFileNames.firstOrNull { file ->
                inside.contains(file, ignoreCase = true) ||
                    inside.contains(file.removeSuffix(".pdf"), ignoreCase = true)
            } ?: inside.substringBefore("-").substringBefore("|").substringBefore("صفحة")
                .substringBefore("page").trim()

            if (matchedFile.isNotBlank()) {
                results.add(PdfCitation(matchedFile, pageNum))
            }
        }
        return results.toList().take(20)
    }

    private fun countOccurrences(haystack: String, needle: String): Int {
        if (needle.isEmpty()) return 0
        var count = 0
        var idx = haystack.indexOf(needle)
        while (idx >= 0) {
            count++
            idx = haystack.indexOf(needle, idx + needle.length)
        }
        return count
    }
}
