package com.example.experimental.core

import com.example.experimental.documents.ExperimentalCitationManager
import com.example.experimental.providers.ExperimentalAIResponse
import com.example.experimental.providers.ExperimentalSourcePassage

/**
 * Validates and sanitizes responses produced by open-weight experimental models.
 *
 * Responsibilities:
 * 1. Strips accidental internal metadata tags or raw LaTeX backslashes if an open-weight model
 *    echoes prompt headers (`--- Passage #1 ---`, `[DOC_ID:...]`, `\rightarrow`, `Na^+`).
 * 2. Extracts all inline citations and verifies each cited page number and quote against the
 *    actual retrieved [ExperimentalSourcePassage]s via [ExperimentalCitationManager].
 * 3. Flags any unverified or fabricated page citations in `validationWarnings` and removes
 *    fabricated page claims so students are never shown hallucinated page numbers.
 */
object ExperimentalResponseValidator {

    private val echoedPassageHeaderRegex = Regex("""---\s*Passage\s*#\d+\s*---""", RegexOption.IGNORE_CASE)
    private val rawLatexArrowRegex = Regex("""\\(?:rightarrow|to|longrightarrow)\b""")
    private val rawLatexEquilibriumRegex = Regex("""\\rightleftharpoons\b""")
    private val rawLatexApproxRegex = Regex("""\\approx\b""")
    private val rawIonSuperscriptRegex = Regex("""(?<=[A-Za-z0-9)])\^\{?([0-9]*[+\-])\}?""")
    private val rawChemicalSubscriptRegex = Regex("""(?<=[A-Za-z)])_\{?([0-9]{1,2})\}?""")

    fun validateAndEnrich(
        rawResponse: ExperimentalAIResponse,
        sourcePassages: List<ExperimentalSourcePassage>
    ): ExperimentalAIResponse {
        val cleanedText = cleanScientificTypography(rawResponse.text)
        val verification = ExperimentalCitationManager.verifyAndExtractCitations(
            responseText = cleanedText,
            sourcePassages = sourcePassages
        )

        val warnings = mutableListOf<String>()
        warnings.addAll(rawResponse.validationWarnings)
        warnings.addAll(verification.warnings)

        if (sourcePassages.isNotEmpty() && verification.verifiedCitations.isEmpty()) {
            warnings.add("Model response did not include any verifiable page citation from the provided passages.")
        }

        return rawResponse.copy(
            text = verification.sanitizedTextWithVerifiedCitationsOnly,
            citations = verification.verifiedCitations,
            validationWarnings = warnings.distinct()
        )
    }

    fun cleanScientificTypography(raw: String): String {
        if (raw.isBlank()) return ""
        var text = echoedPassageHeaderRegex.replace(raw, "")
        text = rawLatexArrowRegex.replace(text, "→")
        text = rawLatexEquilibriumRegex.replace(text, "⇌")
        text = rawLatexApproxRegex.replace(text, "≈")

        text = rawIonSuperscriptRegex.replace(text) { m ->
            m.groupValues[1].map { ch ->
                when (ch) {
                    '0' -> '⁰'; '1' -> '¹'; '2' -> '²'; '3' -> '³'; '4' -> '⁴'
                    '5' -> '⁵'; '6' -> '⁶'; '7' -> '⁷'; '8' -> '⁸'; '9' -> '⁹'
                    '+' -> '⁺'; '-' -> '⁻'
                    else -> ch
                }
            }.joinToString("")
        }

        text = rawChemicalSubscriptRegex.replace(text) { m ->
            m.groupValues[1].map { ch ->
                when (ch) {
                    '0' -> '₀'; '1' -> '₁'; '2' -> '₂'; '3' -> '₃'; '4' -> '₄'
                    '5' -> '₅'; '6' -> '₆'; '7' -> '₇'; '8' -> '₈'; '9' -> '₉'
                    else -> ch
                }
            }.joinToString("")
        }

        return text.trim()
    }
}
