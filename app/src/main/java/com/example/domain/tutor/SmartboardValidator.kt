package com.example.domain.tutor

import com.example.core.AppLanguage
import com.example.data.ai.AnswerEvaluationVerdict
import com.example.data.ai.AutonomousTutorTurn
import com.example.data.ai.BoardElementType
import com.example.data.ai.BoardOpType
import com.example.data.ai.ChalkColorRole
import com.example.data.ai.SmartboardElement
import com.example.data.ai.SmartboardOperation
import com.example.data.ai.SvgPathStroke

/**
 * Validates and sanitizes Dynamic Smartboard elements, SVG path commands, equations, tables,
 * definitions, checkpoint questions, answer evaluations, and cumulative board operations
 * BEFORE rendering so invalid LLM output never crashes or draws corrupted overlapping graphics.
 */
object SmartboardValidator {

    private val ALLOWED_SVG_COMMAND_REGEX = Regex("^[MmLlHhVvQqCcTtSsZz0-9.,\\s+\\-]+$")
    private val TOKEN_REGEX = Regex("[MmLlHhVvQqCcTtSsZz]|[-+]?(?:\\d+\\.?\\d*|\\.\\d+)")

    /**
     * Validates an SVG path `d` string for safe rendering on a 0..1000 x 0..600 coordinate board.
     * Requires at least one Move command and valid numeric coordinates.
     */
    fun isValidSvgPath(d: String): Boolean {
        val trimmed = d.trim()
        if (trimmed.length < 4 || trimmed.length > 3500) return false
        if (!ALLOWED_SVG_COMMAND_REGEX.matches(trimmed)) return false
        if (!trimmed.startsWith("M", ignoreCase = true)) return false
        val tokens = TOKEN_REGEX.findAll(trimmed).map { it.value }.toList()
        if (tokens.size < 3) return false
        var numericCount = 0
        for (tok in tokens) {
            if (tok.length == 1 && tok[0].isLetter()) continue
            val value = tok.toFloatOrNull() ?: return false
            if (!value.isFinite() || value < -200f || value > 1400f) return false
            numericCount++
        }
        return numericCount >= 2
    }

    /**
     * Formats raw ASCII scientific notation (e.g., H2O, x^2, ->, <=>) into crisp Unicode math/chemistry.
     */
    fun formatScientificFormula(raw: String): String {
        var text = raw.trim()
        if (text.isEmpty()) return text
        text = text
            .replace("<=>", " ⇌ ")
            .replace("<->", " ⇌ ")
            .replace("->", " → ")
            .replace("<=", " ≤ ")
            .replace(">=", " ≥ ")
            .replace("!=", " ≠ ")
            .replace("+-", " ± ")
            .replace("sqrt(", "√(")
            .replace("pi", "π")
            .replace("Delta", "Δ")
            .replace("Sigma", "Σ")
            .replace("theta", "θ")
            .replace("lambda", "λ")
            .replace("mu", "μ")

        // Superscripts: x^2, 10^-3, e^x
        text = Regex("\\^([0-9+\\-n])").replace(text) { m ->
            when (m.groupValues[1]) {
                "0" -> "⁰"
                "1" -> "¹"
                "2" -> "²"
                "3" -> "³"
                "4" -> "⁴"
                "5" -> "⁵"
                "6" -> "⁶"
                "7" -> "⁷"
                "8" -> "⁸"
                "9" -> "⁹"
                "+" -> "⁺"
                "-" -> "⁻"
                "n" -> "ⁿ"
                else -> m.value
            }
        }
        // Chemical subscripts: H2O, CO2, O2, NH3 (letter followed by 1-2 digits not preceded by ^)
        text = Regex("([A-Z][a-z]?)([0-9]{1,2})").replace(text) { m ->
            val elem = m.groupValues[1]
            val sub = m.groupValues[2].map { ch ->
                when (ch) {
                    '0' -> '₀'; '1' -> '₁'; '2' -> '₂'; '3' -> '₃'; '4' -> '₄'
                    '5' -> '₅'; '6' -> '₆'; '7' -> '₇'; '8' -> '₈'; '9' -> '₉'
                    else -> ch
                }
            }.joinToString("")
            "$elem$sub"
        }
        return text.replace(Regex("\\s{2,}"), " ").trim()
    }

