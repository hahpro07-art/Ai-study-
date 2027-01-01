package com.example.domain.assistant

/**
 * Pure-Kotlin academic response sanitizer and structured block parser for Smart Teacher output.
 *
 * Responsibilities:
 * - Removes leaked AI/system artifacts, internal tags (closed or unclosed), chunk/document IDs, and malformed refs.
 * - Protects inline code and LaTeX equations from citation stripping or punctuation normalization.
 * - Extracts inline bracket page citations cleanly out of prose into a separate reference list.
 * - Converts Markdown-like lecture output into structured [AcademicBlock] elements
 *   (headings, paragraphs, nested bullet/numbered lists, standalone equations, normalized tables, and callouts).
 */
data class ExtractedCitationRef(
    val rawLabel: String,
    val fileName: String,
    val pageNumber: Int?
)

sealed interface AcademicBlock {
    data class Heading(val level: Int, val text: String) : AcademicBlock
    data class Paragraph(val text: String) : AcademicBlock
    data class BulletItem(
        val text: String,
        val number: Int? = null,
        val indentLevel: Int = 0
    ) : AcademicBlock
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
    // Only strip stock openings at the very start, never quotations or lesson examples.
    private val greeting = Regex(
        """^(?:[أا]هلً?اً?|مرحبً?اً?)(?: بك[م]?)?(?:[،, ]+يا (?:بطل|أخي الطالب|عزيزي الطالب|طالب(?:ي)? العزيز|صديقي)(?: في [^.!؟،\n]{1,55})?)?[!،,.\s]+"""
    )
    private val introduction = Regex(
        """^(?:أنا|معك) (?:نورا|نورَا|نورى|KNOWRA|Knowra|معلّمك|معلمك|أستاذك)(?:[،, ]+(?:مدرّ?س|أستاذ|معلّ?م|مرشد)[^.!؟\n]{0,80})?[!.؟\n]+\s*"""
    )

    fun directOpening(raw: String): String {
        val start = raw.trimStart()
        val body = start.replaceFirst(greeting, "").replaceFirst(introduction, "")
        return if (body.isBlank() || body == start) raw else body
    }


    private val externalHeading = Regex(
        """(?i)[ \t]*(?:\*{1,2}|\[)*(إثراء علمي خارجي|معرفة علمية خارجية|External Scientific Knowledge|External Scientific Context|Supplementary External Scientific Context)(?:\*{1,2}|])*(?:[ \t]*[:：](?:\*{1,2})?|(?<=\])|(?<=\*\*))[ \t]*"""
    )
    private val stockClosing = Regex(
        """(?im)^\s*(?:هل (?:تود|ترغب) (?:معرفة|أن أشرح|في معرفة|في شرح)[^\n]*[؟?]|Would you like (?:me to explain|to know|to learn)[^\n]*\?)\s*$"""
    )

    internal fun presentationProse(raw: String, completed: Boolean = true): String {
        val text = directOpening(raw)
        var inCode = false
        var inMath = false
        val formatted = text.lineSequence().joinToString("\n") { line ->
            val trimmed = line.trim()
            when {
                trimmed.startsWith("```") -> { inCode = !inCode; line }
                inCode -> line
                trimmed.startsWith("$$") -> { if (trimmed == "$$" || !trimmed.endsWith("$$")) inMath = !inMath; line }
                inMath -> line
                trimmed.startsWith("#") -> line
                else -> externalHeading.replace(line) { match ->
                    "\n\n### ${match.groupValues[1]}\n\n"
                }
            }
        }.trim()
        if (!completed) return formatted
        // Only strip a stock invitation when it is the entire last line, not a requested exercise.
        val last = formatted.substringAfterLast('\n')
        return if (stockClosing.matches(last) && formatted.contains('\n')) formatted.substringBeforeLast('\n').trimEnd()
            else formatted
    }

