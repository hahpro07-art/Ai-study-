package com.example.ui.viewmodel

import com.example.core.PreferencesRepository
import com.example.core.cacheCode
import com.example.data.local.BackgroundTaskEntity
import com.example.data.local.DocumentIntelligenceDao
import com.example.data.local.PdfFileEntity
import com.example.domain.intelligence.DeepTeachingProgress
import com.example.domain.intelligence.KnowledgeMapBuildProgress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*

internal data class DocIntelControlState(
    val activeExplanationId: String? = null,
    val activeExplanationOverride: com.example.data.local.TopicExplanationEntity? = null,
    val selectedVersionNumber: Int? = null,
    val indexingProgress: KnowledgeMapBuildProgress? = null,
    val isIndexing: Boolean = false,
    val indexingError: String? = null,
    val teachingProgress: DeepTeachingProgress? = null,
    val isTeachingTopic: Boolean = false,
    val teachingError: String? = null,
    val includeExternalKnowledge: Boolean = false,
    val isAnalyzingDuplicates: Boolean = false
)

/** Observe the selected subject, document, background tasks and persisted reading progress. */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun observeDocumentIntelligence(
    viewModelScope: CoroutineScope,
    docIntelligenceDao: DocumentIntelligenceDao?,
    prefsRepo: PreferencesRepository,
    activeSubjectIdFlow: Flow<String?>,
    subjectPdfFiles: StateFlow<List<PdfFileEntity>>,
    backgroundTasks: StateFlow<List<BackgroundTaskEntity>>,
    control: StateFlow<DocIntelControlState>
): StateFlow<DocumentIntelligenceUiState> =
        if (docIntelligenceDao == null) {
            MutableStateFlow(DocumentIntelligenceUiState()).asStateFlow()
        } else {
            val mapsFlow = activeSubjectIdFlow.flatMapLatest { sid ->
                if (sid.isNullOrBlank()) flowOf(emptyList()) else docIntelligenceDao.observeKnowledgeMapsForSubject(sid)
            }
            val topicsFlow = activeSubjectIdFlow.flatMapLatest { sid ->
                if (sid.isNullOrBlank()) flowOf(emptyList()) else docIntelligenceDao.observeTopicsForSubject(sid)
            }
            val coverageFlow = activeSubjectIdFlow.flatMapLatest { sid ->
                if (sid.isNullOrBlank()) flowOf(emptyList()) else docIntelligenceDao.observeCoverageForSubject(sid)
            }
            val explanationsFlow = activeSubjectIdFlow.flatMapLatest { sid ->
                if (sid.isNullOrBlank()) flowOf(emptyList()) else docIntelligenceDao.observeTopicExplanationsForSubject(sid)
            }
            val learningProgressFlow = activeSubjectIdFlow.flatMapLatest { sid ->
                if (sid.isNullOrBlank()) flowOf(emptyList()) else docIntelligenceDao.observeLearningProgressForSubject(sid)
            }
            val currentExplanations = combine(
                explanationsFlow,
                prefsRepo.preferencesFlow.map { it.academicLanguageConfig.learningLanguage.cacheCode }.distinctUntilChanged()
            ) { explanations, cacheCode ->
                explanations.filter { it.languageCode == cacheCode }
            }
            val activeExplanationIdFlow = control
                .map { it.activeExplanationOverride?.explanationId ?: it.activeExplanationId }
                .distinctUntilChanged()
            val activeExplanationVersionsFlow = activeExplanationIdFlow.flatMapLatest { expId ->
                if (expId.isNullOrBlank()) flowOf(emptyList()) else docIntelligenceDao.observeVersionsForExplanation(expId)
            }
            val activeSectionProgressFlow = activeExplanationIdFlow.flatMapLatest { expId ->
                if (expId.isNullOrBlank()) flowOf(emptyList()) else docIntelligenceDao.observeSectionProgressForExplanation(expId)
            }
            val activeDuplicatesFlow = activeExplanationIdFlow.flatMapLatest { expId ->
                if (expId.isNullOrBlank()) flowOf(emptyList()) else docIntelligenceDao.observeDuplicateFindingsForExplanation(expId)
            }
            val hideRepeatedPrefFlow = prefsRepo.preferencesFlow
                .map { it.hideRepeatedInformation }
                .distinctUntilChanged()
            val checkpointsFlow = activeSubjectIdFlow.flatMapLatest { sid ->
                if (sid.isNullOrBlank()) flowOf(emptyList()) else docIntelligenceDao.observePageCheckpointsForSubject(sid)
            }
            val missingPagesMapFlow: Flow<Map<String, List<Int>>> = combine(
                subjectPdfFiles,
                checkpointsFlow
            ) { files, checkpoints ->
                val indexedByDoc = checkpoints
                    .filter { it.stage == com.example.data.local.PageProcessingStage.KNOWLEDGE_INDEXED }
                    .groupBy { it.documentId }
                    .mapValues { (_, list) -> list.map { it.pageNumber }.toSet() }
                files.associate { file ->
                    val indexed = indexedByDoc[file.id].orEmpty()
                    val missing = (1..file.pageCount.coerceAtLeast(1)).filter { it !in indexed }
                    file.id to missing
                }
            }

            val baseDocIntelFlow = combine(
                mapsFlow,
                topicsFlow,
                coverageFlow,
                currentExplanations,
                control
            ) { maps, topics, coverages, explanations, ctrl ->
                val resolvedActive = ctrl.activeExplanationOverride
                    ?: ctrl.activeExplanationId?.let { id -> explanations.firstOrNull { it.explanationId == id } }
                DocumentIntelligenceUiState(
                    knowledgeMaps = maps,
                    knowledgeTopics = topics,
                    coverages = coverages,
                    cachedExplanations = explanations,
                    activeExplanation = resolvedActive,
                    selectedVersionNumber = ctrl.selectedVersionNumber,
                    indexingProgress = ctrl.indexingProgress,
                    isIndexing = ctrl.isIndexing,
                    indexingError = ctrl.indexingError,
                    teachingProgress = ctrl.teachingProgress,
                    isTeachingTopic = ctrl.isTeachingTopic,
                    teachingError = ctrl.teachingError,
                    includeExternalKnowledge = ctrl.includeExternalKnowledge,
                    isAnalyzingDuplicates = ctrl.isAnalyzingDuplicates
                )
            }

            val enrichedDocIntelFlow = combine(
                baseDocIntelFlow,
                learningProgressFlow,
                activeSectionProgressFlow,
                activeDuplicatesFlow,
                hideRepeatedPrefFlow
            ) { base, progressList, sectionProgressList, duplicateFindings, hideRepeated ->
                base.copy(
                    learningProgressByExplanationId = progressList.associateBy { it.explanationId },
                    activeSectionProgressBySectionId = sectionProgressList.associateBy { it.sectionId },
                    activeDuplicateFindingsByBlockId = duplicateFindings.associateBy { it.currentBlockId },
                    hideRepeatedInformation = hideRepeated
                )
            }

            val versionedDocIntelFlow = combine(
                enrichedDocIntelFlow,
                activeExplanationVersionsFlow
            ) { state, versions ->
                state.copy(activeExplanationVersions = versions)
            }

            combine(
                versionedDocIntelFlow,
                missingPagesMapFlow,
                backgroundTasks,
                activeSubjectIdFlow
            ) { state, missingMap, bgTasks, activeSid ->
                val subjectActiveTasks = bgTasks.filter {
                    it.isActive && (activeSid.isNullOrBlank() || it.subjectId == activeSid)
                }
                val activeIndexTask = subjectActiveTasks.firstOrNull {
                    it.taskType == com.example.data.local.BackgroundTaskType.KNOWLEDGE_MAP_INDEX
                }
                val activeIncrementalTask = subjectActiveTasks.firstOrNull {
                    it.taskType == com.example.data.local.BackgroundTaskType.INCREMENTAL_KB_PAGES
                }
                val activeTeachTask = subjectActiveTasks.firstOrNull {
                    it.taskType == com.example.data.local.BackgroundTaskType.DEEP_TOPIC_TEACHING ||
                        it.taskType == com.example.data.local.BackgroundTaskType.DEEP_TEACH_ALL_FILE_TOPICS ||
                        it.taskType == com.example.data.local.BackgroundTaskType.DOCUMENT_SUMMARY_GENERATION ||
                        it.taskType == com.example.data.local.BackgroundTaskType.COMPLETE_PAGE_EXPLANATION
                }
                val effectiveIndexProgress = state.indexingProgress ?: (activeIndexTask ?: activeIncrementalTask)?.let { t ->
                    KnowledgeMapBuildProgress(
                        documentId = t.documentId,
                        documentName = t.documentName,
                        currentBatch = t.completedItems,
                        totalBatches = t.totalItems.coerceAtLeast(1),
                        phaseLabel = t.currentStage,
                        fraction = t.progressFraction
                    )
                }
                val effectiveTeachProgress = state.teachingProgress ?: activeTeachTask?.let { t ->
                    DeepTeachingProgress(
                        topicTitle = t.titleAr.ifBlank { t.titleEn },
                        currentSection = t.completedItems.coerceAtLeast(1),
                        totalSections = t.totalItems.coerceAtLeast(1),
                        statusLabel = t.currentStage
                    )
                }
                state.copy(
                    missingPagesByDocumentId = missingMap,
                    isIndexing = state.isIndexing || activeIndexTask != null,
                    isAddingPagesIncrementally = activeIncrementalTask != null,
                    indexingProgress = effectiveIndexProgress,
                    isTeachingTopic = state.isTeachingTopic || activeTeachTask != null,
                    teachingProgress = effectiveTeachProgress
                )
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), DocumentIntelligenceUiState())
        }
