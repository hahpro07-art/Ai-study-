package com.example.domain.pdf

import com.example.data.local.PdfPageEntity

enum class PageOcrDecision {
    /** Native embedded text is clean and readable — skip OCR completely (0 Baidu / 0 Gemini calls). */
    CLEAN_NATIVE,
    /**
     * Native embedded text is clean and readable AND the page contains an embedded diagram/figure/chart.
     * Full-page OCR MUST BE SKIPPED (`requiresOcr == false`); native text is preserved and only an optional,
     * dedicated visual-analysis path (`requiresVisualAnalysis == true`) is flagged when diagram interpretation is needed.
     */
    NEEDS_VISUAL_SUPPLEMENT,
    /** Scanned/image-only page, extraction failure, or corrupted/unreadable glyphs — eligible for OCR. */
    NEEDS_FULL_OCR,
    /** Extracted text is severely corrupted or unverified and requires OCR / manual review. */
    NEEDS_REVIEW
}

/**
 * Single authoritative page-level native extraction & OCR eligibility report.
 * Shared identically by:
 * - Initial PDF ingestion (`NativePdfTextExtractor` -> `PdfIngestionEngine.ingestPdfs`)
 * - Pending-page OCR waves (`PdfIngestionEngine.runVisionOcrForDocumentPendingPages`)
 * - Knowledge-base indexing (`DocumentStructureExtractor.pageNeedsVisionOcr` & `DocumentIntelligenceEngine`)
 * - Deep explanation & document summaries (`DocumentSummaryEngine`)
 * - Reprocessing, recovery & single-page OCR (`ScholarAiLongTaskWorker`, `PdfIngestionEngine.runVisionOcrForSinglePage`)
 *
 * Strict Native-First rule:
 * A page with readable native text MUST NEVER trigger OCR merely because it is short,
 * is a title slide, contains equations/tables/Greek/Arabic symbols, or contains an embedded image.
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
    val reasons: List<String>,
    val nativeExtractionSuccess: Boolean = decision != PageOcrDecision.NEEDS_FULL_OCR && decision != PageOcrDecision.NEEDS_REVIEW,
    val nativeTextReadable: Boolean = decision == PageOcrDecision.CLEAN_NATIVE || decision == PageOcrDecision.NEEDS_VISUAL_SUPPLEMENT,
    val unicodeCorruptionIndicators: List<String> = emptyList(),
    val missingContentIndicators: List<String> = emptyList(),
    val isScannedOrImageOnly: Boolean = false,
    val requiresVisualAnalysis: Boolean = decision == PageOcrDecision.NEEDS_VISUAL_SUPPLEMENT,
    val ocrEligibilityReason: String = reasons.firstOrNull().orEmpty()
) {
    /**
     * Authoritative OCR eligibility gate.
     * STRICTLY false for [PageOcrDecision.CLEAN_NATIVE] and [PageOcrDecision.NEEDS_VISUAL_SUPPLEMENT].
     * Only true when native text is missing, scanned/image-only, or corrupted/unreadable.
     */
    val requiresOcr: Boolean
        get() = decision == PageOcrDecision.NEEDS_FULL_OCR ||
            decision == PageOcrDecision.NEEDS_REVIEW
}

data class OcrVerificationResult(
    val confidenceScore: Int, // 0..100
    val shouldEscalateToStrongerModel: Boolean,
    val needsManualReview: Boolean,
    val warnings: List<String>
)

/**
 * Authoritative Strict-Native-First PDF Extraction Quality & OCR Eligibility Decision Engine.
 *
 * Core guarantees:
 * 1. Native PDFBox text extraction ALWAYS runs first and is evaluated before any OCR engine is invoked.
 * 2. Readable native text — including short titles, single-line slides, Arabic/RTL pages, mixed Arabic+English,
 *    chemical/math equations, Greek letters, subscripts/superscripts, and extractable tables — ALWAYS skips OCR
 *    (0 Baidu pages, 0 Gemini Vision calls).
 * 3. Pages with readable native text AND embedded figures/diagrams keep their native text and set
 *    `requiresOcr = false` + `requiresVisualAnalysis = true` so visual understanding stays cleanly separated from OCR.
 * 4. OCR is authorized ONLY for genuine native extraction failure: scanned/image-only pages, empty/placeholder text,
 *    page-number-only stamps over scans, Unicode/CID corruption (`\uFFFD`, PUA glyph leaks, C0 binary noise, mojibake),
 *    or unreadable single-character glyph gibberish.
 */