    /**
     * Validates a single SmartboardElement and returns a sanitized copy or null if unusable.
     */
    fun validateElement(element: SmartboardElement): SmartboardElement? {
        return when (element.type) {
            BoardElementType.SVG_PATH -> {
                val validStrokes = element.svgStrokes.filter { isValidSvgPath(it.d) }
                if (validStrokes.isEmpty() && element.primitives.isEmpty()) null
                else element.copy(svgStrokes = validStrokes)
            }
            BoardElementType.VECTOR_PRIMITIVE -> {
                if (element.primitives.isEmpty() && element.svgStrokes.none { isValidSvgPath(it.d) }) null
                else element.copy(svgStrokes = element.svgStrokes.filter { isValidSvgPath(it.d) })
            }
            BoardElementType.EQUATION -> {
                if (element.content.isBlank() && element.title.isBlank()) null
                else element.copy(content = formatScientificFormula(element.content.ifBlank { element.title }))
            }
            BoardElementType.TABLE -> {
                if (element.tableHeaders.isEmpty() && element.tableRows.isEmpty()) null
                else {
                    val colCount = maxOf(
                        element.tableHeaders.size,
                        element.tableRows.maxOfOrNull { it.size } ?: 0
                    ).coerceIn(1, 6)
                    val normalizedHeaders = if (element.tableHeaders.isNotEmpty()) {
                        element.tableHeaders.take(colCount)
                    } else (1..colCount).map { "Col $it" }
                    val normalizedRows = element.tableRows.take(12).map { row ->
                        val padded = row.take(colCount).toMutableList()
                        while (padded.size < colCount) padded.add("—")
                        padded
                    }
                    element.copy(tableHeaders = normalizedHeaders, tableRows = normalizedRows)
                }
            }
            BoardElementType.FLOWCHART -> {
                val steps = element.flowSteps.map { it.trim() }.filter { it.isNotEmpty() }.take(10)
                if (steps.isEmpty()) null else element.copy(flowSteps = steps)
            }
            BoardElementType.TEXT_NOTE,
            BoardElementType.DEFINITION -> {
                if (element.title.isBlank() && element.content.isBlank()) null else element
            }
            BoardElementType.CHECKPOINT_QUESTION -> {
                if (element.content.isBlank() && element.title.isBlank()) null else element
            }
            BoardElementType.ANSWER_EVALUATION -> {
                val eval = element.answerEvaluation
                if (eval == null && element.content.isBlank() && element.title.isBlank()) null else element
            }
            BoardElementType.SOURCE_PAGE_SNAPSHOT -> {
                if (element.sourceFileName.isBlank() || element.sourcePageNumber <= 0) null else element
            }
            BoardElementType.AI_SCIENTIFIC_IMAGE -> {
                if (element.imagePrompt.isBlank() && element.imageCachePath.isBlank()) null else element
            }
        }
    }

