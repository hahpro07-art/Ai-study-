package com.example.domain.intelligence

import com.example.data.local.decodeStringListJson

import com.example.data.ai.DocumentIntelligenceModelConfig
import com.example.data.local.DocumentBlockEntity
import com.example.data.local.DocumentCoverageEntity
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.data.local.SemanticChunkEntity
import com.example.domain.ai.TokenEstimator
import com.example.domain.pdf.NativePdfTextExtractor
import com.example.domain.rag.RagRetriever
import org.json.JSONArray

object DocumentBlockType {
    const val HEADING = "HEADING"
    const val PARAGRAPH = "PARAGRAPH"
    const val DEFINITION = "DEFINITION"
    const val EQUATION = "EQUATION"
    const val TABLE = "TABLE"
    const val FIGURE = "FIGURE"
    const val CAPTION = "CAPTION"
    const val FOOTNOTE = "FOOTNOTE"
    const val LIST = "LIST"
    const val OCR_PENDING = "OCR_PENDING"
    const val EXTRACTION_FAILED = "EXTRACTION_FAILED"
}

object BlockExtractionStatus {
    const val COMPLETED = "COMPLETED"
    const val NEEDS_OCR = "NEEDS_OCR"
    const val FAILED = "FAILED"
}

data class DocumentExtractionStructure(
    val blocks: List<DocumentBlockEntity>,
    val chunks: List<SemanticChunkEntity>,
    val totalBatches: Int,
    val initialCoverage: DocumentCoverageEntity
)

/**
 * Intelligent Document Extraction & Semantic Chunking engine.
 *
 * Converts raw page extractions into stable, typed, page-anchored [DocumentBlockEntity] items
 * (preserving headings, definitions, tables, equations, figures, captions, lists, multi-column
 * reading order, and explicit OCR-pending / failed markers) and groups them into cohesive
 * [SemanticChunkEntity] units that NEVER split definitions from explanations, tables from captions,
 * formulas from variables, or scientific process steps from their context.
 */
object DocumentStructureExtractor {

    private val numberedHeadingRegex = Regex(
        """^(?:(?:Chapter|Unit|Section|Part|Lecture|Module)\s+\d+[\w.:-]*|(?:الفصل|الوحدة|الدرس|المبحث|المحور|المحاضرة)\s+\S+|\d+(?:\.\d+){0,3}\s+\p{L}.+)$""",
        RegexOption.IGNORE_CASE
    )
    private val definitionRegex = Regex(
        """(?:^definition\s*:|is defined as|refers to|defined as|means that|known as|consists of|يُعرّف|يعرف|تعريف|هي عملية|هو عملية|المقصود بـ)""",
        RegexOption.IGNORE_CASE
    )
    private val figureCaptionRegex = Regex(
        """^(?:Fig(?:ure)?\.?\s*\d+|Diagram\s*\d+|Chart\s*\d+|Scheme\s*\d+|الشكل\s*\d+|رسم\s*\d+|مخطط\s*\d+)""",
        RegexOption.IGNORE_CASE
    )
    private val tableHeaderRegex = Regex(
        """^(?:Table\s*\d+|الجدول\s*\d+|جدول\s*\d+)""",
        RegexOption.IGNORE_CASE
    )
    private val equationSignalRegex = Regex(
        """(?:\$\$|\\frac|\\sum|\\int|[A-Za-z0-9\)\]α-ωΑ-Ω]\s*(?:=|⇌|⇄|→|->|<=|>=|≤|≥|≠|≈|∝|Δ|±)\s*[A-Za-z0-9\(\[α-ωΑ-Ω]|(?:ΔG|ΔH|ΔS|Km|Vmax|pH|pKa|ATP|NADH|E°|λ|μ)\s*[=+\-→])"""
    )
    private val footnoteRegex = Regex(
        """^(?:[*†‡§]\s+\S|\[\d{1,2}\]\s+\S|(?:Note|Footnote|Source|ملاحظة|المصدر|هامش)\s*:\s*\S)""",
        RegexOption.IGNORE_CASE
    )
    private val listLineRegex = Regex("""^(?:[-•*▪◦‣]|\d+[.)]|[a-zA-Z][.)]|[أ-ي][.)])\s+""")
    private val multiColumnGapRegex = Regex("""\S {4,}\S""")

    fun formatBlockId(documentId: String, pageNumber: Int, blockIndex: Int): String {
        val safeDoc = documentId.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(32)
        val pStr = pageNumber.coerceAtLeast(1).toString().padStart(3, '0')
        val bStr = blockIndex.coerceAtLeast(1).toString().padStart(3, '0')
        return "${safeDoc}_block_${pStr}_${bStr}"
    }

