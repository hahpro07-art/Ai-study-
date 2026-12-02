package com.example.domain.ai

import com.example.data.ai.KnowledgeBaseData
import com.example.data.local.PdfChunkEntity
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.data.local.SubjectMemoryEntity
import com.example.data.remote.TutorChatMessage
import com.example.domain.rag.RagRetriever
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Cryptographic SHA-256 hashing utilities for files, pages, and unified subject material scopes.
 * Used for deterministic cache keys and incremental PDF page diffing.
 */
object ContentHashUtil {

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { b -> "%02x".format(b) }
    }

    fun sha256Hex(text: String): String = sha256Hex(text.toByteArray(Charsets.UTF_8))

    fun sha256File(file: File): String {
        if (!file.exists() || !file.isFile) return ""
        val md = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(8192)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                md.update(buffer, 0, read)
            }
        }
        return md.digest().joinToString("") { b -> "%02x".format(b) }
    }

    fun computePageHash(
        pageNumber: Int,
        extractedText: String,
        headings: String,
        hasDiagramOrImage: Boolean,
        extraVisualFingerprint: String = ""
    ): String {
        val normalizedBody = extractedText.replace(Regex("\\s+"), " ").trim()
        val normalizedHeadings = headings.replace(Regex("\\s+"), " ").trim()
        val payload = buildString {
            append("p=").append(pageNumber)
            append("|d=").append(if (hasDiagramOrImage) 1 else 0)
            append("|h=").append(normalizedHeadings)
            append("|t=").append(normalizedBody)
            if (extraVisualFingerprint.isNotBlank()) {
                append("|v=").append(extraVisualFingerprint.trim())
            }
        }
        return sha256Hex(payload)
    }

    fun computeMaterialHash(
        files: List<PdfFileEntity>,
        pages: List<PdfPageEntity>,
        scopeFileId: String? = null
    ): String {
        val scopedFiles = files
            .filter { scopeFileId == null || it.id == scopeFileId }
            .sortedBy { it.id }
        val scopedFileIds = scopedFiles.map { it.id }.toSet()
        val scopedPages = pages
            .filter { scopeFileId == null || it.pdfFileId in scopedFileIds }
            .sortedWith(compareBy({ it.pdfFileId }, { it.pageNumber }))

        if (scopedFiles.isEmpty() && scopedPages.isEmpty()) return ""

        val sb = StringBuilder()
        scopedFiles.forEach { f ->
            val fileStamp = f.contentHash.ifBlank { "${f.displayName}:${f.fileSizeBytes}:${f.pageCount}" }
            sb.append("F|").append(f.id).append('|').append(fileStamp).append('|').append(f.ocrApplied).append('\n')
        }
        scopedPages.forEach { p ->
            val pageStamp = p.pageHash.ifBlank {
                computePageHash(p.pageNumber, p.extractedText, p.headings, p.hasDiagramOrImage)
            }
            sb.append("P|").append(p.pdfFileId).append('#').append(p.pageNumber)
                .append('|').append(pageStamp)
                .append('|').append(p.ocrProcessed)
                .append('\n')
        }
        return sha256Hex(sb.toString())
    }

    fun buildAnalysisCacheKey(
        subjectId: String,
        operationType: String,
        scopeFileId: String?,
        materialHash: String,
        focusKey: String = "",
        languageCode: String,
        userId: String = "local",
        modelId: String = "",
        promptVersion: String = "v1",
        contextHash: String = ""
    ): String {
        val cleanScope = scopeFileId?.takeIf { it.isNotBlank() } ?: "ALL"
        val cleanFocus = focusKey.trim().lowercase().replace(Regex("\\s+"), "_")
        val cleanUser = userId.ifBlank { "local" }
        val cleanModel = modelId.trim().lowercase()
        val cleanVersion = promptVersion.ifBlank { "v1" }
        val cleanContext = contextHash.trim()
        val extraSuffix = if (cleanUser == "local" && cleanModel.isEmpty() && cleanVersion == "v1" && cleanContext.isEmpty()) {
            ""
        } else {
            "|$cleanUser|$cleanModel|$cleanVersion|$cleanContext"
        }
        return sha256Hex("$subjectId|$operationType|$cleanScope|$materialHash|$cleanFocus|$languageCode$extraSuffix")
    }
}

