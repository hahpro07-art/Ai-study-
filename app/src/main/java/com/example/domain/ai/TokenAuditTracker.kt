package com.example.domain.ai

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

private const val AUDIT_LOG_TAG = "ScholarTokenAudit"

enum class RequestPayloadKind {
    EXTRACTED_TEXT,
    PAGE_IMAGES,
    ORIGINAL_PDF,
    MIXED
}

data class TokenAuditContext(
    val requestId: String = newRequestId(),
    val documentId: String = "",
    val documentName: String = "",
    val documentTotalPages: Int = 0,
    val batchId: String = "",
    val operationType: String = "",
    val pageNumbersSubmitted: List<Int> = emptyList(),
    val blocksSubmitted: Int = 0,
    val inputTextChars: Int = 0,
    val payloadKind: RequestPayloadKind = RequestPayloadKind.EXTRACTED_TEXT,
    val contentFingerprint: String = ""
) {
    companion object {
        fun newRequestId(prefix: String = "req"): String =
            "${prefix}_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"

        fun computeFingerprint(
            text: String,
            pageNumbers: List<Int>,
            payloadKind: RequestPayloadKind,
            operationType: String = ""
        ): String {
            val normalizedText = text.trim().replace(Regex("\\s+"), " ")
            val seed = buildString {
                append(operationType).append('|')
                append(payloadKind.name).append('|')
                append(pageNumbers.sorted().joinToString(",")).append('|')
                append(normalizedText.length).append('|')
                append(normalizedText.take(2400))
                if (normalizedText.length > 2400) {
                    append('|').append(normalizedText.takeLast(800))
                }
            }
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(seed.toByteArray(Charsets.UTF_8))
            return digest.take(8).joinToString("") { "%02x".format(it) }
        }
    }
}

data class TokenAuditEntry(
    val requestId: String,
    val documentId: String,
    val documentName: String,
    val batchId: String,
    val operationType: String,
    val modelId: String,
    val promptTokenCount: Int,
    val candidatesTokenCount: Int,
    val thoughtsTokenCount: Int,
    val cachedContentTokenCount: Int,
    val totalTokenCount: Int,
    val usageMetadataAvailable: Boolean,
    val pagesSubmitted: Int,
    val pageNumbersSubmitted: List<Int>,
    val blocksSubmitted: Int,
    val inputTextChars: Int,
    val retryCount: Int,
    val durationMs: Long,
    val payloadKind: RequestPayloadKind,
    val status: String,
    val contentFingerprint: String,
    val timestampMillis: Long = System.currentTimeMillis()
)

data class OperationTokenSummary(
    val operationType: String,
    val requestCount: Int,
    val retryAttempts: Int,
    val promptTokens: Long,
    val candidatesTokens: Long,
    val thoughtsTokens: Long,
    val cachedTokens: Long,
    val totalTokens: Long,
    val totalPagesSubmitted: Int,
    val totalDurationMs: Long
)

data class PageSubmissionAudit(
    val pageNumber: Int,
    val ocrSubmissions: Int,
    val indexingSubmissions: Int,
    val teachingSubmissions: Int,
    val totalSubmissions: Int
)

data class DuplicateContentHit(
    val contentFingerprint: String,
    val occurrences: Int,
    val operationTypes: List<String>,
    val requestIds: List<String>,
    val duplicateTokensBurned: Long
)