    /** Compact prompt-side block reference (e.g. "p7_4") that maps 1:1 back to the full Room blockId. */
    fun formatCompactBlockId(pageNumber: Int, readingOrder: Int): String =
        "p${pageNumber.coerceAtLeast(1)}_${readingOrder.coerceAtLeast(1)}"

    fun shortTypeCode(blockType: String): String = when (blockType) {
        DocumentBlockType.HEADING -> "H"
        DocumentBlockType.DEFINITION -> "DEF"
        DocumentBlockType.EQUATION -> "EQ"
        DocumentBlockType.TABLE -> "TBL"
        DocumentBlockType.FIGURE -> "FIG"
        DocumentBlockType.CAPTION -> "CAP"
        DocumentBlockType.FOOTNOTE -> "FN"
        DocumentBlockType.LIST -> "LST"
        DocumentBlockType.OCR_PENDING -> "OCR"
        DocumentBlockType.EXTRACTION_FAILED -> "ERR"
        else -> "P"
    }

    /**
     * Resolves either a compact block reference (`p7_4`) or a full Room `blockId`
     * losslessly back to the exact canonical [DocumentBlockEntity.blockId].
     */
    fun resolveBlockIdReference(
        rawRef: String,
        compactToFullMap: Map<String, String>,
        validFullIds: Set<String>
    ): String? {
        val cleaned = rawRef.trim().removePrefix("B:").removePrefix("BLOCK:").trim()
        if (cleaned.isEmpty()) return null
        if (cleaned in validFullIds) return cleaned
        compactToFullMap[cleaned]?.let { return it }
        compactToFullMap[cleaned.lowercase()]?.let { return it }
        return null
    }

    fun formatChunkId(documentId: String, chunkOrder: Int): String {
        val safeDoc = documentId.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(32)
        val cStr = (chunkOrder + 1).toString().padStart(4, '0')
        return "${safeDoc}_chunk_${cStr}"
    }