/**
 * Filters blank/near-empty and duplicate slide/boilerplate pages while preserving real page numbers,
 * and decides strictly whether raw multimodal attachments are actually required.
 */
object SmartPdfPageFilter {

    data class PageFilterResult(
        val keptPages: List<PdfPageEntity>,
        val skippedBlankCount: Int,
        val skippedDuplicateCount: Int
    )

    fun filterBlankAndDuplicatePages(pages: List<PdfPageEntity>): PageFilterResult {
        val sorted = pages.sortedWith(compareBy({ it.pdfFileId }, { it.pageNumber }))
        val kept = mutableListOf<PdfPageEntity>()
        val seenNormalizedFingerprints = hashSetOf<String>()
        var skippedBlank = 0
        var skippedDup = 0

        for (page in sorted) {
            val trimmed = page.extractedText.replace(Regex("\\s+"), " ").trim()
            val hasUsefulText = trimmed.length >= 16
            if (!hasUsefulText && !page.hasDiagramOrImage) {
                skippedBlank++
                continue
            }
            if (hasUsefulText) {
                val fingerprint = "${page.pdfFileId}:${RagRetriever.normalizeForSearch(trimmed)}"
                if (!seenNormalizedFingerprints.add(fingerprint)) {
                    skippedDup++
                    continue
                }
            }
            kept.add(page)
        }

        return PageFilterResult(
            keptPages = kept,
            skippedBlankCount = skippedBlank,
            skippedDuplicateCount = skippedDup
        )
    }

    /**
     * Removes running header/footer lines repeated across >= 60% of pages (>= 4 pages)
     * so repeated course titles / page footers don't burn input tokens on every chunk.
     */
    fun stripRepeatedHeaderFooterLines(pages: List<PdfPageEntity>): Map<Int, String> {
        if (pages.isEmpty()) return emptyMap()
        if (pages.size < 4) {
            return pages.associate { it.pageNumber to it.extractedText }
        }
        val lineDocFreq = hashMapOf<String, Int>()
        val pageLinesMap = pages.associate { page ->
            val lines = page.extractedText.lines().map { it.trim() }
            val distinctNorm = lines
                .filter { it.length in 6..110 && !it.contains("=") }
                .map { RagRetriever.normalizeForSearch(it) }
                .filter { it.isNotBlank() }
                .toSet()
            distinctNorm.forEach { norm ->
                lineDocFreq[norm] = (lineDocFreq[norm] ?: 0) + 1
            }
            page.pageNumber to lines
        }

        val threshold = (pages.size * 0.6).toInt().coerceAtLeast(3)
        val boilerplate = lineDocFreq.filterValues { it >= threshold }.keys

        return pageLinesMap.mapValues { (_, lines) ->
            if (boilerplate.isEmpty()) {
                lines.joinToString("\n").trim()
            } else {
                lines.filterNot { line ->
                    val norm = RagRetriever.normalizeForSearch(line)
                    norm in boilerplate
                }.joinToString("\n").trim()
            }
        }
    }

    /**
     * Multimodal PDF bytes / page snapshots consume thousands of tokens per request.
     * Returns true ONLY when text extraction is missing or severely incomplete (e.g., scanned PDFs).
     */
    fun shouldAttachMultimodalFallback(
        files: List<PdfFileEntity>,
        pages: List<PdfPageEntity>,
        chunks: List<PdfChunkEntity>,
        scopeFileId: String? = null
    ): Boolean {
        val scopedFiles = files.filter { scopeFileId == null || it.id == scopeFileId }
        if (scopedFiles.isEmpty()) return false
        val scopedFileIds = scopedFiles.map { it.id }.toSet()
        val scopedPages = pages.filter { it.pdfFileId in scopedFileIds }
        val scopedChunks = chunks.filter { it.pdfFileId in scopedFileIds }

        // Direct single images uploaded as study materials always benefit from vision
        if (scopedFiles.all { it.docFormat.equals("IMAGE", ignoreCase = true) } &&
            scopedPages.all { it.extractedText.trim().length < 40 }
        ) {
            return true
        }

        if (scopedChunks.isEmpty()) return true
        if (scopedPages.isEmpty()) return true

        val pagesWithReadableText = scopedPages.count { it.extractedText.trim().length >= 35 }
        val coverage = pagesWithReadableText.toFloat() / scopedPages.size.coerceAtLeast(1).toFloat()
        if (coverage >= 0.65f) return false

        val totalExtractedChars = scopedPages.sumOf { it.extractedText.trim().length }
        if (scopedChunks.size >= 4 && totalExtractedChars >= 2_500 && coverage >= 0.45f) {
            return false
        }
        return true
    }
}