object PageExtractionQualityEvaluator {

    private val equationSignalRegex = Regex(
        """[=≈≠≤≥±×÷∑∫√∂∞∝ΔλμΩαβγθπσΣ₀-₉⁰-⁹⁺⁻]|->|<-|→|←|↔|⇌|⇄|\b(?:mV|mL|mg|kg|mol|kJ|kcal|mmHg|ATP|ADP|NADH|NADPH|DNA|RNA|pH|pKa|pKb|Keq|Km|Vmax|ΔG|ΔH|ΔS|sin|cos|tan|log|ln|exp)\b"""
    )
    private val chemicalFormulaRegex = Regex(
        """\b(?:[A-Z][a-z]?(?:[₀-₉0-9]+)?){2,}\b|[A-Z][a-z]?[⁺⁻]|[₀-₉⁰-⁹]|→|⇌|⇄"""
    )
    private val tableSignalRegex = Regex("""\|.+\||(?:\t.*\t)|(?:\s{3,}\S+\s{3,}\S+)""")
    private val figureCaptionRegex = Regex(
        """\b(?:fig(?:ure)?\.?\s*\d+|diagram|chart|graph|scheme|plate|histology|micrograph|x-ray|ecg|ekg|mri|ct\s+scan|الشكل|رسم|مخطط|صورة)\b""",
        RegexOption.IGNORE_CASE
    )
    private val pageNumberStampOnlyRegex = Regex(
        """^(?:(?:page|pg\.?|p\.?|slide|صفحة|ص)\s*)?\d{1,4}(?:\s*(?:/|of|من)\s*\d{1,4})?$""",
        RegexOption.IGNORE_CASE
    )
    // Classic UTF-8-as-Latin-1 mojibake sequences (especially broken Arabic/European PDF encodings)
    private val mojibakePatternRegex = Regex("""(?:Ø[§¨©ª«¬®¯°±²³´µ¶·¸¹º»¼½¾¿]|Ù[ˆ‰Š‹ŒŽ]|Ã[©¨ª«¬­®¯°±²³´µ¶·¸¹º»¼½¾¿]|Â[°±²³µ·])""")

    /**
     * Authoritative evaluation for a freshly extracted native PDF page.
     * Pass [rawExtractedText] (before cleaning) whenever available so `\uFFFD`, PUA CID leaks,
     * and binary control garbage are inspected accurately before text sanitization strips them.
     */
    fun evaluateNativeExtraction(
        pageNumber: Int,
        extractedText: String,
        hasVisualGraphics: Boolean,
        extractionMethod: String,
        rawExtractedText: String = extractedText
    ): PageExtractionQualityReport {
        val trimmed = extractedText.replace('\r', '\n').trim()
        val rawTrimmed = rawExtractedText.replace('\r', '\n').trim()
        val charCount = trimmed.length
        val reasons = mutableListOf<String>()
        val corruptionIndicators = mutableListOf<String>()
        val missingIndicators = mutableListOf<String>()

        val isFallbackEmpty = extractionMethod.equals("FALLBACK_EMPTY", ignoreCase = true)
        val isPlaceholder = trimmed.startsWith("Image document:", ignoreCase = true) ||
            rawTrimmed.startsWith("Image document:", ignoreCase = true)

        // 1. Genuine missing / empty / scanned page with no embedded text
        if (isFallbackEmpty || trimmed.isEmpty() || isPlaceholder) {
            val reason = when {
                isFallbackEmpty -> "Native PDF extraction failed (FALLBACK_EMPTY)"
                isPlaceholder -> "Image-only placeholder with no embedded native text"
                else -> "Scanned or image-only page with no extractable native text"
            }
            missingIndicators += reason
            reasons += reason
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
                reasons = reasons,
                nativeExtractionSuccess = false,
                nativeTextReadable = false,
                unicodeCorruptionIndicators = emptyList(),
                missingContentIndicators = missingIndicators,
                isScannedOrImageOnly = true,
                requiresVisualAnalysis = false,
                ocrEligibilityReason = reason
            )
        }

