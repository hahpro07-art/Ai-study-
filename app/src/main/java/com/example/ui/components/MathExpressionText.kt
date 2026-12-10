package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * AST representation of a parsed mathematical or chemical expression.
 * Supports stacked 2D fractions (\frac{a}{b}), square/nth roots (\sqrt[n]{x}),
 * superscripts/exponents (a^{2}, Na^{+}), subscripts (H_{2}SO_{4}),
 * 2D matrices (\begin{pmatrix}...\end{pmatrix}), and multi-line systems of equations.
 */
sealed interface MathAstNode {
    data class PlainToken(val text: String) : MathAstNode
    data class ScriptToken(
        val base: String,
        val subscript: String = "",
        val superscript: String = ""
    ) : MathAstNode
    data class FractionNode(
        val numerator: List<MathAstNode>,
        val denominator: List<MathAstNode>
    ) : MathAstNode
    data class RadicalNode(
        val degree: String = "",
        val radicand: List<MathAstNode>
    ) : MathAstNode
    data class MatrixNode(
        val bracketStyle: MatrixBracketStyle,
        val rows: List<List<List<MathAstNode>>>
    ) : MathAstNode
}

enum class MatrixBracketStyle {
    PARENTHESES,
    SQUARE,
    PIPES,
    NONE
}

/**
 * Deterministic mathematical & chemical notation normalizer and LaTeX AST parser.
 *
 * Converts:
 *  1. Verbal English & Arabic math phrases ("x equals 2 plus 3 times 4", "squared", "divided by",
 *     "square root of") into real symbolic mathematical expressions ("x = 2 + 3 × 4", "²", "÷", "√(...)").
 *  2. LaTeX commands (\frac{num}{den}, \sqrt{...}, \times, \div, \pm, \leq, \geq, \neq, \rightarrow,
 *     Greek letters \alpha..\Omega, matrices \begin{matrix}...\end{matrix}) into structured visual nodes
 *     so raw LaTeX backslashes are NEVER shown to the student.
 *  3. Chemical formulas and reactions (H2SO4, H_2SO_4, Na^+ + Cl^- -> NaCl) into proper subscript/superscript
 *     scientific typography (H₂SO₄, Na⁺ + Cl⁻ → NaCl).
 */
object MathExpressionParser {

    private val latexSymbolMap = linkedMapOf(
        "\\Longleftrightarrow" to " ⟺ ",
        "\\Leftrightarrow" to " ⇔ ",
        "\\rightleftharpoons" to " ⇌ ",
        "\\leftrightarrow" to " ↔ ",
        "\\longrightarrow" to " → ",
        "\\rightarrow" to " → ",
        "\\Rightarrow" to " ⇒ ",
        "\\leftarrow" to " ← ",
        "\\approx" to " ≈ ",
        "\\equiv" to " ≡ ",
        "\\neq" to " ≠ ",
        "\\ne" to " ≠ ",
        "\\leq" to " ≤ ",
        "\\le" to " ≤ ",
        "\\geq" to " ≥ ",
        "\\ge" to " ≥ ",
        "\\pm" to " ± ",
        "\\mp" to " ∓ ",
        "\\times" to " × ",
        "\\cdot" to " · ",
        "\\div" to " ÷ ",
        "\\propto" to " ∝ ",
        "\\infty" to "∞",
        "\\partial" to "∂",
        "\\nabla" to "∇",
        "\\int" to "∫",
        "\\sum" to "∑",
        "\\prod" to "∏",
        "\\triangle" to "△",
        "\\angle" to "∠",
        "\\perp" to "⊥",
        "\\parallel" to "∥",
        "\\in" to " ∈ ",
        "\\notin" to " ∉ ",
        "\\subset" to " ⊂ ",
        "\\subseteq" to " ⊆ ",
        "\\cup" to " ∪ ",
        "\\cap" to " ∩ ",
        "\\forall" to "∀",
        "\\exists" to "∃",
        "\\alpha" to "α",
        "\\beta" to "β",
        "\\gamma" to "γ",
        "\\delta" to "δ",
        "\\epsilon" to "ε",
        "\\varepsilon" to "ε",
        "\\zeta" to "ζ",
        "\\eta" to "η",
        "\\theta" to "θ",
        "\\iota" to "ι",
        "\\kappa" to "κ",
        "\\lambda" to "λ",
        "\\mu" to "μ",
        "\\nu" to "ν",
        "\\xi" to "ξ",
        "\\pi" to "π",
        "\\rho" to "ρ",
        "\\sigma" to "σ",
        "\\tau" to "τ",
        "\\phi" to "φ",
        "\\varphi" to "φ",
        "\\chi" to "χ",
        "\\psi" to "ψ",
        "\\omega" to "ω",
        "\\Gamma" to "Γ",
        "\\Delta" to "Δ",
        "\\Theta" to "Θ",
        "\\Lambda" to "Λ",
        "\\Pi" to "Π",
        "\\Sigma" to "Σ",
        "\\Phi" to "Φ",
        "\\Psi" to "Ψ",
        "\\Omega" to "Ω",
        "\\left(" to "(",
        "\\right)" to ")",
        "\\left[" to "[",
        "\\right]" to "]",
        "\\left|" to "|",
        "\\right|" to "|",
        "\\left\\{" to "{",
        "\\right\\}" to "}",
        "\\{" to "{",
        "\\}" to "}",
        "\\," to " ",
        "\\;" to " ",
        "\\quad" to "  ",
        "\\qquad" to "   "
    )