    /**
     * Builds the full structured block & semantic chunk index for a single document.
     * Never silently discards unreadable, sparse, or scanned pages — marks them explicitly
     * with [DocumentBlockType.OCR_PENDING] or [DocumentBlockType.EXTRACTION_FAILED].
     */
    fun extractStructureForDocument(
        pdfFile: PdfFileEntity,
        pages: List<PdfPageEntity>,
        maxChunkChars: Int = 2_400,
        batchMaxChars: Int = DocumentIntelligenceModelConfig.BATCH_MAX_CHARS,
        batchMaxChunks: Int = DocumentIntelligenceModelConfig.BATCH_MAX_CHUNKS
    ): DocumentExtractionStructure {
        val sortedPages = pages
            .filter { it.pdfFileId == pdfFile.id }
            .sortedBy { it.pageNumber }
        val pagesByNum = sortedPages.associateBy { it.pageNumber }
        val totalExpectedPages = maxOf(pdfFile.pageCount, sortedPages.maxOfOrNull { it.pageNumber } ?: 0)

        val blocks = mutableListOf<DocumentBlockEntity>()
        var sectionCounter = 1
        var currentSectionId = "section_001"
        var currentSectionTitle = pdfFile.displayName.removeSuffix(".pdf")
        val sectionTitleById = linkedMapOf(currentSectionId to currentSectionTitle)

        for (pageNum in 1..totalExpectedPages) {
            val page = pagesByNum[pageNum]
            var blockOrderOnPage = 0

            if (page == null) {
                blockOrderOnPage++
                blocks += DocumentBlockEntity(
                    blockId = formatBlockId(pdfFile.id, pageNum, blockOrderOnPage),
                    documentId = pdfFile.id,
                    subjectId = pdfFile.subjectId,
                    fileName = pdfFile.displayName,
                    pageNumber = pageNum,
                    readingOrder = blockOrderOnPage,
                    blockType = DocumentBlockType.EXTRACTION_FAILED,
                    sectionId = currentSectionId,
                    content = "[Page $pageNum missing from extracted page store — re-extraction required]",
                    extractionStatus = BlockExtractionStatus.FAILED
                )
                continue
            }

            val rawText = page.extractedText.replace('\r', '\n').trim()
            val isPlaceholder = rawText.startsWith("Image document:", ignoreCase = true)
            val isLowQuality = pageNeedsVisionOcr(page)

            if (isLowQuality) {
                blockOrderOnPage++
                blocks += DocumentBlockEntity(
                    blockId = formatBlockId(pdfFile.id, pageNum, blockOrderOnPage),
                    documentId = pdfFile.id,
                    subjectId = pdfFile.subjectId,
                    fileName = pdfFile.displayName,
                    pageNumber = pageNum,
                    readingOrder = blockOrderOnPage,
                    blockType = DocumentBlockType.OCR_PENDING,
                    sectionId = currentSectionId,
                    content = if (rawText.isNotBlank() && !isPlaceholder) {
                        "[Page $pageNum requires Vision OCR — partial low-confidence text]: ${rawText.take(220)}"
                    } else {
                        "[Page $pageNum is scanned, image-based, or contains complex diagrams/formulas requiring Vision OCR]"
                    },
                    extractionStatus = BlockExtractionStatus.NEEDS_OCR
                )
                continue
            }

            // Reorder multi-column lines if detected before segmenting into structural blocks
            val orderedText = normalizeReadingOrder(rawText)
            val segments = segmentPageIntoLogicalBlocks(orderedText)

            for (segment in segments) {
                val cleanSegment = segment.trim()
                if (cleanSegment.isEmpty()) continue
                val type = classifyBlockType(cleanSegment)
                if (type == DocumentBlockType.HEADING) {
                    sectionCounter++
                    currentSectionId = "section_${sectionCounter.toString().padStart(3, '0')}"
                    currentSectionTitle = cleanSegment.lines().first().trim().take(120)
                    sectionTitleById[currentSectionId] = currentSectionTitle
                }
                blockOrderOnPage++
                blocks += DocumentBlockEntity(
                    blockId = formatBlockId(pdfFile.id, pageNum, blockOrderOnPage),
                    documentId = pdfFile.id,
                    subjectId = pdfFile.subjectId,
                    fileName = pdfFile.displayName,
                    pageNumber = pageNum,
                    readingOrder = blockOrderOnPage,
                    blockType = type,
                    sectionId = currentSectionId,
                    content = cleanSegment,
                    extractionStatus = BlockExtractionStatus.COMPLETED
                )
            }

            // If the page contains a detected diagram/image without any explicit figure/caption text block,
            // record a figure marker so the figure is never silently ignored.
            if (page.hasDiagramOrImage && blocks.none {
                    it.pageNumber == pageNum &&
                        (it.blockType == DocumentBlockType.FIGURE || it.blockType == DocumentBlockType.CAPTION)
                }
            ) {
                blockOrderOnPage++
                blocks += DocumentBlockEntity(
                    blockId = formatBlockId(pdfFile.id, pageNum, blockOrderOnPage),
                    documentId = pdfFile.id,
                    subjectId = pdfFile.subjectId,
                    fileName = pdfFile.displayName,
                    pageNumber = pageNum,
                    readingOrder = blockOrderOnPage,
                    blockType = DocumentBlockType.FIGURE,
                    sectionId = currentSectionId,
                    content = if (page.ocrProcessed) {
                        "[Visual diagram/figure present on page $pageNum (OCR analyzed)]"
                    } else {
                        "[Visual diagram/figure detected on page $pageNum — inspect visually or run Vision OCR for diagram labels]"
                    },
                    extractionStatus = if (page.ocrProcessed) BlockExtractionStatus.COMPLETED else BlockExtractionStatus.NEEDS_OCR
                )
            }
        }

        val chunks = buildSemanticChunks(
            pdfFile = pdfFile,
            blocks = blocks,
            sectionTitleById = sectionTitleById,
            maxChunkChars = maxChunkChars,
            batchMaxChars = batchMaxChars,
            batchMaxChunks = batchMaxChunks
        )

        val totalBatches = if (chunks.isEmpty()) 0 else (chunks.maxOf { it.batchIndex } + 1)
        val initialCoverage = computeCoverage(
            pdfFile = pdfFile,
            pages = sortedPages,
            blocks = blocks,
            chunks = chunks,
            indexedBlockIds = emptySet()
        )

        return DocumentExtractionStructure(
            blocks = blocks,
            chunks = chunks,
            totalBatches = totalBatches,
            initialCoverage = initialCoverage
        )
    }