    /**
     * Guarantees the Smartboard acts as the primary educational workspace:
     * 1. If the turn has a `StudentAnswerEvaluation` and no `ANSWER_EVALUATION` op, synthesizes one onto the board.
     * 2. If the turn has no valid ADD/UPDATE board operations and the turn explains content, synthesizes a structured
     *    `DEFINITION` / `TEXT_NOTE` element from the turn headline & spoken explanation so the board never stays stale.
     * 3. If the turn poses a `checkpointQuestion` and no `CHECKPOINT_QUESTION` op is present, adds an interactive
     *    question card directly onto the Smartboard.
     */
    fun enrichBoardOperationsForTurn(
        turn: AutonomousTutorTurn,
        turnNumber: Int,
        language: AppLanguage
    ): List<SmartboardOperation> {
        val isAr = language == AppLanguage.AR
        val ops = turn.boardOperations.toMutableList()
        val hasValidAddOrUpdate = ops.any {
            (it.op == BoardOpType.ADD || it.op == BoardOpType.UPDATE) &&
                it.element?.let { el -> validateElement(el) != null } == true
        }

        // 1. Ensure student answer evaluation is rendered on the Smartboard
        val eval = turn.answerEvaluation
        val hasEvalOnBoard = ops.any { it.element?.type == BoardElementType.ANSWER_EVALUATION }
        if (eval != null && eval.isEvaluated && !hasEvalOnBoard) {
            val evalColor = when (eval.verdict) {
                AnswerEvaluationVerdict.CORRECT -> ChalkColorRole.CHALK_GREEN
                AnswerEvaluationVerdict.PARTIALLY_CORRECT -> ChalkColorRole.CHALK_YELLOW
                AnswerEvaluationVerdict.INCORRECT -> ChalkColorRole.CHALK_CORAL
                AnswerEvaluationVerdict.UNCLEAR, AnswerEvaluationVerdict.NONE -> ChalkColorRole.CHALK_CYAN
            }
            val evalElId = "eval_turn_${turnNumber}"
            ops.add(
                0,
                SmartboardOperation(
                    op = BoardOpType.ADD,
                    elementId = evalElId,
                    element = SmartboardElement(
                        id = evalElId,
                        type = BoardElementType.ANSWER_EVALUATION,
                        title = if (isAr) eval.verdict.arLabel.ifBlank { "تقييم إجابتك" }
                        else eval.verdict.enLabel.ifBlank { "Answer Evaluation" },
                        content = eval.explanation.ifBlank { eval.correctModelAnswer },
                        isFromSource = true,
                        sourceCitation = turn.sourceCitations.firstOrNull().orEmpty(),
                        colorRole = evalColor,
                        highlighted = true,
                        answerEvaluation = eval
                    )
                )
            )
        }

        // 2. Ensure core explanation always produces a crisp board artifact
        if (!hasValidAddOrUpdate && turn.segments.isNotEmpty()) {
            val synthesizedTitle = turn.turnHeadline.ifBlank {
                turn.currentSubConcept.ifBlank {
                    if (isAr) "ملخص الفكرة المشروحة" else "Key Concept Summary"
                }
            }
            val synthesizedBody = turn.segments.joinToString("\n• ", prefix = "• ") { it.displayCaption.trim() }
                .take(460)
            val noteId = "concept_turn_${turnNumber}"
            ops.add(
                SmartboardOperation(
                    op = BoardOpType.ADD,
                    elementId = noteId,
                    element = SmartboardElement(
                        id = noteId,
                        type = BoardElementType.DEFINITION,
                        title = synthesizedTitle,
                        content = synthesizedBody,
                        isFromSource = turn.segments.any { it.isFromSource },
                        sourceCitation = turn.sourceCitations.firstOrNull()
                            ?: turn.segments.firstOrNull { it.sourceCitation.isNotBlank() }?.sourceCitation.orEmpty(),
                        colorRole = ChalkColorRole.CHALK_CYAN,
                        highlighted = true
                    )
                )
            )
        }

        // 3. Ensure active checkpoint question appears directly on the Smartboard
        val hasQuestionOnBoard = ops.any { it.element?.type == BoardElementType.CHECKPOINT_QUESTION }
        if (turn.checkpointQuestion.isNotBlank() && !hasQuestionOnBoard) {
            val qId = "checkpoint_turn_${turnNumber}"
            ops.add(
                SmartboardOperation(
                    op = BoardOpType.ADD,
                    elementId = qId,
                    element = SmartboardElement(
                        id = qId,
                        type = BoardElementType.CHECKPOINT_QUESTION,
                        title = if (isAr) turn.questionType.arLabel else turn.questionType.enLabel,
                        content = turn.checkpointQuestion,
                        questionHint = turn.checkpointHint,
                        questionTypeKey = turn.questionType.key,
                        isFromSource = true,
                        sourceCitation = turn.sourceCitations.firstOrNull().orEmpty(),
                        colorRole = ChalkColorRole.CHALK_YELLOW,
                        highlighted = true
                    )
                )
            )
        }

        return ops
    }