    // Verbal math replacements (applied when converting verbal operator phrases to true mathematical symbols)
    private val verbalMathPatterns: List<Pair<Regex, String>> = listOf(
        Regex("""\bis\s+equal\s+to\b""", RegexOption.IGNORE_CASE) to "=",
        Regex("""\bequals\b""", RegexOption.IGNORE_CASE) to "=",
        Regex("""\bis\s+not\s+equal\s+to\b""", RegexOption.IGNORE_CASE) to "≠",
        Regex("""\bnot\s+equal\s+to\b""", RegexOption.IGNORE_CASE) to "≠",
        Regex("""\bgreater\s+than\s+or\s+equal\s+to\b""", RegexOption.IGNORE_CASE) to "≥",
        Regex("""\bless\s+than\s+or\s+equal\s+to\b""", RegexOption.IGNORE_CASE) to "≤",
        Regex("""\bmultiplied\s+by\b""", RegexOption.IGNORE_CASE) to "×",
        Regex("""\bdivided\s+by\b""", RegexOption.IGNORE_CASE) to "÷",
        Regex("""\bplus\s+or\s+minus\b""", RegexOption.IGNORE_CASE) to "±",
        Regex("""\bsquare\s+root\s+of\s+([A-Za-z0-9()+\-*/^_]+)""", RegexOption.IGNORE_CASE) to """\\sqrt{$1}""",
        Regex("""\bcube\s+root\s+of\s+([A-Za-z0-9()+\-*/^_]+)""", RegexOption.IGNORE_CASE) to """\\sqrt[3]{$1}""",
        Regex("""\bto\s+the\s+power\s+of\s+([+-]?\d+|[a-zA-Z])\b""", RegexOption.IGNORE_CASE) to """^{$1}""",
        Regex("""\bsquared\b""", RegexOption.IGNORE_CASE) to "^{2}",
        Regex("""\bcubed\b""", RegexOption.IGNORE_CASE) to "^{3}",
        // Only replace standalone "plus" / "minus" / "times" when flanked by numbers, variables, or closing/opening parens
        Regex("""(?<=[0-9A-Za-z)²³₀-₉])\s+\bplus\b\s+(?=[0-9A-Za-z(√\\\-])""", RegexOption.IGNORE_CASE) to " + ",
        Regex("""(?<=[0-9A-Za-z)²³₀-₉])\s+\bminus\b\s+(?=[0-9A-Za-z(√\\\-])""", RegexOption.IGNORE_CASE) to " − ",
        Regex("""(?<=[0-9A-Za-z)²³₀-₉])\s+\btimes\b\s+(?=[0-9A-Za-z(√\\\-])""", RegexOption.IGNORE_CASE) to " × ",
        Regex("""(?<=[0-9A-Za-z)²³₀-₉])\s+\byields\b\s+(?=[0-9A-Za-z(])""", RegexOption.IGNORE_CASE) to " → "
    )

    /**
     * Pre-normalizes verbal math phrases, outer LaTeX delimiters (`$$`, `\[`, `\]`, `\(`, `\)`),
     * ASCII arrows/operators, and chemical notation while preserving structural LaTeX commands
     * (`\frac`, `\sqrt`, `\begin{...}`, `^{...}`, `_{...}`) for the AST builder.
     */
    private val inlineSrcDotStripRegex = Regex("""⟪\u2066?SRC_DOT:\d+\u2069?⟫""")
    private val latexTextWrapperRegex = Regex("""\\(?:text|mathrm|mathbf|mathit|operatorname)\{([^{}]*)\}""")
    private val funcSqrtRegex = Regex("""\bsqrt\(([^()]+)\)""")
    private val chemFormulaSubscriptRegex = Regex("""(?<![\\^a-z])([A-Z][a-z]?)(\d{1,2})(?![0-9.])""")
    private val multiHorizSpaceRegex = Regex("""[ \t]{2,}""")
    private val plainFracRegex = Regex("""\\frac\{([^{}]+)\}\{([^{}]+)\}""")
    private val plainSqrtIndexRegex = Regex("""\\sqrt\[([^\[\]]+)\]\{([^{}]+)\}""")
    private val plainSqrtRegex = Regex("""\\sqrt\{([^{}]+)\}""")
    private val plainSupBraceRegex = Regex("""\^\{([^{}]+)\}""")
    private val plainSupSingleRegex = Regex("""\^([0-9+\-nxyz])""")
    private val plainSubBraceRegex = Regex("""_\{([^{}]+)\}""")
    private val plainSubSingleRegex = Regex("""_([0-9+\-a-z])""")
    private val strayLatexCmdRegex = Regex("""\\[A-Za-z]+""")
    private val multiWhitespaceRegex = Regex("""\s{2,}""")

