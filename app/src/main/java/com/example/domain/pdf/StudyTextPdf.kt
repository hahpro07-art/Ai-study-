package com.example.domain.pdf

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import java.io.OutputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** One immutable selection. No access to chat history, other versions or other topics. */
internal data class StudyTextPdf(
    val title: String,
    val body: String,
    val arabic: Boolean,
    val references: List<String> = emptyList()
) {
    internal data class Block(val text: String, val size: Int = 13, val heading: Boolean = false)

    fun blocks(): Sequence<Block> = sequence {
        yield(Block(title, 22, true))
        var code = false
        var columns = emptyList<String>()
        for (raw in body.lineSequence()) {
            val line = raw.trim()
            if (line.startsWith("\u0060\u0060\u0060")) {
                code = !code
                continue
            }
            if (code) {
                yield(Block(raw, 11))
                continue
            }
            if (line.isEmpty() || line == "---") {
                columns = emptyList()
                continue
            }
            val clean = line.replace(bold, "$1").replace("\u0060", "")
            if (clean.startsWith('|') && clean.endsWith('|') && clean.length > 2) {
                val cells = clean.drop(1).dropLast(1).split('|').map { it.trim() }
                if (cells.all { separator.matches(it) }) continue
                if (columns.isEmpty()) {
                    columns = cells
                    yield(Block(cells.joinToString("  ·  "), 14, true))
                } else {
                    // Stacked labels keep wide comparisons readable on portrait paper.
                    yield(Block(cells.mapIndexed { i, cell ->
                        columns.getOrNull(i)?.let { "$it: $cell" } ?: cell
                    }.joinToString("\n")))
                }
                continue
            }
            columns = emptyList()
            val heading = clean.replace(headingPrefix, "")
            when {
                heading != clean -> if (heading != title) yield(Block(heading, 16, true))
                clean.startsWith("- ") || clean.startsWith("* ") -> yield(Block("• " + clean.drop(2)))
                else -> yield(Block(clean.removePrefix("> ")))
            }
        }
        val sources = references.filter { it.isNotBlank() }.distinct()
        if (sources.isNotEmpty()) {
            yield(Block(if (arabic) "المصادر" else "Sources", 16, true))
            sources.forEach { yield(Block(it, 11)) }
        }
    }

    // Called on Dispatchers.IO. Measure and draw with the very same Android text layout.
    suspend fun write(output: OutputStream) {
        require(body.isNotBlank())
        val pdf = PdfDocument()
        var number = 0
        val navy = Color.rgb(15, 37, 71)
        val blue = Color.rgb(18, 95, 144)
        val label = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = blue
            typeface = Typeface.DEFAULT_BOLD
            textSize = 11f
        }
        fun start(): PdfDocument.Page {
            val page = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, ++number).create())
            with(page.canvas) {
                drawColor(Color.WHITE)
                drawText("KNOWRA", 44f, 39f, label)
                drawLine(44f, 50f, 551f, 50f, label)
                drawLine(44f, 788f, 551f, 788f, label)
                drawText(number.toString(), 289f, 810f, label)
            }
            return page
        }
        try {
            var page = start()
            try {
                var y = 65
                for (block in blocks()) {
                    currentCoroutineContext().ensureActive()
                    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        textSize = block.size.toFloat()
                        color = if (block.heading) blue else navy
                        typeface = if (block.heading) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                    }
                    val layout = StaticLayout.Builder.obtain(block.text, 0, block.text.length, paint, 507)
                        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                        .setTextDirection(if (arabic) TextDirectionHeuristics.FIRSTSTRONG_RTL else TextDirectionHeuristics.FIRSTSTRONG_LTR)
                        .setLineSpacing(3f, 1.15f)
                        .build()
                    var first = 0
                    while (first < layout.lineCount) {
                        currentCoroutineContext().ensureActive()
                        val top = layout.getLineTop(first)
                        val reserve = if (block.heading) 34 else 0
                        val end = fittingEnd(first, layout.lineCount, 774 - y - reserve, layout::getLineTop)
                        if (end == first) {
                            check(y != 65) { "Line exceeds page height" }
                            pdf.finishPage(page)
                            page = start()
                            y = 65
                            continue
                        }
                        val height = layout.getLineTop(end) - top
                        with(page.canvas) {
                            save()
                            translate(44f, y.toFloat())
                            clipRect(0, 0, 507, height)
                            translate(0f, -top.toFloat())
                            layout.draw(this)
                            restore()
                        }
                        y += height
                        first = end
                    }
                    y += if (block.heading) 9 else 6
                }
            } finally {
                pdf.finishPage(page)
            }
            pdf.writeTo(output)
        } finally {
            pdf.close()
        }
    }

    companion object {
        private val bold = Regex("""\*\*(.+?)\*\*""")
        private val headingPrefix = Regex("""^#{1,6}\s+""")
        private val separator = Regex(""":?-{2,}:?""")

        fun fittingEnd(first: Int, count: Int, space: Int, top: (Int) -> Int): Int {
            var end = first
            while (end < count && top(end + 1) - top(first) <= space) end++
            return end
        }
    }
}