    /**
     * Handles simple two-column academic PDF layouts when lines have consistent wide whitespace
     * gaps splitting left and right columns, restoring natural top-to-bottom column reading order.
     */
    internal fun normalizeReadingOrder(rawText: String): String {
        val lines = rawText.lines()
        if (lines.size < 6) return rawText
        val twoColLines = lines.count { line ->
            val trimmed = line.trim()
            trimmed.length >= 42 && !trimmed.contains('|') && multiColumnGapRegex.containsMatchIn(trimmed)
        }
        // Only treat as two-column prose if >= 55% of lines show consistent column separation and it's not a table
        val pipeRows = lines.count { it.contains('|') }
        if (pipeRows >= 3 || twoColLines < (lines.size * 0.55f).toInt().coerceAtLeast(4)) {
            return rawText
        }
        val leftCol = mutableListOf<String>()
        val rightCol = mutableListOf<String>()
        for (line in lines) {
            val trimmed = line.trim()
            val match = multiColumnGapRegex.find(trimmed)
            if (match != null && match.range.first >= 12 && trimmed.length - match.range.last >= 12) {
                leftCol += trimmed.substring(0, match.range.first + 1).trim()
                rightCol += trimmed.substring(match.range.last).trim()
            } else if (trimmed.isNotEmpty()) {
                leftCol += trimmed
            }
        }
        return (leftCol + "" + rightCol).joinToString("\n").trim()
    }

    /**
     * Segments page text into cohesive logical blocks (headings, paragraphs, tables, lists,
     * equations, figure captions) instead of splitting blindly by characters.
     */
    internal fun segmentPageIntoLogicalBlocks(text: String): List<String> {
        val rawLines = text.lines()
        val blocks = mutableListOf<String>()
        val current = mutableListOf<String>()
        var currentKind = ""

        fun flush() {
            if (current.isNotEmpty()) {
                val joined = current.joinToString("\n").trim()
                if (joined.isNotEmpty()) blocks += joined
                current.clear()
                currentKind = ""
            }
        }

        for (rawLine in rawLines) {
            val line = rawLine.trim()
            if (line.isEmpty()) {
                flush()
                continue
            }

            val lineKind = when {
                isTableRow(line) -> "TABLE"
                tableHeaderRegex.containsMatchIn(line) -> "TABLE"
                figureCaptionRegex.containsMatchIn(line) -> "CAPTION"
                isHeadingLine(line) -> "HEADING"
                listLineRegex.containsMatchIn(line) -> "LIST"
                equationSignalRegex.containsMatchIn(line) && line.length <= 160 -> "EQUATION"
                else -> "PROSE"
            }

            when {
                lineKind == "HEADING" -> {
                    flush()
                    blocks += line
                }
                lineKind == "CAPTION" -> {
                    flush()
                    current += line
                    currentKind = "CAPTION"
                }
                lineKind == "TABLE" -> {
                    if (currentKind != "TABLE" && currentKind.isNotEmpty()) flush()
                    current += line
                    currentKind = "TABLE"
                }
                lineKind == "LIST" -> {
                    if (currentKind != "LIST" && currentKind != "PROSE" && currentKind.isNotEmpty()) flush()
                    if (currentKind == "PROSE" && current.sumOf { it.length } > 380) flush()
                    current += line
                    currentKind = "LIST"
                }
                lineKind == "EQUATION" -> {
                    if (currentKind == "TABLE") flush()
                    current += line
                    if (currentKind.isEmpty()) currentKind = "EQUATION"
                }
                else -> {
                    // Keep short table interpretation or caption continuation attached
                    if (currentKind == "TABLE" && current.size >= 2) {
                        flush()
                    }
                    current += line
                    if (currentKind.isEmpty()) currentKind = "PROSE"
                    if (current.sumOf { it.length } >= 900 && (line.endsWith('.') || line.endsWith('؟') || line.endsWith('!'))) {
                        flush()
                    }
                }
            }
        }
        flush()
        return blocks
    }

    internal fun classifyBlockType(blockText: String): String {
        val trimmed = blockText.trim()
        val lines = trimmed.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val firstLine = lines.firstOrNull().orEmpty()

        return when {
            lines.size == 1 && isHeadingLine(firstLine) -> DocumentBlockType.HEADING
            firstLine == "[table-structure-uncertain]" ||
                tableHeaderRegex.containsMatchIn(firstLine) ||
                lines.count { isTableRow(it) } >= 2 -> DocumentBlockType.TABLE
            figureCaptionRegex.containsMatchIn(firstLine) -> DocumentBlockType.CAPTION
            footnoteRegex.containsMatchIn(firstLine) && lines.size <= 3 -> DocumentBlockType.FOOTNOTE
            equationSignalRegex.containsMatchIn(trimmed) &&
                (lines.size <= 4 || trimmed.contains("$$") || trimmed.contains("->") || trimmed.count { it == '=' || it == '→' || it == '⇌' || it == '≈' || it == '≤' || it == '≥' } >= 1) ->
                DocumentBlockType.EQUATION
            definitionRegex.containsMatchIn(trimmed) -> DocumentBlockType.DEFINITION
            lines.count { listLineRegex.containsMatchIn(it) } >= 2 -> DocumentBlockType.LIST
            else -> DocumentBlockType.PARAGRAPH
        }
    }