    private const val MAX_CACHE_ENTRIES = 192
    private val cacheLock = Any()
    private val readableUnicodeCache = object : LinkedHashMap<String, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
            size > MAX_CACHE_ENTRIES
    }
    private val parsedEquationLinesCache = object : LinkedHashMap<String, List<List<MathAstNode>>>(64, 0.75f, true) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<String, List<List<MathAstNode>>>?
        ): Boolean = size > MAX_CACHE_ENTRIES
    }

    fun normalizeForMathAst(raw: String): String {
        if (raw.isBlank()) return ""
        var text = inlineSrcDotStripRegex.replace(raw, "").trim()
            .removePrefix("$$").removeSuffix("$$")
            .removePrefix("\\[").removeSuffix("\\]")
            .removePrefix("\\(").removeSuffix("\\)")
            .trim()

        // Strip inline single-$ wrappers around math tokens
        if (text.startsWith("$") && text.endsWith("$") && text.length > 2 && text.count { it == '$' } == 2) {
            text = text.substring(1, text.length - 1).trim()
        }

        // Convert \text{...} or \mathrm{...} or \mathbf{...} into their inner content
        text = latexTextWrapperRegex.replace(text) {
            it.groupValues[1]
        }

        // Normalize verbal math expressions ("x equals 2 plus 3 times 4", "squared", etc.)
        for ((pattern, replacement) in verbalMathPatterns) {
            text = pattern.replace(text, replacement)
        }

        // Convert dfrac / tfrac / cfrac to standard \frac
        text = text.replace("\\dfrac", "\\frac")
            .replace("\\tfrac", "\\frac")
            .replace("\\cfrac", "\\frac")

        // Replace non-structural LaTeX symbols with clean Unicode
        for ((cmd, sym) in latexSymbolMap) {
            if (text.contains(cmd)) {
                text = text.replace(cmd, sym)
            }
        }

        // Normalize ASCII multi-character operators
        text = text
            .replace("<=>", " ⇌ ")
            .replace("<->", " ⇌ ")
            .replace("->", " → ")
            .replace("<=", " ≤ ")
            .replace(">=", " ≥ ")
            .replace("!=", " ≠ ")
            .replace("+-", " ± ")

        // Convert function-style sqrt(...) into \sqrt{...}
        text = funcSqrtRegex.replace(text) { m ->
            "\\sqrt{${m.groupValues[1]}}"
        }

        // Convert chemical formula numbers (e.g., H2SO4, CO2, O2, C6H12O6, Fe2O3) into Unicode subscripts (CO₂, H₂O)
        // when following a chemical element symbol (Capital + optional lowercase) not preceded by \, ^, or lowercase
        text = chemFormulaSubscriptRegex.replace(text) { m ->
            "${m.groupValues[1]}${toSubscriptUnicode(m.groupValues[2])}"
        }

        return text.replace(multiHorizSpaceRegex, " ").trim()
    }

    /**
     * Converts any mathematical/chemical string into a single flat readable Unicode string
     * (useful for accessibility content descriptions, clipboard copy, or fallback single-line display).
     */
    fun toPlainReadableUnicode(raw: String): String {
        if (raw.isBlank()) return ""
        synchronized(cacheLock) {
            readableUnicodeCache[raw]?.let { return it }
        }
        var text = normalizeForMathAst(raw)
        // Convert \frac{a}{b} to (a)/(b) or a/b
        var guard = 0
        while (plainFracRegex.containsMatchIn(text) && guard < 6) {
            text = plainFracRegex.replace(text) { m ->
                val num = m.groupValues[1].trim()
                val den = m.groupValues[2].trim()
                val numStr = if (num.length > 2 && (num.contains("+") || num.contains("-") || num.contains(" "))) "($num)" else num
                val denStr = if (den.length > 2 && (den.contains("+") || den.contains("-") || den.contains(" "))) "($den)" else den
                "$numStr / $denStr"
            }
            guard++
        }
        // Convert \sqrt[n]{x} and \sqrt{x}
        text = plainSqrtIndexRegex.replace(text) { m ->
            "${toSuperscriptUnicode(m.groupValues[1])}√(${m.groupValues[2]})"
        }
        text = plainSqrtRegex.replace(text) { m ->
            "√(${m.groupValues[1]})"
        }
        // Superscripts ^{...} and ^x
        text = plainSupBraceRegex.replace(text) { m ->
            toSuperscriptUnicode(m.groupValues[1])
        }
        text = plainSupSingleRegex.replace(text) { m ->
            toSuperscriptUnicode(m.groupValues[1])
        }
        // Subscripts _{...} and _x
        text = plainSubBraceRegex.replace(text) { m ->
            toSubscriptUnicode(m.groupValues[1])
        }
        text = plainSubSingleRegex.replace(text) { m ->
            toSubscriptUnicode(m.groupValues[1])
        }
        // Strip remaining stray LaTeX commands
        text = strayLatexCmdRegex.replace(text, "")
        val result = text.replace(multiWhitespaceRegex, " ").trim()
        if (raw.length <= 1024) {
            synchronized(cacheLock) {
                readableUnicodeCache[raw] = result
            }
        }
        return result
    }

    /**
     * Splits multi-line equations (separated by `\n` or LaTeX `\\` outside matrices) into lines,
     * and parses each line into a list of [MathAstNode] items.
     */
    fun parseEquationLines(raw: String): List<List<MathAstNode>> {
        if (raw.isBlank()) return emptyList()
        synchronized(cacheLock) {
            parsedEquationLinesCache[raw]?.let { return it }
        }
        val normalized = normalizeForMathAst(raw)
        if (normalized.isBlank()) return emptyList()

        val rawLines = splitTopLevelLines(normalized)
        val parsed = rawLines.mapNotNull { line ->
            val nodes = parseNodes(line.trim())
            nodes.takeIf { it.isNotEmpty() }
        }
        if (raw.length <= 1024) {
            synchronized(cacheLock) {
                parsedEquationLinesCache[raw] = parsed
            }
        }
        return parsed
    }

    private fun splitTopLevelLines(input: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var matrixDepth = 0
        var i = 0
        while (i < input.length) {
            if (input.startsWith("\\begin{", i)) {
                matrixDepth++
            } else if (input.startsWith("\\end{", i)) {
                matrixDepth = (matrixDepth - 1).coerceAtLeast(0)
            }

            if (matrixDepth == 0 && input[i] == '\n') {
                if (current.isNotBlank()) result.add(current.toString())
                current.clear()
                i++
                continue
            }
            if (matrixDepth == 0 && input.startsWith("\\\\", i)) {
                if (current.isNotBlank()) result.add(current.toString())
                current.clear()
                i += 2
                continue
            }
            current.append(input[i])
            i++
        }
        if (current.isNotBlank()) result.add(current.toString())
        return result
    }

    fun parseNodes(expr: String): List<MathAstNode> {
        val nodes = mutableListOf<MathAstNode>()
        val plainBuf = StringBuilder()
        var i = 0

        fun flushPlain() {
            if (plainBuf.isNotEmpty()) {
                nodes.add(MathAstNode.PlainToken(plainBuf.toString()))
                plainBuf.clear()
            }
        }

        while (i < expr.length) {
            // 1. Matrix environment: \begin{matrix|pmatrix|bmatrix|vmatrix} ... \end{...}
            if (expr.startsWith("\\begin{", i)) {
                val envClose = expr.indexOf('}', i + 7)
                if (envClose > i) {
                    val envName = expr.substring(i + 7, envClose).trim()
                    val endTag = "\\end{$envName}"
                    val endIdx = expr.indexOf(endTag, envClose + 1)
                    if (endIdx > envClose) {
                        flushPlain()
                        val body = expr.substring(envClose + 1, endIdx).trim()
                        val bracketStyle = when (envName.lowercase()) {
                            "pmatrix" -> MatrixBracketStyle.PARENTHESES
                            "bmatrix" -> MatrixBracketStyle.SQUARE
                            "vmatrix" -> MatrixBracketStyle.PIPES
                            else -> MatrixBracketStyle.SQUARE
                        }
                        val rowStrings = body.split("\\\\").map { it.trim() }.filter { it.isNotEmpty() }
                        val parsedRows = rowStrings.map { rowStr ->
                            rowStr.split("&").map { cellStr -> parseNodes(cellStr.trim()) }
                        }
                        if (parsedRows.isNotEmpty()) {
                            nodes.add(MathAstNode.MatrixNode(bracketStyle, parsedRows))
                        }
                        i = endIdx + endTag.length
                        continue
                    }
                }
            }

            // 2. Stacked fraction: \frac{num}{den}
            if (expr.startsWith("\\frac", i)) {
                val numGroup = extractBracedGroup(expr, i + 5)
                if (numGroup != null) {
                    val denGroup = extractBracedGroup(expr, numGroup.second)
                    if (denGroup != null) {
                        flushPlain()
                        nodes.add(
                            MathAstNode.FractionNode(
                                numerator = parseNodes(numGroup.first),
                                denominator = parseNodes(denGroup.first)
                            )
                        )
                        i = denGroup.second
                        continue
                    }
                }
            }

            // 3. Radical / Square root: \sqrt[deg]{rad} or \sqrt{rad}
            if (expr.startsWith("\\sqrt", i)) {
                var cursor = i + 5
                while (cursor < expr.length && expr[cursor].isWhitespace()) cursor++
                var degree = ""
                if (cursor < expr.length && expr[cursor] == '[') {
                    val closeBracket = expr.indexOf(']', cursor + 1)
                    if (closeBracket > cursor) {
                        degree = expr.substring(cursor + 1, closeBracket).trim()
                        cursor = closeBracket + 1
                    }
                }
                val radGroup = extractBracedGroup(expr, cursor)
                if (radGroup != null) {
                    flushPlain()
                    nodes.add(
                        MathAstNode.RadicalNode(
                            degree = degree,
                            radicand = parseNodes(radGroup.first)
                        )
                    )
                    i = radGroup.second
                    continue
                }
            }

            // 4. Superscript or Subscript attached to the preceding character/token
            if ((expr[i] == '^' || expr[i] == '_') && i + 1 < expr.length) {
                // Extract the base token (last character or chemical element from plainBuf)
                val baseToken = extractTrailingBaseToken(plainBuf)
                flushPlain()

                var sub = ""
                var sup = ""
                var cursor = i
                var parsedAny = false
                while (cursor < expr.length && (expr[cursor] == '^' || expr[cursor] == '_')) {
                    val isSup = expr[cursor] == '^'
                    cursor++
                    val braced = extractBracedGroup(expr, cursor)
                    val scriptVal: String
                    if (braced != null) {
                        scriptVal = toPlainReadableUnicode(braced.first)
                        cursor = braced.second
                    } else if (cursor < expr.length) {
                        // Single char or signed number like ^2, ^-3, _0
                        val start = cursor
                        if (expr[cursor] == '+' || expr[cursor] == '-') cursor++
                        while (cursor < expr.length && (expr[cursor].isDigit() || expr[cursor].isLetter())) {
                            cursor++
                            if (cursor - start >= 3) break
                        }
                        if (cursor == start && cursor < expr.length) cursor++
                        scriptVal = expr.substring(start, cursor)
                    } else {
                        break
                    }
                    if (isSup) sup = scriptVal else sub = scriptVal
                    parsedAny = true
                }
                if (parsedAny) {
                    nodes.add(
                        MathAstNode.ScriptToken(
                            base = baseToken,
                            subscript = sub,
                            superscript = sup
                        )
                    )
                    i = cursor
                    continue
                }
            }

            // 5. Unknown stray LaTeX command like \displaystyle or \limits -> strip command name cleanly
            if (expr[i] == '\\' && i + 1 < expr.length && expr[i + 1].isLetter()) {
                var endCmd = i + 1
                while (endCmd < expr.length && expr[endCmd].isLetter()) endCmd++
                i = endCmd
                continue
            }

            // 6. Normal character
            val ch = expr[i]
            // Replace binary '-' between spaces with proper mathematical minus '−'
            if (ch == '-' && i > 0 && i + 1 < expr.length && expr[i - 1] == ' ' && expr[i + 1] == ' ') {
                plainBuf.append('−')
            } else if (ch == '*' && i > 0 && i + 1 < expr.length) {
                plainBuf.append('×')
            } else {
                plainBuf.append(ch)
            }
            i++
        }

        flushPlain()
        return nodes
    }

    private fun extractTrailingBaseToken(buf: StringBuilder): String {
        if (buf.isEmpty()) return ""
        // If ends with chemical symbol like "Na", "Cl", "Fe", or closing paren ")", or single variable/digit
        val len = buf.length
        if (len >= 2 && buf[len - 1].isLowerCase() && buf[len - 2].isUpperCase()) {
            val base = buf.substring(len - 2)
            buf.setLength(len - 2)
            return base
        }
        val lastChar = buf[len - 1]
        if (!lastChar.isWhitespace()) {
            buf.setLength(len - 1)
            return lastChar.toString()
        }
        return ""
    }

    /**
     * Reads `{...}` starting at or after whitespace from [startIndex].
     * Returns Pair(innerContent, indexAfterClosingBrace) or null if not a valid braced group.
     */
    private fun extractBracedGroup(text: String, startIndex: Int): Pair<String, Int>? {
        var idx = startIndex
        while (idx < text.length && text[idx].isWhitespace()) idx++
        if (idx >= text.length || text[idx] != '{') return null
        var depth = 0
        val startInner = idx + 1
        var cursor = idx
        while (cursor < text.length) {
            when (text[cursor]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) {
                        return text.substring(startInner, cursor) to (cursor + 1)
                    }
                }
            }
            cursor++
        }
        // Unclosed brace fallback: take remainder
        return text.substring(startInner) to text.length
    }

    fun toSuperscriptUnicode(s: String): String = s.map { ch ->
        when (ch) {
            '0' -> '⁰'; '1' -> '¹'; '2' -> '²'; '3' -> '³'; '4' -> '⁴'
            '5' -> '⁵'; '6' -> '⁶'; '7' -> '⁷'; '8' -> '⁸'; '9' -> '⁹'
            '+' -> '⁺'; '-' -> '⁻'; '−' -> '⁻'; '=' -> '⁼'; '(' -> '⁽'; ')' -> '⁾'
            'n' -> 'ⁿ'; 'i' -> 'ⁱ'; 'x' -> 'ˣ'; 'y' -> 'ʸ'
            else -> ch
        }
    }.joinToString("")

    fun toSubscriptUnicode(s: String): String = s.map { ch ->
        when (ch) {
            '0' -> '₀'; '1' -> '₁'; '2' -> '₂'; '3' -> '₃'; '4' -> '₄'
            '5' -> '₅'; '6' -> '₆'; '7' -> '₇'; '8' -> '₈'; '9' -> '₉'
            '+' -> '₊'; '-' -> '₋'; '−' -> '₋'; '=' -> '₌'; '(' -> '₍'; ')' -> '₎'
            'a' -> 'ₐ'; 'e' -> 'ₑ'; 'o' -> 'ₒ'; 'x' -> 'ₓ'; 'n' -> 'ₙ'; 'r' -> 'ᵣ'; 's' -> 'ₛ'; 't' -> 'ₜ'; 'i' -> 'ᵢ'
            else -> ch
        }
    }.joinToString("")

    fun containsStructuredMath(raw: String): Boolean {
        if (raw.isBlank()) return false
        val normalized = normalizeForMathAst(raw)
        return normalized.contains("\\frac") ||
            normalized.contains("\\sqrt") ||
            normalized.contains("^") ||
            normalized.contains("_") ||
            normalized.any { it in "=±×÷√∑∫∏Δ∇≈≠≤≥→⇌²³⁴₀₁₂₃₄₅₆₇₈₉⁺⁻" }
    }
}