/**
 * Diffs newly extracted pages against cached [PdfPageEntity] rows to avoid re-running OCR
 * and re-chunking pages whose content did not change.
 */
object IncrementalPageDiffer {

    data class PageDiffResult(
        val unchangedPages: List<PdfPageEntity>,
        val changedOrNewPageNumbers: Set<Int>,
        val removedPageNumbers: Set<Int>
    )

    fun diffPages(
        existingPages: List<PdfPageEntity>,
        newPageHashes: Map<Int, String>
    ): PageDiffResult {
        val existingByNum = existingPages.associateBy { it.pageNumber }
        val unchanged = mutableListOf<PdfPageEntity>()
        val changedOrNew = linkedSetOf<Int>()

        for ((pageNum, newHash) in newPageHashes) {
            val old = existingByNum[pageNum]
            val matches = old != null &&
                old.pageHash.isNotBlank() &&
                old.pageHash == newHash &&
                (old.extractedText.isNotBlank() || old.ocrProcessed || !old.hasDiagramOrImage)
            if (matches) {
                unchanged.add(old)
            } else {
                changedOrNew.add(pageNum)
            }
        }

        val removed = existingByNum.keys
            .filter { it !in newPageHashes.keys }
            .toSet()

        return PageDiffResult(
            unchangedPages = unchanged.sortedBy { it.pageNumber },
            changedOrNewPageNumbers = changedOrNew,
            removedPageNumbers = removed
        )
    }
}

/**
 * Calibrated context budgets per task so simple/targeted operations do not send oversized payloads.
 */
enum class TaskBudgetProfile(
    val maxSourceChars: Int,
    val topKChunks: Int,
    val maxHistoryMessages: Int
) {
    KNOWLEDGE_BASE(maxSourceChars = 11_000, topKChunks = 16, maxHistoryMessages = 0),
    SUMMARY(maxSourceChars = 7_500, topKChunks = 12, maxHistoryMessages = 0),
    SIMPLIFIED(maxSourceChars = 7_500, topKChunks = 10, maxHistoryMessages = 0),
    EXPLAIN(maxSourceChars = 9_500, topKChunks = 14, maxHistoryMessages = 0),
    DETAILED(maxSourceChars = 11_500, topKChunks = 16, maxHistoryMessages = 0),
    QA(maxSourceChars = 8_000, topKChunks = 12, maxHistoryMessages = 0),
    COMPARISON(maxSourceChars = 8_500, topKChunks = 12, maxHistoryMessages = 0),
    QUIZ(maxSourceChars = 8_000, topKChunks = 12, maxHistoryMessages = 0),
    FLASHCARDS(maxSourceChars = 7_500, topKChunks = 12, maxHistoryMessages = 0),
    EXPLAIN_3D(maxSourceChars = 7_000, topKChunks = 10, maxHistoryMessages = 0),
    WHITEBOARD(maxSourceChars = 7_000, topKChunks = 10, maxHistoryMessages = 4),
    CHAT_QA(maxSourceChars = 4_200, topKChunks = 5, maxHistoryMessages = 3),
    SYLLABUS(maxSourceChars = 10_000, topKChunks = 16, maxHistoryMessages = 0),
    TIMED_EXAM(maxSourceChars = 8_500, topKChunks = 12, maxHistoryMessages = 0)
}