data class DocumentTokenAuditReport(
    val documentId: String,
    val documentName: String,
    val actualDocumentPages: Int,
    val totalRequests: Int,
    val successfulRequests: Int,
    val retryOrFailedRequests: Int,
    val wastedRetryTokens: Long,
    val totalPromptTokens: Long,
    val totalCandidatesTokens: Long,
    val totalThoughtsTokens: Long,
    val totalCachedTokens: Long,
    val grandTotalTokens: Long,
    val totalPageSubmissions: Int,
    val ocrPageSubmissions: Int,
    val indexingPageSubmissions: Int,
    val uniqueOcrPagesSubmitted: Int,
    val uniqueIndexedPagesSubmitted: Int,
    val pageResubmissionRatio: Double,
    val repeatedPageAudits: List<PageSubmissionAudit>,
    val duplicateContentHits: List<DuplicateContentHit>,
    val top5ExpensiveOperations: List<TokenAuditEntry>,
    val operationBreakdown: Map<String, OperationTokenSummary>,
    val payloadKindCounts: Map<RequestPayloadKind, Int>,
    val entries: List<TokenAuditEntry>,
    val generatedAtMillis: Long = System.currentTimeMillis()
) {
    fun formatDiagnosticSummary(isArabic: Boolean = false): String = buildString {
        if (isArabic) {
            appendLine("=== تقرير تدقيق التوكنز للملف: ${documentName.ifBlank { documentId }} ===")
            appendLine("صفحات الملف الفعلية: $actualDocumentPages | إجمالي إرسالات الصفحات: $totalPageSubmissions (OCR: $ocrPageSubmissions، فهرسة: $indexingPageSubmissions)")
            appendLine("إجمالي الطلبات: $totalRequests (نجح: $successfulRequests، إعادة محاولة/فشل: $retryOrFailedRequests، توكنز مهدرة بالإعادة: $wastedRetryTokens)")
            appendLine("التوكنز: الإدخال=$totalPromptTokens | الإخراج=$totalCandidatesTokens | التفكير=$totalThoughtsTokens | الكاش=$totalCachedTokens | الإجمالي=$grandTotalTokens")
            appendLine("محتوى مكرر مكتشف: ${duplicateContentHits.size} | صفحات أعيدت فهرستها أو قراءتها: ${repeatedPageAudits.size}")
            if (top5ExpensiveOperations.isNotEmpty()) {
                appendLine("أغلى 5 عمليات API:")
                top5ExpensiveOperations.forEachIndexed { idx, e ->
                    appendLine("${idx + 1}. ${e.operationType} [${e.batchId.ifBlank { e.requestId }}] (${e.modelId}) -> total=${e.totalTokenCount} (in=${e.promptTokenCount}, out=${e.candidatesTokenCount}, think=${e.thoughtsTokenCount}, cached=${e.cachedContentTokenCount}, pages=${e.pagesSubmitted}, payload=${e.payloadKind.name}, retry=${e.retryCount})")
                }
            }
        } else {
            appendLine("=== Token Audit Report: ${documentName.ifBlank { documentId }} ===")
            appendLine("Actual Pages: $actualDocumentPages | Total Page Submissions: $totalPageSubmissions (OCR: $ocrPageSubmissions, Indexing: $indexingPageSubmissions, Ratio: ${String.format("%.2fx", pageResubmissionRatio)})")
            appendLine("API Requests: $totalRequests (Success: $successfulRequests, Retries/Failed: $retryOrFailedRequests, Retry Waste: $wastedRetryTokens tokens)")
            appendLine("Tokens -> Input: $totalPromptTokens | Output: $totalCandidatesTokens | Thinking: $totalThoughtsTokens | Cached: $totalCachedTokens | Total: $grandTotalTokens")
            appendLine("Repeated Content Clusters: ${duplicateContentHits.size} | Repeatedly Submitted Pages: ${repeatedPageAudits.size}")
            if (top5ExpensiveOperations.isNotEmpty()) {
                appendLine("Top 5 Most Expensive Operations:")
                top5ExpensiveOperations.forEachIndexed { idx, e ->
                    appendLine("${idx + 1}. ${e.operationType} [${e.batchId.ifBlank { e.requestId }}] (${e.modelId}) -> total=${e.totalTokenCount} (in=${e.promptTokenCount}, out=${e.candidatesTokenCount}, think=${e.thoughtsTokenCount}, cached=${e.cachedContentTokenCount}, pages=${e.pagesSubmitted}, payload=${e.payloadKind.name}, retry=${e.retryCount})")
                }
            }
        }
    }
}

/**
 * Thread-safe, per-document token telemetry ledger capturing exact Gemini usageMetadata
 * (prompt, candidates, thoughts, cachedContent, total) for every API attempt including retries.
 */
object TokenAuditLedger {
    private data class DocumentMeta(
        val documentName: String,
        val actualPages: Int
    )

    private val entriesByDoc = ConcurrentHashMap<String, MutableList<TokenAuditEntry>>()
    private val metaByDoc = ConcurrentHashMap<String, DocumentMeta>()
    private val _reports = MutableStateFlow<Map<String, DocumentTokenAuditReport>>(emptyMap())
    val reports: StateFlow<Map<String, DocumentTokenAuditReport>> = _reports.asStateFlow()

    fun registerDocumentMeta(documentId: String, documentName: String, actualPages: Int) {
        if (documentId.isBlank()) return
        val existing = metaByDoc[documentId]
        metaByDoc[documentId] = DocumentMeta(
            documentName = documentName.ifBlank { existing?.documentName.orEmpty() },
            actualPages = maxOf(actualPages, existing?.actualPages ?: 0)
        )
        refreshReportFlow(documentId)
    }