/**
 * High-precision Jetpack Compose Mathematical & Chemical Expression Renderer.
 *
 * Features:
 * - Strictly renders in Left-to-Right (`LayoutDirection.Ltr`) even when embedded inside an Arabic RTL screen.
 * - Renders true stacked 2D fractions (`\frac{num}{den}`) with centered numerator, horizontal fraction bar, and denominator.
 * - Renders square/nth roots (`\sqrt{x^2 + y^2}`) with a drawn radical check symbol and overbar vinculum.
 * - Renders superscripts (`a² + b² = c²`, `Na⁺`) and subscripts (`H₂SO₄`) with proper baseline shift and font scaling.
 * - Renders 2D matrices (`\begin{pmatrix}...\end{pmatrix}`) with left/right brackets and aligned grid cells.
 * - Supports horizontal scrolling for wide equations so formulas never wrap awkwardly or clip.
 */
@Composable
fun MathExpressionText(
    expression: String,
    modifier: Modifier = Modifier,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    fontSize: TextUnit = 17.sp,
    fontWeight: FontWeight = FontWeight.SemiBold,
    scrollable: Boolean = true
) {
    val lines = remember(expression) {
        MathExpressionParser.parseEquationLines(expression)
    }
    if (lines.isEmpty()) return

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        val containerModifier = if (scrollable) {
            modifier.horizontalScroll(rememberScrollState())
        } else {
            modifier
        }
        Column(
            modifier = containerModifier,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.Start
        ) {
            lines.forEach { lineNodes ->
                MathNodeRow(
                    nodes = lineNodes,
                    textColor = textColor,
                    accentColor = accentColor,
                    fontSize = fontSize,
                    fontWeight = fontWeight
                )
            }
        }
    }
}