/**
 * Structured, compact per-subject long-term study memory persisted in Room.
 */
data class SubjectMemoryData(
    val subjectId: String,
    val materialHash: String = "",
    val extractedDigest: String = "",
    val summaryDigest: String = "",
    val keyConcepts: List<String> = emptyList(),
    val terminologyGlossary: List<String> = emptyList(),
    val explanationsDigest: String = "",
    val quizzesDigest: String = "",
    val weakTopics: List<String> = emptyList(),
    val updatedAtMillis: Long = System.currentTimeMillis()
) {
    fun toEntity(): SubjectMemoryEntity = SubjectMemoryEntity(
        subjectId = subjectId,
        materialHash = materialHash,
        extractedDigest = extractedDigest,
        summaryDigest = summaryDigest,
        keyConceptsJson = JSONArray(keyConcepts.take(40)).toString(),
        terminologyGlossaryJson = JSONArray(terminologyGlossary.take(50)).toString(),
        explanationsDigest = explanationsDigest,
        quizzesDigest = quizzesDigest,
        weakTopicsJson = JSONArray(weakTopics.take(25)).toString(),
        updatedAtMillis = updatedAtMillis
    )

    companion object {
        fun fromEntity(entity: SubjectMemoryEntity?): SubjectMemoryData? {
            if (entity == null) return null
            return SubjectMemoryData(
                subjectId = entity.subjectId,
                materialHash = entity.materialHash,
                extractedDigest = entity.extractedDigest,
                summaryDigest = entity.summaryDigest,
                keyConcepts = parseStringArray(entity.keyConceptsJson),
                terminologyGlossary = parseStringArray(entity.terminologyGlossaryJson),
                explanationsDigest = entity.explanationsDigest,
                quizzesDigest = entity.quizzesDigest,
                weakTopics = parseStringArray(entity.weakTopicsJson),
                updatedAtMillis = entity.updatedAtMillis
            )
        }

        private fun parseStringArray(raw: String): List<String> {
            if (raw.isBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        val s = arr.optString(i).trim()
                        if (s.isNotBlank()) add(s)
                    }
                }
            }.getOrDefault(emptyList())
        }
    }
}

data class QuestionContextBundle(
    val targetedMemoryBlock: String,
    val trimmedRecentHistory: List<TutorChatMessage>,
    val earlierConversationSummary: String
)

object SubjectMemoryEngine {

    fun mergeFromKnowledgeBase(
        existing: SubjectMemoryData?,
        subjectId: String,
        materialHash: String,
        kb: KnowledgeBaseData,
        pages: List<PdfPageEntity>
    ): SubjectMemoryData {
        val digest = buildPageDigest(pages)
        val concepts = kb.concepts.map { "${it.term}: ${it.definition.take(110)} (${it.fileName} p.${it.pageNumber})" }
            .ifEmpty { existing?.keyConcepts.orEmpty() }
        val glossary = kb.glossary.map {
            val ar = it.termArabic.trim()
            val en = it.termEnglish.trim()
            val meaning = it.meaning.take(90)
            "$ar / $en: $meaning"
        }.ifEmpty { existing?.terminologyGlossary.orEmpty() }
        return (existing ?: SubjectMemoryData(subjectId = subjectId)).copy(
            subjectId = subjectId,
            materialHash = materialHash.ifBlank { existing?.materialHash.orEmpty() },
            extractedDigest = digest.ifBlank { existing?.extractedDigest.orEmpty() },
            summaryDigest = kb.overview.take(650).ifBlank { existing?.summaryDigest.orEmpty() },
            keyConcepts = concepts,
            terminologyGlossary = glossary,
            updatedAtMillis = System.currentTimeMillis()
        )
    }

