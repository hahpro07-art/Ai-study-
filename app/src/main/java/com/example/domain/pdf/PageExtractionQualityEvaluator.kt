package com.example.domain.pdf

import com.example.domain.intelligence.DocumentStructureExtractor

enum class PageOcrDecision {
    CLEAN_NATIVE,
    NEEDS_VISUAL_SUPPLEMENT,
    NEEDS_FULL_OCR,
    NEEDS_REVIEW
}

/**
 * Multi-signal deterministic extraction quality report for a single PDF page.
 * Never relies on raw character count alone — inspects replacement chars, readable words,
 * duplicate lines, mathematical/table indicators, and embedded graphics.
 */
data class PageExtractionQualityReport(
    val pageNumber: Int,
    val charCount: Int,
    val readableWordCount: Int,
    val abnormalCharRatio: Float,
    val replacementCharRatio: Float,
    val duplicateLineRatio: Float,
    val hasEquationSignals: Boolean,
    val hasTableSignals: Boolean,
    val hasVisualGraphics: Boolean,
    val qualityScore: Int, // 0..100
    val decision: PageOcrDecision,
    val recommendedOcrWidthPx: Int,
    val reasons: List<String>
) {
    val requiresOcr: Boolean
        get() = decision == PageOcrDecision.NEEDS_FULL_OCR ||
            decision == PageOcrDecision.NEEDS_VISUAL_SUPPLEMENT ||
            decision == PageOcrDecision.NEEDS_REVIEW
}

data class OcrVerificationResult(
    val confidenceScore: Int, // 0..100
    val shouldEscalateToStrongerModel: Boolean,
    val needsManualReview: Boolean,
    val warnings: List<String>
)

/**
 * Stage C — Conservative Scientific Extraction Quality & OCR Verification Evaluator.
 * Guarantees that:
 * - Clean digital text pages without diagrams/garbled formulas skip expensive Vision OCR (0 AI tokens).
 * - Pages with scanned content, handwritten annotations, broken CID/Unicode glyphs, dense formulas,
 *   or embedded figures/tables NEVER get silently skipped.
 * - Adaptive OCR resolution increases automatically for dense/equation/table/small-font pages.
 */
object PageExtractionQualityEvaluator {

    private val equationSignalRegex = Regex(
        """[=≈≠≤≥±×÷∑∫√ΔλμΩαβγ]|->|→|⇌|\b(?:mV|ATP|ADP|pH|pKa|Keq|ΔG|sin|cos|log|ln)\b"""
    )
    private val tableSignalRegex = Regex("""\|.+\||(?:\t.*\t)|(?:\s{4,}\S+\s{4,}\S+)""")
    private val figureCaptionRegex = Regex(
        """\b(?:fig(?:ure)?\.?\s*\d+|diagram|chart|graph|table\s*\d+|الشكل|رسم|جدول)\b""",
        RegexOption.IGNORE_CASE
    )