@Composable
private fun MathNodeRow(
    nodes: List<MathAstNode>,
    textColor: Color,
    accentColor: Color,
    fontSize: TextUnit,
    fontWeight: FontWeight
) {
    // Merge adjacent PlainToken & ScriptToken runs into rich AnnotatedStrings for crisp kerning
    val groupedSegments = remember(nodes) { groupInlineRuns(nodes) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        groupedSegments.forEach { segment ->
            when (segment) {
                is GroupedMathSegment.InlineAnnotated -> {
                    Text(
                        text = segment.annotated,
                        style = TextStyle(
                            color = textColor,
                            fontSize = fontSize,
                            fontWeight = fontWeight,
                            fontFamily = FontFamily.Serif
                        )
                    )
                }
                is GroupedMathSegment.NodeItem -> {
                    when (val node = segment.node) {
                        is MathAstNode.FractionNode -> {
                            FractionComposable(
                                fraction = node,
                                textColor = textColor,
                                accentColor = accentColor,
                                fontSize = (fontSize.value * 0.88f).coerceAtLeast(12f).sp,
                                fontWeight = fontWeight
                            )
                        }
                        is MathAstNode.RadicalNode -> {
                            RadicalComposable(
                                radical = node,
                                textColor = textColor,
                                accentColor = accentColor,
                                fontSize = fontSize,
                                fontWeight = fontWeight
                            )
                        }
                        is MathAstNode.MatrixNode -> {
                            MatrixComposable(
                                matrix = node,
                                textColor = textColor,
                                accentColor = accentColor,
                                fontSize = (fontSize.value * 0.88f).coerceAtLeast(12f).sp,
                                fontWeight = fontWeight
                            )
                        }
                        else -> Unit
                    }
                }
            }
        }
    }
}

