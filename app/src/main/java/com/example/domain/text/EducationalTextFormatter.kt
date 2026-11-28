package com.example.domain.text

import com.example.core.AppLanguage
import com.example.domain.tutor.SmartboardValidator

/**
 * Intelligent Educational Writing & Bilingual RTL/LTR Formatter (Section 11).
 *
 * Guarantees that student-facing academic prose across Study Modes, AI Tutor Chat,
 * Autonomous Smartboard, and 3D Explanations:
 *  1. NEVER leaks raw JSON keys, markdown code-fence wrappers, tool/action directives,
 *     or internal AI meta-instructions.
 *  2. Properly isolates embedded English scientific terms, chemical formulas, and units
 *     inside Arabic RTL sentences using Unicode Directional Isolates (LRI \u2066 .. PDI \u2069)
 *     so Android BiDi never scrambles reading order.
 *  3. Extracts standalone equations and scientific relations into dedicated LTR formula blocks
 *     with clean Unicode math typography.
 *  4. Structures prose cleanly into headings, connected paragraphs, bullet points, equations,
 *     and semantic callouts (examples, takeaways, why it matters).
 */
enum class CalloutKind {
    EXAMPLE,
    SUMMARY,
    WHY_IT_MATTERS,
    NOTE
}

sealed interface EducationalBlock {
    data class Heading(val level: Int, val text: String) : EducationalBlock
    data class Paragraph(val text: String) : EducationalBlock
    data class BulletItem(val marker: String, val text: String) : EducationalBlock
    data class EquationBlock(val formula: String) : EducationalBlock
    data class CalloutBlock(
        val kind: CalloutKind,
        val title: String,
        val body: String
    ) : EducationalBlock
}

object EducationalTextFormatter {

    private const val LRI = "\u2066" // Left-to-Right Isolate
    private const val PDI = "\u2069" // Pop Directional Isolate

    // Patterns for accidental internal tool/JSON/system leakage
    private val jsonFenceRegex = Regex("""```(?:json|JSON|xml|yaml|markdown|md)?\s*""")
    private val internalTagRegex = Regex("""<(?:internal|system|thought|tool_call|reasoning)>[\s\S]*?</(?:internal|system|thought|tool_call|reasoning)>""", RegexOption.IGNORE_CASE)
    private val toolDirectiveLineRegex = Regex("""^\s*\[(?:TOOL|SYSTEM|ACTION|INTERNAL|DEBUG|BOARD_OP)[^\]]*\]\s*$""", RegexOption.IGNORE_CASE)
    private val rawJsonPropertyLineRegex = Regex(
        """^\s*"(?:action|chosenStyle|boardOperations|linkedElementIds|recommendedModality|fidelityLevel|cameraYaw|cameraPitch|isFromSource|spokenText|displayCaption)"\s*:.*$"""
    )
    private val metaLeadInRegex = Regex(
        """^(?:As an AI(?: language model)?|According to (?:my|the) (?:system )?instructions|بصفتي (?:نموذج )?ذكاء اصطناعي|بناءً على التعليمات الداخلية)[,،: ]*""",
        RegexOption.IGNORE_CASE
    )

    // Linear-time non-backtracking detector for embedded Latin scientific terms, acronyms, chemical symbols, or parenthetical English terms inside Arabic text
    private val embeddedLtrSpanRegex = Regex(
        """(?:\([A-Za-z][A-Za-z0-9\s\-_/+.,°'αβγδεθλμπσωΔΣΩ²³⁺⁻]{0,90}\))|(?:[A-Za-z][A-Za-z0-9_°²³⁺⁻]*(?:[ /·\-][A-Za-z0-9_°²³⁺⁻]+){0,6})"""
    )
    private val arabicCharRegex = Regex("""[\u0600-\u06FF]""")
    private val latinCharRegex = Regex("""[A-Za-z]""")
    private val inlineParenLatexRegex = Regex("""\\\(([^)\n]{1,120})\\\)""")
    private val inlineDollarMathRegex = Regex("""(?<!\$)\$([^$\n]{1,65})\$(?!\$)""")
    private val multiNewlineRegex = Regex("""\n{3,}""")
    private val whitespaceSplitRegex = Regex("""\s+""")
    private val mathWordOpRegex = Regex("""\b(?:equals|plus|minus|times|divided by|squared|cubed)\b""", RegexOption.IGNORE_CASE)

    // Standalone equation / reaction detector
    private val displayMathFenceRegex = Regex("""^\s*(?:\$\$|\\\[)(.*?)(?:\$\$|\\\])\s*$""")
    private val mathOperatorRegex = Regex("""[=→⇌≈≠≤≥∫∑√Δ±×÷∝∞]""")

