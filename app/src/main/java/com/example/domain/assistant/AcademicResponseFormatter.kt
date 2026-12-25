package com.example.domain.assistant

/**
 * Pure-Kotlin academic response sanitizer and structured block parser for Smart Teacher output.
 *
 * Responsibilities:
 * - Removes leaked AI/system artifacts, internal tags, chunk/document IDs, and malformed refs.
 * - Extracts inline bracket page citations cleanly out of prose into a separate reference list.
 * - Converts Markdown-like lecture output into structured [AcademicBlock] elements
 *   (headings, paragraphs, bullet/numbered lists, standalone equations, tables, and callouts).
 */
data class ExtractedCitationRef(
    val rawLabel: String,
    val fileName: String,
    val pageNumber: Int?
)

sealed interface AcademicBlock {
    data class Heading(val level: Int, val text: String) : AcademicBlock
    data class Paragraph(val text: String) : AcademicBlock
    data class BulletItem(val text: String, val number: Int? = null, val indentLevel: Int = 0) : AcademicBlock
    data class Equation(val expression: String) : AcademicBlock
    data class Callout(val kind: CalloutKind, val title: String, val body: String) : AcademicBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : AcademicBlock
    data object Divider : AcademicBlock
}

enum class CalloutKind {
    DEFINITION,
    EXAM_TIP,
    EXAMPLE,
    EXTERNAL_CONTEXT,
    KEY_TAKEAWAY
}

data class FormattedAcademicResponse(
    val blocks: List<AcademicBlock>,
    val extractedReferences: List<ExtractedCitationRef>,
    val cleanPlainText: String
)

object AcademicResponseFormatter {

    private val thinkBlockRegex = Regex("""<think>[\s\S]*?</think>""", RegexOption.IGNORE_CASE)
    private val unclosedThinkBlockRegex = Regex("""<think>[\s\S]*$""", RegexOption.IGNORE_CASE)
    private val internalBlockRegex = Regex(
        """<\s*(system|prompt|instruction|internal|tool_call|analysis|meta)\b[^>]*>[\s\S]*?<\s*/\s*\1\s*>""",
        RegexOption.IGNORE_CASE
    )
    private val unclosedInternalBlockRegex = Regex(
        """<\s*(system|prompt|instruction|internal|tool_call|analysis|meta)\b[^>]*>[\s\S]*$""",
        RegexOption.IGNORE_CASE
    )
    private val systemTagRegex = Regex(
        """<\s*/?\s*(?:system|assistant|prompt|instruction|internal|tool_call|analysis|meta)[^>]*>""",
        RegexOption.IGNORE_CASE
    )
    private val internalBracketArtifactRegex = Regex(
        """\[(?:INTERNAL|SYSTEM|DEBUG|META|CHUNK|DOC_ID|SOURCE_ID|REF_ID)[^\]]*]""",
        RegexOption.IGNORE_CASE
    )
    private val technicalIdInlineRegex = Regex(
        """\b(?:chunk_id|doc_id|file_id|topic_id|node_id|request_id)\s*[:=]\s*["']?[A-Za-z0-9_\-:.]+["']?""",
        RegexOption.IGNORE_CASE
    )
    private val protectedSpanRegex = Regex("""\$\$[\s\S]*?\$\$|`[^`\n]+`""")
    private val outerFenceRegex = Regex("""^```(?:markdown|md|text)?\s*\n([\s\S]*?)\n```\s*$""", RegexOption.IGNORE_CASE)
    private val inlineCitationRegex = Regex(
        """\[\s*([^\[\]\n]{2,120}?)\s*(?:[-–—,|•]\s*(?:ص\.?|صفحة|p\.?|pp\.?|page|slide|شريحة)\s*(\d+)(?:\s*[-–]\s*\d+)?)\s*]""",
        RegexOption.IGNORE_CASE
    )
    private val standalonePageRefRegex = Regex(
        """\[\s*(?:ص\.?|صفحة|p\.?|page)\s*(\d+)\s*]""",
        RegexOption.IGNORE_CASE
    )
    private val orphanEmptyParensRegex = Regex("""\(\s*\)""")
    private val multiSpaceRegex = Regex("""[ \t]{2,}""")
    private val headingLineRegex = Regex("""^(#{1,4})\s+(.+)$""")
    private val bulletLineRegex = Regex("""^(?:[-*•●▪])\s+(.+)$""")
    private val numberedLineRegex = Regex("""^(\d{1,3})[.)]\s+(.+)$""")
    private val dividerLineRegex = Regex("""^(?:---+|\*\*\*+|___+)$""")
    private val tableSepRegex = Regex("""^\|?[\s:\-|]+\|?$""")

