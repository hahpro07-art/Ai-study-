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
    private val jsonFenceRegex = Regex("""```(?:json|JSON|xml|yaml|markdown|md|latex|tex|text)?\s*""")
    private val internalTagRegex = Regex(
        """<(?:internal|system|thought|tool_call|reasoning|scratchpad|context|block|metadata)[^>]*>[\s\S]*?</(?:internal|system|thought|tool_call|reasoning|scratchpad|context|block|metadata)>""",
        RegexOption.IGNORE_CASE
    )
    private val puaAndReplacementCharRegex = Regex("""[\uE000-\uF8FF\uFFFD]""")
    private val toolDirectiveLineRegex = Regex("""^\s*\[(?:TOOL|SYSTEM|ACTION|INTERNAL|DEBUG|BOARD_OP|BATCH|STAGE)[^\]]*\]\s*$""", RegexOption.IGNORE_CASE)
    private val rawJsonPropertyLineRegex = Regex(
        """^\s*"(?:action|chosenStyle|boardOperations|linkedElementIds|recommendedModality|fidelityLevel|cameraYaw|cameraPitch|isFromSource|spokenText|displayCaption|batchSummary|documentOverview|nodeType|blockIds|pageNumbers)"\s*:.*$"""
    )
    private val metaLeadInRegex = Regex(
        """^(?:As an AI(?: language model)?|According to (?:my|the) (?:system )?instructions|بصفتي (?:نموذج )?ذكاء اصطناعي|بناءً على التعليمات الداخلية)[,،: ]*""",
        RegexOption.IGNORE_CASE
    )

    // AI-internal block, chunk, page-status, and node-type tags echoed from prompts
    private val docIdSourceBracketRegex = Regex(
        """\[\s*DOC_ID\s*:[^\]|]+\|\s*SOURCE\s*:\s*([^\]|]+?)\s*\|\s*PAGE\s*:\s*(\d+)\s*\]""",
        RegexOption.IGNORE_CASE
    )
    private val internalBlockHeaderRegex = Regex(
        """\[\s*B\s*:\s*p?\d+_\d+[^\]]*\]|\(\s*B\s*:\s*p?\d+_\d+[^)]*\)|\bB:p\d+_\d+(?:\|[A-Za-z0-9_]+)*\b""",
        RegexOption.IGNORE_CASE
    )
    private val internalLongBlockTagRegex = Regex(
        """\[\s*(?:BLOCK|CHUNK|DOC_ID)\s*:[^\]]*\]|\(\s*(?:BLOCK|CHUNK|DOC_ID)\s*:[^)]*\)""",
        RegexOption.IGNORE_CASE
    )
    private val internalPageStatusTagRegex = Regex(
        """\[\s*(?:PAGE\s*:\s*\d+\s*\|\s*STATUS\s*:[^\]]+|P\d+\s*\|\s*(?:P|H|DEF|EQ|TBL|FIG|LIST|CAP)(?:\s*\|\s*[A-Z_]+)?)\s*\]""",
        RegexOption.IGNORE_CASE
    )
    private val internalNodeTypeTagRegex = Regex(
        """\[\s*(?:MAIN_TOPIC|SUBTOPIC|CONCEPT|DEFINITION|PROCESS|EQUATION|TABLE|FIGURE|CLASSIFICATION|EXAMPLE|COMPARISON|CLINICAL|OCR_PENDING|NEEDS_OCR)\s*\]""",
        RegexOption.IGNORE_CASE
    )
    private val compactBlockIdListBracketRegex = Regex(
        """\[\s*p\d+_\d+(?:\s*[,،|]\s*p\d+_\d+)*\s*\]|\(\s*p\d+_\d+(?:\s*[,،|]\s*p\d+_\d+)*\s*\)""",
        RegexOption.IGNORE_CASE
    )
    private val standaloneBlockIdTokenRegex = Regex(
        """\b(?:doc_[A-Za-z0-9_-]+_p\d+_b\d+|p\d+_\d+)\b"""
    )
    private val sectionPagesPipeSuffixRegex = Regex(
        """\s*\|\s*P\s*:\s*\d+(?:\s*,\s*\d+)*\b""",
        RegexOption.IGNORE_CASE
    )
    private val internalStatusTypeKvRegex = Regex(
        """\b(?:STATUS\s*:\s*(?:COMPLETED|NEEDS_OCR|OCR_PENDING|FAILED)|TYPE\s*:\s*(?:PARAGRAPH|HEADING|DEFINITION|EQUATION|TABLE|FIGURE|LIST|CAPTION))\b\s*\|?""",
        RegexOption.IGNORE_CASE
    )

    // Provenance tags with raw brackets -> clean human labels
    private val professorProvenanceTagRegex = Regex(
        """\*{0,2}\[\s*(?:توضيح الأستاذ|شرح الأستاذ|Professor Explanation|AI Explanation)\s*\]\*{0,2}\s*[:：\-—]?""",
        RegexOption.IGNORE_CASE
    )
    private val externalProvenanceTagRegex = Regex(
        """\*{0,2}\[\s*(?:معرفة علمية خارجية|توضيح علمي إضافي خارج الملفات|إثراء علمي خارجي|External Scientific Knowledge|Supplementary External Scientific Context)\s*\]\*{0,2}\s*[:：\-—]?""",
        RegexOption.IGNORE_CASE
    )

    // Raw citation bracket cleaner for single-line / inline contexts where PdfSourceNavigator is not active
    private val inlineRawCitationBracketRegex = Regex(
        """\[\s*([^\[\]]*?(?:صفحة|ص\.?|page|p\.?)\s*([0-9٠-٩۰-۹]+)(?:\s*\|\s*"[^"]*")?)\s*\]""",
        RegexOption.IGNORE_CASE
    )
    private val inlineSrcDotTokenRegex = Regex("""⟪\u2066?SRC_DOT:\d+\u2069?⟫""")

    // Linear-time non-backtracking detector for embedded Latin scientific terms, acronyms, chemical symbols, or parenthetical English terms inside Arabic text
    private val embeddedLtrSpanRegex = Regex(
        """(?:\([A-Za-z][A-Za-z0-9\s\-_/+.,°'αβγδεθλμπσωΔΣΩ²³⁺⁻₀-₉]{0,90}\))|(?:[A-Za-z][A-Za-z0-9_°²³⁺⁻₀-₉]*(?:[ /·\-][A-Za-z0-9_°²³⁺⁻₀-₉]+){0,6})"""
    )
    private val arabicCharRegex = Regex("""[\u0600-\u06FF]""")
    private val latinCharRegex = Regex("""[A-Za-z]""")
    private val inlineDisplayDoubleDollarRegex = Regex("""\$\$([^$\n]{1,220})\$\$""")
    private val inlineBracketLatexRegex = Regex("""\\\[([^\n]{1,220}?)\\\]""")
    private val inlineParenLatexRegex = Regex("""\\\(([^)\n]{1,220})\\\)""")
    private val inlineDollarMathRegex = Regex("""(?<!\$)\$([^$\n]{1,220})\$(?!\$)""")
    private val latexTextWrapperRegex = Regex("""\\(?:text|textbf|textit|textrm|mathrm|mathbf|mathit|mathsf|mathcal|operatorname|ce)\{([^{}]*)\}""")
    private val inlineFracLatexRegex = Regex("""\\(?:d|t|c)?frac\{([^{}]+)\}\{([^{}]+)\}""")
    private val inlineSqrtDegreeLatexRegex = Regex("""\\sqrt\[([^\[\]]+)\]\{([^{}]+)\}""")
    private val inlineSqrtLatexRegex = Regex("""\\sqrt\{([^{}]+)\}""")
    private val inlineBracedSuperscriptRegex = Regex("""\^\{([^{}]+)\}""")
    private val inlineSimpleSuperscriptRegex = Regex("""(?<=[A-Za-z0-9)\]])\^([0-9]+|[+\-]|[0-9]+[+\-])(?![A-Za-z0-9])""")
    private val inlineBracedSubscriptRegex = Regex("""_\{([^{}]+)\}""")
    private val inlineSimpleSubscriptRegex = Regex("""(?<=[A-Za-z)\]])_([0-9]{1,3}|[a-z](?![A-Za-z]))(?![0-9_])""")
    private val multiNewlineRegex = Regex("""\n{3,}""")
    private val multiSpaceRegex = Regex("""[ \t]{2,}""")
    private val whitespaceSplitRegex = Regex("""\s+""")
    private val mathWordOpRegex = Regex("""\b(?:equals|plus|minus|times|divided by|squared|cubed)\b""", RegexOption.IGNORE_CASE)

    // Bare LaTeX symbol commands that Gemini sometimes outputs in prose without $...$ delimiters
    private val bareLatexReplacements: List<Pair<Regex, String>> = listOf(
        Regex("""\\Longleftrightarrow\b""") to " ⟺ ",
        Regex("""\\Leftrightarrow\b""") to " ⇔ ",
        Regex("""\\rightleftharpoons\b""") to " ⇌ ",
        Regex("""\\leftrightarrow\b""") to " ↔ ",
        Regex("""\\longrightarrow\b""") to " → ",
        Regex("""\\rightarrow\b""") to " → ",
        Regex("""\\to\b""") to " → ",
        Regex("""\\Rightarrow\b""") to " ⇒ ",
        Regex("""\\leftarrow\b""") to " ← ",
        Regex("""\\uparrow\b""") to "↑",
        Regex("""\\downarrow\b""") to "↓",
        Regex("""\\approx\b""") to " ≈ ",
        Regex("""\\equiv\b""") to " ≡ ",
        Regex("""\\neq\b|\\ne\b""") to " ≠ ",
        Regex("""\\leq\b|\\le\b""") to " ≤ ",
        Regex("""\\geq\b|\\ge\b""") to " ≥ ",
        Regex("""\\pm\b""") to " ± ",
        Regex("""\\mp\b""") to " ∓ ",
        Regex("""\\times\b""") to " × ",
        Regex("""\\cdot\b""") to " · ",
        Regex("""\\div\b""") to " ÷ ",
        Regex("""\\propto\b""") to " ∝ ",
        Regex("""\\infty\b""") to "∞",
        Regex("""\\partial\b""") to "∂",
        Regex("""\\nabla\b""") to "∇",
        Regex("""\\int\b""") to "∫",
        Regex("""\\sum\b""") to "∑",
        Regex("""\\prod\b""") to "∏",
        Regex("""\\triangle\b""") to "△",
        Regex("""\\angle\b""") to "∠",
        Regex("""\\perp\b""") to "⊥",
        Regex("""\\parallel\b""") to "∥",
        Regex("""\\in\b""") to " ∈ ",
        Regex("""\\notin\b""") to " ∉ ",
        Regex("""\\subset\b""") to " ⊂ ",
        Regex("""\\subseteq\b""") to " ⊆ ",
        Regex("""\\cup\b""") to " ∪ ",
        Regex("""\\cap\b""") to " ∩ ",
        Regex("""\\forall\b""") to "∀",
        Regex("""\\exists\b""") to "∃",
        Regex("""\\alpha\b""") to "α",
        Regex("""\\beta\b""") to "β",
        Regex("""\\gamma\b""") to "γ",
        Regex("""\\delta\b""") to "δ",
        Regex("""\\varepsilon\b|\\epsilon\b""") to "ε",
        Regex("""\\zeta\b""") to "ζ",
        Regex("""\\eta\b""") to "η",
        Regex("""\\theta\b""") to "θ",
        Regex("""\\iota\b""") to "ι",
        Regex("""\\kappa\b""") to "κ",
        Regex("""\\lambda\b""") to "λ",
        Regex("""\\mu\b""") to "μ",
        Regex("""\\nu\b""") to "ν",
        Regex("""\\xi\b""") to "ξ",
        Regex("""\\pi\b""") to "π",
        Regex("""\\rho\b""") to "ρ",
        Regex("""\\sigma\b""") to "σ",
        Regex("""\\tau\b""") to "τ",
        Regex("""\\upsilon\b""") to "υ",
        Regex("""\\varphi\b|\\phi\b""") to "φ",
        Regex("""\\chi\b""") to "χ",
        Regex("""\\psi\b""") to "ψ",
        Regex("""\\omega\b""") to "ω",
        Regex("""\\Gamma\b""") to "Γ",
        Regex("""\\Delta\b""") to "Δ",
        Regex("""\\Theta\b""") to "Θ",
        Regex("""\\Lambda\b""") to "Λ",
        Regex("""\\Xi\b""") to "Ξ",
        Regex("""\\Pi\b""") to "Π",
        Regex("""\\Sigma\b""") to "Σ",
        Regex("""\\Phi\b""") to "Φ",
        Regex("""\\Psi\b""") to "Ψ",
        Regex("""\\Omega\b""") to "Ω",
        Regex("""\\left\s*\(""") to "(",
        Regex("""\\right\s*\)""") to ")",
        Regex("""\\left\s*\[""") to "[",
        Regex("""\\right\s*\]""") to "]",
        Regex("""\\left\s*\|""") to "|",
        Regex("""\\right\s*\|""") to "|",
        Regex("""\\left\s*\\\{""") to "{",
        Regex("""\\right\s*\\\}""") to "}",
        Regex("""\\(?:quad|qquad|,|;|!)\b""") to " ",
        Regex("""\\%""") to "%"
    )

    // Standalone equation / reaction detector
    private val displayMathFenceRegex = Regex("""^\s*(?:\$\$|\\\[)(.*?)(?:\$\$|\\\])\s*$""")
    private val mathOperatorRegex = Regex("""[=→⇌≈≠≤≥∫∑√Δ±×÷∝∞]""")

    private val examplePrefixRegex = Regex("""^(?:\*{0,2})(مثال تطبيقي|مثال عملي|مثال|تطبيق عملي|Worked Example|Applied Example|Example)(?:\*{0,2})\s*[:：\-—]\s*(.*)$""", RegexOption.IGNORE_CASE)
    private val summaryPrefixRegex = Regex("""^(?:\*{0,2})(الخلاصة|خلاصة|ملخص الفكرة|النتيجة الأساسية|Summary|Key Takeaway|Takeaway|In Summary)(?:\*{0,2})\s*[:：\-—]\s*(.*)$""", RegexOption.IGNORE_CASE)
    private val whyPrefixRegex = Regex("""^(?:\*{0,2})(لماذا ندرسها؟?|أهمية المفهوم|لماذا يهمنا هذا؟?|Why (?:do we )?study (?:this|it)\??|Why it matters)(?:\*{0,2})\s*[:：\-—]?\s*(.*)$""", RegexOption.IGNORE_CASE)
    private val notePrefixRegex = Regex("""^(?:\*{0,2})(تنبيه مهم|ملاحظة مهمة|انتبه|فخ امتحاني|توضيح الأستاذ|شرح الأستاذ|إثراء علمي خارجي|معرفة علمية خارجية|Important Note|Exam Tip|Note|Professor Explanation|External Scientific Knowledge)(?:\*{0,2})\s*[:：\-—]\s*(.*)$""", RegexOption.IGNORE_CASE)

    private val horizontalRuleRegex = Regex("""^\s*(?:[-*_]{3,}|={3,})\s*$""")
    private val markdownTableSeparatorRegex = Regex("""^\s*\|?(?:\s*:?-{2,}:?\s*\|)+\s*(?::?-{2,}:?\s*)?\|?\s*$""")
    private val markdownHeadingRegex = Regex("""^(#{1,6})\s+(.+?)\s*#*\s*$""")
    private val blockquotePrefixRegex = Regex("""^(?:>\s*)+""")
    private val bulletRegex = Regex("""^\s*([-*•●▪▸➢✓✔])\s+(.+)$""")
    private val numberedItemRegex = Regex("""^\s*(\d+[.)]|[أبجدهـ]\s*[-.)])\s+(.+)$""")

    /**
     * Strips accidental prompt instructions, JSON key leaks, internal block/chunk/node IDs,
     * tool names, or code fence markers, and converts inline/bare LaTeX math into clean Unicode
     * while preserving all legitimate educational text, scientific notation, and citations.
     */
    fun sanitizeStudentText(raw: String): String {
        if (raw.isBlank()) return ""
        var text = raw.replace("\r\n", "\n").replace("\r", "\n")
        text = puaAndReplacementCharRegex.replace(text, "")
        text = internalTagRegex.replace(text, "")
        text = jsonFenceRegex.replace(text, "")
        text = text.replace("```", "")

        // Convert echoed [DOC_ID: ... | SOURCE: file.pdf | PAGE: 2] into standard citation [file.pdf - صفحة 2]
        text = docIdSourceBracketRegex.replace(text) { m ->
            "[${m.groupValues[1].trim()} - صفحة ${m.groupValues[2].trim()}]"
        }

        // Strip AI-internal block, chunk, page-status, and node-type tags echoed from prompts
        text = internalBlockHeaderRegex.replace(text, "")
        text = internalLongBlockTagRegex.replace(text, "")
        text = internalPageStatusTagRegex.replace(text, "")
        text = internalNodeTypeTagRegex.replace(text, "")
        text = compactBlockIdListBracketRegex.replace(text, "")
        text = standaloneBlockIdTokenRegex.replace(text, "")
        text = sectionPagesPipeSuffixRegex.replace(text, "")
        text = internalStatusTypeKvRegex.replace(text, "")

        // Clean raw provenance brackets into readable labels without square brackets
        text = professorProvenanceTagRegex.replace(text) {
            if (arabicCharRegex.containsMatchIn(it.value)) "**توضيح الأستاذ:** " else "**Professor Explanation:** "
        }
        text = externalProvenanceTagRegex.replace(text) {
            if (arabicCharRegex.containsMatchIn(it.value)) "**إثراء علمي خارجي:** " else "**External Scientific Knowledge:** "
        }

        val cleanedLines = text.lines().mapNotNull { line ->
            val trimmed = line.trim()
            if (toolDirectiveLineRegex.matches(trimmed)) return@mapNotNull null
            if (rawJsonPropertyLineRegex.matches(trimmed)) return@mapNotNull null
            // Strip stray standalone JSON braces only if the line is solely `{` or `}` or `},`
            if (trimmed == "{" || trimmed == "}" || trimmed == "}," || trimmed == "[" || trimmed == "]") {
                return@mapNotNull null
            }
            var cleaned = metaLeadInRegex.replace(line, "")
            // If line is prose (not a standalone $$ equation block), convert inline/bare LaTeX math to clean Unicode
            if (!trimmed.startsWith("$$") && !trimmed.startsWith("\\[") && !looksLikeStandaloneEquation(trimmed)) {
                cleaned = cleanInlineScientificAndLatexNotation(cleaned)
            }
            cleaned.replace(multiSpaceRegex, " ").trimEnd()
        }

        return cleanedLines.joinToString("\n")
            .replace(multiNewlineRegex, "\n\n")
            .trim()
    }

    /**
     * Converts inline LaTeX math spans (`$$...$$`, `\[...\]`, `\(...\)`, `$...$`) AND bare LaTeX commands
     * or chemical/ion superscripts/subscripts (`\rightarrow`, `\Delta`, `\pm`, `\frac{a}{b}`, `Na^+`, `Ca^{2+}`, `H_2O`)
     * inside prose lines into clean human-readable Unicode scientific symbols.
     */
    internal fun cleanInlineScientificAndLatexNotation(input: String): String {
        var cleaned = input
        if (cleaned.contains("$$")) {
            cleaned = inlineDisplayDoubleDollarRegex.replace(cleaned) { m ->
                com.example.ui.components.MathExpressionParser.toPlainReadableUnicode(m.groupValues[1])
            }
        }
        if (cleaned.contains("\\[")) {
            cleaned = inlineBracketLatexRegex.replace(cleaned) { m ->
                com.example.ui.components.MathExpressionParser.toPlainReadableUnicode(m.groupValues[1])
            }
        }
        if (cleaned.contains("\\(")) {
            cleaned = inlineParenLatexRegex.replace(cleaned) { m ->
                com.example.ui.components.MathExpressionParser.toPlainReadableUnicode(m.groupValues[1])
            }
        }
        if (cleaned.contains('$')) {
            cleaned = inlineDollarMathRegex.replace(cleaned) { m ->
                com.example.ui.components.MathExpressionParser.toPlainReadableUnicode(m.groupValues[1])
            }
            // Strip any stray unmatched $$ left on a prose line
            if (cleaned.contains("$$")) {
                cleaned = cleaned.replace("$$", "")
            }
        }

        // Handle bare LaTeX commands even when Gemini omitted $...$ delimiters
        if (cleaned.contains('\\')) {
            var guard = 0
            while (latexTextWrapperRegex.containsMatchIn(cleaned) && guard < 4) {
                cleaned = latexTextWrapperRegex.replace(cleaned) { it.groupValues[1] }
                guard++
            }
            guard = 0
            while (inlineFracLatexRegex.containsMatchIn(cleaned) && guard < 4) {
                cleaned = inlineFracLatexRegex.replace(cleaned) { m ->
                    com.example.ui.components.MathExpressionParser.toPlainReadableUnicode(m.value)
                }
                guard++
            }
            if (cleaned.contains("\\sqrt")) {
                cleaned = inlineSqrtDegreeLatexRegex.replace(cleaned) { m ->
                    com.example.ui.components.MathExpressionParser.toPlainReadableUnicode(m.value)
                }
                cleaned = inlineSqrtLatexRegex.replace(cleaned) { m ->
                    com.example.ui.components.MathExpressionParser.toPlainReadableUnicode(m.value)
                }
            }
            for ((pattern, replacement) in bareLatexReplacements) {
                if (cleaned.contains('\\')) {
                    cleaned = pattern.replace(cleaned, replacement)
                }
            }
        }

        // Convert bare superscripts (e.g., Na^+, K^+, Ca^{2+}, Cl^-, 10^{-3}, x^2) into clean Unicode
        if (cleaned.contains('^')) {
            cleaned = inlineBracedSuperscriptRegex.replace(cleaned) { m ->
                com.example.ui.components.MathExpressionParser.toSuperscriptUnicode(m.groupValues[1])
            }
            cleaned = inlineSimpleSuperscriptRegex.replace(cleaned) { m ->
                com.example.ui.components.MathExpressionParser.toSuperscriptUnicode(m.groupValues[1])
            }
        }

        // Convert bare subscripts (e.g., H_2O, CO_2, HCO_3, V_{rest}) into clean Unicode without touching SRC_DOT
        if (cleaned.contains('_')) {
            cleaned = inlineBracedSubscriptRegex.replace(cleaned) { m ->
                com.example.ui.components.MathExpressionParser.toSubscriptUnicode(m.groupValues[1])
            }
            cleaned = inlineSimpleSubscriptRegex.replace(cleaned) { m ->
                com.example.ui.components.MathExpressionParser.toSubscriptUnicode(m.groupValues[1])
            }
        }

        return cleaned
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
            if (token.contains("SRC_DOT", ignoreCase = true)) {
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
            val trimmed = blockquotePrefixRegex.replace(rawLine.trim(), "").trim()

            if (trimmed.isEmpty()) {
                flushParagraph()
                i++
                continue
            }

            // 0. Skip markdown horizontal dividers (---, ***, ___, ===) and table separator lines (| :--- | :---: |)
            if (horizontalRuleRegex.matches(trimmed) || markdownTableSeparatorRegex.matches(trimmed)) {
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

            // 3. Markdown headings (# .. ######)
            val headingMatch = markdownHeadingRegex.matchEntire(trimmed)
            if (headingMatch != null) {
                flushParagraph()
                val level = headingMatch.groupValues[1].length.coerceIn(1, 3)
                val title = headingMatch.groupValues[2].trim().removeSurrounding("**").trim()
                if (title.isNotBlank()) {
                    blocks.add(
                        EducationalBlock.Heading(
                            level = level,
                            text = isolateBilingualDirectionality(title, primaryLanguage)
                        )
                    )
                }
                i++
                continue
            }

            // 3b. Markdown table data rows (| col1 | col2 | col3 |)
            if (trimmed.startsWith("|") && trimmed.endsWith("|") && trimmed.count { it == '|' } >= 3) {
                flushParagraph()
                val cells = trimmed.trim('|')
                    .split('|')
                    .map { cleanInlineScientificAndLatexNotation(it.trim()) }
                    .filter { it.isNotBlank() && !it.all { ch -> ch == '-' || ch == ':' } }
                if (cells.isNotEmpty()) {
                    val formattedRow = if (cells.size == 1) {
                        cells[0]
                    } else {
                        val head = cells.first().removeSurrounding("**").trim()
                        val rest = cells.drop(1).joinToString("  •  ")
                        "**$head:** $rest"
                    }
                    blocks.add(
                        EducationalBlock.BulletItem(
                            marker = "▪",
                            text = isolateBilingualDirectionality(formattedRow, primaryLanguage)
                        )
                    )
                }
                i++
                continue
            }

            // 4. Semantic Callouts (Example / Summary / Why / Important Note / Professor Explanation)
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
                val strippedLine = inlineSrcDotTokenRegex.replace(trimmed, "").trim()
                blocks.add(
                    EducationalBlock.EquationBlock(
                        com.example.ui.components.MathExpressionParser.normalizeForMathAst(strippedLine)
                    )
                )
                i++
                continue
            }

            // 6. Bullet items (-, *, •, ➢, ✓)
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
                            text = isolateBilingualDirectionality("$marker ${itemText.removeSuffix(":").removeSurrounding("**")}", primaryLanguage)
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
     * Convenience helper for short captions, node descriptions, overviews, summaries,
     * definitions, and spoken transcripts where PdfSourceNavigator is not active.
     */
    fun formatInlineEducationalText(raw: String, primaryLanguage: AppLanguage): String {
        var cleaned = sanitizeStudentText(raw)
        if (cleaned.isBlank()) return ""
        cleaned = inlineSrcDotTokenRegex.replace(cleaned, "")
        // Convert any raw citation bracket like `[file.pdf - صفحة 2 | "quote"]` into a clean page badge `(ص 2)` / `(p. 2)`
        if (cleaned.contains('[')) {
            cleaned = inlineRawCitationBracketRegex.replace(cleaned) { m ->
                val pageDigits = m.groupValues[2].trim()
                if (primaryLanguage == AppLanguage.AR) "(ص $pageDigits)" else "(p. $pageDigits)"
            }
        }
        cleaned = cleanInlineScientificAndLatexNotation(cleaned)
        return isolateBilingualDirectionality(
            cleaned.replace(multiSpaceRegex, " ").trim(),
            primaryLanguage
        )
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
        val trimmed = inlineSrcDotTokenRegex.replace(line, "").trim()
        if (trimmed.length !in 4..140) return false
        // Exclude markdown table lines or bullet lines
        if (trimmed.startsWith("|") || trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("•")) {
            return false
        }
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
