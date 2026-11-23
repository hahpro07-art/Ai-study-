package com.example.domain.pdf

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.zip.Inflater

data class ExtractedPageDraft(
    val pageNumber: Int, // 1-based
    val text: String,
    val headings: String,
    val hasDiagramOrImage: Boolean,
    val needsVisionOcr: Boolean
)

/**
 * Lightweight, zero-dependency Kotlin PDF stream parser.
 * Extracts digital text streams (FlateDecode & plain), identifies pages with embedded
 * scientific figures/images (/Subtype /Image), and flags sparse/scanned or custom-encoded
 * pages so Gemini Vision OCR can read them accurately.
 */
class NativePdfTextExtractor {

    suspend fun extractPages(file: File, pageCount: Int): List<ExtractedPageDraft> =
        withContext(Dispatchers.IO) {
            if (!file.exists() || pageCount <= 0) return@withContext emptyList()
            val bytes = runCatching { file.readBytes() }.getOrElse { return@withContext emptyList() }
            val latin = String(bytes, StandardCharsets.ISO_8859_1)

            val imageObjectsCount = Regex("/Subtype\\s*/Image\\b").findAll(latin).count()
            val customFontEncodingCount = Regex("/ToUnicode\\b|/CIDFontType").findAll(latin).count()
            val streamRegex = Regex("stream\\r?\\n([\\s\\S]*?)\\r?\\nendstream")

            val textBlocks = mutableListOf<String>()
            val hasImageFlags = mutableListOf<Boolean>()

            for (match in streamRegex.findAll(latin)) {
                currentCoroutineContext().ensureActive()
                val startIdx = match.range.first
                val dictLookback = latin.substring((startIdx - 420).coerceAtLeast(0), startIdx)
                val isImageStream = dictLookback.contains("/Subtype /Image") ||
                    dictLookback.contains("/Subtype/Image")
                if (isImageStream) continue

                val isFlate = dictLookback.contains("/FlateDecode")
                val rawStreamBytes = bytes.copyOfRange(
                    match.groups[1]!!.range.first,
                    (match.groups[1]!!.range.last + 1).coerceAtMost(bytes.size)
                )

                val decodedContent = if (isFlate) {
                    inflateSafely(rawStreamBytes) ?: continue
                } else {
                    String(rawStreamBytes, StandardCharsets.ISO_8859_1)
                }

                val drawsImage = decodedContent.contains(" Do")
                if ((decodedContent.contains("BT") && decodedContent.contains("ET")) || drawsImage) {
                    val extracted = if (decodedContent.contains("BT")) {
                        parseTextOperators(decodedContent)
                    } else {
                        ""
                    }
                    if (extracted.isNotBlank() || drawsImage) {
                        textBlocks.add(extracted)
                        hasImageFlags.add(drawsImage)
                    }
                }
            }

            // Map extracted stream blocks onto the exact PdfRenderer pageCount
            (1..pageCount).map { pageNum ->
                currentCoroutineContext().ensureActive()
                val pageText = when {
                    textBlocks.isEmpty() -> ""
                    textBlocks.size == pageCount -> textBlocks[pageNum - 1]
                    textBlocks.size > pageCount -> {
                        val start = ((pageNum - 1) * textBlocks.size) / pageCount
                        val end = (pageNum * textBlocks.size) / pageCount
                        textBlocks.subList(start, end.coerceAtLeast(start + 1).coerceAtMost(textBlocks.size))
                            .joinToString("\n")
                    }
                    else -> textBlocks.getOrElse(pageNum - 1) { "" }
                }.trim()

                val cleanText = cleanExtractedText(pageText)
                val meaningfulChars = cleanText.count { it.isLetterOrDigit() }
                val pageDrawsImage = hasImageFlags.getOrElse(pageNum - 1) { false }
                val hasDiagram = pageDrawsImage || (imageObjectsCount > 0 && meaningfulChars < 120)
                // Only run Vision OCR when native text is genuinely missing/sparse AND the PDF has images or custom CID fonts
                val needsOcr = meaningfulChars < 45 && (hasDiagram || imageObjectsCount > 0 || customFontEncodingCount > 0)

                ExtractedPageDraft(
                    pageNumber = pageNum,
                    text = cleanText,
                    headings = extractHeadings(cleanText),
                    hasDiagramOrImage = hasDiagram,
                    needsVisionOcr = needsOcr
                )
            }
        }