    private val examplePrefixRegex = Regex("""^(?:\*{0,2})(مثال تطبيقي|مثال عملي|مثال|تطبيق عملي|Worked Example|Applied Example|Example)(?:\*{0,2})\s*[:：\-—]\s*(.*)$""", RegexOption.IGNORE_CASE)
    private val summaryPrefixRegex = Regex("""^(?:\*{0,2})(الخلاصة|خلاصة|ملخص الفكرة|النتيجة الأساسية|Summary|Key Takeaway|Takeaway|In Summary)(?:\*{0,2})\s*[:：\-—]\s*(.*)$""", RegexOption.IGNORE_CASE)
    private val whyPrefixRegex = Regex("""^(?:\*{0,2})(لماذا ندرسها؟?|أهمية المفهوم|لماذا يهمنا هذا؟?|Why (?:do we )?study (?:this|it)\??|Why it matters)(?:\*{0,2})\s*[:：\-—]?\s*(.*)$""", RegexOption.IGNORE_CASE)
    private val notePrefixRegex = Regex("""^(?:\*{0,2})(تنبيه مهم|ملاحظة مهمة|انتبه|فخ امتحاني|Important Note|Exam Tip|Note)(?:\*{0,2})\s*[:：\-—]\s*(.*)$""", RegexOption.IGNORE_CASE)

    private val markdownHeadingRegex = Regex("""^(#{1,4})\s+(.+)$""")
    private val bulletRegex = Regex("""^\s*([-*•●▪▸])\s+(.+)$""")
    private val numberedItemRegex = Regex("""^\s*(\d+[.)]|[أبجدهـ]\s*[-.)])\s+(.+)$""")

    /**
     * Strips accidental prompt instructions, JSON key leaks, tool names, or code fence markers
     * while preserving all legitimate educational text, scientific notation, and citations.
     */
    fun sanitizeStudentText(raw: String): String {
        if (raw.isBlank()) return ""
        var text = raw.replace("\r\n", "\n").replace("\r", "\n")
        text = internalTagRegex.replace(text, "")
        text = jsonFenceRegex.replace(text, "")
        text = text.replace("```", "")

        val cleanedLines = text.lines().mapNotNull { line ->
            val trimmed = line.trim()
            if (toolDirectiveLineRegex.matches(trimmed)) return@mapNotNull null
            if (rawJsonPropertyLineRegex.matches(trimmed)) return@mapNotNull null
            // Strip stray standalone JSON braces only if the line is solely `{` or `}` or `},`
            if (trimmed == "{" || trimmed == "}" || trimmed == "}," || trimmed == "[" || trimmed == "]") {
                return@mapNotNull null
            }
            var cleaned = metaLeadInRegex.replace(line, "")
            // If line contains inline \( ... \) or $ ... $ inside a prose sentence (not a standalone $$ equation),
            // convert the inline math span to clean Unicode symbols
            if (!trimmed.startsWith("$$") && !trimmed.startsWith("\\[") && !looksLikeStandaloneEquation(trimmed)) {
                if (cleaned.contains("\\(")) {
                    cleaned = inlineParenLatexRegex.replace(cleaned) { m ->
                        com.example.ui.components.MathExpressionParser.toPlainReadableUnicode(m.groupValues[1])
                    }
                }
                if (cleaned.contains('$')) {
                    cleaned = inlineDollarMathRegex.replace(cleaned) { m ->
                        com.example.ui.components.MathExpressionParser.toPlainReadableUnicode(m.groupValues[1])
                    }
                }
            }
            cleaned
        }

        return cleanedLines.joinToString("\n")
            .replace(multiNewlineRegex, "\n\n")
            .trim()
    }

    /**
     * Safely isolates embedded Latin/English scientific terms inside Arabic RTL sentences
     * with Unicode LRI (\u2066) and PDI (\u2069) so mixed Arabic+English prose never scrambles
     * word order, punctuation, or parentheses on Android.
     */
    fun isolateBilingualDirectionality(text: String, primaryLanguage: AppLanguage): String {
        if (text.isBlank()) return ""
        if (primaryLanguage != AppLanguage.AR) return text
        if (!arabicCharRegex.containsMatchIn(text) || !latinCharRegex.containsMatchIn(text)) return text
        // Avoid double-wrapping if already isolated
        if (text.contains(LRI)) return text

        return embeddedLtrSpanRegex.replace(text) { match ->
            val token = match.value
            // Preserve internal inline source dot placeholders untouched (e.g. ⟪SRC_DOT:0⟫)
            if (token.startsWith("SRC_DOT", ignoreCase = false)) {
                return@replace token
            }
            // Do not isolate tiny single-letter noise unless it's a parenthetical or scientific unit
            if (token.length == 1 && !token[0].isUpperCase()) {
                token
            } else {
                "$LRI$token$PDI"
            }
        }
    }

