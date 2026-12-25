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
    data class BulletItem(val text: String, val number: Int? = null) : AcademicBlock
    data class Equation(val expression: String) : AcademicBlock
    data class Callout(val kind: CalloutKind, val title: String, val body: String) : AcademicBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : AcademicBlock
    data object Divider : AcademicBlock
}

enum class CalloutKind {
    DEFINITION,
    EXAM_TIP,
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
    private val internalBlockRegex = Regex(
        """<\s*(system|prompt|instruction|internal|tool_call|analysis|meta)\b[^>]*>[\s\S]*?<\s*/\s*\1\s*>""",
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
            .replace(internalBlockRegex, "")
            .replace(systemTagRegex, "")
            .replace(internalBracketArtifactRegex, "")
            .replace(technicalIdInlineRegex, "")

        // 2. Extract inline citations cleanly so body prose reads like a university lecture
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

        // Clean stray spaces/empty brackets left by stripped tags
        text = text.lines().joinToString("\n") { line ->
            line.replace(orphanEmptyParensRegex, "")
                .replace(multiSpaceRegex, " ")
                .replace(Regex("""\s+([.,;:،؛؟!])"""), "$1")
                .trimEnd()
        }.trim()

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
                    blocks.add(AcademicBlock.Table(headers = headers, rows = rows))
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

            // Bullet list item
            bulletLineRegex.matchEntire(trimmed)?.let { m ->
                flushParagraph()
                blocks.add(AcademicBlock.BulletItem(text = m.groupValues[1].trim(), number = null))
                i++
                continue
            }

            // Numbered list item
            numberedLineRegex.matchEntire(trimmed)?.let { m ->
                flushParagraph()
                blocks.add(
                    AcademicBlock.BulletItem(
                        text = m.groupValues[2].trim(),
                        number = m.groupValues[1].toIntOrNull()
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

    private fun classifyCallout(text: String, isArabic: Boolean): AcademicBlock.Callout? {
        val clean = text.trim()
        return when {
            clean.startsWith("**التعريف") || clean.startsWith("التعريف:") ||
                clean.startsWith("**Definition", ignoreCase = true) ||
                clean.startsWith("Definition:", ignoreCase = true) -> {
                AcademicBlock.Callout(
                    kind = CalloutKind.DEFINITION,
                    title = if (isArabic) "تعريف أساسي" else "Definition",
                    body = stripPrefixLabel(clean)
                )
            }
            clean.startsWith("**ملاحظة امتحانية") || clean.startsWith("فخ امتحاني:") ||
                clean.startsWith("**Exam Tip", ignoreCase = true) ||
                clean.startsWith("Exam Tip:", ignoreCase = true) ||
                clean.startsWith("**Common Trap", ignoreCase = true) -> {
                AcademicBlock.Callout(
                    kind = CalloutKind.EXAM_TIP,
                    title = if (isArabic) "تنبيه امتحاني" else "Exam Tip",
                    body = stripPrefixLabel(clean)
                )
            }
            clean.startsWith("**الخلاصة") || clean.startsWith("الخلاصة:") ||
                clean.startsWith("**Key Takeaway", ignoreCase = true) ||
                clean.startsWith("Key Takeaway:", ignoreCase = true) -> {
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
