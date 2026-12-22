package com.example.domain.intelligence

import com.example.data.local.DocumentIntelligenceDao
import com.example.data.local.StudyLocalDao
import com.example.data.local.StudyWorkspaceLocalDao

/**
 * Explicit version lineage recorded when an uploaded study file is replaced by a newer revision.
 * Ensures old derived knowledge is never blended with the new revision and can roll back cleanly
 * if extraction of the new revision fails.
 */
data class DocumentVersionTransition(
    val documentId: String,
    val subjectId: String,
    val previousFingerprint: String,
    val newFingerprint: String,
    val previousFileName: String,
    val newFileName: String,
    val transitionedAtMillis: Long = System.currentTimeMillis()
) {
    val contentChanged: Boolean
        get() = previousFingerprint.isBlank() ||
            newFingerprint.isBlank() ||
            previousFingerprint != newFingerprint
}

/**
 * Summary of rows purged during an orphan-free document deletion or version replacement.
 */
data class DocumentKnowledgeCleanupReport(
    val documentId: String,
    val subjectId: String,
    val purgedOcrCacheForFingerprint: Boolean,
    val deletedFileRow: Boolean
)

/**
 * Enforces orphan-free lifecycle cleanup for study documents across ALL Room tables
 * (including tables without foreign-key CASCADE such as knowledge maps, topics, coverage,
 * explanations, checkpoints, jobs, embeddings, teaching progress, and reading positions).
 */
class DocumentKnowledgeLifecycleManager(
    private val localDao: StudyLocalDao,
    private val workspaceDao: StudyWorkspaceLocalDao,
    private val intelligenceDao: DocumentIntelligenceDao
) {
    /**
     * Permanently deletes [documentId] and every derived knowledge/progress/cache row referencing it.
     * Shared `ocr_result_cache` entries for [contentHash] are deleted ONLY when no other active file
     * shares the same fingerprint.
     */
    suspend fun permanentlyPurgeDocument(
        documentId: String,
        subjectId: String,
        contentHash: String,
        onBeforeRowDelete: suspend () -> Unit = {}
    ): DocumentKnowledgeCleanupReport {
        onBeforeRowDelete()
        localDao.deletePdfReadingPosition(documentId)
        workspaceDao.deleteChunkEmbeddingsForDocument(documentId)
        workspaceDao.deleteDocumentAiMemory(documentId)
        intelligenceDao.deleteDocumentIntelligenceAtomically(documentId)
        localDao.deletePdfFile(documentId) // CASCADE cleans pdf_pages, pdf_chunks, pdf_annotations, blocks, semantic_chunks

        var purgedOcrCache = false
        val cleanHash = contentHash.trim()
        if (cleanHash.isNotEmpty()) {
            val sharedCount = localDao.countActiveFilesByContentHash(cleanHash, excludeDocumentId = documentId)
            if (sharedCount == 0) {
                intelligenceDao.deleteOcrCacheByFingerprint(cleanHash)
                purgedOcrCache = true
            }
        }
        return DocumentKnowledgeCleanupReport(
            documentId = documentId,
            subjectId = subjectId,
            purgedOcrCacheForFingerprint = purgedOcrCache,
            deletedFileRow = true
        )
    }

    /**
     * Purges stale derived knowledge (embeddings, cached explanations, topics, checkpoints, and OCR cache
     * if unshared) for a replaced document ID ONLY after the new revision has been successfully staged
     * and extracted. Preserves the active file record, annotations, and reading position cleanly.
     */
    suspend fun purgeStaleDerivedKnowledgeAfterReplacement(
        transition: DocumentVersionTransition
    ): Boolean {
        if (!transition.contentChanged) return false
        workspaceDao.deleteChunkEmbeddingsForDocument(transition.documentId)
        workspaceDao.deleteDocumentAiMemory(transition.documentId)
        intelligenceDao.deleteDocumentIntelligenceAtomically(transition.documentId)

        val oldHash = transition.previousFingerprint.trim()
        if (oldHash.isNotEmpty() && oldHash != transition.newFingerprint.trim()) {
            val stillReferenced = localDao.countActiveFilesByContentHash(oldHash, excludeDocumentId = transition.documentId)
            if (stillReferenced == 0) {
                intelligenceDao.deleteOcrCacheByFingerprint(oldHash)
            }
        }
        return true
    }

    /**
     * Purges all subject-level derived intelligence, jobs, checkpoints, AI memory, and embeddings
     * when deleting a subject.
     */
    suspend fun purgeSubjectDerivedKnowledge(subjectId: String) {
        workspaceDao.deleteChunkEmbeddingsForSubject(subjectId)
        workspaceDao.deleteDocumentAiMemoryBySubject(subjectId)
        intelligenceDao.deleteSubjectIntelligenceAtomically(subjectId)
    }

    /**
     * Removes cached OCR entries for [contentHashes] only when no remaining active file shares
     * the same fingerprint.
     */
    suspend fun purgeUnreferencedOcrCache(contentHashes: Collection<String>) {
        for (raw in contentHashes.distinct()) {
            val clean = raw.trim()
            if (clean.isEmpty()) continue
            if (localDao.countActiveFilesByContentHash(clean, excludeDocumentId = "") == 0) {
                intelligenceDao.deleteOcrCacheByFingerprint(clean)
            }
        }
    }
}
