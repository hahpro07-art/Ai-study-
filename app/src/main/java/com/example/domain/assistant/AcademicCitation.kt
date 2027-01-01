package com.example.domain.assistant

/** Source syntax is kept in saved answers for navigation; presentation may replace it with a number. */
internal object AcademicCitation {
    data class Reference(val file: String, val page: Int) {
        val key get() = file.trim().lowercase().removeSuffix(".pdf") to page
        fun label(arabic: Boolean) = "$file · ${if (arabic) "ص" else "p."} $page"
    }

    private val labelled = Regex("""^(.{2,240}?)\s+[-–—·]\s*(?:صفحة|ص\.?|page|p\.?)\s*([0-9٠-٩۰-۹]+)(?:\s*\|\s*["“].*["”])?$""", RegexOption.IGNORE_CASE)
    // Legacy model output omitted the page cue, but retained a quoted evidence snippet.
    private val quoted = Regex("""^(.{2,240}?)\s+[-–—]\s*([0-9٠-٩۰-۹]+)\s*\|\s*["“].*["”]$""")
    private val pipe = Regex("""^(.{2,240}?)\s*\|\s*([0-9٠-٩۰-۹]+)(?:\s*\|\s*["“].*["”])?$""")

    fun parse(raw: String): Reference? {
        val match = labelled.matchEntire(raw.trim()) ?: quoted.matchEntire(raw.trim())
            ?: pipe.matchEntire(raw.trim()) ?: return null
        val file = match.groupValues[1].trim()
        val page = match.groupValues[2].map { it.digitToIntOrNull()?.let { n -> ('0'.code + n).toChar() } ?: it }.joinToString("").toIntOrNull()
        return if (file.isNotBlank() && page != null && page > 0) Reference(file, page) else null
    }

    private val bracketOrCode = Regex("""`[^`\n]+`|\$\$[^\n]*?\$\$|\$[^$\n]+\$|\[([^\[\]\n]+)\]""")

    fun replaceInline(line: String, replacement: (Reference) -> String): String =
        bracketOrCode.replace(line) { match ->
            if (match.groupValues[1].isBlank()) match.value
            else parse(match.groupValues[1])?.let(replacement) ?: match.value
        }
}
