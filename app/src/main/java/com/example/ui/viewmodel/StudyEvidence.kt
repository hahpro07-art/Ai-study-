package com.example.ui.viewmodel

import android.graphics.Bitmap
import com.example.data.ai.AiCompletenessValidator
import com.example.data.ai.PdfInlineSource
import com.example.data.ai.PdfPageSnapshot
import com.example.data.local.PdfChunkEntity
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.data.remote.StudyArtifact
import com.example.data.remote.StudyMode
import com.example.domain.ai.SmartPdfPageFilter
import com.example.domain.pdf.DocumentFormat
import com.example.domain.pdf.MultiFormatDocumentExtractor
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

internal fun StudySession.isStudyResultComplete(
    mode: StudyMode,
    content: String,
    sourceChars: Int
): Boolean {
    val trimmed = content.trim()
    if (trimmed.isEmpty()) return false
    return when (mode) {
        StudyMode.EXPLAIN, StudyMode.SUMMARY, StudyMode.SIMPLIFIED,
        StudyMode.DETAILED, StudyMode.EXAM_REVIEW -> {
            AiCompletenessValidator.detectTruncationReason(
                text = trimmed,
                finishReason = "STOP",
                isStream = false,
                requireSubstantiveProse = true,
                sourceChars = sourceChars
            ) == null
        }
        else -> trimmed.length >= 30
    }
}

internal suspend fun StudySession.resolveSelectiveMultimodalContext(
    subjectId: String,
    scopeFileId: String?,
    files: List<PdfFileEntity>,
    pages: List<PdfPageEntity>,
    chunks: List<com.example.data.local.PdfChunkEntity>,
    maxSnapshots: Int
): Pair<List<PdfInlineSource>, List<PdfPageSnapshot>> {
    val scopedPages = if (!scopeFileId.isNullOrBlank()) {
        pages.filter { it.pdfFileId == scopeFileId }
    } else {
        pages
    }
    // Avoid re-attaching multi-megabyte raw PDF binaries when extracted/OCR text already covers >= 70% of scoped pages cleanly
    if (scopedPages.isNotEmpty()) {
        val cleanTextPages = scopedPages.count { p ->
            !com.example.domain.intelligence.DocumentStructureExtractor.pageNeedsVisionOcr(p) &&
                p.extractedText.trim().length >= 120
        }
        if ((cleanTextPages.toFloat() / scopedPages.size.toFloat()) >= 0.70f) {
            return emptyList<PdfInlineSource>() to emptyList()
        }
    }
    val needsMultimodal = SmartPdfPageFilter.shouldAttachMultimodalFallback(
        files = files,
        pages = pages,
        chunks = chunks,
        scopeFileId = scopeFileId
    )
    if (!needsMultimodal) {
        return emptyList<PdfInlineSource>() to emptyList()
    }
    val pdfSources = resolvePdfSources(subjectId, scopeFileId = scopeFileId)
    val hasEligibleInlinePdf = pdfSources.take(2).any { it.file.length() in 1L..(4L * 1024L * 1024L) }
    // Avoid expensive upfront PdfRenderer bitmap rendering when an inline PDF <= 4 MB is attached;
    // fallback snapshots can be rendered lazily only if the primary inline PDF call fails.
    val snapshots = if (hasEligibleInlinePdf) {
        emptyList()
    } else {
        renderCompactPageSnapshots(subjectId, scopeFileId = scopeFileId, maxPages = maxSnapshots)
    }
    return pdfSources to snapshots
}

internal fun StudySession.cacheLocalArtifact(
    subjectId: String,
    mode: String,
    title: String,
    content: String,
    scopeLabel: String
) {
    if (content.isBlank()) return
    val localArtifact = StudyArtifact(
        id = "local_${subjectId}_$mode",
        userId = currentUserId ?: "local_guest",
        subjectId = subjectId,
        mode = mode,
        title = title,
        content = content,
        scopeLabel = scopeLabel
    )
    _workspace.update { state ->
        state.copy(localArtifactsCache = state.localArtifactsCache + (mode to localArtifact))
    }
}