    /**
     * Parses raw AI academic prose into clean, structured EducationalBlocks suitable for
     * university-grade rendering with dedicated LTR equation cards and clear hierarchy.
     */
    fun parseEducationalBlocks(raw: String, primaryLanguage: AppLanguage): List<EducationalBlock> {
        val clean = sanitizeStudentText(raw)
        if (clean.isBlank()) return emptyList()

        val blocks = mutableListOf<EducationalBlock>()
        val lines = clean.lines()
        var i = 0
        val paragraphBuffer = mutableListOf<String>()

        fun flushParagraph() {
            if (paragraphBuffer.isEmpty()) return
            val merged = paragraphBuffer.joinToString(" ").trim()
            paragraphBuffer.clear()
            if (merged.isNotBlank()) {
                blocks.add(
                    EducationalBlock.Paragraph(
                        isolateBilingualDirectionality(merged, primaryLanguage)
                    )
                )
            }
        }

        while (i < lines.size) {
            val rawLine = lines[i]
            val trimmed = rawLine.trim()

            if (trimmed.isEmpty()) {
                flushParagraph()
                i++
                continue
            }

            // 1. Multi-line $$ ... $$ or \[ ... \] block
            if (trimmed == "$$" || trimmed == "\\[") {
                flushParagraph()
                val eqLines = mutableListOf<String>()
                i++
                while (i < lines.size && lines[i].trim() != "$$" && lines[i].trim() != "\\]") {
                    eqLines.add(lines[i].trim())
                    i++
                }
                i++ // skip closing fence
                val formula = com.example.ui.components.MathExpressionParser.normalizeForMathAst(eqLines.joinToString("\n").trim())
                if (formula.isNotBlank()) {
                    blocks.add(EducationalBlock.EquationBlock(formula))
                }
                continue
            }

            // 2. Single-line $$...$$ or \[...\]
            val displayMathMatch = displayMathFenceRegex.matchEntire(trimmed)
            if (displayMathMatch != null) {
                flushParagraph()
                val formula = com.example.ui.components.MathExpressionParser.normalizeForMathAst(displayMathMatch.groupValues[1].trim())
                if (formula.isNotBlank()) {
                    blocks.add(EducationalBlock.EquationBlock(formula))
                }
                i++
                continue
            }

            // 3. Markdown headings (#, ##, ###)
            val headingMatch = markdownHeadingRegex.matchEntire(trimmed)
            if (headingMatch != null) {
                flushParagraph()
                val level = headingMatch.groupValues[1].length.coerceIn(1, 3)
                val title = headingMatch.groupValues[2].trim().removeSurrounding("**").trim()
                blocks.add(
                    EducationalBlock.Heading(
                        level = level,
                        text = isolateBilingualDirectionality(title, primaryLanguage)
                    )
                )
                i++
                continue
            }

            // 4. Semantic Callouts (Example / Summary / Why / Important Note)
            val callout = detectCallout(trimmed, primaryLanguage)
            if (callout != null) {
                flushParagraph()
                blocks.add(callout)
                i++
                continue
            }

            // 5. Standalone scientific equation or chemical reaction line
            if (looksLikeStandaloneEquation(trimmed)) {
                flushParagraph()
                blocks.add(
                    EducationalBlock.EquationBlock(
                        com.example.ui.components.MathExpressionParser.normalizeForMathAst(trimmed)
                    )
                )
                i++
                continue
            }

            // 6. Bullet items (-, *, •)
            val bulletMatch = bulletRegex.matchEntire(trimmed)
            if (bulletMatch != null) {
                flushParagraph()
                blocks.add(
                    EducationalBlock.BulletItem(
                        marker = "•",
                        text = isolateBilingualDirectionality(bulletMatch.groupValues[2].trim(), primaryLanguage)
                    )
                )
                i++
                continue
            }

            // 7. Numbered items (1. , 2) )
            val numberedMatch = numberedItemRegex.matchEntire(trimmed)
            if (numberedMatch != null) {
                flushParagraph()
                val marker = numberedMatch.groupValues[1].trim()
                val itemText = numberedMatch.groupValues[2].trim()
                // Short numbered section heading ending with ? or : and no long body
                if (itemText.length <= 58 && (itemText.endsWith("؟") || itemText.endsWith("?") || itemText.endsWith(":"))) {
                    blocks.add(
                        EducationalBlock.Heading(
                            level = 2,
                            text = isolateBilingualDirectionality("$marker ${itemText.removeSuffix(":")}", primaryLanguage)
                        )
                    )
                } else {
                    blocks.add(
                        EducationalBlock.BulletItem(
                            marker = marker,
                            text = isolateBilingualDirectionality(itemText, primaryLanguage)
                        )
                    )
                }
                i++
                continue
            }

            // 8. Standalone bold heading line like **كيف تعمل هذه الآلية؟**
            if (trimmed.startsWith("**") && trimmed.endsWith("**") && trimmed.length in 6..90 && trimmed.count { it == '*' } == 4) {
                flushParagraph()
                val title = trimmed.removeSurrounding("**").trim()
                blocks.add(
                    EducationalBlock.Heading(
                        level = 2,
                        text = isolateBilingualDirectionality(title, primaryLanguage)
                    )
                )
                i++
                continue
            }

            // 9. Normal paragraph line
            paragraphBuffer.add(trimmed)
            i++
        }

        flushParagraph()
        return blocks
    }