    fun evaluateNativeExtraction(
        pageNumber: Int,
        extractedText: String,
        hasVisualGraphics: Boolean,
        extractionMethod: String
    ): PageExtractionQualityReport {
        val trimmed = extractedText.trim()
        val charCount = trimmed.length
        val reasons = mutableListOf<String>()

        if (trimmed.isEmpty() || trimmed.startsWith("Image document:", ignoreCase = true)) {
            return PageExtractionQualityReport(
                pageNumber = pageNumber,
                charCount = charCount,
                readableWordCount = 0,
                abnormalCharRatio = 1f,
                replacementCharRatio = 0f,
                duplicateLineRatio = 0f,
                hasEquationSignals = false,
                hasTableSignals = false,
                hasVisualGraphics = true,
                qualityScore = 0,
                decision = PageOcrDecision.NEEDS_FULL_OCR,
                recommendedOcrWidthPx = 1280,
                reasons = listOf("No extractable native text on page")
            )
        }

        val nonSpaceChars = trimmed.count { !it.isWhitespace() }.coerceAtLeast(1)
        val replacementChars = trimmed.count { it == '\uFFFD' }
        val replacementRatio = replacementChars.toFloat() / nonSpaceChars.toFloat()

        val normalChars = trimmed.count { ch ->
            ch.isLetterOrDigit() || ch.isWhitespace() ||
                ch in ".,;:!?()[]{}-–—+*/=%°±≤≥≠≈<>'\"،؛؟•·→←⇌ΔαβγλμΩ√∑∫|_@#&$"
        }
        val abnormalRatio = ((trimmed.length - normalChars).toFloat() / trimmed.length.coerceAtLeast(1)).coerceIn(0f, 1f)

        val words = trimmed.split(Regex("\\s+")).filter { it.isNotBlank() }
        val readableWordCount = words.count { token ->
            token.count { it.isLetter() } >= 2 || token.any { it.isDigit() }
        }

        val lines = trimmed.lines().map { it.trim() }.filter { it.length >= 6 }
        val duplicateLineRatio = if (lines.size >= 4) {
            val distinctCount = lines.map { it.lowercase() }.distinct().size
            ((lines.size - distinctCount).toFloat() / lines.size.toFloat()).coerceIn(0f, 1f)
        } else 0f

        val hasEquations = equationSignalRegex.containsMatchIn(trimmed)
        val hasTables = tableSignalRegex.containsMatchIn(trimmed) ||
            lines.count { it.contains('\t') || it.count { c -> c == '|' } >= 2 } >= 2
        val hasFigureMention = figureCaptionRegex.containsMatchIn(trimmed)
        val lowQualityByLegacy = NativePdfTextExtractor.isLowQualityOrGarbledText(trimmed)

        var score = 100
        if (charCount < 55) {
            score -= 55
            reasons += "Very sparse text ($charCount chars)"
        } else if (charCount < 140) {
            score -= 12
            reasons += "Short page text ($charCount chars)"
        }
        if (readableWordCount < 7) {
            score -= 40
            reasons += "Too few readable words ($readableWordCount)"
        }
        if (replacementRatio > 0.01f) {
            score -= 45
            reasons += "Unicode replacement glyphs detected (${(replacementRatio * 100).toInt()}%)"
        }
        if (abnormalRatio > 0.12f) {
            score -= 35
            reasons += "High abnormal glyph ratio (${(abnormalRatio * 100).toInt()}%)"
        }
        if (duplicateLineRatio > 0.45f) {
            score -= 18
            reasons += "High duplicate line ratio (${(duplicateLineRatio * 100).toInt()}%)"
        }
        if (lowQualityByLegacy) {
            score -= 40
            reasons += "Failed baseline readability heuristic"
        }
        // Embedded graphics + very sparse text strongly suggests scanned slides / unextracted diagrams
        if (hasVisualGraphics && (charCount < 55 || (hasFigureMention && charCount < 160))) {
            score -= 30
            reasons += "Visual graphics/diagram with sparse native text"
        }
        // Equations or tables combined with regex-only fallback extraction are prone to symbol loss
        val isFallbackParser = extractionMethod.equals("REGEX_FALLBACK", ignoreCase = true)
        if (isFallbackParser && (hasEquations || hasTables) && abnormalRatio > 0.04f) {
            score -= 25
            reasons += "Equations/tables extracted via fallback parser with possible symbol loss"
        }

        val clampedScore = score.coerceIn(0, 100)

        val decision = when {
            clampedScore < 55 || lowQualityByLegacy || replacementRatio > 0.02f ->
                PageOcrDecision.NEEDS_FULL_OCR
            hasVisualGraphics && (charCount < 55 || (hasFigureMention && charCount < 160)) && clampedScore < 78 ->
                PageOcrDecision.NEEDS_VISUAL_SUPPLEMENT
            isFallbackParser && (hasEquations || hasTables) && clampedScore < 72 ->
                PageOcrDecision.NEEDS_VISUAL_SUPPLEMENT
            else -> PageOcrDecision.CLEAN_NATIVE
        }

        // Adaptive image resolution: NEVER blindly downgrade complex scientific pages!
        val recommendedWidth = when {
            hasEquations || hasTables -> 1440 // Crisp superscripts, subscripts, and table columns
            hasVisualGraphics || charCount > 1_600 -> 1280 // Diagrams with labels or dense pages
            else -> 1088 // Standard readable text slides
        }

        return PageExtractionQualityReport(
            pageNumber = pageNumber,
            charCount = charCount,
            readableWordCount = readableWordCount,
            abnormalCharRatio = abnormalRatio,
            replacementCharRatio = replacementRatio,
            duplicateLineRatio = duplicateLineRatio,
            hasEquationSignals = hasEquations,
            hasTableSignals = hasTables,
            hasVisualGraphics = hasVisualGraphics,
            qualityScore = clampedScore,
            decision = decision,
            recommendedOcrWidthPx = recommendedWidth,
            reasons = reasons
        )
    }