        // 2. Scanned page stamped ONLY with a bare footer page number (e.g., "14" or "Page 3 / 20") + embedded image
        val collapsedSingleLine = trimmed.replace(Regex("\\s+"), " ").trim()
        if (hasVisualGraphics && pageNumberStampOnlyRegex.matches(collapsedSingleLine)) {
            val reason = "Page contains only a page-number stamp ('$collapsedSingleLine') over an embedded image"
            missingIndicators += reason
            reasons += reason
            return PageExtractionQualityReport(
                pageNumber = pageNumber,
                charCount = charCount,
                readableWordCount = 0,
                abnormalCharRatio = 0f,
                replacementCharRatio = 0f,
                duplicateLineRatio = 0f,
                hasEquationSignals = false,
                hasTableSignals = false,
                hasVisualGraphics = true,
                qualityScore = 10,
                decision = PageOcrDecision.NEEDS_FULL_OCR,
                recommendedOcrWidthPx = 1280,
                reasons = reasons,
                nativeExtractionSuccess = false,
                nativeTextReadable = false,
                unicodeCorruptionIndicators = emptyList(),
                missingContentIndicators = missingIndicators,
                isScannedOrImageOnly = true,
                requiresVisualAnalysis = false,
                ocrEligibilityReason = reason
            )
        }

        // 3. Inspect raw text BEFORE cleaning for Unicode / CID / control-character corruption
        val rawNonSpace = rawTrimmed.count { !it.isWhitespace() }.coerceAtLeast(1)
        val replacementChars = rawTrimmed.count { it == '\uFFFD' }
        val replacementRatio = replacementChars.toFloat() / rawNonSpace.toFloat()

        val puaChars = rawTrimmed.count { ch -> ch.code in 0xE000..0xF8FF }
        val puaRatio = puaChars.toFloat() / rawNonSpace.toFloat()

        val c0ControlChars = rawTrimmed.count { ch ->
            (ch.code in 0x00..0x08) || ch.code == 0x0B || ch.code == 0x0C || (ch.code in 0x0E..0x1F)
        }
        val c0ControlRatio = c0ControlChars.toFloat() / rawNonSpace.toFloat()

        val mojibakeHits = mojibakePatternRegex.findAll(rawTrimmed).count()
        val mojibakeSevere = mojibakeHits >= 3 && (mojibakeHits * 2f / rawNonSpace.toFloat()) >= 0.12f

        val normalChars = rawTrimmed.count { ch -> isAllowedScientificOrTextChar(ch) }
        val abnormalRatio = ((rawTrimmed.length - normalChars).toFloat() / rawTrimmed.length.coerceAtLeast(1)).coerceIn(0f, 1f)

        // 4. Token & scientific structure analysis on cleaned readable text
        val tokens = trimmed.split(Regex("\\s+")).filter { it.isNotBlank() }
        val lines = trimmed.lines().map { it.trim() }.filter { it.isNotEmpty() }

        val hasEquations = equationSignalRegex.containsMatchIn(trimmed) || chemicalFormulaRegex.containsMatchIn(trimmed)
        val hasTables = tableSignalRegex.containsMatchIn(trimmed) ||
            lines.count { it.contains('\t') || it.count { c -> c == '|' } >= 2 } >= 2
        val hasFigureMention = figureCaptionRegex.containsMatchIn(trimmed)

        // Count readable linguistic words AND valid scientific/numeric tokens (e.g. H2O, pH, 98.6%, Na+, α-helix)
        val multiLetterWords = tokens.count { tok -> tok.count { it.isLetter() } >= 2 }
        val scientificOrNumericTokens = tokens.count { tok ->
            tok.any { it.isDigit() } ||
                tok.any { isScientificSymbol(it) } ||
                tok.count { it.isLetter() } >= 2
        }
        val readableWordCount = maxOf(multiLetterWords, if (hasEquations || hasTables) scientificOrNumericTokens else multiLetterWords)