private sealed interface GroupedMathSegment {
    data class InlineAnnotated(val annotated: AnnotatedString) : GroupedMathSegment
    data class NodeItem(val node: MathAstNode) : GroupedMathSegment
}

private fun groupInlineRuns(nodes: List<MathAstNode>): List<GroupedMathSegment> {
    val out = mutableListOf<GroupedMathSegment>()
    val inlineBuffer = mutableListOf<MathAstNode>()

    fun flushInline() {
        if (inlineBuffer.isEmpty()) return
        val annotated = buildAnnotatedString {
            inlineBuffer.forEach { n ->
                when (n) {
                    is MathAstNode.PlainToken -> {
                        appendStyledMathPlain(n.text)
                    }
                    is MathAstNode.ScriptToken -> {
                        if (n.base.isNotEmpty()) {
                            appendStyledMathPlain(n.base)
                        }
                        if (n.superscript.isNotEmpty()) {
                            withStyle(
                                SpanStyle(
                                    fontSize = 0.72.em,
                                    baselineShift = BaselineShift(0.36f),
                                    fontWeight = FontWeight.Bold
                                )
                            ) {
                                append(n.superscript)
                            }
                        }
                        if (n.subscript.isNotEmpty()) {
                            withStyle(
                                SpanStyle(
                                    fontSize = 0.72.em,
                                    baselineShift = BaselineShift(-0.24f),
                                    fontWeight = FontWeight.Medium
                                )
                            ) {
                                append(n.subscript)
                            }
                        }
                    }
                    else -> Unit
                }
            }
        }
        out.add(GroupedMathSegment.InlineAnnotated(annotated))
        inlineBuffer.clear()
    }

    for (node in nodes) {
        when (node) {
            is MathAstNode.PlainToken, is MathAstNode.ScriptToken -> inlineBuffer.add(node)
            else -> {
                flushInline()
                out.add(GroupedMathSegment.NodeItem(node))
            }
        }
    }
    flushInline()
    return out
}

