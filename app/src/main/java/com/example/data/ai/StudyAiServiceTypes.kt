package com.example.data.ai

import java.io.File

/**
 * Thrown when a structured indexing response hits MAX_TOKENS so the caller can split the batch
 * cleanly in half instead of wasting tokens retrying the same oversized batch.
 */
class MaxTokensTruncatedException(
    val modelId: String,
    val partialText: String = "",
    cause: Throwable? = null
) : IllegalStateException("AI response truncated at MAX_TOKENS on $modelId", cause)

/**
 * Thrown when a streaming AI response cuts off mid-way after producing partial text and could not
 * be completed via automatic continuation or model fallback, preventing truncated stubs from being
 * persisted as complete.
 */
class IncompleteStreamException(
    val partialText: String,
    val reason: String,
    cause: Throwable? = null
) : IllegalStateException("AI response interrupted before completion ($reason)", cause)

/**
 * Deterministic validator detecting truncated, mid-word, mid-markdown, mid-equation, or
 * early-EOF Gemini outputs regardless of transport (Firebase AI Logic SDK or Direct REST).
 */
object AiCompletenessValidator {
    private val blockedReasons = setOf(
        "SAFETY", "RECITATION", "PROHIBITED_CONTENT", "BLOCKLIST", "SPII",
        "IMAGE_SAFETY", "IMAGE_PROHIBITED_CONTENT", "IMAGE_RECITATION"
    )

    private val danglingWordEndings = setOf(
        "في", "من", "إلى", "الى", "على", "عن", "مع", "بين", "حول", "خلال", "عند",
        "التي", "الذي", "الذين", "اللذين", "اللواتي",
        "هذا", "هذه", "ذلك", "تلك", "هؤلاء",
        "هو", "هي", "هم", "هما", "هن",
        "أن", "إن", "لأن", "حيث", "كما", "لكن", "أو", "ثم", "بل", "إذ",
        "تقديم", "شرح", "توضيح", "دراسة", "فهم", "عائلة", "نوع", "قسم",
        "للك", "للح", "للم", "للت", "للـ", "وال", "بال", "كال", "فال", "ال",
        "and", "or", "but", "the", "a", "an", "of", "to", "in", "on", "at", "by",
        "for", "with", "from", "into", "about", "as", "is", "are", "was", "were"
    )

    private val fencedCodeRegex = Regex("""```[\s\S]*?```""")
    private val unescapedBoldRegex = Regex("""(?<!\\)\*\*""")
    private val blockMathRegex = Regex("""\$\$""")
    private val cleanCitationEndingRegex = Regex(
        """\[[^\[\]]+-\s*(?:صفحة|p\.?|page)\s*\d+\]\s*$""",
        RegexOption.IGNORE_CASE
    )