        val longLines = lines.filter { it.length >= 6 }
        val duplicateLineRatio = if (longLines.size >= 4) {
            val distinctCount = longLines.map { it.lowercase() }.distinct().size
            ((longLines.size - distinctCount).toFloat() / longLines.size.toFloat()).coerceIn(0f, 1f)
        } else 0f

        // Detect disconnected CID/Identity-H glyph gibberish (e.g., "A 1 B 2 C 3 D 4 E 5 F 6...")
        val singleCharAlphaNumTokens = tokens.count { tok ->
            tok.length == 1 && (tok[0].isLetterOrDigit() || !isScientificSymbol(tok[0]))
        }
        val singleCharNoiseRatio = if (tokens.isNotEmpty()) {
            singleCharAlphaNumTokens.toFloat() / tokens.size.toFloat()
        } else 1f
        val letterOrDigitCount = trimmed.count { it.isLetterOrDigit() }
        val nonSpaceClean = trimmed.count { !it.isWhitespace() }.coerceAtLeast(1)
        val meaningfulRatio = (letterOrDigitCount + trimmed.count { isScientificSymbol(it) }).toFloat() / nonSpaceClean.toFloat()

        // Disconnected glyph noise: many 1-char fragments, virtually no multi-letter words, NOT an equation or table
        val isDisconnectedGlyphGibberish =
            !hasEquations && !hasTables && (
                (tokens.size >= 8 && singleCharNoiseRatio >= 0.72f && multiLetterWords <= 1) ||
                    (tokens.size >= 5 && multiLetterWords == 0 && trimmed.count { it.isLetter() } >= 4 && singleCharNoiseRatio >= 0.75f)
                )

        // Pure punctuation/symbol soup without any letters, digits, or equations
        val hasNoReadableTokens = letterOrDigitCount == 0 ||
            (multiLetterWords == 0 && !hasEquations && !hasTables && trimmed.none { it.isDigit() })

        // Collect verified corruption signals ONLY
        val hasSevereReplacement = replacementRatio > 0.02f || (replacementChars >= 2 && replacementRatio > 0.01f)
        val hasSeverePua = puaRatio > 0.08f || (puaChars >= 4 && puaRatio > 0.04f)
        val hasSevereControlNoise = c0ControlRatio > 0.05f
        val hasSevereAbnormal = abnormalRatio > 0.18f && !hasEquations && !hasTables
        val hasExtremeAbnormalEvenWithSymbols = abnormalRatio > 0.30f

        if (hasSevereReplacement) {
            corruptionIndicators += "Unicode replacement glyphs (U+FFFD): ${(replacementRatio * 100).toInt()}%"
        }
        if (hasSeverePua) {
            corruptionIndicators += "Private-Use-Area CID font glyphs detected: ${(puaRatio * 100).toInt()}%"
        }
        if (hasSevereControlNoise) {
            corruptionIndicators += "Binary control characters in text stream: ${(c0ControlRatio * 100).toInt()}%"
        }
        if (mojibakeSevere) {
            corruptionIndicators += "Encoding mojibake sequences detected ($mojibakeHits hits)"
        }
        if (hasSevereAbnormal || hasExtremeAbnormalEvenWithSymbols) {
            corruptionIndicators += "Abnormal unreadable glyph ratio (${(abnormalRatio * 100).toInt()}%)"
        }
        if (isDisconnectedGlyphGibberish) {
            corruptionIndicators += "Disconnected single-character CID/glyph fragments (${(singleCharNoiseRatio * 100).toInt()}% single-char tokens)"
        }
        if (hasNoReadableTokens) {
            missingIndicators += "No readable words, numbers, or scientific expressions extracted"
        }

        // Score reflects actual extraction readability (NEVER penalized just for short length or having images!)
        var score = 100
        if (hasSevereReplacement) score -= 50
        if (hasSeverePua) score -= 50
        if (hasSevereControlNoise) score -= 45
        if (mojibakeSevere) score -= 50
        if (hasSevereAbnormal || hasExtremeAbnormalEvenWithSymbols) score -= 45
        if (isDisconnectedGlyphGibberish) score -= 55
        if (hasNoReadableTokens) score -= 60
        if (meaningfulRatio < 0.25f && !hasEquations && !hasTables) {
            score -= 40
            corruptionIndicators += "Low readable character density (${(meaningfulRatio * 100).toInt()}%)"
        }
        if (duplicateLineRatio > 0.65f && longLines.size >= 8) {
            // Only mild informational note — repeated table/slide headers do not fail native readability
            score -= 10
        }