    fun record(entry: TokenAuditEntry) {
        val docKey = entry.documentId.ifBlank { "_global" }
        val list = entriesByDoc.computeIfAbsent(docKey) { java.util.Collections.synchronizedList(mutableListOf()) }
        list.add(entry)
        if (entry.documentId.isNotBlank() && entry.documentName.isNotBlank()) {
            val prev = metaByDoc[entry.documentId]
            if (prev == null || prev.documentName.isBlank()) {
                metaByDoc[entry.documentId] = DocumentMeta(
                    documentName = entry.documentName,
                    actualPages = prev?.actualPages ?: entry.pageNumbersSubmitted.maxOrNull() ?: 0
                )
            }
        }
        runCatching {
            Log.i(
                AUDIT_LOG_TAG,
                "req=${entry.requestId} doc=${docKey} batch=${entry.batchId} op=${entry.operationType} " +
                    "model=${entry.modelId} status=${entry.status} retry=${entry.retryCount} " +
                    "payload=${entry.payloadKind.name} pages=${entry.pagesSubmitted} blocks=${entry.blocksSubmitted} " +
                    "chars=${entry.inputTextChars} ms=${entry.durationMs} " +
                    "tokens(in=${entry.promptTokenCount}, out=${entry.candidatesTokenCount}, " +
                    "think=${entry.thoughtsTokenCount}, cached=${entry.cachedContentTokenCount}, total=${entry.totalTokenCount}) " +
                    "fp=${entry.contentFingerprint}"
            )
        }
        refreshReportFlow(docKey)
    }

    fun buildReport(documentId: String): DocumentTokenAuditReport {
        val docKey = documentId.ifBlank { "_global" }
        val rawEntries = entriesByDoc[docKey]?.let { synchronized(it) { it.toList() } }.orEmpty()
        val meta = metaByDoc[docKey]
        val inferredMaxPage = rawEntries.flatMap { it.pageNumbersSubmitted }.maxOrNull() ?: 0
        val actualPages = maxOf(meta?.actualPages ?: 0, inferredMaxPage)
        val docName = meta?.documentName?.ifBlank { rawEntries.firstOrNull { it.documentName.isNotBlank() }?.documentName.orEmpty() }
            ?: docKey

        return computeReport(
            documentId = docKey,
            documentName = docName,
            actualDocumentPages = actualPages,
            entries = rawEntries
        )
    }