    fun detectTruncationReason(
        text: String,
        finishReason: String = "",
        isStream: Boolean = true,
        requireSubstantiveProse: Boolean = false,
        sourceChars: Int = 0
    ): String? {
        val cleanFinish = finishReason.trim().uppercase()
        if (cleanFinish in blockedReasons) return cleanFinish
        if (cleanFinish.contains("MAX_TOKENS")) return "MAX_TOKENS"
        if (cleanFinish.isNotEmpty() && cleanFinish != "STOP") {
            return cleanFinish
        }

        val trimmed = text.trimEnd()
        if (trimmed.isEmpty()) return "EmptyResponse"

        val withoutFences = fencedCodeRegex.replace(trimmed, " ")
        if (unescapedBoldRegex.findAll(withoutFences).count() % 2 == 1) {
            return "UnclosedMarkdown"
        }
        if (blockMathRegex.findAll(withoutFences).count() % 2 == 1) {
            return "UnclosedMath"
        }
        if (Regex("""```""").findAll(trimmed).count() % 2 == 1) {
            return "UnclosedCodeFence"
        }

        val lastLine = trimmed.lines().lastOrNull { it.isNotBlank() }?.trim().orEmpty()
        if (lastLine.count { it == '[' } > lastLine.count { it == ']' }) {
            return "UnclosedCitation"
        }
        val lineWithoutLeadingNumParen = lastLine.replace(Regex("""^\d+\)\s+"""), "")
        if (lineWithoutLeadingNumParen.count { it == '(' } > lineWithoutLeadingNumParen.count { it == ')' }) {
            return "UnclosedParenthesis"
        }

        // Only treat trailing asterisks/underscores as dangling if they are orphaned openers,
        // never when they cleanly close a completed **bold sentence.** or *italic term*.
        val hasDanglingTrailingMarker = trimmed.endsWith(" **") || trimmed.endsWith("\n**") ||
            trimmed.endsWith(" *") || trimmed.endsWith("\n*") ||
            trimmed.endsWith(" _") || trimmed.endsWith("\n_") ||
            trimmed.endsWith("****") ||
            trimmed.endsWith("#") || trimmed.endsWith(":") || trimmed.endsWith("،") ||
            trimmed.endsWith(",") || trimmed.endsWith("؛") || trimmed.endsWith(";") ||
            trimmed.endsWith("-") || trimmed.endsWith("—") || trimmed.endsWith("(") ||
            trimmed.endsWith("[") || trimmed.endsWith("{") || trimmed.endsWith("«")
        if (hasDanglingTrailingMarker) {
            return "DanglingPunctuation"
        }

        // Unwrap balanced closing emphasis markers so valid bold/italic endings are preserved.
        val semanticEnd = trimmed.trimEnd('*', '_', '`').ifEmpty { trimmed }
        val semanticLastLine = semanticEnd.lines().lastOrNull { it.isNotBlank() }?.trim().orEmpty()
        val lastChar = semanticEnd.last()
        val hasCleanSentenceEnding = lastChar in charArrayOf('.', '!', '?', '؟', '۔', '…') ||
            trimmed.endsWith("$$") ||
            (lastLine.startsWith("|") && lastLine.endsWith("|")) ||
            (lastChar in charArrayOf(')', ']', '»', '"', '”', '’') &&
                isCompleteStructuredLastLine(semanticLastLine))

        val lastToken = semanticEnd.takeLastWhile { !it.isWhitespace() }
            .trimEnd('.', '!', '?', '؟', '۔', '…', ')', ']', '"', '”', '’', '»', '*', '`', '_')
            .lowercase()

        val hasDanglingTrailingWord = !hasCleanSentenceEnding && (
            lastToken in danglingWordEndings ||
                Regex("""^[\u0621-\u064A]{1,2}$""").matches(lastToken) ||
                Regex("""^(?:لل|وال|بال|كال|فال)[\u0621-\u064A]{1,2}$""").matches(lastToken)
            )
        if (hasDanglingTrailingWord) {
            return "TruncatedWord"
        }

        if (isStream && cleanFinish != "STOP") {
            if (trimmed.length < 80) return "EarlyEOF"
            if (trimmed.length < 240 && !hasCleanSentenceEnding) return "EarlyEOF"
            if (!hasCleanSentenceEnding && !isCompleteStructuredLastLine(lastLine)) {
                return "EarlyEOF"
            }
        }

        if (!hasCleanSentenceEnding && trimmed.length < 140 && !isCompleteStructuredLastLine(lastLine)) {
            return "ShortUnfinishedIntro"
        }

        if (requireSubstantiveProse) {
            val minExpected = if (sourceChars >= 450) 320 else 90
            if (trimmed.length < minExpected) {
                return "InsufficientAcademicDepth"
            }
            if (!hasCleanSentenceEnding && !isCompleteStructuredLastLine(lastLine)) {
                return "MissingClosingPunctuation"
            }
        }

        return null
    }

    fun isStreamOutputIncomplete(text: String, finishReason: String): Boolean =
        detectTruncationReason(
            text = text,
            finishReason = finishReason,
            isStream = true,
            requireSubstantiveProse = false
        ) != null

    private fun isCompleteStructuredLastLine(lastLine: String): Boolean {
        if (lastLine.isBlank()) return false
        val lastChar = lastLine.last()
        if (lastChar in charArrayOf('.', '!', '?', '؟', '۔', '…')) return true
        if (lastLine.endsWith("$$")) return true
        if (lastLine.startsWith("|") && lastLine.endsWith("|")) return true
        if (cleanCitationEndingRegex.containsMatchIn(lastLine)) return true
        val isBulletOrNumbered = lastLine.startsWith("- ") ||
            lastLine.startsWith("* ") ||
            Regex("""^\d+[.)]\s+""").containsMatchIn(lastLine)
        if (isBulletOrNumbered && lastLine.length >= 20 &&
            (lastChar == ']' || lastChar == ')' || lastLine.count { it == ' ' } >= 3)
        ) {
            return true
        }
        return lastChar in charArrayOf(')', ']', '»', '"', '”', '’') &&
            lastLine.count { it == ' ' } >= 3
    }
}

/**
 * Reference to a local PDF file on disk that Gemini can read natively via multimodal inlineData.
 */
data class PdfInlineSource(
    val displayName: String,
    val file: File
)

/**
 * Lightweight rendered JPEG snapshot of a PDF page (~50 KB) used as ultra-fast visual context
 * when PDFs are too large for full inline upload or when raw PDF parsing fails.
 */
data class PdfPageSnapshot(
    val fileName: String,
    val pageNumber: Int,
    val jpegBytes: ByteArray
)