    private fun isTableRow(line: String): Boolean {
        if (line.trim() == "[table-structure-uncertain]") return true
        val pipes = line.count { it == '|' }
        val tabs = line.count { it == '\t' }
        val multiSpaces = Regex(""" {3,}""").findAll(line).count()
        return pipes >= 2 || tabs >= 2 || (multiSpaces >= 2 && line.length >= 20)
    }

    private fun isHeadingLine(line: String): Boolean {
        val t = line.trim()
        if (t.length !in 3..110) return false
        if (t.startsWith("#")) return true
        if (numberedHeadingRegex.matches(t)) return true
        if (t.endsWith('.') || t.endsWith('،') || t.endsWith(',')) return false
        val words = t.split(Regex("\\s+"))
        if (words.size in 1..10 && t.endsWith(':')) return true
        val letters = t.filter { it.isLetter() }
        if (letters.length >= 4 && letters.all { it.isUpperCase() } && words.size <= 10) return true
        return false
    }

    /**
     * Semantic Chunking:
     * Groups contiguous blocks by section & conceptual affinity so definitions stay with their
     * explanations, tables stay with their captions/descriptions, equations stay with their
     * variables, and scientific steps stay together across page boundaries.
     * Assigns deterministic `batchIndex` values for manageable, resumable Gemini batch indexing.
     */
    internal fun buildSemanticChunks(
        pdfFile: PdfFileEntity,
        blocks: List<DocumentBlockEntity>,
        sectionTitleById: Map<String, String>,
        maxChunkChars: Int = 2_400,
        batchMaxChars: Int = DocumentIntelligenceModelConfig.BATCH_MAX_CHARS,
        batchMaxChunks: Int = DocumentIntelligenceModelConfig.BATCH_MAX_CHUNKS
    ): List<SemanticChunkEntity> {
        val processable = blocks.filter {
            it.extractionStatus == BlockExtractionStatus.COMPLETED && it.content.isNotBlank()
        }
        if (processable.isEmpty()) return emptyList()

        val rawChunks = mutableListOf<MutableList<DocumentBlockEntity>>()
        var currentGroup = mutableListOf<DocumentBlockEntity>()
        var currentChars = 0

        fun flushGroup() {
            if (currentGroup.isNotEmpty()) {
                rawChunks += currentGroup
                currentGroup = mutableListOf()
                currentChars = 0
            }
        }

        for (idx in processable.indices) {
            val block = processable[idx]
            val prev = currentGroup.lastOrNull()

            // Start a fresh semantic chunk on a new major Heading if current chunk already has meaningful body content
            val startsNewSection = block.blockType == DocumentBlockType.HEADING &&
                currentGroup.any { it.blockType != DocumentBlockType.HEADING } &&
                currentChars >= 350

            // Keep tightly coupled pairs together (heading -> body, definition -> explanation,
            // table/figure -> caption, equation -> variable explanation) unless hard limit is vastly exceeded
            val tightlyCoupledToPrevious = prev != null && (
                prev.blockType == DocumentBlockType.HEADING ||
                    (prev.blockType == DocumentBlockType.DEFINITION && block.blockType == DocumentBlockType.PARAGRAPH) ||
                    (prev.blockType == DocumentBlockType.TABLE && (block.blockType == DocumentBlockType.CAPTION || block.blockType == DocumentBlockType.PARAGRAPH)) ||
                    (prev.blockType == DocumentBlockType.EQUATION && block.blockType == DocumentBlockType.PARAGRAPH) ||
                    (prev.blockType == DocumentBlockType.FIGURE && block.blockType == DocumentBlockType.CAPTION) ||
                    (prev.blockType == DocumentBlockType.CAPTION && block.blockType == DocumentBlockType.FIGURE)
                )

            val softLimit = if (tightlyCoupledToPrevious) (maxChunkChars * 1.35f).toInt() else maxChunkChars

            if (startsNewSection || (currentGroup.isNotEmpty() && currentChars + block.content.length > softLimit)) {
                // Carry the active heading into the new split chunk for standalone context if splitting mid-section
                val activeHeading = if (!startsNewSection) {
                    currentGroup.firstOrNull { it.blockType == DocumentBlockType.HEADING }
                } else null
                flushGroup()
                if (activeHeading != null && block.blockType != DocumentBlockType.HEADING) {
                    currentGroup += activeHeading
                    currentChars += activeHeading.content.length
                }
            }

            currentGroup += block
            currentChars += block.content.length + 2
        }
        flushGroup()

        // Assign semantic batches bounded by token budget, batchMaxChars, and batchMaxChunks
        val batchTokenTarget = DocumentIntelligenceModelConfig.BATCH_TARGET_INPUT_TOKENS
        var batchIdx = 0
        var batchChars = 0
        var batchTokens = 0
        var batchChunkCount = 0
        val batchPages = mutableSetOf<Int>()
        val maxPagesPerBatch = 32

        return rawChunks.mapIndexed { order, group ->
            val distinctBlocks = group.distinctBy { it.blockId }
            val sectionId = distinctBlocks.lastOrNull { it.blockType == DocumentBlockType.HEADING }?.sectionId
                ?: distinctBlocks.first().sectionId
            val sectionTitle = distinctBlocks.firstOrNull { it.blockType == DocumentBlockType.HEADING }?.content?.lines()?.firstOrNull()?.trim()
                ?: sectionTitleById[sectionId]
                ?: pdfFile.displayName.removeSuffix(".pdf")
            val pageNums = distinctBlocks.map { it.pageNumber }.distinct().sorted()
            val blockIdsJson = JSONArray().apply { distinctBlocks.forEach { put(it.blockId) } }.toString()

            // Compact lossless block headers: cuts structural token overhead by ~70% while mapping 1:1 to full blockId
            val formattedContent = distinctBlocks.joinToString("\n\n") { b ->
                val compactId = formatCompactBlockId(b.pageNumber, b.readingOrder)
                "[B:$compactId|P${b.pageNumber}|${shortTypeCode(b.blockType)}]\n${b.content}"
            }
            val chunkTokens = TokenEstimator.estimateTextTokens(formattedContent)

            val projectedPagesCount = (batchPages + pageNums).size
            val exceedsBudget = batchChars + formattedContent.length > batchMaxChars ||
                batchTokens + chunkTokens > batchTokenTarget ||
                batchChunkCount >= batchMaxChunks ||
                projectedPagesCount > maxPagesPerBatch
            if (batchChunkCount > 0 && exceedsBudget) {
                batchIdx++
                batchChars = 0
                batchTokens = 0
                batchChunkCount = 0
                batchPages.clear()
            }
            val assignedBatch = batchIdx
            batchChars += formattedContent.length
            batchTokens += chunkTokens
            batchChunkCount++
            batchPages.addAll(pageNums)

            SemanticChunkEntity(
                chunkId = formatChunkId(pdfFile.id, order),
                documentId = pdfFile.id,
                subjectId = pdfFile.subjectId,
                fileName = pdfFile.displayName,
                chunkOrder = order,
                sectionId = sectionId,
                sectionTitle = sectionTitle.take(160),
                pageNumbersCsv = pageNums.joinToString(","),
                blockIdsJson = blockIdsJson,
                content = formattedContent,
                normalizedText = RagRetriever.normalizeForSearch(distinctBlocks.joinToString(" ") { it.content }),
                hasTable = distinctBlocks.any { it.blockType == DocumentBlockType.TABLE },
                hasEquation = distinctBlocks.any { it.blockType == DocumentBlockType.EQUATION },
                hasFigure = distinctBlocks.any {
                    it.blockType == DocumentBlockType.FIGURE || it.blockType == DocumentBlockType.CAPTION
                },
                batchIndex = assignedBatch,
                isAnalyzed = false
            )
        }
    }