    fun computeReport(
        documentId: String,
        documentName: String,
        actualDocumentPages: Int,
        entries: List<TokenAuditEntry>
    ): DocumentTokenAuditReport {
        var totalPrompt = 0L
        var totalOutput = 0L
        var totalThoughts = 0L
        var totalCached = 0L
        var grandTotal = 0L
        var successCount = 0
        var retryOrFailCount = 0
        var wastedRetryTokens = 0L
        var totalPageSubmissions = 0
        var ocrPageSubmissions = 0
        var indexingPageSubmissions = 0

        val uniqueOcrPages = linkedSetOf<Int>()
        val uniqueIndexedPages = linkedSetOf<Int>()
        val perPageOcr = mutableMapOf<Int, Int>()
        val perPageIdx = mutableMapOf<Int, Int>()
        val perPageTeach = mutableMapOf<Int, Int>()
        val payloadCounts = mutableMapOf<RequestPayloadKind, Int>()

        for (e in entries) {
            totalPrompt += e.promptTokenCount.coerceAtLeast(0).toLong()
            totalOutput += e.candidatesTokenCount.coerceAtLeast(0).toLong()
            totalThoughts += e.thoughtsTokenCount.coerceAtLeast(0).toLong()
            totalCached += e.cachedContentTokenCount.coerceAtLeast(0).toLong()
            val effTotal = e.totalTokenCount.coerceAtLeast(
                e.promptTokenCount + e.candidatesTokenCount + e.thoughtsTokenCount
            ).toLong()
            grandTotal += effTotal

            val isRetryOrFailed = e.retryCount > 0 || !e.status.equals("SUCCESS", ignoreCase = true)
            if (e.status.equals("SUCCESS", ignoreCase = true)) {
                successCount++
            }
            if (isRetryOrFailed) {
                retryOrFailCount++
                if (!e.status.equals("SUCCESS", ignoreCase = true) || e.retryCount > 0) {
                    wastedRetryTokens += effTotal
                }
            }

            payloadCounts[e.payloadKind] = (payloadCounts[e.payloadKind] ?: 0) + 1

            val opUpper = e.operationType.uppercase()
            val isOcr = opUpper.contains("OCR")
            val isIndexing = opUpper.contains("KNOWLEDGEMAPBATCH") || opUpper.contains("INDEX")
            val isTeaching = opUpper.contains("TEACH") || opUpper.contains("EXPLAIN")

            val pagesList = if (e.pageNumbersSubmitted.isNotEmpty()) {
                e.pageNumbersSubmitted.distinct()
            } else {
                emptyList()
            }
            val submittedCount = if (pagesList.isNotEmpty()) pagesList.size else e.pagesSubmitted.coerceAtLeast(0)
            totalPageSubmissions += submittedCount
            if (isOcr) {
                ocrPageSubmissions += submittedCount
                pagesList.forEach { p ->
                    uniqueOcrPages.add(p)
                    perPageOcr[p] = (perPageOcr[p] ?: 0) + 1
                }
            } else if (isIndexing) {
                indexingPageSubmissions += submittedCount
                pagesList.forEach { p ->
                    uniqueIndexedPages.add(p)
                    perPageIdx[p] = (perPageIdx[p] ?: 0) + 1
                }
            } else if (isTeaching) {
                pagesList.forEach { p ->
                    perPageTeach[p] = (perPageTeach[p] ?: 0) + 1
                }
            }
        }

        val allTrackedPages = (perPageOcr.keys + perPageIdx.keys + perPageTeach.keys).sorted()
        val repeatedPages = allTrackedPages.mapNotNull { page ->
            val o = perPageOcr[page] ?: 0
            val idx = perPageIdx[page] ?: 0
            val t = perPageTeach[page] ?: 0
            if (o > 1 || idx > 1) {
                PageSubmissionAudit(
                    pageNumber = page,
                    ocrSubmissions = o,
                    indexingSubmissions = idx,
                    teachingSubmissions = t,
                    totalSubmissions = o + idx + t
                )
            } else null
        }

        val duplicateContentHits = entries
            .filter { it.contentFingerprint.isNotBlank() }
            .groupBy { it.contentFingerprint }
            .values
            .filter { it.size > 1 }
            .map { group ->
                val sorted = group.sortedBy { it.timestampMillis }
                val dupTokens = sorted.drop(1).sumOf { it.totalTokenCount.toLong() }
                DuplicateContentHit(
                    contentFingerprint = sorted.first().contentFingerprint,
                    occurrences = sorted.size,
                    operationTypes = sorted.map { it.operationType }.distinct(),
                    requestIds = sorted.map { it.requestId },
                    duplicateTokensBurned = dupTokens
                )
            }
            .sortedByDescending { it.duplicateTokensBurned }

        val opBreakdown = entries.groupBy { it.operationType.ifBlank { "Unknown" } }
            .mapValues { (op, list) ->
                OperationTokenSummary(
                    operationType = op,
                    requestCount = list.size,
                    retryAttempts = list.count { it.retryCount > 0 || !it.status.equals("SUCCESS", ignoreCase = true) },
                    promptTokens = list.sumOf { it.promptTokenCount.toLong() },
                    candidatesTokens = list.sumOf { it.candidatesTokenCount.toLong() },
                    thoughtsTokens = list.sumOf { it.thoughtsTokenCount.toLong() },
                    cachedTokens = list.sumOf { it.cachedContentTokenCount.toLong() },
                    totalTokens = list.sumOf { it.totalTokenCount.toLong() },
                    totalPagesSubmitted = list.sumOf { it.pagesSubmitted },
                    totalDurationMs = list.sumOf { it.durationMs }
                )
            }

        val top5 = entries.sortedByDescending { it.totalTokenCount }.take(5)
        val safeActualPages = actualDocumentPages.coerceAtLeast(1)
        val ratio = totalPageSubmissions.toDouble() / safeActualPages.toDouble()

        return DocumentTokenAuditReport(
            documentId = documentId,
            documentName = documentName,
            actualDocumentPages = actualDocumentPages,
            totalRequests = entries.size,
            successfulRequests = successCount,
            retryOrFailedRequests = retryOrFailCount,
            wastedRetryTokens = wastedRetryTokens,
            totalPromptTokens = totalPrompt,
            totalCandidatesTokens = totalOutput,
            totalThoughtsTokens = totalThoughts,
            totalCachedTokens = totalCached,
            grandTotalTokens = grandTotal,
            totalPageSubmissions = totalPageSubmissions,
            ocrPageSubmissions = ocrPageSubmissions,
            indexingPageSubmissions = indexingPageSubmissions,
            uniqueOcrPagesSubmitted = uniqueOcrPages.size,
            uniqueIndexedPagesSubmitted = uniqueIndexedPages.size,
            pageResubmissionRatio = ratio,
            repeatedPageAudits = repeatedPages,
            duplicateContentHits = duplicateContentHits,
            top5ExpensiveOperations = top5,
            operationBreakdown = opBreakdown,
            payloadKindCounts = payloadCounts,
            entries = entries
        )
    }

    fun logFinalDocumentReport(documentId: String): DocumentTokenAuditReport {
        val report = buildReport(documentId)
        runCatching {
            Log.i(AUDIT_LOG_TAG, report.formatDiagnosticSummary(isArabic = false))
        }
        return report
    }

    fun clear(documentId: String? = null) {
        if (documentId == null) {
            entriesByDoc.clear()
            metaByDoc.clear()
            _reports.value = emptyMap()
        } else {
            entriesByDoc.remove(documentId)
            _reports.update { it - documentId }
        }
    }

    private fun refreshReportFlow(docKey: String) {
        val report = buildReport(docKey)
        _reports.update { current -> current + (docKey to report) }
    }
}