    private fun inflateSafely(input: ByteArray): String? {
        if (input.isEmpty() || input.size > 8 * 1024 * 1024) return null
        val inflater = Inflater()
        return try {
            inflater.setInput(input)
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var totalBytes = 0
            while (!inflater.finished() && totalBytes < 4 * 1024 * 1024) {
                val count = inflater.inflate(buffer)
                if (count == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) break
                } else {
                    output.write(buffer, 0, count)
                    totalBytes += count
                }
            }
            String(output.toByteArray(), StandardCharsets.ISO_8859_1)
        } catch (_: Exception) {
            null
        } finally {
            inflater.end()
        }
    }

    private fun parseTextOperators(content: String): String {
        val sb = StringBuilder()
        val btRegex = Regex("BT([\\s\\S]*?)ET")
        for (btMatch in btRegex.findAll(content)) {
            val block = btMatch.groupValues[1]
            // Literal strings (...) Tj / ' / "
            val literalRegex = Regex("\\(([^()\\\\]*(?:\\\\.[^()\\\\]*)*)\\)\\s*(?:Tj|'|\\\")")
            for (m in literalRegex.findAll(block)) {
                val piece = unescapePdfLiteral(m.groupValues[1])
                if (piece.isNotBlank()) {
                    sb.append(piece).append(' ')
                }
            }
            // Array TJ operator: [(hello) -20 (world)] TJ
            val tjArrayRegex = Regex("\\[([\\s\\S]*?)\\]\\s*TJ")
            for (arrMatch in tjArrayRegex.findAll(block)) {
                val inner = arrMatch.groupValues[1]
                val innerLiteral = Regex("\\(([^()\\\\]*(?:\\\\.[^()\\\\]*)*)\\)")
                val lineBuilder = StringBuilder()
                for (im in innerLiteral.findAll(inner)) {
                    lineBuilder.append(unescapePdfLiteral(im.groupValues[1]))
                }
                val innerHex = Regex("<([0-9A-Fa-f\\s]+)>")
                for (hm in innerHex.findAll(inner)) {
                    lineBuilder.append(decodePdfHexString(hm.groupValues[1]))
                }
                if (lineBuilder.isNotBlank()) {
                    sb.append(lineBuilder).append(' ')
                }
            }
            // Standalone hex string <...> Tj
            val hexTjRegex = Regex("<([0-9A-Fa-f\\s]+)>\\s*Tj")
            for (hm in hexTjRegex.findAll(block)) {
                val decoded = decodePdfHexString(hm.groupValues[1])
                if (decoded.isNotBlank()) {
                    sb.append(decoded).append(' ')
                }
            }
            sb.append('\n')
        }
        return sb.toString()
    }

    private fun unescapePdfLiteral(raw: String): String {
        val out = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            if (ch == '\\' && i + 1 < raw.length) {
                when (val next = raw[i + 1]) {
                    'n' -> { out.append('\n'); i += 2 }
                    'r' -> { out.append('\r'); i += 2 }
                    't' -> { out.append('\t'); i += 2 }
                    '(', ')', '\\' -> { out.append(next); i += 2 }
                    in '0'..'7' -> {
                        val oct = raw.substring(i + 1, (i + 4).coerceAtMost(raw.length))
                            .takeWhile { it in '0'..'7' }
                        out.append(oct.toInt(8).toChar())
                        i += 1 + oct.length
                    }
                    else -> { out.append(next); i += 2 }
                }
            } else {
                out.append(ch)
                i++
            }
        }
        return out.toString()
    }

    private fun decodePdfHexString(rawHex: String): String {
        val hex = rawHex.filter { !it.isWhitespace() }
        if (hex.length < 2) return ""
        val padded = if (hex.length % 2 == 1) "${hex}0" else hex
        val bytes = ByteArray(padded.length / 2) { idx ->
            padded.substring(idx * 2, idx * 2 + 2).toIntOrNull(16)?.toByte() ?: 0
        }
        return when {
            bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() ->
                String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16BE)
            bytes.size >= 2 && bytes[0] == 0x00.toByte() ->
                String(bytes, StandardCharsets.UTF_16BE)
            else -> String(bytes, StandardCharsets.UTF_8)
        }
    }

    private fun cleanExtractedText(raw: String): String {
        val filtered = raw.filter { ch ->
            ch == '\n' || ch == '\t' || ch == ' ' ||
                ch.code in 0x20..0x7E ||
                ch.code in 0x0600..0x06FF || // Arabic
                ch.code in 0x0750..0x077F ||
                ch.code in 0xFB50..0xFDFF ||
                ch.code in 0xFE70..0xFEFF
        }
        return filtered
            .replace(Regex("[ \\t]{2,}"), " ")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
    }

    private fun extractHeadings(text: String): String {
        return text.lines()
            .map { it.trim() }
            .filter { line -> line.length in 5..90 && !line.endsWith(".") && line.any { it.isLetter() } }
            .take(4)
            .joinToString(" • ")
    }
}