    /**
     * Computes a truthful, verifiable Document Coverage record.
     * A document is marked `isTrulyComplete = true` ONLY when all pages have been extracted,
     * zero blocks remain unprocessed or OCR-pending, and zero extraction failures remain.
     */
    fun computeCoverage(
        pdfFile: PdfFileEntity,
        pages: List<PdfPageEntity>,
        blocks: List<DocumentBlockEntity>,
        chunks: List<SemanticChunkEntity>,
        indexedBlockIds: Set<String>
    ): DocumentCoverageEntity {
        val docPages = pages.filter { it.pdfFileId == pdfFile.id }
        val totalPages = maxOf(pdfFile.pageCount, docPages.size)
        val ocrCompletedPages = docPages.count { it.ocrProcessed }

        val ocrPendingBlocks = blocks.filter { it.extractionStatus == BlockExtractionStatus.NEEDS_OCR }
        val failedBlocksList = blocks.filter { it.extractionStatus == BlockExtractionStatus.FAILED }
        val processableBlocks = blocks.filter { it.extractionStatus == BlockExtractionStatus.COMPLETED }

        val ocrPendingPages = ocrPendingBlocks.map { it.pageNumber }.distinct().sorted()
        val failedPages = failedBlocksList.map { it.pageNumber }.distinct().sorted()
        val extractedPages = (1..totalPages).count { p ->
            p !in ocrPendingPages && p !in failedPages && docPages.any { it.pageNumber == p }
        }

        val analyzedBlockIds = chunks
            .filter { it.isAnalyzed }
            .flatMap { parseJsonStringList(it.blockIdsJson) }
            .toSet()

        val allIndexedIds = indexedBlockIds + blocks.filter { it.isIndexed }.map { it.blockId }.toSet()
        val analyzedCount = processableBlocks.count { it.blockId in analyzedBlockIds || it.blockId in allIndexedIds }
        val indexedCount = processableBlocks.count { it.blockId in allIndexedIds }
        val unprocessedCount = (blocks.size - indexedCount - failedBlocksList.size).coerceAtLeast(0)

        val tablesProcessed = processableBlocks.count {
            it.blockType == DocumentBlockType.TABLE && (it.blockId in allIndexedIds || it.blockId in analyzedBlockIds)
        }
        val figuresProcessed = processableBlocks.count {
            (it.blockType == DocumentBlockType.FIGURE || it.blockType == DocumentBlockType.CAPTION) &&
                (it.blockId in allIndexedIds || it.blockId in analyzedBlockIds)
        }
        val equationsProcessed = processableBlocks.count {
            it.blockType == DocumentBlockType.EQUATION && (it.blockId in allIndexedIds || it.blockId in analyzedBlockIds)
        }

        val reasons = mutableListOf<String>()
        if (ocrPendingPages.isNotEmpty()) {
            reasons += "Pages requiring Vision OCR (${ocrPendingPages.size}): ${ocrPendingPages.take(15).joinToString(", ")}"
        }
        if (failedPages.isNotEmpty()) {
            reasons += "Failed extraction pages (${failedPages.size}): ${failedPages.take(15).joinToString(", ")}"
        }
        val unindexedProcessable = processableBlocks.count { it.blockId !in allIndexedIds }
        if (unindexedProcessable > 0) {
            reasons += "$unindexedProcessable extracted blocks not yet indexed into the Knowledge Map"
        }

        val isTrulyComplete = totalPages > 0 &&
            blocks.isNotEmpty() &&
            ocrPendingPages.isEmpty() &&
            failedPages.isEmpty() &&
            unindexedProcessable == 0

        return DocumentCoverageEntity(
            coverageId = "cov_${pdfFile.id}",
            subjectId = pdfFile.subjectId,
            documentId = pdfFile.id,
            documentName = pdfFile.displayName,
            totalPages = totalPages,
            extractedPages = extractedPages,
            ocrPendingPages = ocrPendingPages.size,
            ocrCompletedPages = ocrCompletedPages,
            failedPages = failedPages.size,
            totalBlocks = blocks.size,
            analyzedBlocks = analyzedCount,
            indexedBlocks = indexedCount,
            unprocessedBlocks = unprocessedCount,
            failedBlocks = failedBlocksList.size,
            tablesProcessed = tablesProcessed,
            figuresProcessed = figuresProcessed,
            equationsProcessed = equationsProcessed,
            isTrulyComplete = isTrulyComplete,
            incompleteReasonsJson = encodeStringList(reasons),
            updatedAtMillis = System.currentTimeMillis()
        )
    }

