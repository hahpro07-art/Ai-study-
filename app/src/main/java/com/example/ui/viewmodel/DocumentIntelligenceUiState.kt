package com.example.ui.viewmodel

import com.example.data.local.DocumentCoverageEntity
import com.example.data.local.KnowledgeMapEntity
import com.example.data.local.KnowledgeTopicEntity
import com.example.data.local.TeachingDuplicateInfoEntity
import com.example.data.local.TeachingLearningProgressEntity
import com.example.data.local.TeachingSectionProgressEntity
import com.example.data.local.TopicExplanationEntity
import com.example.data.local.TopicExplanationVersionEntity
import com.example.domain.intelligence.DeepTeachingProgress
import com.example.domain.intelligence.KnowledgeMapBuildProgress
import com.example.domain.rag.RagRetriever

/**
 * UI state for the Full Document Intelligence & Per-File Knowledge Base System.
 * Provides strict document-scoped isolation helpers so one file's topics, explanations,
 * and version histories NEVER leak into another file's Knowledge Base.
 */
data class DocumentIntelligenceUiState(
    val knowledgeMaps: List<KnowledgeMapEntity> = emptyList(),
    val knowledgeTopics: List<KnowledgeTopicEntity> = emptyList(),
    val coverages: List<DocumentCoverageEntity> = emptyList(),
    val cachedExplanations: List<TopicExplanationEntity> = emptyList(),
    val activeExplanation: TopicExplanationEntity? = null,
    val activeExplanationVersions: List<TopicExplanationVersionEntity> = emptyList(),
    val selectedVersionNumber: Int? = null,
    val indexingProgress: KnowledgeMapBuildProgress? = null,
    val isIndexing: Boolean = false,
    val indexingError: String? = null,
    val teachingProgress: DeepTeachingProgress? = null,
    val isTeachingTopic: Boolean = false,
    val teachingError: String? = null,
    val includeExternalKnowledge: Boolean = false,
    val learningProgressByExplanationId: Map<String, TeachingLearningProgressEntity> = emptyMap(),
    val activeSectionProgressBySectionId: Map<String, TeachingSectionProgressEntity> = emptyMap(),
    val activeDuplicateFindingsByBlockId: Map<String, TeachingDuplicateInfoEntity> = emptyMap(),
    val isAnalyzingDuplicates: Boolean = false,
    val hideRepeatedInformation: Boolean = false,
    val missingPagesByDocumentId: Map<String, List<Int>> = emptyMap(),
    val isAddingPagesIncrementally: Boolean = false
) {
    val activeLearningProgress: TeachingLearningProgressEntity?
        get() = activeExplanation?.let { learningProgressByExplanationId[it.explanationId] }

    /** Strictly returns the Knowledge Map belonging ONLY to [documentId] (never another file). */
    fun knowledgeMapForDocument(documentId: String?): KnowledgeMapEntity? {
        if (documentId.isNullOrBlank()) return null
        return knowledgeMaps.firstOrNull { it.documentId == documentId }
    }

    /** Strictly returns the coverage record belonging ONLY to [documentId]. */
    fun coverageForDocument(documentId: String?): DocumentCoverageEntity? {
        if (documentId.isNullOrBlank()) return null
        return coverages.firstOrNull { it.documentId == documentId }
    }

    /** Strictly returns topics belonging ONLY to [documentId] (zero cross-file leakage). */
    fun topicsForDocument(documentId: String?): List<KnowledgeTopicEntity> {
        if (documentId.isNullOrBlank()) return emptyList()
        val map = knowledgeMapForDocument(documentId)
        return if (map != null) {
            knowledgeTopics.filter { it.documentId == documentId && it.mapId == map.mapId }
        } else {
            knowledgeTopics.filter { it.documentId == documentId }
        }
    }

    /**
     * Strictly returns saved, non-empty explanations belonging ONLY to [documentId].
     * Failed or empty placeholder rows are excluded so "Explained" only appears for genuine saved explanations.
     */
    fun explanationsForDocument(documentId: String?): List<TopicExplanationEntity> {
        if (documentId.isNullOrBlank()) return emptyList()
        return cachedExplanations.filter { exp ->
            exp.documentId == documentId &&
                exp.fullMarkdown.isNotBlank() &&
                exp.modelUsed.isNotBlank()
        }
    }

    /**
     * Strictly returns the independent whole-document summary ("ملخص الملف" / "Document Summary")
     * for [documentId], completely separate from extracted topics and per-topic explanations.
     */
    fun documentSummaryForDocument(documentId: String?): TopicExplanationEntity? {
        if (documentId.isNullOrBlank()) return null
        return explanationsForDocument(documentId)
            .firstOrNull { it.workflowType == com.example.domain.intelligence.DocumentSummaryEngine.WORKFLOW_DOCUMENT_SUMMARY }
    }

    /**
     * Resolves whether [topicId] inside [documentId] has a saved deep explanation.
     * Strictly anchored to `(documentId, topicId)` — matching title in a different file NEVER counts.
     */
    fun savedExplanationForTopic(
        documentId: String,
        topicId: String,
        topicTitle: String = ""
    ): TopicExplanationEntity? {
        if (documentId.isBlank()) return null
        val docExplanations = explanationsForDocument(documentId)
            .filter { it.workflowType == "TOPIC" }
        if (docExplanations.isEmpty()) return null
        if (topicId.isNotBlank()) {
            docExplanations.firstOrNull { it.topicId == topicId }?.let { return it }
        }
        val normTitle = RagRetriever.normalizeForSearch(topicTitle)
        if (normTitle.isNotBlank()) {
            return docExplanations.firstOrNull { exp ->
                exp.topicId.isBlank() && (
                    RagRetriever.normalizeForSearch(exp.title) == normTitle ||
                        RagRetriever.normalizeForSearch(exp.topicQuery) == normTitle
                    )
            }
        }
        return null
    }

    /**
     * Returns the explanation currently being read, projecting the selected historical version
     * when the student switches to an earlier version from the version history bar.
     */
    fun displayedActiveExplanation(): TopicExplanationEntity? {
        val current = activeExplanation ?: return null
        val desiredVer = selectedVersionNumber ?: return current
        if (desiredVer == current.versionNumber) return current
        val historical = activeExplanationVersions.firstOrNull {
            it.explanationId == current.explanationId && it.versionNumber == desiredVer
        } ?: return current
        return current.copy(
            title = historical.topicTitle.ifBlank { current.title },
            fullMarkdown = historical.fullMarkdown,
            sectionsJson = historical.sectionsJson,
            sourcePageNumbersJson = historical.sourcePageNumbersJson,
            retrievedBlockIdsJson = historical.retrievedBlockIdsJson,
            coveredBlockIdsJson = historical.coveredBlockIdsJson,
            uncoveredReasonsJson = historical.uncoveredReasonsJson,
            coveragePercent = historical.coveragePercent,
            modelUsed = historical.modelUsed,
            providerUsed = historical.providerUsed,
            versionNumber = historical.versionNumber,
            regenerationReason = historical.regenerationReason,
            updatedAtMillis = historical.createdAtMillis
        )
    }
}
