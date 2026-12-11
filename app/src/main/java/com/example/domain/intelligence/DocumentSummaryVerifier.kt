package com.example.domain.intelligence

import com.example.core.AppLanguage
import kotlin.math.min

/**
 * Post-generation Pre-Delivery Verification Gate for Document Summary ("ملخص الملف").
 *
 * Ensures:
 * 1. Every clickable page citation (`[docName - صفحة X]` / `[docName - p. X]`) points to a valid page
 *    inside `1..totalPages` (stripping/remediating hallucinated out-of-range page numbers).
 * 2. Repeated identical bullet lines across sections are cleanly deduplicated.
 * 3. Incomplete coverage (OCR-pending or unprocessed pages) is reported honestly — NEVER claiming 100%,
 *    with a clear top callout listing which pages still need OCR or indexing.
 */
object DocumentSummaryVerifier {

    data class VerificationResult(
        val sanitizedMarkdown: String,
        val verifiedCitationsCount: Int,
        val invalidCitationsRemovedCount: Int,
        val deduplicatedLinesCount: Int,
        val verifiedCoveragePercent: Int,
        val incompletePagesWarning: String?,
        val warnings: List<String>
    )

    private val PAGE_CITATION_REGEX = Regex(
        """\[([^\[\]\n]+?)\s*-\s*(?:صفحة|ص\.?|p\.?|page)\s*(\d+)(?:\s*[-–—]\s*(\d+))?\]""",
        setOf(RegexOption.IGNORE_CASE)
    )
    private val FALSE_100_CLAIM_REGEX = Regex(
        """^.*(?:100\s*%|100\s*٪|تغطية كاملة بنسبة\s*100|تم تحليل كامل الملف بنسبة\s*100|100%\s*(?:coverage|complete|analyzed)).*$""",
        setOf(RegexOption.IGNORE_CASE)
    )

    fun verifyAndSanitize(
        rawMarkdown: String,
        documentName: String,
        totalPages: Int,
        coveredPages: List<Int>,
        ocrPendingPages: List<Int>,
        unprocessedPages: List<Int>,
        language: AppLanguage,
        hasTables: Boolean = false,
        hasEquations: Boolean = false
    ): VerificationResult {
        val safeTotalPages = totalPages.coerceAtLeast(1)
        val normalizedMissing = (ocrPendingPages + unprocessedPages)
            .filter { it in 1..safeTotalPages }
            .distinct()
            .sorted()
        val effectiveCovered = coveredPages
            .filter { it in 1..safeTotalPages && it !in normalizedMissing }
            .distinct()
            .sorted()

        val rawPct = ((effectiveCovered.size * 100) / safeTotalPages).coerceIn(0, 100)
        val verifiedCoveragePercent = if (normalizedMissing.isNotEmpty()) {
            min(99, rawPct)
        } else {
            rawPct
        }

        val warnings = mutableListOf<String>()
        var verifiedCitations = 0
        var invalidCitations = 0
        var deduplicatedLines = 0

        val seenBullets = HashSet<String>()
        val cleanedLines = mutableListOf<String>()

        val lines = rawMarkdown.replace("\r\n", "\n").split('\n')
        for (rawLine in lines) {
            // Strip dishonest 100% claims when pages are actually missing/OCR-pending
            if (normalizedMissing.isNotEmpty() && FALSE_100_CLAIM_REGEX.matches(rawLine.trim())) {
                warnings += "Removed dishonest 100% coverage claim due to unprocessed pages: $normalizedMissing"
                continue
            }

            // Validate & sanitize clickable citations `[docName - صفحة X]` / `[docName - p. X]`
            val citationValidatedLine = PAGE_CITATION_REGEX.replace(rawLine) { match ->
                val rawDoc = match.groupValues[1].trim()
                val startPage = match.groupValues[2].toIntOrNull() ?: -1
                val endPage = match.groupValues[3].toIntOrNull()
                val isValidStart = startPage in 1..safeTotalPages
                val isValidEnd = endPage == null || (endPage in startPage..safeTotalPages)
                if (isValidStart && isValidEnd) {
                    verifiedCitations++
                    match.value
                } else {
                    invalidCitations++
                    if (endPage != null && startPage in 1..safeTotalPages) {
                        verifiedCitations++
                        val prefix = if (language == AppLanguage.AR) "صفحة" else "p."
                        "[$rawDoc - $prefix $startPage]"
                    } else {
                        ""
                    }
                }
            }.replace(Regex(" {2,}"), " ").trimEnd()

            // Deduplicate identical substantive bullet points across sections (preserve headings/tables/code)
            val trimmed = citationValidatedLine.trim()
            val isBullet = trimmed.startsWith("- ") || trimmed.startsWith("* ") ||
                Regex("""^\d+[.)]\s+.*""").matches(trimmed)
            if (isBullet && trimmed.length >= 24) {
                val fingerprint = trimmed
                    .lowercase()
                    .replace(PAGE_CITATION_REGEX, "")
                    .replace(Regex("""[^\p{L}\p{N}]"""), "")
                if (fingerprint.length >= 16 && !seenBullets.add(fingerprint)) {
                    deduplicatedLines++
                    continue
                }
            }

            cleanedLines += citationValidatedLine
        }

        if (invalidCitations > 0) {
            warnings += "Stripped $invalidCitations out-of-range page citation(s) outside 1..$safeTotalPages."
        }
        if (deduplicatedLines > 0) {
            warnings += "Removed $deduplicatedLines repeated bullet line(s)."
        }

        var body = cleanedLines.joinToString("\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()

        // Ensure honest incomplete-document banner appears at top whenever OCR/unprocessed pages exist
        val incompleteWarning = if (normalizedMissing.isNotEmpty()) {
            val pagesPreview = if (normalizedMissing.size <= 12) {
                normalizedMissing.joinToString(", ")
            } else {
                normalizedMissing.take(12).joinToString(", ") + " ..."
            }
            if (language == AppLanguage.AR) {
                "⚠️ **تنبيه تغطية غير مكتملة ($verifiedCoveragePercent% من $safeTotalPages صفحة)**: " +
                    "توجد صفحات لم يُستخرج نصها بالكامل أو تحتاج إلى تحليل بصري (OCR) وهي: ($pagesPreview). " +
                    "للحصول على ملخص أدق لهذه الصفحات، شغّل OCR ثم أعد تحديث الملخص."
            } else {
                "⚠️ **Partial Coverage Notice ($verifiedCoveragePercent% of $safeTotalPages pages)**: " +
                    "Pages ($pagesPreview) lack full extracted text or need Vision OCR. " +
                    "Run OCR on remaining pages and refresh the summary for full coverage."
            }
        } else {
            null
        }

        if (incompleteWarning != null && !body.contains("⚠️")) {
            body = "$incompleteWarning\n\n$body"
        }

        if (hasTables && !body.contains("|") && !body.contains("جدول") && !body.contains("Table")) {
            warnings += "Source contains structured tables that may merit verification."
        }
        if (hasEquations && !body.contains("$$") && !body.contains("=")) {
            warnings += "Source contains equations/formulas; verify symbol coverage."
        }

        return VerificationResult(
            sanitizedMarkdown = body,
            verifiedCitationsCount = verifiedCitations,
            invalidCitationsRemovedCount = invalidCitations,
            deduplicatedLinesCount = deduplicatedLines,
            verifiedCoveragePercent = verifiedCoveragePercent,
            incompletePagesWarning = incompleteWarning,
            warnings = warnings
        )
    }
}
