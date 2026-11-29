package com.example.experimental.documents

/**
 * A semantic chunk produced by [ExperimentalSemanticChunker] that strictly preserves
 * its source `documentId`, `documentName`, `pageNumber`, `sectionHeading`, and character offsets.
 */
data class ExperimentalDocumentChunk(
    val chunkId: String,
    val documentId: String,
    val documentName: String,
    val pageNumber: Int,
    val sectionHeading: String,
    val text: String,
    val startCharOffsetInPage: Int,
    val endCharOffsetInPage: Int,
    val containsTable: Boolean = false,
    val embedding: FloatArray = FloatArray(0)
)

/**
 * Page-preserving semantic chunker for academic documents.
 *
 * Rules:
 * 1. Chunks NEVER cross page boundaries so every chunk has an unambiguous, 100% accurate
 *    1-based `pageNumber`.
 * 2. Tracks the active `sectionHeading` across paragraphs so every chunk carries its semantic
 *    topic context.
 * 3. Uses configurable character targets and sentence/paragraph overlap so definitions or formulas
 *    split near a paragraph boundary remain intact.
 */
object ExperimentalSemanticChunker {

    fun chunkDocument(
        document: ExperimentalParsedDocument,
        targetChunkChars: Int = 900,
        overlapChars: Int = 180
    ): List<ExperimentalDocumentChunk> {
        val safeTarget = targetChunkChars.coerceIn(200, 4_000)
        val safeOverlap = overlapChars.coerceIn(0, safeTarget / 2)
        val chunks = mutableListOf<ExperimentalDocumentChunk>()
        var activeHeading = ""

        for (page in document.pages) {
            if (page.detectedHeadings.isNotEmpty()) {
                activeHeading = page.detectedHeadings.first()
            }

            val paragraphs = page.reconstructedParagraphs.ifEmpty {
                listOf(page.rawText.trim()).filter { it.isNotEmpty() }
            }

            var pageChunkIndex = 0
            val buffer = StringBuilder()
            var bufferStartOffset = 0
            var runningOffset = 0
            var chunkHeading = activeHeading

            fun emitBuffer() {
                val text = buffer.toString().trim()
                if (text.isEmpty()) return
                pageChunkIndex++
                val chunkId = "${document.documentId}_p${page.pageNumber}_c$pageChunkIndex"
                chunks.add(
                    ExperimentalDocumentChunk(
                        chunkId = chunkId,
                        documentId = document.documentId,
                        documentName = document.documentName,
                        pageNumber = page.pageNumber,
                        sectionHeading = chunkHeading,
                        text = text,
                        startCharOffsetInPage = bufferStartOffset,
                        endCharOffsetInPage = (bufferStartOffset + text.length).coerceAtLeast(bufferStartOffset),
                        containsTable = page.extractedTables.isNotEmpty() && text.contains("|")
                    )
                )
            }

            for (paragraph in paragraphs) {
                if (paragraph in page.detectedHeadings) {
                    activeHeading = paragraph
                    if (buffer.isEmpty()) {
                        chunkHeading = activeHeading
                    }
                }

                if (buffer.isNotEmpty() && buffer.length + 1 + paragraph.length > safeTarget) {
                    val previousFull = buffer.toString()
                    emitBuffer()
                    buffer.clear()

                    if (safeOverlap > 0 && previousFull.length > safeOverlap) {
                        val tail = extractCleanOverlapTail(previousFull, safeOverlap)
                        buffer.append(tail)
                        bufferStartOffset = (runningOffset - tail.length).coerceAtLeast(0)
                    } else {
                        bufferStartOffset = runningOffset
                    }
                    chunkHeading = activeHeading
                }

                if (paragraph.length > safeTarget) {
                    // Split oversized single paragraph by sentence boundaries
                    val sentences = paragraph.split(Regex("""(?<=[.!?؟؛])\s+"""))
                    for (sentence in sentences) {
                        if (buffer.isNotEmpty() && buffer.length + 1 + sentence.length > safeTarget) {
                            emitBuffer()
                            buffer.clear()
                            bufferStartOffset = runningOffset
                            chunkHeading = activeHeading
                        }
                        if (buffer.isNotEmpty()) buffer.append(' ')
                        buffer.append(sentence)
                        runningOffset += sentence.length + 1
                    }
                } else {
                    if (buffer.isNotEmpty()) buffer.append('\n')
                    buffer.append(paragraph)
                    runningOffset += paragraph.length + 1
                }
            }

            if (buffer.isNotEmpty()) {
                emitBuffer()
            }
        }

        return chunks
    }

    private fun extractCleanOverlapTail(text: String, targetOverlap: Int): String {
        if (text.length <= targetOverlap) return text
        val start = (text.length - targetOverlap).coerceAtLeast(0)
        val spaceIdx = text.indexOf(' ', start)
        return if (spaceIdx in start until text.length - 16) {
            text.substring(spaceIdx + 1).trim()
        } else {
            text.substring(start).trim()
        }
    }
}