    fun mergeFromModeResult(
        existing: SubjectMemoryData?,
        subjectId: String,
        materialHash: String,
        modeKey: String,
        resultContent: String,
        pages: List<PdfPageEntity> = emptyList(),
        weakTopics: List<String> = emptyList()
    ): SubjectMemoryData {
        val base = existing ?: SubjectMemoryData(subjectId = subjectId)
        val cleaned = resultContent.replace(Regex("\\s+"), " ").trim()
        val digest = base.extractedDigest.ifBlank { buildPageDigest(pages) }
        return when (modeKey.uppercase()) {
            "SUMMARY" -> base.copy(
                materialHash = materialHash.ifBlank { base.materialHash },
                extractedDigest = digest,
                summaryDigest = cleaned.take(700),
                weakTopics = weakTopics.ifEmpty { base.weakTopics },
                updatedAtMillis = System.currentTimeMillis()
            )
            "EXPLAIN", "SIMPLIFIED", "DETAILED", "EXAM_REVIEW" -> {
                val mergedExpl = ("[$modeKey] ${cleaned.take(360)}" +
                    if (base.explanationsDigest.isNotBlank()) "\n${base.explanationsDigest.take(520)}" else "")
                    .take(900)
                base.copy(
                    materialHash = materialHash.ifBlank { base.materialHash },
                    extractedDigest = digest,
                    explanationsDigest = mergedExpl,
                    weakTopics = weakTopics.ifEmpty { base.weakTopics },
                    updatedAtMillis = System.currentTimeMillis()
                )
            }
            "QUIZ" -> {
                val quizTitles = runCatching {
                    val obj = JSONObject(resultContent)
                    val title = obj.optString("quizTitle")
                    val qs = obj.optJSONArray("questions")
                    val topics = mutableListOf<String>()
                    if (qs != null) {
                        for (i in 0 until qs.length()) {
                            val tag = qs.optJSONObject(i)?.optString("topicTag").orEmpty().trim()
                            if (tag.isNotBlank() && tag !in topics) topics.add(tag)
                        }
                    }
                    "Quiz: $title | Topics: ${topics.joinToString(", ")}"
                }.getOrDefault(cleaned.take(260))
                base.copy(
                    materialHash = materialHash.ifBlank { base.materialHash },
                    extractedDigest = digest,
                    quizzesDigest = quizTitles.take(400),
                    weakTopics = weakTopics.ifEmpty { base.weakTopics },
                    updatedAtMillis = System.currentTimeMillis()
                )
            }
            else -> base.copy(
                materialHash = materialHash.ifBlank { base.materialHash },
                extractedDigest = digest,
                weakTopics = weakTopics.ifEmpty { base.weakTopics },
                updatedAtMillis = System.currentTimeMillis()
            )
        }
    }

    /**
     * Selects ONLY the memory slices relevant to the user's question + trims older chat turns
     * to a short rolling summary + last 3 turns.
     */
    fun selectContextForQuestion(
        memory: SubjectMemoryData?,
        question: String,
        recentMessages: List<TutorChatMessage>,
        maxMemoryChars: Int = 1400
    ): QuestionContextBundle {
        val queryTokens = RagRetriever.normalizeForSearch(question)
            .split(" ")
            .filter { it.length >= 3 }
            .toSet()

        val memoryLines = mutableListOf<String>()
        if (memory != null) {
            if (memory.summaryDigest.isNotBlank()) {
                memoryLines.add("Subject overview: ${memory.summaryDigest.take(320)}")
            }
            val matchedConcepts = scoreAndFilter(memory.keyConcepts, queryTokens, limit = 4)
            if (matchedConcepts.isNotEmpty()) {
                memoryLines.add("Relevant concepts:\n- " + matchedConcepts.joinToString("\n- "))
            }
            val matchedGlossary = scoreAndFilter(memory.terminologyGlossary, queryTokens, limit = 4)
            if (matchedGlossary.isNotEmpty()) {
                memoryLines.add("Relevant terms:\n- " + matchedGlossary.joinToString("\n- "))
            }
            val matchedWeak = scoreAndFilter(memory.weakTopics, queryTokens, limit = 2)
            if (matchedWeak.isNotEmpty()) {
                memoryLines.add("Weak areas related to query: " + matchedWeak.joinToString("; "))
            }
            if (matchedConcepts.isEmpty() && memory.explanationsDigest.isNotBlank()) {
                memoryLines.add("Prior study note: ${memory.explanationsDigest.take(260)}")
            }
        }
        val targetedMemoryBlock = memoryLines.joinToString("\n").take(maxMemoryChars)

        val recent = if (recentMessages.size <= 3) {
            recentMessages
        } else {
            recentMessages.takeLast(3)
        }
        val earlier = if (recentMessages.size > 3) {
            val older = recentMessages.dropLast(3)
            val olderTopics = older
                .filter { it.senderRole == "USER" }
                .takeLast(3)
                .joinToString(" | ") { it.content.replace(Regex("\\s+"), " ").take(65) }
            if (olderTopics.isNotBlank()) "Earlier questions discussed (${older.size} msgs): $olderTopics" else ""
        } else {
            ""
        }

        return QuestionContextBundle(
            targetedMemoryBlock = targetedMemoryBlock,
            trimmedRecentHistory = recent,
            earlierConversationSummary = earlier
        )
    }