        val clampedScore = score.coerceIn(0, 100)
        val hasVerifiedCorruption = corruptionIndicators.isNotEmpty() || missingIndicators.isNotEmpty()

        val decision: PageOcrDecision
        val requiresVisualAnalysis: Boolean
        val eligibilityReason: String

        if (hasVerifiedCorruption || clampedScore < 55) {
            decision = PageOcrDecision.NEEDS_FULL_OCR
            requiresVisualAnalysis = false
            reasons.addAll(corruptionIndicators)
            reasons.addAll(missingIndicators)
            eligibilityReason = reasons.firstOrNull() ?: "Unreadable or corrupted native text requires OCR"
        } else if (hasVisualGraphics) {
            // Native text IS readable! NEVER trigger full-page OCR — separate visual analysis ONLY when needed.
            decision = PageOcrDecision.NEEDS_VISUAL_SUPPLEMENT
            requiresVisualAnalysis = true
            eligibilityReason = if (hasFigureMention) {
                "Native text is readable (${charCount} chars); full-page OCR skipped, visual analysis available separately for embedded figure/diagram"
            } else {
                "Native text is readable (${charCount} chars); full-page OCR skipped, visual analysis available separately for embedded graphic"
            }
            reasons += eligibilityReason
        } else {
            decision = PageOcrDecision.CLEAN_NATIVE
            requiresVisualAnalysis = false
            eligibilityReason = "Native text is readable (${charCount} chars, $readableWordCount readable tokens); OCR skipped"
            reasons += eligibilityReason
        }