    fun parseJsonStringList(rawJson: String): List<String> =
        decodeStringListJson(rawJson)

    fun parseJsonIntList(rawJson: String): List<Int> {
        if (rawJson.isBlank() || rawJson == "[]") return emptyList()
        val parsedViaOrgJson = runCatching {
            val arr = JSONArray(rawJson)
            buildList {
                for (i in 0 until arr.length()) {
                    val v = arr.optInt(i, -1)
                    if (v > 0) add(v)
                }
            }
        }.getOrNull()
        if (parsedViaOrgJson != null) return parsedViaOrgJson.distinct().sorted()
        return Regex("\\d+").findAll(rawJson)
            .mapNotNull { it.value.toIntOrNull() }
            .filter { it > 0 }
            .distinct()
            .sorted()
            .toList()
    }

    fun encodeStringList(items: List<String>, maxItems: Int = 200): String {
        val cleaned = items.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(maxItems)
        return cleaned.joinToString(prefix = "[", postfix = "]") { item ->
            buildString(item.length + 2) {
                append('"')
                for (ch in item) {
                    when (ch) {
                        '\\' -> append("\\\\")
                        '"' -> append("\\\"")
                        '\n' -> append("\\n")
                        '\r' -> append("\\r")
                        '\t' -> append("\\t")
                        else -> append(ch)
                    }
                }
                append('"')
            }
        }
    }