    private fun scoreAndFilter(items: List<String>, queryTokens: Set<String>, limit: Int): List<String> {
        if (items.isEmpty()) return emptyList()
        if (queryTokens.isEmpty()) return items.take(limit)
        return items
            .map { item ->
                val norm = RagRetriever.normalizeForSearch(item)
                val itemTokens = norm.split(" ").filter { it.length >= 2 }.toSet()
                val hits = queryTokens.count { tok ->
                    tok in itemTokens || (tok.length >= 4 && norm.contains(tok))
                }
                item to hits
            }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .take(limit)
            .map { it.first }
    }

    private fun buildPageDigest(pages: List<PdfPageEntity>): String {
        val filtered = SmartPdfPageFilter.filterBlankAndDuplicatePages(pages).keptPages
        return filtered.take(12).joinToString(" | ") { p ->
            val heading = p.headings.lines().firstOrNull()?.take(45).orEmpty()
            val snippet = p.extractedText.replace(Regex("\\s+"), " ").trim().take(70)
            "${p.fileName}#${p.pageNumber}: ${heading.ifBlank { snippet }}"
        }.take(950)
    }
}

/**
 * Thread-safe in-flight request deduplicator preventing rapid multi-tap duplicate AI requests.
 */
class InFlightRequestCoordinator {
    sealed interface Outcome<out T> {
        data class Executed<T>(val value: T) : Outcome<T>
        data object SkippedInFlight : Outcome<Nothing>
    }

    private val mutex = Mutex()
    private val inFlightKeys = ConcurrentHashMap.newKeySet<String>()
    private val activeJobs = ConcurrentHashMap<String, kotlinx.coroutines.Job>()

    fun tryAcquire(key: String): Boolean = inFlightKeys.add(key)

    fun trackJob(key: String, job: kotlinx.coroutines.Job) {
        val previous = activeJobs.put(key, job)
        if (previous != null && previous !== job && previous.isActive) {
            previous.cancel()
        }
        job.invokeOnCompletion {
            activeJobs.remove(key, job)
        }
    }

    fun cancelKey(key: String) {
        activeJobs.remove(key)?.cancel()
        inFlightKeys.remove(key)
    }

    fun cancelByPrefix(prefix: String) {
        val keysToCancel = activeJobs.keys.filter { it.startsWith(prefix) } +
            inFlightKeys.filter { it.startsWith(prefix) }
        keysToCancel.distinct().forEach { key ->
            activeJobs.remove(key)?.cancel()
            inFlightKeys.remove(key)
        }
    }

    fun cancelAll() {
        val snapshot = activeJobs.values.toList()
        activeJobs.clear()
        inFlightKeys.clear()
        snapshot.forEach { it.cancel() }
    }

    fun release(key: String) {
        inFlightKeys.remove(key)
    }

    fun isInFlight(key: String): Boolean = key in inFlightKeys

    suspend fun <T> runSingleFlight(key: String, block: suspend () -> T): Outcome<T> {
        val acquired = mutex.withLock { inFlightKeys.add(key) }
        if (!acquired) return Outcome.SkippedInFlight
        return try {
            Outcome.Executed(block())
        } finally {
            mutex.withLock { inFlightKeys.remove(key) }
        }
    }
}
