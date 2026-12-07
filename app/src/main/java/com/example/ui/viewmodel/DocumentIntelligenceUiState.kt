package com.example.ui.viewmodel

import com.example.data.local.DocumentCoverageEntity
import com.example.data.local.KnowledgeMapEntity
import com.example.data.local.KnowledgeTopicEntity
import com.example.data.local.TeachingDuplicateInfoEntity
import com.example.data.local.TeachingLearningProgressEntity
import com.example.data.local.TeachingSectionProgressEntity
import com.example.data.local.TopicExplanationEntity
import com.example.domain.intelligence.DeepTeachingProgress
import com.example.domain.intelligence.KnowledgeMapBuildProgress

/**
 * UI state for the Full Document Intelligence & Deep Topic Teaching System.
 * Observed by the Knowledge Map tree, Document Coverage dashboard, and Deep Topic Teaching reader.
 */
data class DocumentIntelligenceUiState(
    val knowledgeMaps: List<KnowledgeMapEntity> = emptyList(),
    val knowledgeTopics: List<KnowledgeTopicEntity> = emptyList(),
    val coverages: List<DocumentCoverageEntity> = emptyList(),
    val cachedExplanations: List<TopicExplanationEntity> = emptyList(),
    val activeExplanation: TopicExplanationEntity? = null,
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
}