    fun format(rawMarkdown: String, isArabic: Boolean = false): FormattedAcademicResponse {
        if (rawMarkdown.isBlank()) {
            return FormattedAcademicResponse(
                blocks = emptyList(),
                extractedReferences = emptyList(),
                cleanPlainText = ""
            )
        }

        // 1. Strip leaked AI / internal artifacts
        var text = rawMarkdown.replace("\r\n", "\n").replace("\r", "\n").trim()
        outerFenceRegex.matchEntire(text)?.let { m ->
            text = m.groupValues[1].trim()
        }
        text = text.replace(thinkBlockRegex, "")
            .replace(unclosedThinkBlockRegex, "")
            .replace(internalBlockRegex, "")
            .replace(unclosedInternalBlockRegex, "")
            .replace(systemTagRegex, "")
            .replace(internalBracketArtifactRegex, "")
            .replace(technicalIdInlineRegex, "")

        // 2. Protect equations & inline code spans so bracket citation regex never alters them
        val protectedTokens = mutableListOf<String>()
        text = protectedSpanRegex.replace(text) { m ->
            val token = "\u0000PROT_${protectedTokens.size}\u0000"
            protectedTokens.add(m.value)
            token
        }

        // 3. Extract inline citations cleanly so body prose reads like a university lecture
        val refs = LinkedHashMap<String, ExtractedCitationRef>()
        text = inlineCitationRegex.replace(text) { m ->
            val file = m.groupValues[1].trim().trim('"', '\'', '`')
            val page = m.groupValues[2].toIntOrNull()
            val key = "${file.lowercase()}|${page ?: -1}"
            refs.putIfAbsent(
                key,
                ExtractedCitationRef(
                    rawLabel = if (page != null) "$file • p.$page" else file,
                    fileName = file,
                    pageNumber = page
                )
            )
            ""
        }
        text = standalonePageRefRegex.replace(text) { m ->
            val page = m.groupValues[1].toIntOrNull()
            if (page != null) {
                val key = "source|$page"
                refs.putIfAbsent(
                    key,
                    ExtractedCitationRef(
                        rawLabel = if (isArabic) "ص $page" else "p.$page",
                        fileName = "",
                        pageNumber = page
                    )
                )
            }
            ""
        }

        // Clean stray spaces/empty brackets/double punctuation left by stripped tags
        // while preserving leading indentation for nested bullet/numbered lists.
        text = text.lines().joinToString("\n") { line ->
            val indentLen = line.indexOfFirst { it != ' ' && it != '\t' }.let { if (it < 0) line.length else it }
            val leadingIndent = line.substring(0, indentLen)
            val content = line.substring(indentLen)
                .replace(orphanEmptyParensRegex, "")
                .replace(Regex("""([،,])\s*([.。])"""), "$2")
                .replace(Regex("""\.{2}(?!\.)"""), ".")
                .replace(Regex("""([،,؛;])\s*\1+"""), "$1")
                .replace(multiSpaceRegex, " ")
                .replace(Regex("""\s+([.,;:،؛؟!])"""), "$1")
                .trimEnd()
            if (content.isEmpty()) "" else leadingIndent + content
        }.trim()

        // Restore protected equations & code spans
        protectedTokens.forEachIndexed { idx, original ->
            text = text.replace("\u0000PROT_${idx}\u0000", original)
        }

        // 3. Parse structured lecture blocks
        val lines = text.lines()
        val blocks = mutableListOf<AcademicBlock>()
        val paraBuffer = mutableListOf<String>()
        var i = 0

        fun flushParagraph() {
            if (paraBuffer.isEmpty()) return
            val joined = paraBuffer.joinToString(" ").trim()
            paraBuffer.clear()
            if (joined.isBlank()) return
            val callout = classifyCallout(joined, isArabic)
            if (callout != null) {
                blocks.add(callout)
            } else {
                blocks.add(AcademicBlock.Paragraph(joined))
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

            // Standalone equation block $$ ... $$
            if (trimmed.startsWith("$$")) {
                flushParagraph()
                if (trimmed.endsWith("$$") && trimmed.length > 4) {
                    val expr = trimmed.removePrefix("$$").removeSuffix("$$").trim()
                    if (expr.isNotBlank()) blocks.add(AcademicBlock.Equation(expr))
                    i++
                } else {
                    val eqLines = mutableListOf<String>()
                    val afterOpen = trimmed.removePrefix("$$").trim()
                    if (afterOpen.isNotBlank()) eqLines.add(afterOpen)
                    i++
                    while (i < lines.size) {
                        val cur = lines[i].trim()
                        if (cur.endsWith("$$")) {
                            val beforeClose = cur.removeSuffix("$$").trim()
                            if (beforeClose.isNotBlank()) eqLines.add(beforeClose)
                            i++
                            break
                        } else {
                            eqLines.add(cur)
                            i++
                        }
                    }
                    val expr = eqLines.joinToString("\n").trim()
                    if (expr.isNotBlank()) blocks.add(AcademicBlock.Equation(expr))
                }
                continue
            }

            // External context banner line
            if (trimmed.contains("معلومة إضافية من خارج المصدر") ||
                trimmed.contains("Additional Context Outside Source", ignoreCase = true)
            ) {
                flushParagraph()
                val cleaned = trimmed
                    .replace("[معلومة إضافية من خارج المصدر]", "")
                    .replace("[Additional Context Outside Source]", "")
                    .trim(':', '-', '—', ' ')
                blocks.add(
                    AcademicBlock.Callout(
                        kind = CalloutKind.EXTERNAL_CONTEXT,
                        title = if (isArabic) "خلفية إضافية خارج المصدر" else "Additional Context Outside Source",
                        body = cleaned.ifBlank { if (isArabic) "معلومة توضيحية مساعدة." else "Helpful background context." }
                    )
                )
                i++
                continue
            }

            // Horizontal divider
            if (dividerLineRegex.matches(trimmed)) {
                flushParagraph()
                blocks.add(AcademicBlock.Divider)
                i++
                continue
            }

            // Markdown table
            if (trimmed.contains('|') && i + 1 < lines.size && isTableSeparatorRow(lines[i + 1].trim())) {
                flushParagraph()
                val headers = splitTableCells(trimmed)
                val rows = mutableListOf<List<String>>()
                i += 2
                while (i < lines.size && lines[i].trim().contains('|')) {
                    val rowCells = splitTableCells(lines[i].trim())
                    if (rowCells.isNotEmpty()) rows.add(rowCells)
                    i++
                }
                if (headers.isNotEmpty()) {
                    val colCount = headers.size
                    val normalizedRows = rows.map { row ->
                        when {
                            row.size < colCount -> row + List(colCount - row.size) { "" }
                            row.size > colCount -> row.take(colCount)
                            else -> row
                        }
                    }
                    blocks.add(AcademicBlock.Table(headers = headers, rows = normalizedRows))
                }
                continue
            }

            // Heading
            headingLineRegex.matchEntire(trimmed)?.let { m ->
                flushParagraph()
                val level = m.groupValues[1].length.coerceIn(1, 4)
                val headingText = m.groupValues[2].trim().trim('#').trim()
                if (headingText.isNotBlank()) {
                    blocks.add(AcademicBlock.Heading(level = level, text = headingText))
                }
                i++
                continue
            }

            // Blockquote / Callout
            if (trimmed.startsWith(">")) {
                flushParagraph()
                val qLines = mutableListOf<String>()
                while (i < lines.size && lines[i].trim().startsWith(">")) {
                    qLines.add(lines[i].trim().removePrefix(">").trim())
                    i++
                }
                val body = qLines.joinToString("\n").trim()
                if (body.isNotBlank()) {
                    blocks.add(
                        classifyCallout(body, isArabic)
                            ?: AcademicBlock.Callout(
                                kind = CalloutKind.KEY_TAKEAWAY,
                                title = if (isArabic) "نقطة مهمة" else "Key Note",
                                body = body
                            )
                    )
                }
                continue
            }

            // Bullet list item (preserving nesting level from leading tabs/spaces)
            bulletLineRegex.matchEntire(trimmed)?.let { m ->
                flushParagraph()
                val indent = computeIndentLevel(rawLine)
                blocks.add(AcademicBlock.BulletItem(text = m.groupValues[1].trim(), number = null, indentLevel = indent))
                i++
                continue
            }

            // Numbered list item (preserving nesting level from leading tabs/spaces)
            numberedLineRegex.matchEntire(trimmed)?.let { m ->
                flushParagraph()
                val indent = computeIndentLevel(rawLine)
                blocks.add(
                    AcademicBlock.BulletItem(
                        text = m.groupValues[2].trim(),
                        number = m.groupValues[1].toIntOrNull(),
                        indentLevel = indent
                    )
                )
                i++
                continue
            }

            // Skip stray code fence markers
            if (trimmed.startsWith("```")) {
                flushParagraph()
                i++
                continue
            }

            paraBuffer.add(trimmed)
            i++
        }
        flushParagraph()

        return FormattedAcademicResponse(
            blocks = blocks,
            extractedReferences = refs.values.toList(),
            cleanPlainText = text
        )
    }

    private fun isTableSeparatorRow(line: String): Boolean {
        if (!line.contains('-')) return false
        return tableSepRegex.matches(line)
    }

    private fun splitTableCells(line: String): List<String> =
        line.trim()
            .removePrefix("|")
            .removeSuffix("|")
            .split('|')
            .map { it.trim() }
            .filterIndexed { idx, cell -> !(idx == 0 && cell.isEmpty()) }

    private fun computeIndentLevel(rawLine: String): Int {
        var spaces = 0
        for (ch in rawLine) {
            when (ch) {
                ' ' -> spaces++
                '\t' -> spaces += 2
                else -> break
            }
        }
        return (spaces / 2).coerceIn(0, 4)
    }

    /**
     * Strips recognized interactive MCQ question/option/answer/explanation blocks from Markdown
     * while preserving surrounding intro explanations, headings, callouts, tables, and summaries.
     */
    fun stripInteractiveMcqBlocks(rawMarkdown: String): String {
        if (rawMarkdown.isBlank()) return ""
        val qRegex = Regex("""^(?:س\d*|سؤال\s*\d*|Q\d*|Question\s*\d*)[:.)\-]\s*(.+)$""", RegexOption.IGNORE_CASE)
        val optRegex = Regex("""^([A-Da-dأبجدهـ])[\).:\-]\s*(.+)$""")
        val ansRegex = Regex("""^(?:Answer|Correct(?:\s+Answer)?|الإجابة(?:\s+الصحيحة)?|الجواب)[:.\-\s]+([A-Da-dأبجد]).*$""", RegexOption.IGNORE_CASE)
        val expRegex = Regex("""^(?:Explanation|Why|Reason|التفسير|السبب|الشرح)[:.\-]\s*(.+)$""", RegexOption.IGNORE_CASE)
        val headingOrSectionRegex = Regex("""^(?:#{1,4}\s+|---|===|\*\*\*+)""")

        val lines = rawMarkdown.replace("\r\n", "\n").lines()
        val kept = mutableListOf<String>()
        var inMcqBlock = false
        for (i in lines.indices) {
            val raw = lines[i]
            val probe = raw.trim().replace("**", "")
            val isMcqPart = optRegex.matches(probe) || ansRegex.matches(probe) || expRegex.matches(probe)
            when {
                qRegex.matches(probe) -> {
                    inMcqBlock = true
                }
                inMcqBlock && isMcqPart -> {
                    // Skip MCQ body line
                }
                inMcqBlock && probe.isBlank() -> {
                    val nextNonBlank = lines.drop(i + 1).firstOrNull { it.isNotBlank() }?.trim()?.replace("**", "")
                    val nextContinuesMcq = nextNonBlank != null && (
                        optRegex.matches(nextNonBlank) ||
                            ansRegex.matches(nextNonBlank) ||
                            expRegex.matches(nextNonBlank)
                        )
                    if (!nextContinuesMcq) {
                        inMcqBlock = false
                        kept.add("")
                    }
                }
                inMcqBlock && headingOrSectionRegex.containsMatchIn(raw.trim()) -> {
                    inMcqBlock = false
                    kept.add(raw)
                }
                inMcqBlock -> {
                    // Continuation of MCQ answer/explanation line; drop it
                }
                else -> kept.add(raw)
            }
        }
        return kept.joinToString("\n").trim()
    }

    private fun classifyCallout(text: String, isArabic: Boolean): AcademicBlock.Callout? {
        val clean = text.trim()
        val unbold = clean.removePrefix("**").trim()
        return when {
            unbold.startsWith("التعريف") || unbold.startsWith("قاعدة:") || unbold.startsWith("القانون:") ||
                unbold.startsWith("Definition", ignoreCase = true) ||
                unbold.startsWith("Rule:", ignoreCase = true) ||
                unbold.startsWith("Formula:", ignoreCase = true) -> {
                val title = when {
                    unbold.startsWith("قاعدة:") || unbold.startsWith("Rule:", ignoreCase = true) ->
                        if (isArabic) "قاعدة أساسية" else "Rule"
                    unbold.startsWith("Formula:", ignoreCase = true) || unbold.startsWith("القانون:") ->
                        if (isArabic) "قانون أساسي" else "Formula"
                    else -> if (isArabic) "تعريف أساسي" else "Definition"
                }
                AcademicBlock.Callout(
                    kind = CalloutKind.DEFINITION,
                    title = title,
                    body = stripPrefixLabel(clean)
                )
            }
            unbold.startsWith("ملاحظة امتحانية") || unbold.startsWith("فخ امتحاني:") ||
                unbold.startsWith("خطأ شائع:") || unbold.startsWith("تنبيه:") ||
                unbold.startsWith("ملاحظة مهمة:") ||
                unbold.startsWith("Exam Tip", ignoreCase = true) ||
                unbold.startsWith("Common Trap", ignoreCase = true) ||
                unbold.startsWith("Warning:", ignoreCase = true) ||
                unbold.startsWith("Note:", ignoreCase = true) -> {
                val title = when {
                    unbold.startsWith("ملاحظة مهمة:") || unbold.startsWith("Note:", ignoreCase = true) ->
                        if (isArabic) "ملاحظة مهمة" else "Important Note"
                    unbold.startsWith("تنبيه:") || unbold.startsWith("Warning:", ignoreCase = true) ->
                        if (isArabic) "تنبيه" else "Warning"
                    unbold.startsWith("خطأ شائع:") || unbold.startsWith("Common Trap", ignoreCase = true) ->
                        if (isArabic) "خطأ شائع" else "Common Trap"
                    else -> if (isArabic) "تنبيه امتحاني" else "Exam Tip"
                }
                AcademicBlock.Callout(
                    kind = CalloutKind.EXAM_TIP,
                    title = title,
                    body = stripPrefixLabel(clean)
                )
            }
            unbold.startsWith("مثال تطبيقي:") || unbold.startsWith("مثال:") ||
                unbold.startsWith("Example:", ignoreCase = true) -> {
                AcademicBlock.Callout(
                    kind = CalloutKind.EXAMPLE,
                    title = if (isArabic) "مثال تطبيقي" else "Example",
                    body = stripPrefixLabel(clean)
                )
            }
            unbold.startsWith("الخلاصة") || unbold.startsWith("Key Takeaway", ignoreCase = true) -> {
                AcademicBlock.Callout(
                    kind = CalloutKind.KEY_TAKEAWAY,
                    title = if (isArabic) "الخلاصة" else "Key Takeaway",
                    body = stripPrefixLabel(clean)
                )
            }
            else -> null
        }
    }

    private fun stripPrefixLabel(text: String): String {
        val colonIdx = text.indexOf(':')
        return if (colonIdx in 1..42) {
            text.substring(colonIdx + 1).trim().removePrefix("**").trim()
        } else {
            text
        }
    }
}