    /**
     * Applies cumulative board operations (ADD, UPDATE, HIGHLIGHT, ERASE, CLEAR) deterministically
     * without duplicating IDs or allowing invalid elements onto the board.
     * Retains earlier educational elements so the student can review prior steps while scrolling.
     */
    fun applyOperations(
        currentBoard: List<SmartboardElement>,
        operations: List<SmartboardOperation>,
        maxElements: Int = 18
    ): List<SmartboardElement> {
        val mutable = currentBoard.map { it.copy(highlighted = false) }.toMutableList()
        for (op in operations) {
            when (op.op) {
                BoardOpType.CLEAR -> mutable.clear()
                BoardOpType.ERASE -> mutable.removeAll { it.id == op.elementId }
                BoardOpType.HIGHLIGHT -> {
                    val idx = mutable.indexOfFirst { it.id == op.elementId }
                    if (idx >= 0) {
                        mutable[idx] = mutable[idx].copy(highlighted = true)
                    }
                }
                BoardOpType.UPDATE -> {
                    val validated = op.element?.let { validateElement(it) } ?: continue
                    val idx = mutable.indexOfFirst { it.id == op.elementId || it.id == validated.id }
                    if (idx >= 0) {
                        mutable[idx] = validated.copy(highlighted = true)
                    } else {
                        mutable.add(validated.copy(highlighted = true))
                    }
                }
                BoardOpType.ADD -> {
                    val validated = op.element?.let { validateElement(it) } ?: continue
                    val idx = mutable.indexOfFirst { it.id == validated.id }
                    if (idx >= 0) {
                        mutable[idx] = validated.copy(highlighted = true)
                    } else {
                        mutable.add(validated.copy(highlighted = true))
                    }
                }
            }
        }
        return if (mutable.size > maxElements) mutable.takeLast(maxElements) else mutable
    }

    /**
     * Lightweight parser converting validated SVG path `d` commands into normalized instruction tuples
     * so Compose Canvas can animate them stroke-by-stroke without external SVG libraries.
     */
    sealed interface SvgDrawOp {
        data class MoveTo(val x: Float, val y: Float) : SvgDrawOp
        data class LineTo(val x: Float, val y: Float) : SvgDrawOp
        data class QuadTo(val cx: Float, val cy: Float, val x: Float, val y: Float) : SvgDrawOp
        data class CubicTo(val c1x: Float, val c1y: Float, val c2x: Float, val c2y: Float, val x: Float, val y: Float) : SvgDrawOp
        data object Close : SvgDrawOp
    }

