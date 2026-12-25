package com.example.data.ai

import com.example.core.AppLanguage
import com.example.core.AppLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * Pure helper separating prompt assembly from AI transport & parsing logic.
 */
object StudyPromptBuilder {
    fun buildScopedPrompt(
        systemContext: String,
        documentContext: String,
        userTask: String,
        language: AppLanguage,
        maxSourceChars: Int = 18_000
    ): String = buildString {
        if (systemContext.isNotBlank()) {
            append(systemContext.trim())
            append("\n\n")
        }
        if (documentContext.isNotBlank()) {
            append(if (language == AppLanguage.AR) "### سياق المصدر الدراسي:\n" else "### Study Source Context:\n")
            append(documentContext.trim().take(maxSourceChars))
            append("\n\n")
        }
        append(userTask.trim())
    }
}

/**
 * Pure helper normalizing JSON/Markdown AI responses so malformed wrappers or code fences
 * never crash downstream parsers.
 */
object AiResponseParser {
    fun stripMarkdownCodeFences(raw: String): String {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("```")) return trimmed
        val firstNewline = trimmed.indexOf('\n')
        if (firstNewline <= 0) return trimmed.removeSurrounding("```").trim()
        val body = trimmed.substring(firstNewline + 1)
        return body.removeSuffix("```").trim()
    }

    fun extractFirstJsonContainer(raw: String): String? {
        val cleaned = stripMarkdownCodeFences(raw)
        val objStart = cleaned.indexOf('{')
        val arrStart = cleaned.indexOf('[')
        val start = when {
            objStart >= 0 && arrStart >= 0 -> minOf(objStart, arrStart)
            objStart >= 0 -> objStart
            arrStart >= 0 -> arrStart
            else -> return null
        }
        val opener = cleaned[start]
        val closer = if (opener == '{') '}' else ']'
        val end = cleaned.lastIndexOf(closer)
        if (end <= start) return null
        return cleaned.substring(start, end + 1)
    }
}

/**
 * Unified retry/backoff coordinator used across AI transport routes (Firebase AI Logic,
 * Direct REST, and Hybrid Gateway) with cancellation safety and redacted logging.
 */
object AiTransportRouter {
    suspend fun <T> executeWithRetry(
        tag: String,
        maxAttempts: Int = 2,
        initialBackoffMs: Long = 450L,
        isRetryable: (Throwable) -> Boolean = { true },
        block: suspend (attempt: Int) -> T
    ): T {
        var lastError: Throwable? = null
        val safeMax = maxAttempts.coerceIn(1, 4)
        for (attempt in 1..safeMax) {
            try {
                return block(attempt)
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                lastError = err
                AppLogger.w(tag, "Attempt $attempt/$safeMax failed: ${err.message ?: err.javaClass.simpleName}")
                if (attempt >= safeMax || !isRetryable(err)) break
                delay(initialBackoffMs * attempt)
            }
        }
        throw lastError ?: IllegalStateException("AI transport failed without exception details")
    }
}