private val Int.em: TextUnit
    get() = (this * 16).sp

private val Double.em: TextUnit
    get() = (this * 16.0).sp

private fun AnnotatedString.Builder.appendStyledMathPlain(text: String) {
    var i = 0
    while (i < text.length) {
        val ch = text[i]
        when {
            ch in '⁰'..'⁹' || ch in "¹²³⁴⁵⁶⁷⁸⁹⁰⁺⁻⁼⁽⁾ⁿⁱˣʸ" -> {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                    append(ch)
                }
            }
            ch in '₀'..'₉' || ch in "₀₁₂₃₄₅₆₇₈₉₊₋₌₍₎ₐₑₒₓₙ" -> {
                withStyle(SpanStyle(fontWeight = FontWeight.Medium)) {
                    append(ch)
                }
            }
            // Italicize single Latin algebraic variables (like x, y, a, b, c, n) when not part of a chemical element or function name
            ch in 'a'..'z' &&
                (i == 0 || !text[i - 1].isLetter()) &&
                (i + 1 == text.length || !text[i + 1].isLetter()) -> {
                withStyle(SpanStyle(fontStyle = FontStyle.Italic, fontWeight = FontWeight.SemiBold)) {
                    append(ch)
                }
            }
            else -> append(ch)
        }
        i++
    }
}

@Composable
private fun FractionComposable(
    fraction: MathAstNode.FractionNode,
    textColor: Color,
    accentColor: Color,
    fontSize: TextUnit,
    fontWeight: FontWeight
) {
    Column(
        modifier = Modifier
            .width(IntrinsicSize.Max)
            .padding(horizontal = 4.dp, vertical = 1.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            MathNodeRow(
                nodes = fraction.numerator,
                textColor = textColor,
                accentColor = accentColor,
                fontSize = fontSize,
                fontWeight = fontWeight
            )
        }
        HorizontalDivider(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp),
            thickness = 1.6.dp,
            color = accentColor.copy(alpha = 0.85f)
        )
        Box(
            modifier = Modifier.padding(horizontal = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            MathNodeRow(
                nodes = fraction.denominator,
                textColor = textColor,
                accentColor = accentColor,
                fontSize = fontSize,
                fontWeight = fontWeight
            )
        }
    }
}