private suspend fun StudySession.resolvePdfSources(subjectId: String, scopeFileId: String?): List<PdfInlineSource> {
    val allFiles = localDao.getPdfFiles(subjectId)
    val filtered = if (!scopeFileId.isNullOrBlank()) {
        allFiles.filter { it.id == scopeFileId }
    } else {
        val activeId = _workspace.value.selectedPdfFileId
        allFiles.sortedByDescending { it.id == activeId }
    }
    return filtered.mapNotNull { entity ->
        if (DocumentFormat.fromStored(entity.docFormat) != DocumentFormat.PDF) return@mapNotNull null
        val f = File(entity.localPath)
        if (f.exists() && f.length() > 0L) PdfInlineSource(entity.displayName, f) else null
    }
}

internal suspend fun StudySession.renderCompactPageSnapshots(
    subjectId: String,
    scopeFileId: String?,
    maxPages: Int = 4,
    exactPage: Int? = null
): List<PdfPageSnapshot> = withContext(Dispatchers.IO) {
    val allFiles = localDao.getPdfFiles(subjectId)
    val activeId = _workspace.value.selectedPdfFileId
    val activePage = _workspace.value.currentPageNumber
    val orderedFiles = if (!scopeFileId.isNullOrBlank()) {
        allFiles.filter { it.id == scopeFileId }
    } else {
        allFiles.sortedByDescending { it.id == activeId }
    }
    if (orderedFiles.isEmpty()) return@withContext emptyList()

    val snapshots = mutableListOf<PdfPageSnapshot>()
    for (doc in orderedFiles) {
        if (snapshots.size >= maxPages) break
        val file = File(doc.localPath)
        if (!file.exists() || doc.pageCount <= 0) continue
        if (exactPage != null && (doc.id != scopeFileId || exactPage !in 1..doc.pageCount)) continue
        val fmt = DocumentFormat.fromStored(doc.docFormat)
        if (fmt == DocumentFormat.IMAGE) {
            val bmp = MultiFormatDocumentExtractor.decodeSampledImageBitmap(file, maxDimensionPx = 896) ?: continue
            try {
                val bytes = ByteArrayOutputStream().use { out ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 72, out)
                    out.toByteArray()
                }
                if (bytes.isNotEmpty()) snapshots.add(PdfPageSnapshot(doc.displayName, 1, bytes))
            } finally {
                bmp.recycle()
            }
            continue
        }
        if (fmt != DocumentFormat.PDF) continue

        val remaining = maxPages - snapshots.size
        val candidatePages = LinkedHashSet<Int>()
        if (exactPage != null) candidatePages.add(exactPage)
        if (doc.id == activeId && activePage in 1..doc.pageCount) {
            candidatePages.add(activePage)
        }
        candidatePages.add(1)
        if (doc.pageCount >= 2) {
            val step = (doc.pageCount - 1).coerceAtLeast(1) / remaining.coerceAtLeast(1)
            var p = 1 + step.coerceAtLeast(1)
            while (p <= doc.pageCount && candidatePages.size < remaining) {
                candidatePages.add(p)
                p += step.coerceAtLeast(1)
            }
            if (candidatePages.size < remaining) {
                candidatePages.add(doc.pageCount)
            }
        }

        for (pageNum in candidatePages.take(if (exactPage == null) remaining else 1)) {
            val bmp = pageRenderer.renderPageBitmap(file, pageNum - 1, targetWidthPx = 768, useCache = false) ?: continue
            try {
                val bytes = ByteArrayOutputStream().use { out ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 70, out)
                    out.toByteArray()
                }
                if (bytes.isNotEmpty()) {
                    snapshots.add(PdfPageSnapshot(doc.displayName, pageNum, bytes))
                }
            } finally {
                bmp.recycle()
            }
        }
    }
    snapshots
}
