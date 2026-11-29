package com.example.experimental.documents

import com.example.experimental.providers.ExperimentalCitationRef
import com.example.experimental.providers.ExperimentalSourcePassage

data class CitationVerificationResult(
    val sanitizedTextWithVerifiedCitationsOnly: String,
    val verifiedCitations: List<ExperimentalCitationRef>,
    val rejectedCitations: List<ExperimentalCitationRef>,
    val warnings: List<String>
)

/**
 * Source-Page Citation Extractor & Grounding Verifier for the Experimental AI Engine.
 *
 * Strict Non-Hallucination Rules (Section 7):
 * 1. Every retrieved passage preserves its original `documentId`, `pageNumber`, and `chunkId`.
 * 2. Every inline citation in an AI response (`[fileName - صفحة X | "quote"]` or `[fileName - page X | "quote"]`)
 *    is checked against the actual retrieved [ExperimentalSourcePassage]s.
 * 3. If a citation claims a page number that does NOT exist in `sourcePassages`, it is flagged as
 *    fabricated (`verifiedInSource = false`), added to `rejectedCitations`, and stripped from the
 *    student-facing prose so fabricated page numbers are never displayed.
 */
object ExperimentalCitationManager {

    private val citationBracketRegex = Regex(
        """\[\s*([^\]|\n]+?)\s*[-–—]\s*(?:صفحة|ص\.?|page|p\.?)\s*([0-9٠-٩]+)(?:\s*\|\s*["“”«]?([^"”»\]\n]+)["“”»]?)?\s*\]""",
        RegexOption.IGNORE_CASE
    )

    fun verifyAndExtractCitations(
        responseText: String,
        sourcePassages: List<ExperimentalSourcePassage>
    ): CitationVerificationResult {
        if (responseText.isBlank()) {
            return CitationVerificationResult(
                sanitizedTextWithVerifiedCitationsOnly = "",
                verifiedCitations = emptyList(),
                rejectedCitations = emptyList(),
                warnings = emptyList()
            )
        }

        val passagesByPage = sourcePassages.groupBy { it.pageNumber }
        val verified = mutableListOf<ExperimentalCitationRef>()
        val rejected = mutableListOf<ExperimentalCitationRef>()
        val warnings = mutableListOf<String>()

        val sanitizedText = citationBracketRegex.replace(responseText) { match ->
            val rawDocLabel = match.groupValues[1].trim()
            val rawPageDigits = normalizeArabicDigits(match.groupValues[2].trim())
            val pageNumber = rawPageDigits.toIntOrNull() ?: -1
            val rawQuote = match.groupValues[3].trim()

            val matchingPassages = passagesByPage[pageNumber].orEmpty()
            if (matchingPassages.isEmpty()) {
                val fabricated = ExperimentalCitationRef(
                    documentId = "unverified",
                    documentName = rawDocLabel,
                    pageNumber = pageNumber,
                    exactQuote = rawQuote,
                    verifiedInSource = false
                )
                rejected.add(fabricated)
                warnings.add("Removed unverified citation to page $pageNumber (not present in retrieved source passages).")
                "" // Strip fabricated citation bracket from output
            } else {
                val primaryPassage = matchingPassages.first()
                val quoteMatches = rawQuote.isBlank() || matchingPassages.any { passage ->
                    isQuoteGroundedInPassage(rawQuote, passage.text)
                }

                if (!quoteMatches) {
                    warnings.add(
                        "Page $pageNumber is valid, but quote '${rawQuote.take(40)}' was paraphrased; snapping to verified page anchor."
                    )
                }

                val verifiedQuote = if (quoteMatches && rawQuote.isNotBlank()) {
                    rawQuote
                } else {
                    primaryPassage.text.trim().take(75).replace("\n", " ")
                }

                val ref = ExperimentalCitationRef(
                    documentId = primaryPassage.documentId,
                    documentName = primaryPassage.documentName,
                    pageNumber = pageNumber,
                    exactQuote = verifiedQuote,
                    verifiedInSource = true
                )
                verified.add(ref)
                "[${primaryPassage.documentName} - صفحة $pageNumber | \"$verifiedQuote\"]"
            }
        }.replace(Regex("""[ \t]{2,}"""), " ").trim()

        return CitationVerificationResult(
            sanitizedTextWithVerifiedCitationsOnly = sanitizedText,
            verifiedCitations = verified.distinctBy { "${it.documentId}:${it.pageNumber}:${it.exactQuote}" },
            rejectedCitations = rejected,
            warnings = warnings
        )
    }

    private fun isQuoteGroundedInPassage(quote: String, passageText: String): Boolean {
        val normQuote = normalizeForComparison(quote)
        val normPassage = normalizeForComparison(passageText)
        if (normQuote.isEmpty()) return true
        if (normPassage.contains(normQuote)) return true

        // Check token overlap for minor punctuation differences (>= 75% of quote tokens must appear in passage)
        val quoteTokens = normQuote.split(' ').filter { it.length >= 3 }
        if (quoteTokens.isEmpty()) return true
        val matched = quoteTokens.count { normPassage.contains(it) }
        return (matched.toDouble() / quoteTokens.size.toDouble()) >= 0.75
    }

    private fun normalizeForComparison(text: String): String {
        return text.lowercase()
            .replace(Regex("""[^\p{L}\p{N}+\-]+"""), " ")
            .trim()
    }

    private fun normalizeArabicDigits(s: String): String {
        return s.map { ch ->
            when (ch) {
                in '٠'..'٩' -> ('0'.code + (ch.code - '٠'.code)).toChar()
                in '۰'..'۹' -> ('0'.code + (ch.code - '۰'.code)).toChar()
                else -> ch
            }
        }.joinToString("")
    }
}