    /**
     * Convenience helper for short captions, node descriptions, and spoken transcripts.
     */
    fun formatInlineEducationalText(raw: String, primaryLanguage: AppLanguage): String {
        val cleaned = sanitizeStudentText(raw)
        return isolateBilingualDirectionality(cleaned, primaryLanguage)
    }

    private fun detectCallout(line: String, language: AppLanguage): EducationalBlock.CalloutBlock? {
        examplePrefixRegex.matchEntire(line)?.let { m ->
            val body = m.groupValues[2].trim()
            if (body.isNotBlank()) {
                return EducationalBlock.CalloutBlock(
                    kind = CalloutKind.EXAMPLE,
                    title = m.groupValues[1].trim(),
                    body = isolateBilingualDirectionality(body, language)
                )
            }
        }
        summaryPrefixRegex.matchEntire(line)?.let { m ->
            val body = m.groupValues[2].trim()
            if (body.isNotBlank()) {
                return EducationalBlock.CalloutBlock(
                    kind = CalloutKind.SUMMARY,
                    title = m.groupValues[1].trim(),
                    body = isolateBilingualDirectionality(body, language)
                )
            }
        }
        whyPrefixRegex.matchEntire(line)?.let { m ->
            val body = m.groupValues[2].trim()
            if (body.isNotBlank()) {
                return EducationalBlock.CalloutBlock(
                    kind = CalloutKind.WHY_IT_MATTERS,
                    title = m.groupValues[1].trim(),
                    body = isolateBilingualDirectionality(body, language)
                )
            }
        }
        notePrefixRegex.matchEntire(line)?.let { m ->
            val body = m.groupValues[2].trim()
            if (body.isNotBlank()) {
                return EducationalBlock.CalloutBlock(
                    kind = CalloutKind.NOTE,
                    title = m.groupValues[1].trim(),
                    body = isolateBilingualDirectionality(body, language)
                )
            }
        }
        return null
    }

    internal fun looksLikeStandaloneEquation(line: String): Boolean {
        val trimmed = line.trim()
        if (trimmed.length !in 4..140) return false
        // Exclude normal Arabic sentences with lots of Arabic prose words
        val tokens = trimmed.split(whitespaceSplitRegex)
        val arabicWords = tokens.count { arabicCharRegex.containsMatchIn(it) }
        if (arabicWords >= 4) return false
        val hasLatexCommand = trimmed.contains("\\frac") ||
            trimmed.contains("\\sqrt") ||
            trimmed.contains("\\begin{") ||
            trimmed.contains("\\rightarrow") ||
            trimmed.contains("\\rightleftharpoons")
        val hasMathOp = hasLatexCommand ||
            mathOperatorRegex.containsMatchIn(trimmed) ||
            trimmed.contains("->") ||
            trimmed.contains("<->") ||
            trimmed.contains("<=") ||
            trimmed.contains(">=") ||
            mathWordOpRegex.containsMatchIn(trimmed)
        if (!hasMathOp) return false
        // Must contain at least one variable/number/chemical symbol around the operator
        val hasSymbolOrDigit = trimmed.any { it.isDigit() || it in 'A'..'Z' || it in 'a'..'z' || it in "αβγδεθλμπσωΔΣ" }
        if (!hasSymbolOrDigit) return false
        return tokens.size <= 15 || hasLatexCommand
    }
}