        val recommendedWidth = when {
            hasEquations || hasTables -> 1440
            hasVisualGraphics || charCount > 1_600 -> 1280
            else -> 1088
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
            reasons = reasons,
            nativeExtractionSuccess = !hasVerifiedCorruption && clampedScore >= 55,
            nativeTextReadable = !hasVerifiedCorruption && clampedScore >= 55,
            unicodeCorruptionIndicators = corruptionIndicators,
            missingContentIndicators = missingIndicators,
            isScannedOrImageOnly = false,
            requiresVisualAnalysis = requiresVisualAnalysis,
            ocrEligibilityReason = eligibilityReason
        )
    }

    /**
     * Authoritative evaluation for an already-persisted [PdfPageEntity].
     * Used identically by pending-page OCR waves, Knowledge Base indexing, Deep Explanation,
     * Document Summaries, Recovery, and Single-Page OCR so `draft.needsVisionOcr` and
     * `DocumentStructureExtractor.pageNeedsVisionOcr` NEVER conflict!
     */
    fun evaluateStoredPage(page: PdfPageEntity): PageExtractionQualityReport {
        val text = page.extractedText.replace('\r', '\n').trim()
        val base = evaluateNativeExtraction(
            pageNumber = page.pageNumber,
            extractedText = text,
            hasVisualGraphics = page.hasDiagramOrImage,
            extractionMethod = if (page.ocrProcessed) "OCR_COMPLETED" else "PDFBOX",
            rawExtractedText = text
        )
        // If this page was already OCR-processed and has non-empty readable text, never re-request OCR
        if (page.ocrProcessed && text.isNotBlank() && !text.startsWith("Image document:", ignoreCase = true) && base.nativeTextReadable) {
            return base.copy(
                decision = if (page.hasDiagramOrImage) PageOcrDecision.NEEDS_VISUAL_SUPPLEMENT else PageOcrDecision.CLEAN_NATIVE,
                requiresVisualAnalysis = page.hasDiagramOrImage,
                ocrEligibilityReason = "Page already processed and readable; OCR skipped"
            )
        }
        return base
    }

    private fun isAllowedScientificOrTextChar(ch: Char): Boolean {
        if (ch.isLetterOrDigit() || ch.isWhitespace()) return true
        if (ch == '\u200C' || ch == '\u200D' || ch == '\u200E' || ch == '\u200F' || ch == '\u00AD') return true
        val code = ch.code
        // Basic ASCII punctuation & symbols
        if (code in 0x0020..0x007E) return true
        // Latin-1 Supplement & Extended (°, ±, ², ³, µ, ×, ÷, fractions, diacritics)
        if (code in 0x00A0..0x024F) return true
        // Combining diacritical marks
        if (code in 0x0300..0x036F) return true
        // Greek & Coptic
        if (code in 0x0370..0x03FF) return true
        // Arabic, Arabic Supplement, Arabic Extended-A, Presentation Forms
        if (code in 0x0600..0x06FF || code in 0x0750..0x077F || code in 0x08A0..0x08FF ||
            code in 0xFB50..0xFDFF || code in 0xFE70..0xFEFF
        ) return true
        // General punctuation, superscripts/subscripts, currency, letterlike, arrows, math, technical, box drawing
        if (code in 0x2000..0x25FF) return true
        return false
    }

    private fun isScientificSymbol(ch: Char): Boolean {
        if (ch in "=+-*/%<>^~|°±×÷µ·•→←↔⇌⇄≤≥≠≈√∑∫∂∞∝ΔλμΩαβγθπσΣ") return true
        val code = ch.code
        return code in 0x0370..0x03FF || // Greek
            code in 0x2070..0x209F || // Superscripts & Subscripts
            code in 0x2190..0x22FF    // Arrows & Mathematical Operators
    }

    /**
     * Verifies OCR output quality after Baidu or Gemini OCR returns.
     * Escalates to an alternate engine ONLY for the specific page that scores poorly,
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
        if (cleaned.length < 15 && readableWords < 2) {
            confidence -= 45
            warnings += "Very short OCR output (${cleaned.length} chars, $readableWords words)"
        }
        if (replacementRatio > 0.01f) {
            confidence -= 35
            warnings += "Replacement glyphs present in OCR output"
        }
        val cleanNative = nativeFallbackText.trim()
        val nativeCheck = evaluateNativeExtraction(1, cleanNative, hasVisualGraphics = false, extractionMethod = "STORED")
        if (cleanNative.length >= 160 && nativeCheck.nativeTextReadable) {
            if (cleaned.length < (cleanNative.length * 0.45f).toInt()) {
                confidence -= 30
                warnings += "OCR output is much shorter than native text (${cleaned.length} vs ${cleanNative.length} chars)"
            }
        }
        val lower = cleaned.lowercase()
        if (lower.contains("i cannot read") || lower.contains("unable to transcribe") ||
            lower.contains("image is too blurry") || lower.contains("لا يمكنني قراءة")
        ) {
            confidence -= 45
            warnings += "Model reported low image legibility"
        }
        if (hadEquationOrTableHint && cleaned.length < 40 && readableWords < 3) {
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
     * Merges native extracted text with OCR output without losing either source's details.
     */
    fun mergeNativeAndOcrText(nativeText: String, ocrText: String): String {
        val cleanOcr = ocrText.trim()
        val cleanNative = nativeText.trim()
        if (cleanOcr.isEmpty()) return cleanNative
        val nativeCheck = evaluateNativeExtraction(1, cleanNative, hasVisualGraphics = false, extractionMethod = "STORED")
        if (cleanNative.isEmpty() || !nativeCheck.nativeTextReadable) {
            return cleanOcr
        }
        val ocrNorm = cleanOcr.lowercase()
        val nativeLines = cleanNative.lines().map { it.trim() }.filter { it.length >= 16 }
        val missedNativeLines = nativeLines.filter { line ->
            val probe = line.take(28).lowercase()
            !ocrNorm.contains(probe)
        }
        if (missedNativeLines.isEmpty() || missedNativeLines.size <= (nativeLines.size * 0.2f).toInt()) {
            return cleanOcr
        }
        return buildString {
            append(cleanOcr)
            append("\n\n[NATIVE_TEXT_SUPPLEMENT]\n")
            missedNativeLines.take(20).forEach { appendLine(it) }
        }.trim()
    }
}