@Composable
private fun RadicalComposable(
    radical: MathAstNode.RadicalNode,
    textColor: Color,
    accentColor: Color,
    fontSize: TextUnit,
    fontWeight: FontWeight
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.height(IntrinsicSize.Min)
    ) {
        if (radical.degree.isNotBlank()) {
            Text(
                text = radical.degree,
                style = TextStyle(
                    color = accentColor,
                    fontSize = (fontSize.value * 0.62f).sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Serif
                ),
                modifier = Modifier
                    .align(Alignment.Top)
                    .padding(top = 1.dp)
            )
        }
        // Radical check hook drawn cleanly via Canvas
        Canvas(
            modifier = Modifier
                .width(12.dp)
                .fillMaxHeight()
        ) {
            val w = size.width
            val h = size.height
            val path = Path().apply {
                moveTo(1f, h * 0.58f)
                lineTo(w * 0.36f, h * 0.54f)
                lineTo(w * 0.64f, h - 2f)
                lineTo(w, 2f)
            }
            drawPath(
                path = path,
                color = accentColor,
                style = Stroke(width = 3.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
        // Radicand with top vinculum bar
        Box(
            modifier = Modifier
                .drawBehind {
                    drawLine(
                        color = accentColor,
                        start = Offset(0f, 2f),
                        end = Offset(size.width, 2f),
                        strokeWidth = 3.8f,
                        cap = StrokeCap.Round
                    )
                }
                .padding(start = 3.dp, end = 4.dp, top = 4.dp, bottom = 1.dp)
        ) {
            MathNodeRow(
                nodes = radical.radicand,
                textColor = textColor,
                accentColor = accentColor,
                fontSize = fontSize,
                fontWeight = fontWeight
            )
        }
    }
}

@Composable
private fun MatrixComposable(
    matrix: MathAstNode.MatrixNode,
    textColor: Color,
    accentColor: Color,
    fontSize: TextUnit,
    fontWeight: FontWeight
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .height(IntrinsicSize.Min)
            .padding(horizontal = 4.dp, vertical = 2.dp)
    ) {
        // Left bracket
        MatrixBracketCanvas(
            style = matrix.bracketStyle,
            isLeft = true,
            color = accentColor
        )
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            matrix.rows.forEach { row ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    row.forEach { cellNodes ->
                        Box(
                            modifier = Modifier.widthIn(min = 20.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            MathNodeRow(
                                nodes = cellNodes,
                                textColor = textColor,
                                accentColor = accentColor,
                                fontSize = fontSize,
                                fontWeight = fontWeight
                            )
                        }
                    }
                }
            }
        }
        // Right bracket
        MatrixBracketCanvas(
            style = matrix.bracketStyle,
            isLeft = false,
            color = accentColor
        )
    }
}

@Composable
private fun MatrixBracketCanvas(
    style: MatrixBracketStyle,
    isLeft: Boolean,
    color: Color
) {
    if (style == MatrixBracketStyle.NONE) {
        Spacer(Modifier.width(2.dp))
        return
    }
    Canvas(
        modifier = Modifier
            .width(8.dp)
            .fillMaxHeight()
    ) {
        val w = size.width
        val h = size.height
        val stroke = 3.5f
        when (style) {
            MatrixBracketStyle.SQUARE -> {
                val xEdge = if (isLeft) 2f else w - 2f
                val xTip = if (isLeft) w - 1f else 1f
                drawLine(color, Offset(xTip, 2f), Offset(xEdge, 2f), strokeWidth = stroke)
                drawLine(color, Offset(xEdge, 2f), Offset(xEdge, h - 2f), strokeWidth = stroke)
                drawLine(color, Offset(xEdge, h - 2f), Offset(xTip, h - 2f), strokeWidth = stroke)
            }
            MatrixBracketStyle.PIPES -> {
                val xMid = w / 2f
                drawLine(color, Offset(xMid, 2f), Offset(xMid, h - 2f), strokeWidth = stroke)
            }
            MatrixBracketStyle.PARENTHESES -> {
                val path = Path().apply {
                    if (isLeft) {
                        moveTo(w - 1f, 2f)
                        quadraticTo(0f, h / 2f, w - 1f, h - 2f)
                    } else {
                        moveTo(1f, 2f)
                        quadraticTo(w, h / 2f, 1f, h - 2f)
                    }
                }
                drawPath(path, color = color, style = Stroke(width = stroke, cap = StrokeCap.Round))
            }
            MatrixBracketStyle.NONE -> Unit
        }
    }
}