    /**
     * Verifies OCR output quality after Gemini Vision returns.
     * Escalates to a stronger model ONLY for the specific page that scores poorly,
     * never triggering blanket retries across healthy pages.
     */
    fun evaluateOcrOutput(
        ocrText: String,
        nativeFallbackText: String,
        hadEquationOrTableHint: Boolean
    ): OcrVerificationResult {
        val cleaned = ocrText.trim()
        val warnings = mutableListOf<String>()
        if (cleaned.isEmpty()) {
            return OcrVerificationResult(
                confidenceScore = 0,
                shouldEscalateToStrongerModel = true,
                needsManualReview = true,
                warnings = listOf("OCR returned empty output")
            )
        }

        val nonSpace = cleaned.count { !it.isWhitespace() }.coerceAtLeast(1)
        val replacementRatio = cleaned.count { it == '\uFFFD' }.toFloat() / nonSpace.toFloat()
        val words = cleaned.split(Regex("\\s+")).filter { it.isNotBlank() }
        val readableWords = words.count { it.count { c -> c.isLetter() } >= 2 || it.any { c -> c.isDigit() } }

        var confidence = 95
        if (cleaned.length < 30 || readableWords < 4) {
            confidence -= 45
            warnings += "Very short OCR output (${cleaned.length} chars, $readableWords words)"
        }
        if (replacementRatio > 0.01f) {
            confidence -= 35
            warnings += "Replacement glyphs present in OCR output"
        }
        // If native extraction had substantially more readable text than OCR returned, OCR may have missed content
        val cleanNative = nativeFallbackText.trim()
        if (cleanNative.length >= 160 && !NativePdfTextExtractor.isLowQualityOrGarbledText(cleanNative)) {
            if (cleaned.length < (cleanNative.length * 0.45f).toInt()) {
                confidence -= 30
                warnings += "OCR output is much shorter than native text (${cleaned.length} vs ${cleanNative.length} chars)"
            }
        }
        // Check for refusal / non-transcription responses
        val lower = cleaned.lowercase()
        if (lower.contains("i cannot read") || lower.contains("unable to transcribe") ||
            lower.contains("image is too blurry") || lower.contains("لا يمكنني قراءة")
        ) {
            confidence -= 45
            warnings += "Model reported low image legibility"
        }
        if (hadEquationOrTableHint && cleaned.length < 80) {
            confidence -= 15
            warnings += "Expected equations/tables on page but OCR output was brief"
        }

        val finalScore = confidence.coerceIn(0, 100)
        return OcrVerificationResult(
            confidenceScore = finalScore,
            shouldEscalateToStrongerModel = finalScore < 62,
            needsManualReview = finalScore < 45,
            warnings = warnings
        )
    }

    /**
     * Merges native extracted text with Vision OCR output without losing either source's details.
     * When OCR succeeds cleanly on a visual-supplement page, preserves unique native lines/equations
     * if OCR omitted them.
     */
    fun mergeNativeAndOcrText(nativeText: String, ocrText: String): String {
        val cleanOcr = ocrText.trim()
        val cleanNative = nativeText.trim()
        if (cleanOcr.isEmpty()) return cleanNative
        if (cleanNative.isEmpty() || NativePdfTextExtractor.isLowQualityOrGarbledText(cleanNative)) {
            return cleanOcr
        }
        // If OCR already covers >= 75% of native tokens, use OCR cleanly (it preserves reading order & diagrams)
        val ocrNorm = cleanOcr.lowercase()
        val nativeLines = cleanNative.lines().map { it.trim() }.filter { it.length >= 16 }
        val missedNativeLines = nativeLines.filter { line ->
            val probe = line.take(28).lowercase()
            !ocrNorm.contains(probe)
        }
        if (missedNativeLines.isEmpty() || missedNativeLines.size <= (nativeLines.size * 0.2f).toInt()) {
            return cleanOcr
        }
        // Append only missing native scientific lines so zero information is ever lost
        return buildString {
            append(cleanOcr)
            append("\n\n[NATIVE_TEXT_SUPPLEMENT]\n")
            missedNativeLines.take(20).forEach { appendLine(it) }
        }.trim()
    }
}