    fun parseSvgPathOps(d: String): List<SvgDrawOp> {
        if (!isValidSvgPath(d)) return emptyList()
        val tokens = TOKEN_REGEX.findAll(d.trim()).map { it.value }.toList()
        val ops = mutableListOf<SvgDrawOp>()
        var i = 0
        var cmd = 'M'
        var curX = 0f
        var curY = 0f

        fun nextFloat(): Float? {
            if (i >= tokens.size) return null
            val v = tokens[i].toFloatOrNull() ?: return null
            i++
            return v
        }

        while (i < tokens.size) {
            val tok = tokens[i]
            if (tok.length == 1 && tok[0].isLetter()) {
                cmd = tok[0]
                i++
                if (cmd == 'Z' || cmd == 'z') {
                    ops.add(SvgDrawOp.Close)
                    continue
                }
            }
            when (cmd) {
                'M', 'm' -> {
                    val x = nextFloat() ?: break
                    val y = nextFloat() ?: break
                    curX = if (cmd == 'm') curX + x else x
                    curY = if (cmd == 'm') curY + y else y
                    ops.add(SvgDrawOp.MoveTo(curX, curY))
                    cmd = if (cmd == 'm') 'l' else 'L'
                }
                'L', 'l' -> {
                    val x = nextFloat() ?: break
                    val y = nextFloat() ?: break
                    curX = if (cmd == 'l') curX + x else x
                    curY = if (cmd == 'l') curY + y else y
                    ops.add(SvgDrawOp.LineTo(curX, curY))
                }
                'H', 'h' -> {
                    val x = nextFloat() ?: break
                    curX = if (cmd == 'h') curX + x else x
                    ops.add(SvgDrawOp.LineTo(curX, curY))
                }
                'V', 'v' -> {
                    val y = nextFloat() ?: break
                    curY = if (cmd == 'v') curY + y else y
                    ops.add(SvgDrawOp.LineTo(curX, curY))
                }
                'Q', 'q' -> {
                    val cx = nextFloat() ?: break
                    val cy = nextFloat() ?: break
                    val x = nextFloat() ?: break
                    val y = nextFloat() ?: break
                    val acx = if (cmd == 'q') curX + cx else cx
                    val acy = if (cmd == 'q') curY + cy else cy
                    curX = if (cmd == 'q') curX + x else x
                    curY = if (cmd == 'q') curY + y else y
                    ops.add(SvgDrawOp.QuadTo(acx, acy, curX, curY))
                }
                'C', 'c' -> {
                    val c1x = nextFloat() ?: break
                    val c1y = nextFloat() ?: break
                    val c2x = nextFloat() ?: break
                    val c2y = nextFloat() ?: break
                    val x = nextFloat() ?: break
                    val y = nextFloat() ?: break
                    val a1x = if (cmd == 'c') curX + c1x else c1x
                    val a1y = if (cmd == 'c') curY + c1y else c1y
                    val a2x = if (cmd == 'c') curX + c2x else c2x
                    val a2y = if (cmd == 'c') curY + c2y else c2y
                    curX = if (cmd == 'c') curX + x else x
                    curY = if (cmd == 'c') curY + y else y
                    ops.add(SvgDrawOp.CubicTo(a1x, a1y, a2x, a2y, curX, curY))
                }
                else -> i++
            }
        }
        return ops
    }

    /**
     * Checks if a stroke uses normalized 0..1 coordinates or 0..1000x600 SVG canvas coordinates
     * and returns the appropriate scale factors for rendering on a given pixel (width, height).
     */
    fun detectStrokeCoordinateSpace(strokes: List<SvgPathStroke>): Pair<Float, Float> {
        var maxX = 0f
        var maxY = 0f
        for (s in strokes) {
            for (op in parseSvgPathOps(s.d)) {
                when (op) {
                    is SvgDrawOp.MoveTo -> { maxX = maxOf(maxX, op.x); maxY = maxOf(maxY, op.y) }
                    is SvgDrawOp.LineTo -> { maxX = maxOf(maxX, op.x); maxY = maxOf(maxY, op.y) }
                    is SvgDrawOp.QuadTo -> {
                        maxX = maxOf(maxX, op.cx, op.x)
                        maxY = maxOf(maxY, op.cy, op.y)
                    }
                    is SvgDrawOp.CubicTo -> {
                        maxX = maxOf(maxX, op.c1x, op.c2x, op.x)
                        maxY = maxOf(maxY, op.c1y, op.c2y, op.y)
                    }
                    SvgDrawOp.Close -> Unit
                }
            }
        }
        return when {
            maxX <= 1.2f && maxY <= 1.2f -> 1f to 1f
            maxX <= 120f && maxY <= 120f -> 100f to 100f
            else -> maxOf(1000f, maxX * 1.05f) to maxOf(600f, maxY * 1.05f)
        }
    }
}