    fun encodeIntList(items: List<Int>): String =
        items.filter { it > 0 }.distinct().sorted().joinToString(prefix = "[", postfix = "]")

    /**
     * Accepts clean concise academic slide pages (e.g., title/bullet/diagram slides with 20–44
     * alphanumeric chars and real multi-letter words) without misclassifying them as garbled CID noise,
     * while still rejecting blank, placeholder, or symbol-garbled pages as OCR_PENDING.
     */
    internal fun isCleanConciseSlideText(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("Image document:", ignoreCase = true)) return false
        val meaningfulChars = trimmed.count { it.isLetterOrDigit() }
        if (meaningfulChars < 20) return false
        val tokens = trimmed.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (tokens.size < 3) return false
        val multiLetterWords = tokens.count { tok -> tok.count { it.isLetter() } >= 2 }
        if (multiLetterWords < 3) return false
        val letterCount = trimmed.count { it.isLetter() }
        val nonSpaceLen = trimmed.count { !it.isWhitespace() }.coerceAtLeast(1)
        val letterRatio = letterCount.toFloat() / nonSpaceLen.toFloat()
        val singleCharNoise = tokens.count { tok -> tok.length == 1 && !tok[0].isDigit() }
        val noiseRatio = singleCharNoise.toFloat() / tokens.size.toFloat()
        return letterRatio >= 0.45f && noiseRatio <= 0.35f
    }

    /**
     * Single source of truth for whether a stored [PdfPageEntity] requires Vision OCR.
     * Shared identically by [extractStructureForDocument] and [com.example.domain.pdf.PdfIngestionEngine]
     * so coverage counts and OCR waves never diverge.
     */
    /** A navigable, source-only outline. No invented summary or AI completion markers. */
    internal fun localPageIndex(
        mapId: String,
        blocks: List<DocumentBlockEntity>,
        firstOrder: Int
    ): List<com.example.data.local.KnowledgeTopicEntity> {
        return blocks.asSequence()
            .filter { it.extractionStatus == BlockExtractionStatus.COMPLETED &&
                it.blockType !in setOf(DocumentBlockType.OCR_PENDING, DocumentBlockType.EXTRACTION_FAILED) &&
                it.content.any(Char::isLetter) }
            .groupBy { it.pageNumber }.toSortedMap().values.mapIndexed { index, items ->
                val page = items.sortedBy { it.readingOrder }
                val source = page.firstOrNull { it.blockType == DocumentBlockType.HEADING } ?: page.first()
                val title = source.content.trim().lineSequence().first().take(100).trim()
                com.example.data.local.KnowledgeTopicEntity(
                    topicId = "local-index:$mapId:${source.pageNumber}",
                    mapId = mapId, documentId = source.documentId, subjectId = source.subjectId,
                    orderIndex = firstOrder + index, title = title,
                    normalizedTitle = RagRetriever.normalizeForSearch(title).ifBlank { title.lowercase() },
                    summary = page.joinToString("\n") { it.content.trim() }.take(1200),
                    pageNumbersJson = encodeIntList(listOf(source.pageNumber)),
                    blockIdsJson = encodeStringList(page.map { it.blockId })
                )
            }
    }

    fun pageNeedsVisionOcr(page: PdfPageEntity): Boolean {
        val rawText = page.extractedText.replace('\r', '\n').trim()
        val isPlaceholder = rawText.startsWith("Image document:", ignoreCase = true)
        return rawText.isBlank() || isPlaceholder ||
            (!page.ocrProcessed && !isCleanConciseSlideText(rawText) && NativePdfTextExtractor.isLowQualityOrGarbledText(rawText))
    }
}