    private val thinkBlockRegex = Regex("""<think\b[^>]*>[\s\S]*?</think>""", RegexOption.IGNORE_CASE)
    private val internalBlockRegex = Regex(
        """<\s*(system|prompt|instruction|internal|tool_call|analysis|meta)\b[^>]*>[\s\S]*?<\s*/\s*\1\s*>""",
        RegexOption.IGNORE_CASE
    )
    private val unclosedThinkRegex = Regex("""<think\b[^>]*>[\s\S]*$""", RegexOption.IGNORE_CASE)
    private val unclosedInternalBlockRegex = Regex(
        """<\s*(?:system|prompt|instruction|internal|tool_call|analysis|meta)\b[^>]*>[\s\S]*$""",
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
    private val protectedFencedCodeRegex = Regex("""```[\s\S]*?```""")
    private val protectedBlockMathRegex = Regex("""\$\$[\s\S]*?\$\$""")
    private val protectedInlineCodeRegex = Regex("""`[^`\n]+`""")
    private val protectedInlineMathRegex = Regex("""\$(?!\s)([^$\n]*\S)\$""")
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
    private val straySpaceBeforePunctRegex = Regex("""\s+([.,;:،؛؟!])""")
    private val commaBeforeTerminalPunctRegex = Regex("""[،,]\s*([.؟!؛:])""")
    private val headingLineRegex = Regex("""^(#{1,4})\s+(.+)$""")
    private val bulletLineRegex = Regex("""^(?:[-*•●▪])\s+(.+)$""")
    private val numberedLineRegex = Regex("""^(\d{1,3})[.)]\s+(.+)$""")
    private val dividerLineRegex = Regex("""^(?:---+|\*\*\*+|___+)$""")
    private val tableSepRegex = Regex("""^\|?[\s:\-|]+\|?$""")

    private val mcqQuestionRegex = Regex("""^(?:س\d*|سؤال\s*\d*|Q\d*|Question\s*\d*)[:.)\-]\s*(.+)$""", RegexOption.IGNORE_CASE)
    private val mcqOptionRegex = Regex("""^([A-Da-dأبجدهـ])[\).:\-]\s*(.+)$""")
    private val mcqAnswerRegex = Regex("""^(?:Answer|Correct(?:\s+Answer)?|الإجابة(?:\s+الصحيحة)?|الجواب)[:.\-\s]+([A-Da-dأبجد]).*$""", RegexOption.IGNORE_CASE)
    private val mcqExplanationRegex = Regex("""^(?:Explanation|Why|Reason|التفسير|السبب|الشرح)[:.\-]\s*(.+)$""", RegexOption.IGNORE_CASE)

    fun format(rawMarkdown: String, isArabic: Boolean = false): FormattedAcademicResponse {
        if (rawMarkdown.isBlank()) {
            return FormattedAcademicResponse(
                blocks = emptyList(),
                extractedReferences = emptyList(),
                cleanPlainText = ""
            )
        }

        // 1. Strip leaked AI / internal artifacts (closed and truncated unclosed tags)
        var text = rawMarkdown.replace("\r\n", "\n").replace("\r", "\n").trim()
        outerFenceRegex.matchEntire(text)?.let { m ->
            text = m.groupValues[1].trim()
        }
        text = text.replace(thinkBlockRegex, "")
            .replace(internalBlockRegex, "")
            .replace(unclosedThinkRegex, "")
            .replace(unclosedInternalBlockRegex, "")
            .replace(systemTagRegex, "")
            .replace(internalBracketArtifactRegex, "")
            .replace(technicalIdInlineRegex, "")

        // 2. Protect code and equation spans so brackets/punctuation inside them are never altered
        val protectedSpans = mutableListOf<String>()
        fun protectPattern(input: String, regex: Regex): String =
            regex.replace(input) { match ->
                val token = "\uE000PROTECTED_${protectedSpans.size}\uE001"
                protectedSpans.add(match.value)
                token
            }
        text = protectPattern(text, protectedFencedCodeRegex)
        text = protectPattern(text, protectedBlockMathRegex)
        text = protectPattern(text, protectedInlineCodeRegex)
        text = protectPattern(text, protectedInlineMathRegex)

        // 3. Extract inline citations cleanly so body prose reads like a university lecture
        val refs = LinkedHashMap<String, ExtractedCitationRef>()
        text = AcademicCitation.replaceInline(text) { ref ->
            val key = "${ref.file.lowercase()}|${ref.page}"
            refs.putIfAbsent(key, ExtractedCitationRef(ref.label(isArabic), ref.file, ref.page))
            ""
        }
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

        // Clean stray spaces/empty brackets/orphan punctuation left by stripped citations or tags
        // while preserving leading list indentation on each line.
        text = text.lines().joinToString("\n") { line ->
            val leadingIndent = line.takeWhile { it == ' ' || it == '\t' }
            val body = line.drop(leadingIndent.length)
            if (body.isEmpty()) {
                ""
            } else {
                leadingIndent + body.replace(orphanEmptyParensRegex, "")
                    .replace(multiSpaceRegex, " ")
                    .replace(straySpaceBeforePunctRegex, "$1")
                    .replace(commaBeforeTerminalPunctRegex, "$1")
                    .replace(straySpaceBeforePunctRegex, "$1")
                    .trimEnd()
            }
        }.lines().dropWhile { it.isBlank() }.dropLastWhile { it.isBlank() }.joinToString("\n")

        // Restore protected code & equation spans
        for (idx in protectedSpans.indices.reversed()) {
            text = text.replace("\uE000PROTECTED_${idx}\uE001", protectedSpans[idx])
        }

        // 4. Parse structured lecture blocks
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
            val indentLevel = countIndentLevel(rawLine)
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

            // Markdown table (normalize every row to headers.size)
            if (trimmed.contains('|') && i + 1 < lines.size && isTableSeparatorRow(lines[i + 1].trim())) {
                flushParagraph()
                val headers = splitTableCells(trimmed)
                val rows = mutableListOf<List<String>>()
                i += 2
                while (i < lines.size && lines[i].trim().contains('|')) {
                    val rowCells = splitTableCells(lines[i].trim())
                    if (rowCells.isNotEmpty()) {
                        val normalized = when {
                            rowCells.size == headers.size -> rowCells
                            rowCells.size < headers.size -> rowCells + List(headers.size - rowCells.size) { "" }
                            else -> rowCells.take(headers.size)
                        }
                        rows.add(normalized)
                    }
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
                blocks.add(
                    AcademicBlock.BulletItem(
                        text = m.groupValues[1].trim(),
                        number = null,
                        indentLevel = indentLevel
                    )
                )
                i++
                continue
            }

            // Numbered list item
            numberedLineRegex.matchEntire(trimmed)?.let { m ->
                flushParagraph()
                blocks.add(
                    AcademicBlock.BulletItem(
                        text = m.groupValues[2].trim(),
                        number = m.groupValues[1].toIntOrNull(),
                        indentLevel = indentLevel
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

    /**
     * Removes only interactive MCQ blocks (`Q1:` / `س1:` + options + `Answer:` + `Explanation:`)
     * while preserving headings, introductory prose, and trailing summaries.
     */
    fun stripInteractiveMcqBlocks(rawMarkdown: String): String {
        if (rawMarkdown.isBlank()) return ""
        val lines = rawMarkdown.replace("\r\n", "\n").replace("\r", "\n").lines()
        val output = mutableListOf<String>()
        val mcqBuffer = mutableListOf<String>()
        var inMcq = false
        var optCount = 0
        var hasAnswer = false
        var inExplanation = false
        var sawBlankAfterMcqBody = false

        fun flushMcqBuffer() {
            if (mcqBuffer.isEmpty()) return
            val isCompleteMcq = optCount >= 2 && hasAnswer
            if (!isCompleteMcq) {
                output.addAll(mcqBuffer)
            }
            mcqBuffer.clear()
            inMcq = false
            optCount = 0
            hasAnswer = false
            inExplanation = false
            sawBlankAfterMcqBody = false
        }

        for (raw in lines) {
            val normalized = raw.trim().replace("**", "")
            val isQuestion = mcqQuestionRegex.matches(normalized)
            val isAnswer = mcqAnswerRegex.matches(normalized)
            val isExplanation = mcqExplanationRegex.matches(normalized)
            val isOption = !isQuestion && !isAnswer && !isExplanation && mcqOptionRegex.matches(normalized)

            if (!inMcq) {
                if (isQuestion) {
                    inMcq = true
                    optCount = 0
                    hasAnswer = false
                    inExplanation = false
                    sawBlankAfterMcqBody = false
                    mcqBuffer.add(raw)
                } else {
                    output.add(raw)
                }
                continue
            }

            when {
                normalized.isBlank() -> {
                    if (hasAnswer || inExplanation) {
                        sawBlankAfterMcqBody = true
                        mcqBuffer.add(raw)
                    } else {
                        mcqBuffer.add(raw)
                    }
                }
                isQuestion -> {
                    flushMcqBuffer()
                    inMcq = true
                    mcqBuffer.add(raw)
                }
                isOption && !sawBlankAfterMcqBody -> {
                    optCount++
                    inExplanation = false
                    mcqBuffer.add(raw)
                }
                isAnswer && optCount >= 1 -> {
                    hasAnswer = true
                    inExplanation = false
                    sawBlankAfterMcqBody = false
                    mcqBuffer.add(raw)
                }
                isExplanation -> {
                    inExplanation = true
                    sawBlankAfterMcqBody = false
                    mcqBuffer.add(raw)
                }
                inExplanation && !sawBlankAfterMcqBody -> {
                    mcqBuffer.add(raw)
                }
                else -> {
                    // Preserve the trailing blank separator if this candidate MCQ is stripped
                    val hadTrailingBlank = sawBlankAfterMcqBody && mcqBuffer.lastOrNull()?.isBlank() == true
                    val isCompleteMcq = optCount >= 2 && hasAnswer
                    flushMcqBuffer()
                    if (isCompleteMcq && hadTrailingBlank && output.lastOrNull()?.isNotBlank() == true) {
                        output.add("")
                    }
                    output.add(raw)
                }
            }
        }
        flushMcqBuffer()

        return output.joinToString("\n")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
    }

    private fun countIndentLevel(rawLine: String): Int {
        var spaces = 0
        for (ch in rawLine) {
            when (ch) {
                ' ' -> spaces++
                '\t' -> spaces += 2
                else -> break
            }
        }
        return (spaces / 2).coerceIn(0, 3)
    }

    // Keep prose and raw source anchors in the bilingual renderer, even for cached
    // lessons where the model omitted blank lines or the outside pipes.
    private val sourceBlockTag = Regex("""\[B:[^\]\n]+\|P\d+\|[^\]\n]+]""")
    private val processingLine = Regex("""(?i)^\s*\[(?:WORKFLOW [AB] .+|RAG EVIDENCE SUFFICIENCY:.*|DOCUMENT EXTRACTION COVERAGE.*|OCR_PENDING|OCR_FAILED)]\s*$""")
    private val inlineHeading = Regex("""(?<=\S)[ \t]+(?=#{2,5}[ \t]+\S|\*\*[^*\n]{2,65}[:：]\*\*)""")

    internal fun studentTopic(markdown: String): String {
        var inFence = false
        var inMath = false
        return presentationProse(markdown).lineSequence().map { line ->
            val trimmed = line.trimStart()
            when {
                trimmed.startsWith("```") -> { inFence = !inFence; line }
                inFence -> line
                trimmed.startsWith("$$") -> {
                    if (trimmed == "$$" || !trimmed.endsWith("$$")) inMath = !inMath
                    line
                }
                inMath || line.contains('|') && !sourceBlockTag.containsMatchIn(line) -> line
                processingLine.matches(line) -> ""
                else -> inlineHeading.replace(sourceBlockTag.replace(line, ""), "\n\n")
            }
        }.joinToString("\n")
    }

    internal fun topicParts(markdown: String, isArabic: Boolean): List<Pair<String, FormattedAcademicResponse?>> {
        if ('|' !in markdown || "```" in markdown || "$$" in markdown) return listOf(markdown to null)
        val lines = markdown.lines()
        val parts = mutableListOf<Pair<String, FormattedAcademicResponse?>>()
        var start = 0
        var i = 0
        while (i + 2 < lines.size) {
            if ('|' !in lines[i] || '|' !in lines[i + 1] || !isTableSeparatorRow(lines[i + 1].trim()) ||
                '|' !in lines[i + 2]) {
                i++
                continue
            }
            var end = i + 3
            while (end < lines.size && '|' in lines[end]) end++
            val raw = lines.subList(i, end).joinToString("\n")
            val table = format(raw, isArabic)
            val block = table.blocks.singleOrNull() as? AcademicBlock.Table
            if (block != null && block.rows.isNotEmpty()) {
                if (start < i) parts.add(lines.subList(start, i).joinToString("\n") to null)
                val refs = (inlineCitationRegex.findAll(raw) + standalonePageRefRegex.findAll(raw))
                    .map { it.value }.distinct().joinToString(" ")
                parts.add(refs to table)
                start = end
            }
            i = end
        }
        if (start < lines.size) parts.add(lines.drop(start).joinToString("\n") to null)
        return parts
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

    private fun classifyCallout(text: String, isArabic: Boolean): AcademicBlock.Callout? {
        val clean = text.trim()
        val colonIdx = clean.indexOf(':')
        val rawPrefix = if (colonIdx in 1..42) {
            clean.substring(0, colonIdx).replace("*", "").trim()
        } else ""
        val prefixLower = rawPrefix.lowercase()

        return when {
            prefixLower in setOf("التعريف", "تعريف", "تعريف أساسي", "definition", "key definition") -> {
                AcademicBlock.Callout(
                    kind = CalloutKind.DEFINITION,
                    title = rawPrefix.ifBlank { if (isArabic) "تعريف أساسي" else "Definition" },
                    body = stripPrefixLabel(clean)
                )
            }
            prefixLower in setOf(
                "ملاحظة مهمة",
                "ملاحظة امتحانية",
                "تنبيه مهمة",
                "تنبيه مهم",
                "تنبيه امتحاني",
                "فخ امتحاني",
                "exam tip",
                "important note",
                "common trap",
                "warning"
            ) -> {
                AcademicBlock.Callout(
                    kind = CalloutKind.EXAM_TIP,
                    title = rawPrefix.ifBlank { if (isArabic) "تنبيه امتحاني" else "Exam Tip" },
                    body = stripPrefixLabel(clean)
                )
            }
            prefixLower in setOf(
                "مثال تطبيقي",
                "مثال عملي",
                "مثال",
                "example",
                "worked example",
                "practical example",
                "clinical example"
            ) -> {
                AcademicBlock.Callout(
                    kind = CalloutKind.EXAMPLE,
                    title = rawPrefix.ifBlank { if (isArabic) "مثال تطبيقي" else "Example" },
                    body = stripPrefixLabel(clean)
                )
            }
            prefixLower in setOf("الخلاصة", "خلاصة", "ملخص سريع", "key takeaway", "summary") -> {
                AcademicBlock.Callout(
                    kind = CalloutKind.KEY_TAKEAWAY,
                    title = rawPrefix.ifBlank { if (isArabic) "الخلاصة" else "Key Takeaway" },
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
