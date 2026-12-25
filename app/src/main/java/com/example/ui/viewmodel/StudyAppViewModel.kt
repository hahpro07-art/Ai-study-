package com.example.ui.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.AppLanguage
import com.example.core.AppPreferences
import com.example.core.FileNameUtils
import com.example.core.NetworkMonitor
import com.example.core.PreferencesRepository
import com.example.core.StudyErrorFormatter
import com.example.core.ThemePreference
import com.example.data.ai.AiCompletenessValidator
import com.example.data.ai.AiUsageEvent
import com.example.data.ai.AiUsageStats
import com.example.data.ai.AutonomousTeachingSessionEnvelope
import com.example.data.ai.AutonomousTeachingState
import com.example.data.ai.AutonomousTeachingStyle
import com.example.data.ai.AutonomousTurnContext
import com.example.data.ai.BoardElementType
import com.example.data.ai.ComparisonTableData
import com.example.data.ai.ExamDifficulty
import com.example.data.ai.ExamFeedbackMode
import com.example.data.ai.Explanation3DScene
import com.example.data.ai.GeminiModelOption
import com.example.data.ai.GeneratedQuiz
import com.example.data.ai.HomeworkFollowUpTurn
import com.example.data.ai.HomeworkSolutionData
import com.example.data.ai.HomeworkSubjectTag
import com.example.data.ai.IncompleteStreamException
import com.example.data.ai.InterruptAnchor
import com.example.data.ai.KnowledgeBaseData
import com.example.data.ai.PdfInlineSource
import com.example.data.ai.PdfPageSnapshot
import com.example.data.ai.QaItem
import com.example.data.ai.QuizQuestion
import com.example.data.ai.QuizQuestionType
import com.example.data.ai.SmartboardElement
import com.example.data.ai.SpokenBoardSegment
import com.example.data.ai.StudyAiService
import com.example.data.ai.TopicCoverageStatus
import com.example.data.ai.TutorExpression
import com.example.data.ai.TutorTeachingStyle
import com.example.data.ai.WhiteboardInteractionEntry
import com.example.data.ai.WhiteboardLesson
import com.example.data.ai.WhiteboardSlide
import com.example.data.HybridStudyRepository
import com.example.data.local.AiAnalysisCacheEntity
import com.example.data.local.AiUsageLogEntity
import com.example.data.local.AutonomousTutorSessionEntity
import com.example.data.local.CourseTopicEntity
import com.example.data.local.HomeworkSolutionEntity
import com.example.data.local.LocalFlashcardEntity
import com.example.data.local.LocalQuizResultEntity
import com.example.data.local.AnnotationHistoryState
import com.example.data.local.PdfAnnotationRepository
import com.example.data.local.PdfChunkEntity
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.data.local.DocumentIntelligenceDao
import com.example.data.local.PdfReadingPositionEntity
import com.example.data.local.PdfStorageManager
import com.example.data.local.ReadingPositionRepository
import com.example.data.local.StudyLocalDao
import com.example.domain.pdf.PdfSelectionAiAction
import com.example.data.local.TopicMasteryEntity
import com.example.data.local.TutorConversation
import com.example.domain.background.DocumentPipelineSnapshot
import com.example.domain.background.DocumentPipelineStatusResolver
import com.example.domain.core.KnowledgeQueryScope
import com.example.domain.intelligence.DeepTeachingProgress
import com.example.domain.intelligence.DeepTopicTeachingEngine
import com.example.domain.intelligence.DocumentIntelligenceEngine
import com.example.domain.intelligence.DocumentKnowledgeLifecycleManager
import com.example.domain.intelligence.DocumentVersionTransition
import com.example.domain.intelligence.KnowledgeMapBuildProgress
import com.example.domain.intelligence.QueryWorkflowIntent
import com.example.domain.intelligence.WorkflowIntentClassifier
import com.example.domain.assistant.CentralAssistantOrchestrator
import com.example.domain.assistant.CentralAssistantRequest
import com.example.domain.core.AssistantIntentKind
import com.example.domain.exam.BatchedInteractiveExamEngine
import com.example.domain.exam.ExamDifficultyPreset
import com.example.domain.exam.ExamGenerationStatus
import com.example.domain.exam.ExamQuestionDifficulty
import com.example.domain.exam.ExamQuestionSelectionType
import com.example.domain.exam.ExamSourceValidationResult
import com.example.domain.exam.InteractiveExamQuestion
import com.example.domain.exam.InteractiveExamSession
import com.example.domain.rag.KnowledgeSearchFilter
import com.example.domain.rag.UnifiedKnowledgeSearchEngine
import com.example.domain.rag.UnifiedKnowledgeSearchResult
import com.example.data.remote.QuizResult
import com.example.data.remote.StudyActivity
import com.example.data.remote.StudyArtifact
import com.example.data.remote.StudyFlashcard
import com.example.data.remote.StudyMode
import com.example.data.remote.StudySubject
import com.example.data.remote.TutorChatMessage
import com.example.domain.ai.AiMemoryPromptComposer
import com.example.domain.ai.ContentHashUtil
import com.example.domain.ai.CustomMemoryNote
import com.example.domain.ai.DocumentAiMemory
import com.example.domain.ai.GlobalAiMemoryConfig
import com.example.domain.ai.InFlightRequestCoordinator
import com.example.domain.ai.SmartPdfPageFilter
import com.example.domain.ai.SubjectMemoryData
import com.example.domain.ai.SubjectMemoryEngine
import com.example.domain.ai.TaskBudgetProfile
import com.example.domain.pdf.ActiveSourceHighlight
import com.example.domain.pdf.CustomPenPreset
import com.example.domain.pdf.DocumentFormat
import com.example.domain.pdf.DuplicateFileDetector
import com.example.domain.pdf.DuplicateResolutionChoice
import com.example.domain.pdf.IngestionSummary
import com.example.domain.pdf.MaterialPipelineStage
import com.example.domain.pdf.MaterialPipelineState
import com.example.domain.pdf.MultiFormatDocumentExtractor
import com.example.domain.pdf.NativePdfTextExtractor
import com.example.domain.pdf.NotebookPaperColor
import com.example.domain.pdf.NotebookPaperTemplate
import com.example.domain.pdf.NotebookPdfGenerator
import com.example.domain.pdf.PdfAnnotationTool
import com.example.domain.pdf.PdfIngestionEngine
import com.example.domain.pdf.PdfNavigationUndoEntry
import com.example.domain.pdf.PdfPageAnnotation
import com.example.domain.pdf.PdfPageRenderer
import com.example.domain.pdf.PdfSourceNavigator
import com.example.domain.pdf.PenToolSettings
import com.example.domain.pdf.PreparedImportFile
import com.example.domain.rag.EvidenceSufficiency
import com.example.domain.rag.PdfSourceAnchor
import com.example.domain.rag.QueryUnderstandingEngine
import com.example.domain.rag.RagRetriever
import com.example.domain.rag.SemanticEmbeddingEngine
import com.example.domain.study.RecallQuality
import com.example.data.ai.ClassroomBoardKind
import com.example.data.ai.IdeaTeachingStatus
import com.example.data.ai.LessonPreparationPlan
import com.example.data.ai.PreparationStage
import com.example.data.ai.ProfessorControlAction
import com.example.data.ai.ProfessorDockSide
import com.example.domain.tutor.AutonomousTeachingStateMachine
import com.example.domain.tutor.ClassroomTimelineEngine
import com.example.domain.tutor.LessonPreparationEngine
import com.example.domain.tutor.PostPresentationDecision
import com.example.domain.tutor.SmartboardValidator
import com.example.domain.voice.CloudTtsResult
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

private const val VM_TAG = "StudyAppVM"
private const val CONVERSATION_PAGE_SIZE = 50

// UI state contracts (DataUiState, ActiveQuizUiState, HomeworkSolverUiState,
// AutonomousTutorUiState, WorkspaceUiState) live in StudyAppUiState.kt.

/**
 * Primary application-scoped ViewModel orchestrating study workspaces, PDF/Office viewing,
 * annotations, knowledge base indexing, AI study modes, exams, flashcards, and ecosystem sync.
 *
 * Immutable state snapshots are exposed as [kotlinx.coroutines.flow.StateFlow] instances backed
 * by Room, DataStore, and repository flows; expensive parsing/IO executes off the main thread.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StudyAppViewModel(
    private val cloudRepo: HybridStudyRepository,
    private val localDao: StudyLocalDao,
    private val storageManager: PdfStorageManager,
    private val ingestionEngine: PdfIngestionEngine,
    val pageRenderer: PdfPageRenderer,
    private val aiService: StudyAiService,
    private val prefsRepo: PreferencesRepository,
    private val networkMonitor: NetworkMonitor,
    val currentUserId: String?,
    val annotationRepository: PdfAnnotationRepository? = null,
    private val docIntelligenceDao: DocumentIntelligenceDao? = null,
    private val onLocalDataMutated: () -> Unit = {},
    private val appContext: android.content.Context? = null
) : ViewModel() {

    private val navStateController = com.example.domain.pdf.PdfNavigationStateController()
    private val readingPositionRepository = ReadingPositionRepository(localDao)
    private val documentPreparationScheduler = com.example.domain.office.DocumentPreparationScheduler(
        scope = viewModelScope,
        pageRenderer = pageRenderer
    )
    private val readingPositionRestoreNonceCounter = java.util.concurrent.atomic.AtomicLong(0L)
    private val knowledgeLifecycleManager: DocumentKnowledgeLifecycleManager? by lazy {
        val wDao = appContext?.let { com.example.data.local.StudyLocalDatabase.getInstance(it).workspaceLocalDao() }
        val iDao = docIntelligenceDao
        if (wDao != null && iDao != null) {
            DocumentKnowledgeLifecycleManager(localDao, wDao, iDao)
        } else {
            null
        }
    }

    private val backgroundOwnerUserId: String
        get() = currentUserId?.takeIf { it.isNotBlank() } ?: "local_guest"

    val backgroundTasks: StateFlow<List<com.example.data.local.BackgroundTaskEntity>> =
        if (appContext == null) {
            MutableStateFlow<List<com.example.data.local.BackgroundTaskEntity>>(emptyList()).asStateFlow()
        } else {
            com.example.data.local.StudyLocalDatabase.getInstance(appContext)
                .backgroundTaskDao()
                .observeTasksForOwner(backgroundOwnerUserId)
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())
        }

    suspend fun claimLocalOwnershipAndSync(uid: String) {
        cloudRepo.claimLocalOwnershipAndSyncSubjects(uid)
    }

    private val docIntelligenceEngine: DocumentIntelligenceEngine? =
        docIntelligenceDao?.let { DocumentIntelligenceEngine(it, aiService) }

    private val deepTopicTeachingEngine: DeepTopicTeachingEngine? =
        docIntelligenceDao?.let { dao ->
            docIntelligenceEngine?.let { engine -> DeepTopicTeachingEngine(dao, engine, aiService) }
        }

    private val documentSummaryEngine: com.example.domain.intelligence.DocumentSummaryEngine? =
        docIntelligenceDao?.let { dao ->
            docIntelligenceEngine?.let { engine ->
                com.example.domain.intelligence.DocumentSummaryEngine(dao, engine, aiService)
            }
        }

    private data class DocIntelControlState(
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

    private val _docIntelControl = MutableStateFlow(DocIntelControlState())
    private val _kbPositionsByScope = MutableStateFlow<Map<String, com.example.data.local.KnowledgeBasePositionEntity>>(emptyMap())
    val kbPositionsByScope: StateFlow<Map<String, com.example.data.local.KnowledgeBasePositionEntity>> = _kbPositionsByScope.asStateFlow()
    private val _topicPositionsByKey = MutableStateFlow<Map<String, com.example.data.local.TopicReadingPositionEntity>>(emptyMap())
    val topicPositionsByKey: StateFlow<Map<String, com.example.data.local.TopicReadingPositionEntity>> = _topicPositionsByKey.asStateFlow()
    private var knowledgeMapIndexingJob: Job? = null
    private var deepTopicTeachingJob: Job? = null
    private var duplicateAnalysisJob: Job? = null
    private var selectionAiJob: Job? = null
    private val analyzedDuplicateHashes = java.util.concurrent.ConcurrentHashMap<String, String>()

    val preferences: StateFlow<AppPreferences> = prefsRepo.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), AppPreferences())

    val aiUsageStats: StateFlow<AiUsageStats> = prefsRepo.usageStatsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), AiUsageStats())

    val aiUsageLogs: StateFlow<List<AiUsageLogEntity>> = cloudRepo.observeAiUsageLogs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val isOnline: StateFlow<Boolean> = networkMonitor.isOnlineFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), networkMonitor.isCurrentlyOnline())

    val subjectsState: StateFlow<DataUiState<List<StudySubject>>> =
        cloudRepo.observeSubjects(currentUserId)
            .asSafeUiState("Failed to load subjects")

    val activitiesState: StateFlow<DataUiState<List<StudyActivity>>> =
        cloudRepo.observeActivities(currentUserId)
            .asSafeUiState("Failed to load recent activity")

    val allActivePdfFiles: StateFlow<List<PdfFileEntity>> =
        localDao.observeAllActivePdfFiles()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val trashedPdfFiles: StateFlow<List<PdfFileEntity>> =
        localDao.observeTrashedPdfFiles()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _workspace = MutableStateFlow(WorkspaceUiState())
    val workspace: StateFlow<WorkspaceUiState> = _workspace.asStateFlow()

    private val _startupReadiness = MutableStateFlow(StartupReadinessState())
    val startupReadiness: StateFlow<StartupReadinessState> = _startupReadiness.asStateFlow()

    private val _libraryNavigationState = MutableStateFlow(LibraryNavigationState())
    val libraryNavigationState: StateFlow<LibraryNavigationState> = _libraryNavigationState.asStateFlow()

    init {
        verifyStartupReadiness()
    }

    fun verifyStartupReadiness() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { prefsRepo.getAcademicLanguageConfigNow() }
            _startupReadiness.update { it.copy(preferencesReady = true) }

            val activeFiles = runCatching { localDao.getAllActivePdfFilesSnapshot() }.getOrDefault(emptyList())
            _startupReadiness.update { it.copy(filesReady = true) }

            val localSubjects = runCatching { cloudRepo.getLocalSubjectsSnapshot() }.getOrDefault(emptyList())
            val knownIds = localSubjects.mapTo(HashSet(localSubjects.size)) { it.id }

            val missingAssignedGroups = activeFiles
                .filter { f ->
                    f.subjectId.isNotBlank() &&
                        f.subjectId != com.example.data.local.UNFILED_SUBJECT_ID &&
                        f.subjectId !in knownIds
                }
                .groupBy { it.subjectId }
            var restored = 0
            missingAssignedGroups.forEach { (sid, groupFiles) ->
                if (runCatching { cloudRepo.ensureSubjectAnchorExistsIfMissing(sid, groupFiles) }.getOrDefault(false)) {
                    restored++
                }
            }
            _startupReadiness.update {
                it.copy(
                    subjectsReady = true,
                    bindingsVerified = true,
                    restoredSubjectCount = restored
                )
            }
        }
    }

    fun updateLibraryNavigationState(
        filterModeName: String,
        selectedFolderId: String?
    ) {
        _libraryNavigationState.value = LibraryNavigationState(
            filterModeName = filterModeName,
            selectedFolderId = selectedFolderId,
            hasExplicitSelection = true
        )
    }

    // CRITICAL PERFORMANCE GUARD: distinctUntilChanged() prevents every _workspace mutation
    // (page scroll, AI state, source highlight, etc.) from cancelling & restarting all 7 DB/Firestore flows!
    private val activeSubjectIdFlow: Flow<String?> = _workspace
        .map { it.activeSubjectId }
        .distinctUntilChanged()

    val subjectPdfFiles: StateFlow<List<PdfFileEntity>> = activeSubjectIdFlow
        .flatMapLatest { sid ->
            if (sid.isNullOrBlank()) flowOf(emptyList()) else localDao.observePdfFiles(sid).distinctUntilChanged()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val subjectPdfPages: StateFlow<List<PdfPageEntity>> = activeSubjectIdFlow
        .flatMapLatest { sid ->
            if (sid.isNullOrBlank()) flowOf(emptyList())
            else kotlinx.coroutines.flow.flow { emit(localDao.getPagesForSubject(sid)) }
                .flowOn(Dispatchers.IO)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val subjectPdfChunks: StateFlow<List<PdfChunkEntity>> = activeSubjectIdFlow
        .flatMapLatest { sid ->
            if (sid.isNullOrBlank()) flowOf(emptyList())
            else kotlinx.coroutines.flow.flow { emit(localDao.getChunksForSubject(sid)) }
                .flowOn(Dispatchers.IO)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val selectedPdfFileIdFlow: Flow<String?> = _workspace
        .map { it.selectedPdfFileId }
        .distinctUntilChanged()

    val activeFileAnnotations: StateFlow<List<PdfPageAnnotation>> = selectedPdfFileIdFlow
        .flatMapLatest { fid ->
            val repo = annotationRepository
            if (fid.isNullOrBlank() || repo == null) flowOf(emptyList())
            else repo.observeAnnotationsForFile(fid).distinctUntilChanged()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    /**
     * Per-document AI Memory & Custom Notes strictly isolated to the active [selectedPdfFileId].
     */
    val activeDocumentAiMemory: StateFlow<DocumentAiMemory?> = selectedPdfFileIdFlow
        .flatMapLatest { fid ->
            if (fid.isNullOrBlank()) flowOf(null)
            else cloudRepo.observeDocumentAiMemory(fid).distinctUntilChanged()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    /**
     * Reactive Full Document Intelligence state (Knowledge Maps, Hierarchical Topics,
     * Truthful Document Coverage, Cached Deep Explanations, Indexing & Teaching Progress).
     */
    val documentIntelligenceState: StateFlow<DocumentIntelligenceUiState> =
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
            val activeExplanationIdFlow = _docIntelControl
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
                explanationsFlow,
                _docIntelControl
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

    val penToolSettingsMap: StateFlow<Map<PdfAnnotationTool, PenToolSettings>> =
        annotationRepository?.toolSettings
            ?: MutableStateFlow(
                PdfAnnotationTool.entries.associateWith { PenToolSettings.defaultFor(it) }
            ).asStateFlow()

    val annotationHistoryByFile: StateFlow<Map<String, AnnotationHistoryState>> =
        annotationRepository?.historyStateByFile
            ?: MutableStateFlow<Map<String, AnnotationHistoryState>>(emptyMap()).asStateFlow()

    val subjectArtifacts: StateFlow<List<StudyArtifact>> = activeSubjectIdFlow
        .flatMapLatest { sid ->
            if (sid.isNullOrBlank()) flowOf(emptyList())
            else cloudRepo.observeArtifacts(currentUserId, sid)
                .catch { error ->
                    unwrapOrRethrow(error)
                    emit(emptyList())
                }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val subjectFlashcards: StateFlow<List<StudyFlashcard>> = activeSubjectIdFlow
        .flatMapLatest { sid ->
            if (sid.isNullOrBlank()) flowOf(emptyList())
            else cloudRepo.observeFlashcards(currentUserId, sid)
                .catch { error ->
                    unwrapOrRethrow(error)
                    emit(emptyList())
                }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val subjectQuizResults: StateFlow<List<QuizResult>> = activeSubjectIdFlow
        .flatMapLatest { sid ->
            if (sid.isNullOrBlank()) flowOf(emptyList())
            else cloudRepo.observeQuizResults(currentUserId, sid)
                .catch { error ->
                    unwrapOrRethrow(error)
                    emit(emptyList())
                }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _activeConversationIdBySubject = MutableStateFlow<Map<String, String>>(emptyMap())
    private val _olderMessagesByConversation = MutableStateFlow<Map<String, List<TutorChatMessage>>>(emptyMap())
    private val _totalMessageCountByConversation = MutableStateFlow<Map<String, Int>>(emptyMap())

    val subjectConversations: StateFlow<List<TutorConversation>> = activeSubjectIdFlow
        .flatMapLatest { sid ->
            if (sid.isNullOrBlank()) flowOf(emptyList())
            else cloudRepo.observeConversations(sid)
                .catch { error ->
                    unwrapOrRethrow(error)
                    emit(emptyList())
                }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val activeConversationId: StateFlow<String?> = combine(
        activeSubjectIdFlow,
        _activeConversationIdBySubject,
        subjectConversations
    ) { sid, selectedMap, conversations ->
        if (sid.isNullOrBlank()) {
            null
        } else {
            val explicit = selectedMap[sid]
            if (explicit != null && conversations.any { it.id == explicit }) {
                explicit
            } else {
                conversations.firstOrNull()?.id
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val subjectChatMessages: StateFlow<List<TutorChatMessage>> = combine(
        activeSubjectIdFlow,
        activeConversationId,
        _olderMessagesByConversation
    ) { sid, convId, olderMap -> Triple(sid, convId, olderMap) }
        .flatMapLatest { (sid, convId, olderMap) ->
            when {
                sid.isNullOrBlank() -> flowOf(emptyList())
                !convId.isNullOrBlank() -> cloudRepo.observeConversationMessages(convId, limit = CONVERSATION_PAGE_SIZE)
                    .map { recent ->
                        val older = olderMap[convId].orEmpty()
                        if (older.isEmpty()) recent
                        else (older + recent)
                            .distinctBy { it.id }
                            .sortedBy { it.createdAt }
                    }
                    .catch { error ->
                        unwrapOrRethrow(error)
                        emit(emptyList())
                    }
                else -> cloudRepo.observeChatMessages(currentUserId, sid)
                    .catch { error ->
                        unwrapOrRethrow(error)
                        emit(emptyList())
                    }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val hasOlderMessagesForActiveConversation: StateFlow<Boolean> = combine(
        activeConversationId,
        subjectChatMessages,
        _totalMessageCountByConversation
    ) { convId, loaded, counts ->
        if (convId.isNullOrBlank()) false
        else {
            val total = counts[convId] ?: 0
            total > loaded.size || (total == 0 && loaded.size >= CONVERSATION_PAGE_SIZE)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), false)

    // --- SOLVELY PLATFORM GLOBAL STATE FLOWS ---
    val allLocalFlashcards: StateFlow<List<LocalFlashcardEntity>> = cloudRepo.observeAllLocalFlashcards()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val allTopicMastery: StateFlow<List<TopicMasteryEntity>> = cloudRepo.observeAllTopicMastery()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val homeworkHistory: StateFlow<List<HomeworkSolutionEntity>> = cloudRepo.observeHomeworkSolutions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val recentQuizResults: StateFlow<List<LocalQuizResultEntity>> = cloudRepo.observeRecentQuizResults()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _solverState = MutableStateFlow(HomeworkSolverUiState())
    val solverState: StateFlow<HomeworkSolverUiState> = _solverState.asStateFlow()

    private val _examLabState = MutableStateFlow(ActiveQuizUiState())
    val examLabState: StateFlow<ActiveQuizUiState> = _examLabState.asStateFlow()

    private val _autonomousTutorState = MutableStateFlow(AutonomousTutorUiState())
    val autonomousTutorState: StateFlow<AutonomousTutorUiState> = _autonomousTutorState.asStateFlow()

    private val requestCoordinator = InFlightRequestCoordinator()
    private var examTimerJob: Job? = null
    private var autonomousObserversJob: Job? = null
    private var syllabusPipelineJob: Job? = null
    private var tutorTurnJob: Job? = null
    private var lessonPrefetchJob: Job? = null
    private var professorActionJob: Job? = null
    private var autopilotAdvanceJob: Job? = null
    private var lastCompletedPresentationEventId: String? = null
    private var pdfIngestionJob: Job? = null
    private val lastTutorPromptBySubject = LinkedHashMap<String, Pair<String, String?>>()

    // --- PREFERENCES ---
    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch {
            prefsRepo.setLanguage(language)
        }
    }

    fun toggleLanguage() {
        val next = if (preferences.value.language == AppLanguage.AR) AppLanguage.EN else AppLanguage.AR
        setLanguage(next)
    }

    fun setTheme(theme: ThemePreference) {
        val normalized = when (theme) {
            ThemePreference.DARK -> ThemePreference.DARK
            ThemePreference.LIGHT -> ThemePreference.LIGHT
            ThemePreference.SYSTEM -> ThemePreference.LIGHT
        }
        viewModelScope.launch {
            prefsRepo.setTheme(normalized)
        }
    }

    fun toggleTheme(currentlyDark: Boolean) {
        setTheme(if (currentlyDark) ThemePreference.LIGHT else ThemePreference.DARK)
    }

    fun toggleKeepScreenOn() {
        viewModelScope.launch {
            prefsRepo.setKeepScreenOn(!preferences.value.keepScreenOn)
        }
    }

    fun setKeepScreenOn(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setKeepScreenOn(enabled)
        }
    }

    fun updateHandwritingSettings(settings: com.example.domain.pdf.HandwritingToolSettings) {
        viewModelScope.launch {
            prefsRepo.setHandwritingSettings(settings)
        }
    }

    fun updateNotificationPreferences(prefs: com.example.domain.ecosystem.NotificationPreferences) {
        viewModelScope.launch {
            prefsRepo.setNotificationPreferences(prefs)
            appContext?.let { ctx ->
                com.example.domain.ecosystem.StudyReminderWorker.schedule(ctx, prefs)
            }
        }
    }

    fun updateReaderPreferences(prefs: com.example.domain.ecosystem.ReaderPreferences) {
        viewModelScope.launch {
            prefsRepo.setReaderPreferences(prefs)
        }
    }

    fun refreshEcosystemWidgetsAndShortcuts() {
        val ctx = appContext ?: return
        com.example.domain.ecosystem.StudyWidgetUpdater.refreshAllAsync(ctx)
        com.example.domain.ecosystem.DynamicShortcutsManager.refreshAsync(ctx)
    }

    fun saveSharedTextAsMaterial(subjectId: String, title: String, content: String) {
        val cleanContent = content.trim()
        if (cleanContent.isEmpty()) return
        val ctx = appContext ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val safeTitle = title
                    .replace(Regex("[^\\p{L}\\p{N}._\\- ]"), "_")
                    .trim()
                    .take(60)
                    .ifBlank { "Shared_Note_${System.currentTimeMillis()}" }
                val fileName = if (safeTitle.endsWith(".txt", ignoreCase = true)) safeTitle else "$safeTitle.txt"
                val stagingDir = java.io.File(ctx.cacheDir, "incoming_docs").apply { mkdirs() }
                val targetFile = java.io.File(stagingDir, fileName)
                targetFile.writeText(cleanContent, Charsets.UTF_8)
                val targetSid = ensureTargetSubjectId(subjectId)
                withContext(Dispatchers.Main) {
                    ingestPdfsForSubject(targetSid, listOf(android.net.Uri.fromFile(targetFile)))
                    refreshEcosystemWidgetsAndShortcuts()
                }
            }
        }
    }

    fun updateWorkspaceSplitLayout(modeName: String, ratio: Float) {
        viewModelScope.launch {
            prefsRepo.setWorkspaceSplitLayout(modeName, ratio)
        }
    }

    fun selectGeminiModel(model: GeminiModelOption) {
        com.example.core.AiFallbackPolicy.clearExhaustedModels()
        viewModelScope.launch {
            prefsRepo.setSelectedModel(model)
        }
    }

    fun saveCustomGeminiApiKey(apiKey: String) {
        saveProviderApiKey(com.example.data.ai.AiProvider.GEMINI, apiKey)
    }

    fun saveProviderApiKey(provider: com.example.data.ai.AiProvider, apiKey: String) {
        com.example.core.AiFallbackPolicy.clearExhaustedModels()
        viewModelScope.launch {
            prefsRepo.setProviderApiKey(provider, apiKey)
        }
    }

    suspend fun testCustomGeminiApiKey(apiKey: String): Result<List<String>> {
        com.example.core.AiFallbackPolicy.clearExhaustedModels()
        return aiService.testCustomApiKey(apiKey)
    }

    suspend fun testProviderApiKey(provider: com.example.data.ai.AiProvider, apiKey: String): Result<List<String>> {
        com.example.core.AiFallbackPolicy.clearExhaustedModels()
        return aiService.testProviderApiKey(provider, apiKey)
    }

    fun resetAiUsageStats() {
        com.example.core.AiFallbackPolicy.clearExhaustedModels()
        viewModelScope.launch {
            prefsRepo.resetAiUsage()
            cloudRepo.clearAiUsageLogs()
        }
    }

    fun dismissBanner() {
        _workspace.update { it.copy(statusBannerMessage = null) }
    }

    private var openSubjectJob: Job? = null

    private fun isUnfiledSubject(subjectId: String): Boolean =
        subjectId.isBlank() || subjectId == com.example.data.local.UNFILED_SUBJECT_ID

    private fun resolveSubjectOrUnfiled(subjectId: String): StudySubject? {
        if (subjectId == com.example.data.local.UNFILED_SUBJECT_ID) {
            val isAr = preferences.value.language == AppLanguage.AR
            return StudySubject(
                id = com.example.data.local.UNFILED_SUBJECT_ID,
                title = if (isAr) "ملفات غير موزعة" else "Unfiled Files"
            )
        }
        return currentSubjectsList().firstOrNull { it.id == subjectId }
    }

    // --- SUBJECT NAVIGATION & CRUD ---
    fun openSubject(
        subjectId: String,
        initialPdfFileId: String? = null,
        initialPageNumber: Int? = null
    ) {
        openSubjectJob?.cancel()
        selectPdfPageJob?.cancel()
        scrollPageSettleJob?.cancel()
        batchedExamJob?.cancel()
        readingPositionRepository.flushAllPendingAsync()

        val trimmedSid = subjectId.trim()
        val resolvedSid = if (trimmedSid.isBlank() || trimmedSid == com.example.data.local.UNFILED_SUBJECT_ID) {
            com.example.data.local.UNFILED_SUBJECT_ID
        } else {
            trimmedSid
        }
        val isUnfiled = resolvedSid == com.example.data.local.UNFILED_SUBJECT_ID

        _workspace.update { prev ->
            val defaultMode = StudyMode.EXPLAIN
            val key = modeStateKey(resolvedSid, defaultMode)
            WorkspaceUiState(
                activeSubjectId = resolvedSid,
                activeStudyMode = defaultMode,
                isGeneratingStudy = key in prev.generatingStudyKeys,
                streamingStudyText = prev.streamingStudyTextByKey[key],
                studyError = prev.studyErrorByKey[key],
                generatingStudyKeys = prev.generatingStudyKeys,
                streamingStudyTextByKey = prev.streamingStudyTextByKey,
                studyErrorByKey = prev.studyErrorByKey
            )
        }
        _autonomousTutorState.value = AutonomousTutorUiState()
        _docIntelControl.update {
            it.copy(
                activeExplanationId = null,
                activeExplanationOverride = null,
                indexingError = null,
                teachingError = null
            )
        }
        if (com.example.core.FeatureFlags.isAutonomousClassroomEnabled.value && !isUnfiled) {
            attachAutonomousObservers(resolvedSid)
        } else {
            autonomousObserversJob?.cancel()
            autonomousObserversJob = null
        }
        documentPreparationScheduler.cancelAll()

        openSubjectJob = viewModelScope.launch {
            var files = withContext(Dispatchers.IO) {
                if (isUnfiled && initialPdfFileId != null) {
                    val directFile = localDao.getPdfFileById(initialPdfFileId)
                    if (directFile != null && !directFile.isTrashed) {
                        if (directFile.subjectId != com.example.data.local.UNFILED_SUBJECT_ID && directFile.subjectId.isBlank()) {
                            localDao.movePdfFileToSubject(directFile.id, com.example.data.local.UNFILED_SUBJECT_ID, directFile.sortOrder)
                            localDao.movePdfPagesToSubject(directFile.id, com.example.data.local.UNFILED_SUBJECT_ID)
                            localDao.movePdfChunksToSubject(directFile.id, com.example.data.local.UNFILED_SUBJECT_ID)
                            localDao.movePdfAnnotationsToSubject(directFile.id, com.example.data.local.UNFILED_SUBJECT_ID)
                            localDao.movePdfReadingPositionToSubject(directFile.id, com.example.data.local.UNFILED_SUBJECT_ID)
                        }
                        listOf(directFile)
                    } else {
                        emptyList()
                    }
                } else {
                    localDao.getPdfFiles(resolvedSid)
                }
            }
            if (initialPdfFileId != null && files.none { it.id == initialPdfFileId }) {
                val directFile = withContext(Dispatchers.IO) { localDao.getPdfFileById(initialPdfFileId) }
                if (directFile != null && !directFile.isTrashed && isUnfiled) {
                    withContext(Dispatchers.IO) {
                        localDao.movePdfFileToSubject(directFile.id, com.example.data.local.UNFILED_SUBJECT_ID, directFile.sortOrder)
                        localDao.movePdfPagesToSubject(directFile.id, com.example.data.local.UNFILED_SUBJECT_ID)
                        localDao.movePdfChunksToSubject(directFile.id, com.example.data.local.UNFILED_SUBJECT_ID)
                        localDao.movePdfAnnotationsToSubject(directFile.id, com.example.data.local.UNFILED_SUBJECT_ID)
                        localDao.movePdfReadingPositionToSubject(directFile.id, com.example.data.local.UNFILED_SUBJECT_ID)
                    }
                    // Each unassigned PDF stands alone instead of merging all unfiled PDFs into a fake subject.
                    files = listOf(directFile)
                }
            }
            val target = initialPdfFileId?.let { id -> files.firstOrNull { it.id == id } }
                ?: files.firstOrNull()
            if (target != null) {
                selectPdfFile(
                    pdfFileId = target.id,
                    pageNumber = initialPageNumber,
                    isExplicitNavigation = true
                )
            }
            // Defer non-critical background hydration & warm-up past the first rendered frame to keep subject switches instant.
            launch(Dispatchers.IO) {
                kotlinx.coroutines.delay(220L)
                if (!isUnfiled) {
                    refreshSavedBatchedExams(resolvedSid)
                    refreshExtractionReport(resolvedSid)
                    documentPreparationScheduler.scheduleSubjectPreparation(
                        subjectId = resolvedSid,
                        files = files,
                        excludeFileId = target?.id
                    )
                    runCatching {
                        val convs = cloudRepo.getConversations(resolvedSid)
                        val firstConvId = convs.firstOrNull()?.id
                        if (firstConvId != null) {
                            val totalCount = cloudRepo.countConversationMessages(firstConvId)
                            _totalMessageCountByConversation.update { it + (firstConvId to totalCount) }
                        }
                    }
                    runCatching { cloudRepo.hydrateDocumentIntelligenceFromCloud(resolvedSid) }
                }
                refreshDocumentIntelligenceStructure(
                    subjectId = resolvedSid,
                    forceRebuild = false,
                    targetFileId = if (isUnfiled) target?.id else null
                )
            }
        }
    }

    fun closeSubject() {
        val closingSubjectId = _workspace.value.activeSubjectId
        openSubjectJob?.cancel()
        openSubjectJob = null
        batchedExamJob?.cancel()
        batchedExamJob = null
        readingPositionRepository.flushAllPendingAsync()
        selectionAiJob?.cancel()
        selectionAiJob = null
        autonomousObserversJob?.cancel()
        autonomousObserversJob = null
        syllabusPipelineJob?.cancel()
        syllabusPipelineJob = null
        tutorTurnJob?.cancel()
        tutorTurnJob = null
        lessonPrefetchJob?.cancel()
        lessonPrefetchJob = null
        professorActionJob?.cancel()
        professorActionJob = null
        autopilotAdvanceJob?.cancel()
        autopilotAdvanceJob = null
        deepTopicTeachingJob?.cancel()
        deepTopicTeachingJob = null
        duplicateAnalysisJob?.cancel()
        duplicateAnalysisJob = null
        selectPdfPageJob?.cancel()
        selectPdfPageJob = null
        scrollPageSettleJob?.cancel()
        scrollPageSettleJob = null
        if (!closingSubjectId.isNullOrBlank()) {
            requestCoordinator.cancelByPrefix("chat:$closingSubjectId")
            requestCoordinator.cancelByPrefix("mode:$closingSubjectId:")
        }
        // Release native PdfRenderer handles and trim cached bitmaps promptly when exiting a subject workspace
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { pageRenderer.closeAllSessions() }
            runCatching { pageRenderer.renderCache.trimToFraction(0.35f) }
        }
        _autonomousTutorState.value = AutonomousTutorUiState()
        _docIntelControl.update {
            it.copy(
                activeExplanationId = null,
                activeExplanationOverride = null,
                indexingError = null,
                teachingError = null,
                isTeachingTopic = false
            )
        }
        _workspace.update {
            WorkspaceUiState()
        }
    }

    fun createSubject(
        title: String,
        description: String,
        colorIndex: Int,
        iconKey: String,
        onCreated: (String) -> Unit = {}
    ) {
        viewModelScope.launch {
            val result = cloudRepo.createSubject(title, description, colorIndex, iconKey)
            result.onSuccess { newId ->
                onLocalDataMutated()
                onCreated(newId)
            }.onFailure { err ->
                _workspace.update { it.copy(statusBannerMessage = err.localizedMessage) }
            }
        }
    }

    fun updateSubjectMetadata(
        subjectId: String,
        title: String,
        description: String,
        colorIndex: Int,
        iconKey: String
    ) {
        viewModelScope.launch {
            val res = cloudRepo.updateSubjectMetadata(subjectId, title, description, colorIndex, iconKey)
            res.onSuccess { onLocalDataMutated() }
                .onFailure { err ->
                    _workspace.update { it.copy(statusBannerMessage = err.localizedMessage) }
                }
        }
    }

    fun deleteSubject(subjectId: String) {
        viewModelScope.launch {
            val localFiles = localDao.getAllPdfFilesForSubjectIncludingTrash(subjectId)
            val contentHashes = localFiles.map { it.contentHash }.filter { it.isNotBlank() }.distinct()
            localFiles.forEach { file ->
                readingPositionRepository.clearForDocument(file.id)
                pageRenderer.closeSession(File(file.localPath))
                storageManager.deleteLocalPdf(file.localPath)
            }
            localDao.deletePdfFilesBySubject(subjectId)
            knowledgeLifecycleManager?.let { lifecycle ->
                lifecycle.purgeSubjectDerivedKnowledge(subjectId)
                lifecycle.purgeUnreferencedOcrCache(contentHashes)
            }
            prefsRepo.addDeletedSubjectTombstone(subjectId, localFiles.map { it.id })
            cloudRepo.deleteSubject(subjectId)
            onLocalDataMutated()
            if (_workspace.value.activeSubjectId == subjectId) {
                closeSubject()
            }
        }
    }

    // --- CREATION TOOLS: QUICKNOTE, WHITEBOARD, NOTEBOOK, MULTI-IMAGE PDF ---

    private suspend fun ensureTargetSubjectId(preferredSubjectId: String?): String {
        if (preferredSubjectId == com.example.data.local.UNFILED_SUBJECT_ID) {
            return com.example.data.local.UNFILED_SUBJECT_ID
        }
        val existingSubjects = currentSubjectsList()
        if (!preferredSubjectId.isNullOrBlank() && existingSubjects.any { it.id == preferredSubjectId }) {
            return preferredSubjectId
        }
        val active = _workspace.value.activeSubjectId
        if (active == com.example.data.local.UNFILED_SUBJECT_ID) {
            return com.example.data.local.UNFILED_SUBJECT_ID
        }
        if (!active.isNullOrBlank() && existingSubjects.any { it.id == active }) {
            return active
        }
        return com.example.data.local.UNFILED_SUBJECT_ID
    }

    private suspend fun registerGeneratedPdfDocument(
        subjectId: String,
        fileId: String,
        targetFile: File,
        displayName: String,
        pageCount: Int,
        documentKind: String,
        openImmediately: Boolean
    ) {
        val existingFiles = localDao.getPdfFiles(subjectId)
        val nextOrder = (existingFiles.maxOfOrNull { it.sortOrder } ?: -1) + 1
        val normalizedName = if (displayName.lowercase().endsWith(".pdf")) displayName else "$displayName.pdf"
        val fileHash = ContentHashUtil.sha256File(targetFile)

        val entity = PdfFileEntity(
            id = fileId,
            subjectId = subjectId,
            displayName = normalizedName,
            localPath = targetFile.absolutePath,
            pageCount = pageCount.coerceAtLeast(1),
            fileSizeBytes = targetFile.length(),
            sortOrder = nextOrder,
            lastReadPage = 1,
            status = "READY",
            docFormat = DocumentFormat.PDF.name,
            contentHash = fileHash,
            isTrashed = false,
            trashedAtMillis = 0L,
            documentKind = documentKind
        )
        localDao.upsertPdfFile(entity)

        val pages = (1..pageCount.coerceAtLeast(1)).map { p ->
            PdfPageEntity(
                subjectId = subjectId,
                pdfFileId = fileId,
                fileName = normalizedName,
                pageNumber = p,
                extractedText = "",
                headings = displayName,
                hasDiagramOrImage = documentKind == "IMAGE" || documentKind == "WHITEBOARD",
                ocrProcessed = false,
                pageHash = "$fileHash:$p"
            )
        }
        localDao.insertPages(pages)

        val updatedFiles = localDao.getPdfFiles(subjectId)
        if (subjectId != com.example.data.local.UNFILED_SUBJECT_ID) {
            cloudRepo.updateSubjectProgress(
                subjectId = subjectId,
                fileCount = updatedFiles.size,
                totalPages = updatedFiles.sumOf { it.pageCount }
            )
            val subjectObj = currentSubjectsList().firstOrNull { it.id == subjectId }
            if (subjectObj != null) {
                val lang = preferences.value.language
                val detail = if (lang == AppLanguage.AR) "إنشاء مستند جديد: $displayName" else "Created new document: $displayName"
                cloudRepo.recordActivity(subjectId, subjectObj.title, "UPLOAD", detail)
            }
        }

        if (openImmediately) {
            if (_workspace.value.activeSubjectId == subjectId) {
                selectPdfFile(fileId, 1, isExplicitNavigation = true)
            } else {
                openSubject(subjectId, initialPdfFileId = fileId)
            }
        }
    }

    fun createQuickNote(
        subjectId: String? = null,
        openImmediately: Boolean = true
    ) {
        viewModelScope.launch {
            runCatching {
                val targetSubjectId = ensureTargetSubjectId(subjectId)
                val lang = preferences.value.language
                val stamp = java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.US).format(java.util.Date())
                val title = if (lang == AppLanguage.AR) "ملاحظة سريعة $stamp" else "QuickNote $stamp"
                val (fileId, targetFile) = storageManager.allocateGeneratedPdfFile("qnote")
                val pages = NotebookPdfGenerator.createQuickNotePdf(
                    targetFile = targetFile,
                    template = NotebookPaperTemplate.DOTTED,
                    paperColor = NotebookPaperColor.WHITE
                )
                registerGeneratedPdfDocument(
                    subjectId = targetSubjectId,
                    fileId = fileId,
                    targetFile = targetFile,
                    displayName = title,
                    pageCount = pages,
                    documentKind = "QUICK_NOTE",
                    openImmediately = openImmediately
                )
            }.onFailure { err ->
                _workspace.update { it.copy(statusBannerMessage = err.localizedMessage) }
            }
        }
    }

    fun createWhiteboard(
        subjectId: String? = null,
        title: String = "",
        template: NotebookPaperTemplate = NotebookPaperTemplate.DOTTED,
        paperColor: NotebookPaperColor = NotebookPaperColor.WHITE,
        openImmediately: Boolean = true
    ) {
        viewModelScope.launch {
            runCatching {
                val targetSubjectId = ensureTargetSubjectId(subjectId)
                val lang = preferences.value.language
                val stamp = java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.US).format(java.util.Date())
                val resolvedTitle = title.trim().ifBlank {
                    if (lang == AppLanguage.AR) "سبورة جديدة $stamp" else "Whiteboard $stamp"
                }
                val (fileId, targetFile) = storageManager.allocateGeneratedPdfFile("wboard")
                val pages = NotebookPdfGenerator.createWhiteboardPdf(
                    targetFile = targetFile,
                    template = template,
                    paperColor = paperColor,
                    pageCount = 1
                )
                registerGeneratedPdfDocument(
                    subjectId = targetSubjectId,
                    fileId = fileId,
                    targetFile = targetFile,
                    displayName = resolvedTitle,
                    pageCount = pages,
                    documentKind = "WHITEBOARD",
                    openImmediately = openImmediately
                )
            }.onFailure { err ->
                _workspace.update { it.copy(statusBannerMessage = err.localizedMessage) }
            }
        }
    }

    fun createNotebook(
        subjectId: String? = null,
        title: String,
        template: NotebookPaperTemplate = NotebookPaperTemplate.RULED,
        paperColor: NotebookPaperColor = NotebookPaperColor.WHITE,
        pageCount: Int = 5,
        openImmediately: Boolean = true
    ) {
        viewModelScope.launch {
            runCatching {
                val targetSubjectId = ensureTargetSubjectId(subjectId)
                val lang = preferences.value.language
                val stamp = java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.US).format(java.util.Date())
                val resolvedTitle = title.trim().ifBlank {
                    if (lang == AppLanguage.AR) "دفتر جديد $stamp" else "Notebook $stamp"
                }
                val (fileId, targetFile) = storageManager.allocateGeneratedPdfFile("nbk")
                val pages = NotebookPdfGenerator.createNotebookPdf(
                    targetFile = targetFile,
                    template = template,
                    paperColor = paperColor,
                    pageCount = pageCount
                )
                registerGeneratedPdfDocument(
                    subjectId = targetSubjectId,
                    fileId = fileId,
                    targetFile = targetFile,
                    displayName = resolvedTitle,
                    pageCount = pages,
                    documentKind = "NOTEBOOK",
                    openImmediately = openImmediately
                )
            }.onFailure { err ->
                _workspace.update { it.copy(statusBannerMessage = err.localizedMessage) }
            }
        }
    }

    fun importImagesAsPdf(
        context: Context,
        subjectId: String? = null,
        uris: List<Uri>,
        openImmediately: Boolean = true
    ) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            runCatching {
                val targetSubjectId = ensureTargetSubjectId(subjectId)
                val lang = preferences.value.language
                val stamp = java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.US).format(java.util.Date())
                val title = if (lang == AppLanguage.AR) {
                    if (uris.size == 1) "صورة دراسية $stamp" else "صور مجمّعة (${uris.size}) $stamp"
                } else {
                    if (uris.size == 1) "Study Image $stamp" else "Images (${uris.size}) $stamp"
                }
                val (fileId, targetFile) = storageManager.allocateGeneratedPdfFile("imgpdf")
                val written = NotebookPdfGenerator.createPdfFromImageUris(
                    context = context.applicationContext,
                    uris = uris,
                    targetFile = targetFile
                )
                if (written <= 0) {
                    storageManager.deleteLocalPdf(targetFile.absolutePath)
                    throw IllegalStateException(
                        if (lang == AppLanguage.AR) "تعذّر قراءة الصور المختارة." else "Could not decode selected images."
                    )
                }
                registerGeneratedPdfDocument(
                    subjectId = targetSubjectId,
                    fileId = fileId,
                    targetFile = targetFile,
                    displayName = title,
                    pageCount = written,
                    documentKind = "IMAGE",
                    openImmediately = openImmediately
                )
            }.onFailure { err ->
                _workspace.update { it.copy(statusBannerMessage = err.localizedMessage) }
            }
        }
    }

    // --- PDF FILE MANAGEMENT ---
    suspend fun inspectUrisForImport(
        context: Context,
        uris: List<Uri>
    ): List<PreparedImportFile> {
        val activeFiles = localDao.getAllActivePdfFilesSnapshot()
        return DuplicateFileDetector.inspectImportUris(
            context = context.applicationContext,
            uris = uris,
            allActiveFiles = activeFiles
        )
    }

    fun executePreparedImports(
        targetSubjectId: String,
        items: List<PreparedImportFile>
    ) {
        val actionable = items.filter { it.choice != DuplicateResolutionChoice.SKIP }
        if (actionable.isEmpty()) return

        viewModelScope.launch {
            val resolvedSubjectId = ensureTargetSubjectId(targetSubjectId)
            val reqKey = "ingest:$resolvedSubjectId"
            if (!requestCoordinator.tryAcquire(reqKey)) return@launch
            try {
                // 1. Process explicit overwrites first (replacing exact target document ID)
                val overwrites = actionable.filter {
                    it.choice == DuplicateResolutionChoice.OVERWRITE_EXISTING && it.existingDuplicate != null
                }
                for (item in overwrites) {
                    val dup = item.existingDuplicate ?: continue
                    if (dup.subjectId != resolvedSubjectId) {
                        val targetFiles = localDao.getPdfFiles(resolvedSubjectId)
                        val nextOrder = (targetFiles.maxOfOrNull { it.sortOrder } ?: -1) + 1
                        localDao.movePdfFileToSubject(dup.id, resolvedSubjectId, nextOrder)
                        localDao.movePdfPagesToSubject(dup.id, resolvedSubjectId)
                        localDao.movePdfChunksToSubject(dup.id, resolvedSubjectId)
                        localDao.movePdfAnnotationsToSubject(dup.id, resolvedSubjectId)
                        localDao.movePdfReadingPositionToSubject(dup.id, resolvedSubjectId)
                        if (dup.subjectId != com.example.data.local.UNFILED_SUBJECT_ID && dup.subjectId.isNotBlank()) {
                            runCatching { cloudRepo.invalidateSubjectAnalysisCache(dup.subjectId) }
                            val remaining = localDao.getPdfFiles(dup.subjectId)
                            runCatching {
                                cloudRepo.updateSubjectProgress(
                                    subjectId = dup.subjectId,
                                    fileCount = remaining.size,
                                    totalPages = remaining.sumOf { it.pageCount }
                                )
                            }
                        }
                    }
                    runIngestIntoSubjectLocked(
                        subjectId = resolvedSubjectId,
                        uris = listOf(item.uri),
                        replaceFileId = dup.id,
                        allowDuplicateCopy = true,
                        overrideDisplayNamesByUri = emptyMap()
                    )
                }

                // 2. Process fresh files + numbered copies (`Lecture (2).pdf`, etc.)
                val remainingItems = actionable.filterNot {
                    it.choice == DuplicateResolutionChoice.OVERWRITE_EXISTING && it.existingDuplicate != null
                }
                if (remainingItems.isNotEmpty()) {
                    val overrideNames = remainingItems
                        .filter { it.choice == DuplicateResolutionChoice.KEEP_BOTH_NUMBERED && it.existingDuplicate != null }
                        .associate { it.uri.toString() to it.suggestedNumberedName }
                    runIngestIntoSubjectLocked(
                        subjectId = resolvedSubjectId,
                        uris = remainingItems.map { it.uri },
                        replaceFileId = null,
                        allowDuplicateCopy = true,
                        overrideDisplayNamesByUri = overrideNames
                    )
                }
            } finally {
                requestCoordinator.release(reqKey)
                _workspace.update { it.copy(ingestionProgress = null) }
            }
        }
    }

    fun ingestPdfsForSubject(
        subjectId: String,
        uris: List<Uri>,
        replaceFileId: String? = null,
        allowDuplicateCopy: Boolean = false,
        overrideDisplayNamesByUri: Map<String, String> = emptyMap()
    ) {
        if (uris.isEmpty()) return
        val reqKey = "ingest:$subjectId"
        if (!requestCoordinator.tryAcquire(reqKey)) return
        pdfIngestionJob = viewModelScope.launch {
            try {
                runIngestIntoSubjectLocked(
                    subjectId = subjectId,
                    uris = uris,
                    replaceFileId = replaceFileId,
                    allowDuplicateCopy = allowDuplicateCopy,
                    overrideDisplayNamesByUri = overrideDisplayNamesByUri
                )
            } finally {
                requestCoordinator.release(reqKey)
                _workspace.update { it.copy(ingestionProgress = null) }
            }
        }
    }

    private suspend fun runIngestIntoSubjectLocked(
        subjectId: String,
        uris: List<Uri>,
        replaceFileId: String?,
        allowDuplicateCopy: Boolean,
        overrideDisplayNamesByUri: Map<String, String>
    ) {
        val lang = preferences.value.language
        val selectedModel = preferences.value.selectedModel
        val online = networkMonitor.isCurrentlyOnline()
        val previousFileBeforeReplace = replaceFileId
            ?.takeIf { it.isNotBlank() }
            ?.let { localDao.getPdfFileById(it) }
        val summary: IngestionSummary = ingestionEngine.ingestPdfs(
            subjectId = subjectId,
            uris = uris,
            isOnline = online,
            language = lang,
            selectedModel = selectedModel,
            replaceFileId = replaceFileId,
            allowDuplicateCopy = allowDuplicateCopy,
            overrideDisplayNamesByUri = overrideDisplayNamesByUri,
            onProgress = { progress ->
                _workspace.update { it.copy(ingestionProgress = progress) }
            }
        )

        val allFiles = localDao.getPdfFiles(subjectId)
        val allPages = localDao.getPagesForSubject(subjectId)
        if (summary.succeededCount > 0) {
            if (previousFileBeforeReplace != null && !replaceFileId.isNullOrBlank()) {
                val updatedFile = allFiles.firstOrNull { it.id == replaceFileId }
                    ?: localDao.getPdfFileById(replaceFileId)
                if (updatedFile != null) {
                    val transition = DocumentVersionTransition(
                        documentId = replaceFileId,
                        subjectId = subjectId,
                        previousFingerprint = previousFileBeforeReplace.contentHash,
                        newFingerprint = updatedFile.contentHash,
                        previousFileName = previousFileBeforeReplace.displayName,
                        newFileName = updatedFile.displayName
                    )
                    val lifecycle = knowledgeLifecycleManager
                    if (lifecycle != null) {
                        lifecycle.purgeStaleDerivedKnowledgeAfterReplacement(transition)
                    } else if (transition.contentChanged) {
                        cloudRepo.deleteChunkEmbeddingsForDocument(replaceFileId)
                        cloudRepo.deleteDocumentAiMemory(replaceFileId)
                        docIntelligenceDao?.deleteDocumentIntelligenceAtomically(replaceFileId)
                    }
                }
            }
            cloudRepo.invalidateSubjectAnalysisCache(subjectId)
            if (!isUnfiledSubject(subjectId)) {
                val updatedHash = ContentHashUtil.computeMaterialHash(allFiles, allPages, scopeFileId = null)
                val existingMemory = SubjectMemoryData.fromEntity(cloudRepo.getSubjectMemory(subjectId))
                val refreshedMemory = SubjectMemoryEngine.mergeFromModeResult(
                    existing = existingMemory,
                    subjectId = subjectId,
                    materialHash = updatedHash,
                    modeKey = "INGESTION",
                    resultContent = "",
                    pages = allPages
                )
                cloudRepo.saveSubjectMemory(refreshedMemory.toEntity())
            }
        }

        val totalPages = allFiles.sumOf { it.pageCount }
        val currentSubject = currentSubjectsList().firstOrNull { it.id == subjectId }
        if (subjectId != com.example.data.local.UNFILED_SUBJECT_ID) {
            val progressPct = computeSubjectProgress(
                files = allFiles,
                existingPct = currentSubject?.progressPercent ?: 0
            )
            cloudRepo.updateSubjectProgress(
                subjectId = subjectId,
                fileCount = allFiles.size,
                totalPages = totalPages,
                progressPercent = progressPct
            )
            if (summary.succeededCount > 0 && currentSubject != null) {
                val detail = if (lang == AppLanguage.AR) {
                    "تم رفع ومعالجة ${summary.succeededCount} ملف دراسي (${summary.totalPagesAdded} صفحة)"
                } else {
                    "Uploaded & indexed ${summary.succeededCount} study file(s) (${summary.totalPagesAdded} pages)"
                }
                cloudRepo.recordActivity(subjectId, currentSubject.title, "UPLOAD", detail)
            }
        }
        if (summary.succeededCount > 0) {
            onLocalDataMutated()
        }

        var uploadedTargetId: String? = null
        if (_workspace.value.activeSubjectId == subjectId) {
            val targetFile = if (replaceFileId != null) {
                allFiles.firstOrNull { it.id == replaceFileId }
            } else {
                allFiles.lastOrNull()
            }
            if (targetFile != null) {
                uploadedTargetId = targetFile.id
                selectPdfFile(targetFile.id, 1)
            }
        }

        val failNotice = if (summary.failedFiles.isNotEmpty()) {
            summary.failedFiles.joinToString("\n") { (name, reason) ->
                val readable = when {
                    reason.contains("PASSWORD_PROTECTED") ->
                        if (lang == AppLanguage.AR) "محمي بكلمة مرور" else "Password-protected"
                    else ->
                        if (lang == AppLanguage.AR) "ملف تالف أو غير صالح" else "Corrupted or unreadable"
                }
                "$name: $readable"
            }
        } else null

        val ocrNotice = summary.ocrFailure?.let { err ->
            formatDetailedError(
                err,
                fallbackAr = "تم استيراد الملف بنجاح، لكن تعذّر تشغيل OCR التلقائي للصفحات المصوّرة.",
                fallbackEn = "File imported, but automatic Vision OCR could not process scanned pages."
            )
        }
        val combinedNotice = listOfNotNull(failNotice, ocrNotice)
            .filter { it.isNotBlank() }
            .joinToString("\n\n")
            .ifBlank { null }

        refreshExtractionReport(subjectId)
        if (summary.succeededCount > 0) {
            refreshDocumentIntelligenceStructure(subjectId, forceRebuild = true)
        }
        _workspace.update {
            it.copy(
                ingestionProgress = null,
                statusBannerMessage = combinedNotice
            )
        }
        if (summary.succeededCount > 0) {
            val autoTargetFile = if (replaceFileId != null) {
                allFiles.firstOrNull { it.id == replaceFileId }
            } else {
                allFiles.lastOrNull()
            }
            if (autoTargetFile != null) {
                val bgCtx = appContext
                if (!online) {
                    docIntelligenceDao?.upsertProcessingJob(
                        com.example.data.local.DocumentProcessingJobEntity(
                            documentId = autoTargetFile.id,
                            subjectId = subjectId,
                            documentName = autoTargetFile.displayName,
                            documentFingerprint = autoTargetFile.contentHash,
                            currentStage = com.example.data.local.PageProcessingStage.REGISTERED,
                            status = "PENDING",
                            totalPages = autoTargetFile.pageCount.coerceAtLeast(1),
                            completedPages = 0
                        )
                    )
                }
                if (bgCtx != null) {
                    val payload = org.json.JSONObject().apply {
                        put("languageCode", lang.code)
                        put("modelId", selectedModel.modelId)
                        put("forceRebuild", replaceFileId != null)
                    }
                    com.example.domain.background.BackgroundTaskCoordinator.enqueueOrAttachTask(
                        context = bgCtx,
                        request = com.example.domain.background.BackgroundTaskRequest(
                            ownerUserId = backgroundOwnerUserId,
                            taskType = com.example.data.local.BackgroundTaskType.KNOWLEDGE_MAP_INDEX,
                            subjectId = subjectId,
                            documentId = autoTargetFile.id,
                            documentName = autoTargetFile.displayName,
                            scopeKey = if (replaceFileId != null) "rebuild" else "resume",
                            titleAr = "تحليل وفهرسة: ${autoTargetFile.displayName}",
                            titleEn = "Analyze & index: ${autoTargetFile.displayName}",
                            initialStageAr = if (online) {
                                "جارٍ بدء التحليل والفهرسة تلقائياً في الخلفية..."
                            } else {
                                "قيد الانتظار — سيبدأ التحليل تلقائياً عند توفر الاتصال..."
                            },
                            initialStageEn = if (online) {
                                "Starting automatic analysis & indexing in background..."
                            } else {
                                "Waiting — analysis will start automatically when online..."
                            },
                            payloadJson = payload.toString(),
                            totalItems = autoTargetFile.pageCount.coerceAtLeast(1),
                            requiresNetwork = true
                        ),
                        language = lang
                    )
                } else if (online && _workspace.value.activeSubjectId == subjectId) {
                    buildOrResumeDocumentKnowledgeMap(
                        pdfFileId = uploadedTargetId ?: autoTargetFile.id,
                        forceRebuild = replaceFileId != null
                    )
                }
            }
        }
    }

    fun renamePdfFile(pdfFileId: String, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val existing = localDao.getPdfFileById(pdfFileId)
            val normalized = FileNameUtils.preserveExtensionOnRename(
                oldFileName = existing?.displayName.orEmpty(),
                newInput = clean,
                defaultExtension = ".pdf"
            )
            localDao.renamePdfFile(pdfFileId, normalized)
            localDao.updatePagesFileName(pdfFileId, normalized)
            localDao.updateChunksFileName(pdfFileId, normalized)
        }
    }

    fun movePdfToSubject(pdfFile: PdfFileEntity, targetSubjectId: String) {
        if (pdfFile.subjectId == targetSubjectId) return
        viewModelScope.launch {
            val sourceSubjectId = pdfFile.subjectId
            val targetFiles = localDao.getPdfFiles(targetSubjectId)
            val nextOrder = (targetFiles.maxOfOrNull { it.sortOrder } ?: -1) + 1
            localDao.movePdfFileToSubject(pdfFile.id, targetSubjectId, nextOrder)
            localDao.movePdfPagesToSubject(pdfFile.id, targetSubjectId)
            localDao.movePdfChunksToSubject(pdfFile.id, targetSubjectId)
            localDao.movePdfAnnotationsToSubject(pdfFile.id, targetSubjectId)
            localDao.movePdfReadingPositionToSubject(pdfFile.id, targetSubjectId)
            if (sourceSubjectId != com.example.data.local.UNFILED_SUBJECT_ID && sourceSubjectId.isNotBlank()) {
                runCatching { cloudRepo.invalidateSubjectAnalysisCache(sourceSubjectId) }
                val remaining = localDao.getPdfFiles(sourceSubjectId)
                runCatching {
                    cloudRepo.updateSubjectProgress(
                        subjectId = sourceSubjectId,
                        fileCount = remaining.size,
                        totalPages = remaining.sumOf { it.pageCount }
                    )
                }
            }
            if (targetSubjectId != com.example.data.local.UNFILED_SUBJECT_ID && targetSubjectId.isNotBlank()) {
                runCatching { cloudRepo.invalidateSubjectAnalysisCache(targetSubjectId) }
                val updatedTarget = localDao.getPdfFiles(targetSubjectId)
                runCatching {
                    cloudRepo.updateSubjectProgress(
                        subjectId = targetSubjectId,
                        fileCount = updatedTarget.size,
                        totalPages = updatedTarget.sumOf { it.pageCount }
                    )
                }
            }
            onLocalDataMutated()
            val lang = preferences.value.language
            val destLabel = if (targetSubjectId == com.example.data.local.UNFILED_SUBJECT_ID) {
                if (lang == AppLanguage.AR) "غير موزع" else "Unfiled"
            } else {
                currentSubjectsList().firstOrNull { it.id == targetSubjectId }?.title
                    ?: if (lang == AppLanguage.AR) "المادة" else "Subject"
            }
            _workspace.update {
                it.copy(
                    statusBannerMessage = if (lang == AppLanguage.AR) {
                        "تم نقل «${pdfFile.displayName}» إلى «$destLabel»."
                    } else {
                        "Moved \"${pdfFile.displayName}\" to \"$destLabel\"."
                    }
                )
            }
        }
    }

    fun reorderPdfFile(subjectId: String, pdfFileId: String, moveUp: Boolean) {
        viewModelScope.launch {
            val list = localDao.getPdfFiles(subjectId).toMutableList()
            val idx = list.indexOfFirst { it.id == pdfFileId }
            if (idx < 0) return@launch
            val targetIdx = if (moveUp) idx - 1 else idx + 1
            if (targetIdx !in list.indices) return@launch
            val item = list.removeAt(idx)
            list.add(targetIdx, item)
            list.forEachIndexed { order, entity ->
                localDao.updatePdfSortOrder(entity.id, order)
            }
        }
    }

    fun setPdfOrder(subjectId: String, orderedIds: List<String>) {
        if (orderedIds.isEmpty()) return
        viewModelScope.launch {
            val existing = localDao.getPdfFiles(subjectId)
            if (existing.isEmpty()) return@launch
            val existingById = existing.associateBy { it.id }
            val reordered = buildList {
                orderedIds.forEach { id -> existingById[id]?.let(::add) }
                val seen = orderedIds.toSet()
                existing.forEach { entity -> if (entity.id !in seen) add(entity) }
            }
            reordered.forEachIndexed { order, entity ->
                localDao.updatePdfSortOrder(entity.id, order)
            }
        }
    }

    fun deletePdfFile(subjectId: String, pdfFile: PdfFileEntity) {
        movePdfToTrash(subjectId, pdfFile)
    }

    fun movePdfToTrash(subjectId: String, pdfFile: PdfFileEntity) {
        viewModelScope.launch {
            pageRenderer.closeSession(File(pdfFile.localPath))
            localDao.setPdfTrashed(pdfFile.id, isTrashed = true, trashedAtMillis = System.currentTimeMillis())
            val remaining = localDao.getPdfFiles(subjectId)
            if (subjectId != com.example.data.local.UNFILED_SUBJECT_ID) {
                cloudRepo.invalidateSubjectAnalysisCache(subjectId)
                cloudRepo.updateSubjectProgress(
                    subjectId = subjectId,
                    fileCount = remaining.size,
                    totalPages = remaining.sumOf { it.pageCount }
                )
            }
            if (_workspace.value.selectedPdfFileId == pdfFile.id) {
                val next = remaining.firstOrNull()
                if (next != null) {
                    selectPdfFile(next.id, pageNumber = null, isExplicitNavigation = true)
                } else {
                    _workspace.update {
                        it.copy(
                            selectedPdfFileId = null,
                            renderedBitmap = null,
                            currentPageEntity = null
                        )
                    }
                }
            }
            if (_workspace.value.scopeFileId == pdfFile.id) {
                _workspace.update { it.copy(scopeFileId = null) }
            }
            val lang = preferences.value.language
            _workspace.update {
                it.copy(
                    statusBannerMessage = if (lang == AppLanguage.AR) {
                        "تم نقل \"${pdfFile.displayName}\" إلى سلة المحذوفات."
                    } else {
                        "Moved \"${pdfFile.displayName}\" to Trash."
                    }
                )
            }
        }
    }

    fun restorePdfFromTrash(pdfFile: PdfFileEntity) {
        viewModelScope.launch {
            localDao.setPdfTrashed(pdfFile.id, isTrashed = false, trashedAtMillis = 0L)
            if (pdfFile.subjectId != com.example.data.local.UNFILED_SUBJECT_ID) {
                cloudRepo.invalidateSubjectAnalysisCache(pdfFile.subjectId)
                val updated = localDao.getPdfFiles(pdfFile.subjectId)
                cloudRepo.updateSubjectProgress(
                    subjectId = pdfFile.subjectId,
                    fileCount = updated.size,
                    totalPages = updated.sumOf { it.pageCount }
                )
            }
            val lang = preferences.value.language
            _workspace.update {
                it.copy(
                    statusBannerMessage = if (lang == AppLanguage.AR) {
                        "تمت استعادة \"${pdfFile.displayName}\" بنجاح."
                    } else {
                        "Restored \"${pdfFile.displayName}\"."
                    }
                )
            }
        }
    }

    fun permanentlyDeletePdf(pdfFile: PdfFileEntity) {
        viewModelScope.launch {
            val lifecycle = knowledgeLifecycleManager
            if (lifecycle != null) {
                lifecycle.permanentlyPurgeDocument(
                    documentId = pdfFile.id,
                    subjectId = pdfFile.subjectId,
                    contentHash = pdfFile.contentHash,
                    onBeforeRowDelete = {
                        readingPositionRepository.clearForDocument(pdfFile.id)
                        pageRenderer.closeSession(File(pdfFile.localPath))
                        storageManager.deleteLocalPdf(pdfFile.localPath)
                    }
                )
                cloudRepo.deleteDocumentAiMemory(pdfFile.id)
            } else {
                readingPositionRepository.clearForDocument(pdfFile.id)
                pageRenderer.closeSession(File(pdfFile.localPath))
                storageManager.deleteLocalPdf(pdfFile.localPath)
                cloudRepo.deleteChunkEmbeddingsForDocument(pdfFile.id)
                docIntelligenceDao?.deleteDocumentIntelligenceAtomically(pdfFile.id)
                localDao.deletePdfFile(pdfFile.id)
                cloudRepo.deleteDocumentAiMemory(pdfFile.id)
            }
            prefsRepo.addDeletedPdfTombstones(listOf(pdfFile.id))
            onLocalDataMutated()
        }
    }

    fun emptyPdfTrash() {
        viewModelScope.launch {
            val trashed = localDao.getTrashedPdfFiles()
            val lifecycle = knowledgeLifecycleManager
            trashed.forEach { file ->
                if (lifecycle != null) {
                    lifecycle.permanentlyPurgeDocument(
                        documentId = file.id,
                        subjectId = file.subjectId,
                        contentHash = file.contentHash,
                        onBeforeRowDelete = {
                            readingPositionRepository.clearForDocument(file.id)
                            pageRenderer.closeSession(File(file.localPath))
                            storageManager.deleteLocalPdf(file.localPath)
                        }
                    )
                    cloudRepo.deleteDocumentAiMemory(file.id)
                } else {
                    readingPositionRepository.clearForDocument(file.id)
                    pageRenderer.closeSession(File(file.localPath))
                    storageManager.deleteLocalPdf(file.localPath)
                    cloudRepo.deleteChunkEmbeddingsForDocument(file.id)
                    docIntelligenceDao?.deleteDocumentIntelligenceAtomically(file.id)
                    localDao.deletePdfFile(file.id)
                    cloudRepo.deleteDocumentAiMemory(file.id)
                }
            }
            if (trashed.isNotEmpty()) {
                prefsRepo.addDeletedPdfTombstones(trashed.map { it.id })
                onLocalDataMutated()
            }
        }
    }

    /**
     * Subject-isolated or cross-subject unified search over active (non-trashed) materials.
     * Subject-scoped queries never leak chunks from other subjects; global queries always attach
     * subject, file, format, version fingerprint, page, and section provenance.
     */
    suspend fun searchUnifiedKnowledge(
        query: String,
        filter: KnowledgeSearchFilter = KnowledgeSearchFilter()
    ): UnifiedKnowledgeSearchResult = withContext(Dispatchers.IO) {
        val activeFiles = localDao.getAllActivePdfFilesSnapshot()
        val activeFilesById = activeFiles.associateBy { it.id }
        val subjectTitlesById = currentSubjectsList().associate { it.id to it.title }
        val chunks = when (val scope = filter.scope) {
            is KnowledgeQueryScope.SubjectOnly -> localDao.getActiveChunksForSubject(scope.subjectId)
            is KnowledgeQueryScope.SpecificFile -> localDao.getActiveChunksForSubject(scope.subjectId)
            is KnowledgeQueryScope.AllSubjectsGlobal -> localDao.getAllActiveChunksForGlobalSearch()
        }
        val semanticChunks = when (val scope = filter.scope) {
            is KnowledgeQueryScope.SubjectOnly -> docIntelligenceDao?.getSemanticChunksForSubject(scope.subjectId).orEmpty()
            is KnowledgeQueryScope.SpecificFile -> docIntelligenceDao?.getSemanticChunksForDocument(scope.fileId).orEmpty()
            is KnowledgeQueryScope.AllSubjectsGlobal -> docIntelligenceDao?.getAllActiveSemanticChunksForGlobalSearch().orEmpty()
        }
        UnifiedKnowledgeSearchEngine.search(
            query = query,
            filter = filter,
            allActiveChunks = chunks,
            activeFilesById = activeFilesById,
            subjectTitlesById = subjectTitlesById,
            semanticChunks = semanticChunks
        )
    }

    private val _globalSearchResults = MutableStateFlow<UnifiedKnowledgeSearchResult?>(null)
    val globalSearchResults: StateFlow<UnifiedKnowledgeSearchResult?> = _globalSearchResults.asStateFlow()

    private val _isGlobalSearching = MutableStateFlow(false)
    val isGlobalSearching: StateFlow<Boolean> = _isGlobalSearching.asStateFlow()

    private var globalSearchJob: Job? = null

    fun runGlobalUnifiedSearch(query: String) {
        val clean = query.trim()
        globalSearchJob?.cancel()
        if (clean.length < 2) {
            _globalSearchResults.value = null
            _isGlobalSearching.value = false
            return
        }
        globalSearchJob = viewModelScope.launch {
            _isGlobalSearching.value = true
            kotlinx.coroutines.delay(250L)
            try {
                val res = searchUnifiedKnowledge(
                    query = clean,
                    filter = KnowledgeSearchFilter(
                        scope = KnowledgeQueryScope.AllSubjectsGlobal,
                        topK = 20
                    )
                )
                _globalSearchResults.value = res
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(VM_TAG, "Global unified search failed", e)
                _globalSearchResults.value = null
            } finally {
                _isGlobalSearching.value = false
            }
        }
    }

    fun clearGlobalUnifiedSearch() {
        globalSearchJob?.cancel()
        _globalSearchResults.value = null
        _isGlobalSearching.value = false
    }

    fun openSubjectAtCitation(subjectId: String, fileId: String, pageNumber: Int) {
        openSubject(
            subjectId = subjectId,
            initialPdfFileId = fileId,
            initialPageNumber = pageNumber.coerceAtLeast(1)
        )
    }

    fun saveQaAsFlashcard(question: String, answer: String, sourceLabel: String = "") {
        val subjectId = _workspace.value.activeSubjectId ?: return
        if (question.isBlank() || answer.isBlank()) return
        val resolvedLabel = sourceLabel.ifBlank {
            val activeFileId = _workspace.value.scopeFileId ?: _workspace.value.selectedPdfFileId
            val activeFileName = subjectPdfFiles.value.firstOrNull { it.id == activeFileId }?.displayName
            com.example.domain.assistant.SmartTeacherEngine.formatFlashcardSourceLabel(
                citationFileName = null,
                citationPage = null,
                activeScopeFileName = activeFileName,
                isExplicitAllFiles = _workspace.value.isExplicitAllFilesScope,
                language = preferences.value.language
            )
        }
        onLocalDataMutated()
        viewModelScope.launch {
            val res = cloudRepo.addFlashcards(
                subjectId = subjectId,
                cards = listOf(Triple(question, answer, resolvedLabel))
            )
            val isAr = preferences.value.language == AppLanguage.AR
            _workspace.update {
                it.copy(
                    statusBannerMessage = if (res.isSuccess) {
                        if (isAr) "تم حفظ البطاقة في مراجعة المادة." else "Saved as flashcard."
                    } else {
                        if (isAr) "تعذّر حفظ البطاقة." else "Could not save flashcard."
                    }
                )
            }
        }
    }

    fun saveFlashcardsBatch(items: List<com.example.domain.assistant.StructuredQaItem>) {
        val subjectId = _workspace.value.activeSubjectId ?: return
        val valid = items.filter { it.question.isNotBlank() && it.answer.isNotBlank() }
        if (valid.isEmpty()) return
        val activeFileId = _workspace.value.scopeFileId ?: _workspace.value.selectedPdfFileId
        val activeFileName = subjectPdfFiles.value.firstOrNull { it.id == activeFileId }?.displayName
        val isAllFiles = _workspace.value.isExplicitAllFilesScope
        val triples = valid.map { qa ->
            val label = com.example.domain.assistant.SmartTeacherEngine.formatFlashcardSourceLabel(
                citationFileName = qa.sourceFileName.takeIf { it.isNotBlank() },
                citationPage = qa.sourcePage,
                activeScopeFileName = activeFileName,
                isExplicitAllFiles = isAllFiles,
                language = preferences.value.language
            )
            Triple(qa.question.trim(), qa.answer.trim(), label)
        }
        onLocalDataMutated()
        viewModelScope.launch {
            val res = cloudRepo.addFlashcards(subjectId = subjectId, cards = triples)
            val isAr = preferences.value.language == AppLanguage.AR
            _workspace.update {
                it.copy(
                    statusBannerMessage = if (res.isSuccess) {
                        if (isAr) "تم حفظ ${triples.size} بطاقات في مراجعة المادة." else "Saved ${triples.size} flashcards."
                    } else {
                        if (isAr) "تعذّر حفظ البطاقات." else "Could not save flashcards."
                    }
                )
            }
        }
    }

    /**
     * Explicit PDF Selection Comparison workflow: routes selected text, file name, page number,
     * and subject-scoped excerpts through CentralAssistantOrchestrator with COMPARE intent.
     */
    fun compareSelectedPdfSnippet(selectedText: String, fileName: String, pageNumber: Int) {
        val clean = selectedText.trim()
        if (clean.isEmpty()) return
        val isAr = preferences.value.language == AppLanguage.AR
        val prompt = if (isAr) {
            "قارن بين المفهوم/النص المحدد من ($fileName ص.$pageNumber) والمفاهيم المقابلة أو المرتبطة به في ملفات المادة، واعرض جدول مقارنة واضح مع أوجه الشبه والاختلاف والخلاصة."
        } else {
            "Compare the selected concept/excerpt from ($fileName p.$pageNumber) with related concepts in this subject's materials, and present a clear comparison table with criteria, differences, and a concise summary."
        }
        onLocalDataMutated()
        sendTutorQuestionInternal(
            questionText = prompt,
            snippetOverride = clean,
            intentOverride = AssistantIntentKind.COMPARE,
            selectedFileNameOverride = fileName,
            selectedPageOverride = pageNumber
        )
    }

    // --- BATCHED INTERACTIVE EXAM ENGINE (up to 100+ questions, resumable, crash-safe) ---

    private var batchedExamJob: Job? = null

    private fun examSessionsDir(): java.io.File? = appContext?.filesDir

    fun openBatchedExamSheet() {
        val activeSubj = _workspace.value.activeSubjectId
        _workspace.update {
            val safeActive = it.activeBatchedExam?.takeIf { s -> s.blueprint.subjectId == activeSubj }
            it.copy(showBatchedExamSheet = true, activeBatchedExam = safeActive, examBatchError = null)
        }
        refreshSavedBatchedExams(activeSubj)
    }

    fun closeBatchedExamSheet() {
        _workspace.update { it.copy(showBatchedExamSheet = false) }
    }

    fun refreshSavedBatchedExams(targetSubjectId: String? = _workspace.value.activeSubjectId) {
        val baseDir = examSessionsDir() ?: return
        val filterSubject = targetSubjectId?.takeIf { it.isNotBlank() }
        viewModelScope.launch(Dispatchers.IO) {
            val dir = java.io.File(baseDir, "interactive_exams")
            val loadedAll = if (dir.exists()) {
                dir.listFiles { f -> f.extension == "json" }
                    .orEmpty()
                    .mapNotNull { BatchedInteractiveExamEngine.loadSessionFromFile(it) }
                    .sortedByDescending { it.updatedAtMillis }
            } else emptyList()
            val isolated = if (filterSubject != null) {
                BatchedInteractiveExamEngine.filterSessionsForSubject(loadedAll, filterSubject).take(24)
            } else {
                emptyList()
            }
            _workspace.update { prev ->
                val currentSubject = prev.activeSubjectId
                val shouldApply = filterSubject == null || currentSubject == null || currentSubject == filterSubject
                if (!shouldApply) prev
                else {
                    val refreshedActive = prev.activeBatchedExam?.let { active ->
                        if (filterSubject != null && active.blueprint.subjectId != filterSubject) null
                        else isolated.firstOrNull { it.blueprint.examId == active.blueprint.examId } ?: active
                    }
                    prev.copy(
                        savedBatchedExams = isolated,
                        activeBatchedExam = refreshedActive
                    )
                }
            }
        }
    }

    private fun persistBatchedExamAsync(session: InteractiveExamSession) {
        val baseDir = examSessionsDir() ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { BatchedInteractiveExamEngine.saveSessionToFile(baseDir, session) }
        }
    }

    fun canRegenerateBatchedExam(session: InteractiveExamSession, subjectFiles: List<PdfFileEntity>): Boolean {
        val bp = session.blueprint
        if (bp.subjectId.isBlank() || subjectFiles.none { it.subjectId == bp.subjectId }) return false
        return BatchedInteractiveExamEngine.canRegenerate(
            session = session,
            subjectFiles = subjectFiles,
            hasIndexedChunksForScope = true
        )
    }

    fun deleteSavedBatchedExam(examId: String) {
        val baseDir = examSessionsDir() ?: return
        val activeSubject = _workspace.value.activeSubjectId
        viewModelScope.launch(Dispatchers.IO) {
            val match = _workspace.value.savedBatchedExams.firstOrNull { it.blueprint.examId == examId }
            if (match != null && activeSubject != null && match.blueprint.subjectId != activeSubject) return@launch
            BatchedInteractiveExamEngine.deleteSessionFromFile(baseDir, examId)
            _workspace.update { prev ->
                prev.copy(
                    savedBatchedExams = prev.savedBatchedExams.filterNot { it.blueprint.examId == examId },
                    activeBatchedExam = prev.activeBatchedExam?.takeIf { it.blueprint.examId != examId }
                )
            }
        }
    }

    fun regenerateBatchedExam(examId: String) {
        val previous = _workspace.value.savedBatchedExams.firstOrNull { it.blueprint.examId == examId }
            ?: _workspace.value.activeBatchedExam?.takeIf { it.blueprint.examId == examId }
            ?: return
        val isAr = preferences.value.language == AppLanguage.AR
        val activeSubject = _workspace.value.activeSubjectId
        if (!activeSubject.isNullOrBlank() && previous.blueprint.subjectId != activeSubject) return

        viewModelScope.launch {
            val subjectFiles = withContext(Dispatchers.IO) { localDao.getPdfFiles(previous.blueprint.subjectId) }
            val scopeId = previous.blueprint.scopeFileId
            val isAll = previous.blueprint.isExplicitAllFilesScope || scopeId.isNullOrBlank()
            val allChunks = withContext(Dispatchers.IO) {
                localDao.getActiveChunksForSubject(previous.blueprint.subjectId)
                    .filter { isAll || it.pdfFileId == scopeId }
            }
            val topics = docIntelligenceDao?.let { dao ->
                withContext(Dispatchers.IO) {
                    if (!isAll && !scopeId.isNullOrBlank()) dao.getTopicsForDocument(scopeId)
                    else emptyList()
                }
            }.orEmpty().map { it.title }
            val newBlueprint = BatchedInteractiveExamEngine.buildRegenerateBlueprint(
                previous = previous,
                subjectFiles = subjectFiles,
                availableEvidenceChunkCount = allChunks.size,
                topicTitles = topics
            )
            if (newBlueprint == null) {
                _workspace.update {
                    it.copy(
                        examBatchError = if (isAr) "تعذّر إعادة التوليد لأن ملف المصدر الأصلي لم يعد متاحاً."
                        else "Cannot regenerate because the original source file is no longer available."
                    )
                }
                return@launch
            }
            startBatchedInteractiveExam(
                subjectId = newBlueprint.subjectId,
                requestedCount = newBlueprint.totalTargetQuestions,
                scopeFileId = newBlueprint.scopeFileId,
                title = newBlueprint.title,
                isExplicitAllFilesScope = newBlueprint.isExplicitAllFilesScope,
                allowedQuestionTypes = newBlueprint.allowedQuestionTypes,
                difficultyPreset = newBlueprint.parsedDifficultyPreset
            )
        }
    }

    fun startBatchedInteractiveExam(
        subjectId: String,
        requestedCount: Int = 20,
        scopeFileId: String? = null,
        title: String = "",
        weakTopicsOnly: List<String> = emptyList(),
        isExplicitAllFilesScope: Boolean = scopeFileId.isNullOrBlank(),
        allowedQuestionTypes: List<String> = BatchedInteractiveExamEngine.SUPPORTED_QUESTION_TYPES,
        difficultyPreset: ExamDifficultyPreset = ExamDifficultyPreset.MIXED
    ) {
        val subject = resolveSubjectOrUnfiled(subjectId) ?: return
        val unfiledPinnedScopeId = if (isUnfiledSubject(subjectId)) {
            scopeFileId ?: _workspace.value.selectedPdfFileId
        } else {
            scopeFileId
        }
        val effectiveExplicitAll = if (isUnfiledSubject(subjectId)) false else isExplicitAllFilesScope
        batchedExamJob?.cancel()
        viewModelScope.launch {
            val isAr = preferences.value.language == AppLanguage.AR
            val subjectFiles = withContext(Dispatchers.IO) { localDao.getPdfFiles(subjectId) }
            val allKnownMap = if (!unfiledPinnedScopeId.isNullOrBlank() && subjectFiles.none { it.id == unfiledPinnedScopeId }) {
                val foreign = withContext(Dispatchers.IO) { localDao.getPdfFileById(unfiledPinnedScopeId) }
                if (foreign != null) mapOf(foreign.id to foreign.subjectId) else emptyMap()
            } else emptyMap()

            val validation = BatchedInteractiveExamEngine.validateSourceScope(
                subjectId = subjectId,
                scopeFileId = unfiledPinnedScopeId,
                isExplicitAllFiles = effectiveExplicitAll,
                subjectFiles = subjectFiles,
                allKnownFileSubjectMap = allKnownMap
            )
            if (validation !is ExamSourceValidationResult.Valid) {
                val errorText = when (validation) {
                    is ExamSourceValidationResult.CrossSubjectMismatch ->
                        if (isAr) "تم منع تعارض بين المواد: الملف لا ينتمي إلى هذه المادة." else "Cross-subject mismatch blocked: file does not belong to this subject."
                    is ExamSourceValidationResult.MissingSourceFile ->
                        if (isAr) "ملف المصدر المحدد غير موجود أو تم حذفه." else "The selected source file is missing or was deleted."
                    else ->
                        if (isAr) "أضف ملفات إلى هذه المادة أولاً لتوليد امتحان مسند بالمصادر." else "Add files to this subject first to generate a grounded exam."
                }
                _workspace.update {
                    it.copy(showBatchedExamSheet = true, examBatchError = errorText, isGeneratingExamBatch = false)
                }
                return@launch
            }

            val resolvedScopeId = validation.resolvedScopeFileId
            val allChunks = withContext(Dispatchers.IO) {
                localDao.getActiveChunksForSubject(subjectId)
                    .filter { resolvedScopeId == null || it.pdfFileId == resolvedScopeId }
            }
            val topics = if (weakTopicsOnly.isNotEmpty()) {
                weakTopicsOnly
            } else {
                val intelTopics = docIntelligenceDao?.let { dao ->
                    withContext(Dispatchers.IO) {
                        if (!resolvedScopeId.isNullOrBlank()) dao.getTopicsForDocument(resolvedScopeId)
                        else emptyList()
                    }
                }.orEmpty().map { it.title }
                intelTopics.ifEmpty { listOf(subject.title) }
            }
            val sourceLabel = if (validation.isExplicitAllFiles) {
                if (isAr) "كل ملفات المادة (${validation.matchedFiles.size})" else "All files (${validation.matchedFiles.size})"
            } else {
                validation.sourceScopeLabel
            }
            val blueprint = BatchedInteractiveExamEngine.buildBlueprint(
                subjectId = subjectId,
                scopeFileId = resolvedScopeId,
                title = title.ifBlank {
                    if (isAr) "امتحان ${subject.title} (${requestedCount.coerceIn(1, BatchedInteractiveExamEngine.MAX_QUESTIONS)} سؤال)"
                    else "${subject.title} Exam (${requestedCount.coerceIn(1, BatchedInteractiveExamEngine.MAX_QUESTIONS)} Q)"
                },
                requestedQuestions = requestedCount,
                topicTitles = topics,
                availableEvidenceChunkCount = allChunks.size,
                batchSize = BatchedInteractiveExamEngine.DEFAULT_BATCH_SIZE,
                sourceScopeLabel = sourceLabel,
                isExplicitAllFilesScope = validation.isExplicitAllFiles,
                allowedQuestionTypes = allowedQuestionTypes,
                difficultyPreset = difficultyPreset
            )
            val initialSession = InteractiveExamSession(blueprint = blueprint)
            examSessionsDir()?.let { baseDir ->
                withContext(Dispatchers.IO) {
                    runCatching { BatchedInteractiveExamEngine.saveSessionToFile(baseDir, initialSession) }
                }
            }
            _workspace.update {
                it.copy(
                    activeBatchedExam = initialSession,
                    savedBatchedExams = (listOf(initialSession) + it.savedBatchedExams.filterNot { s -> s.blueprint.examId == blueprint.examId })
                        .filter { s -> s.blueprint.subjectId == subjectId },
                    showBatchedExamSheet = true,
                    examBatchError = null
                )
            }
            generateNextExamBatch(weakTopicsFocus = weakTopicsOnly)
        }
    }

    fun generateNextExamBatch(weakTopicsFocus: List<String> = emptyList()) {
        val session = _workspace.value.activeBatchedExam ?: return
        if (_workspace.value.isGeneratingExamBatch) return
        val nextRange = BatchedInteractiveExamEngine.nextBatchRange(session) ?: return
        val subject = resolveSubjectOrUnfiled(session.blueprint.subjectId) ?: return
        val isAr = preferences.value.language == AppLanguage.AR

        if (!networkMonitor.isCurrentlyOnline()) {
            _workspace.update {
                it.copy(
                    isGeneratingExamBatch = false,
                    examBatchError = if (isAr) "لا يوجد اتصال بالإنترنت لتوليد دفعة الأسئلة التالية. تم حفظ تقدمك."
                    else "No internet connection to generate the next batch. Your progress is saved."
                )
            }
            return
        }

        // Persist synchronously-first and enqueue via Phase 1 WorkManager infrastructure for durable multi-batch execution
        val bgCtx = appContext
        if (bgCtx != null && session.blueprint.totalTargetQuestions >= 20) {
            viewModelScope.launch {
                val baseDir = examSessionsDir()
                if (baseDir != null) {
                    withContext(Dispatchers.IO) {
                        runCatching {
                            BatchedInteractiveExamEngine.saveSessionToFile(
                                baseDir,
                                session.copy(
                                    blueprint = session.blueprint.copy(
                                        generationStatus = ExamGenerationStatus.GENERATING.storageKey,
                                        lastGenerationError = ""
                                    )
                                )
                            )
                        }
                    }
                }
                val payload = org.json.JSONObject().apply {
                    put("examId", session.blueprint.examId)
                    put("subjectTitle", subject.title)
                    put("singleBatchOnly", false)
                    put("weakTopicsFocus", org.json.JSONArray(weakTopicsFocus))
                }
                val enqueued = runCatching {
                    com.example.domain.background.BackgroundTaskCoordinator.enqueueOrAttachTask(
                        context = bgCtx,
                        request = com.example.domain.background.BackgroundTaskRequest(
                            ownerUserId = backgroundOwnerUserId,
                            taskType = com.example.data.local.BackgroundTaskType.EXAM_BATCH_GENERATION,
                            subjectId = session.blueprint.subjectId,
                            documentId = session.blueprint.scopeFileId.orEmpty(),
                            documentName = session.blueprint.sourceScopeLabel.ifBlank { subject.title },
                            scopeKey = session.blueprint.examId,
                            titleAr = "توليد امتحان: ${session.blueprint.title}",
                            titleEn = "Generating exam: ${session.blueprint.title}",
                            initialStageAr = "جارٍ توليد الأسئلة في الخلفية...",
                            initialStageEn = "Generating exam questions in background...",
                            payloadJson = payload.toString(),
                            totalItems = session.blueprint.totalTargetQuestions,
                            requiresNetwork = true
                        ),
                        language = preferences.value.language
                    )
                }.isSuccess
                if (enqueued) {
                    _workspace.update {
                        it.copy(
                            isGeneratingExamBatch = true,
                            examBatchError = null,
                            activeBatchedExam = it.activeBatchedExam?.let { s ->
                                if (s.blueprint.examId == session.blueprint.examId) {
                                    s.copy(
                                        blueprint = s.blueprint.copy(
                                            generationStatus = ExamGenerationStatus.GENERATING.storageKey,
                                            lastGenerationError = ""
                                        )
                                    )
                                } else s
                            }
                        )
                    }
                    // Poll saved session file cleanly while background worker runs so UI shows live progress without blocking
                    batchedExamJob?.cancel()
                    batchedExamJob = viewModelScope.launch(Dispatchers.IO) {
                        val file = java.io.File(java.io.File(bgCtx.filesDir, "interactive_exams"), "${session.blueprint.examId}.json")
                        var attempts = 0
                        while (attempts < 180) {
                            kotlinx.coroutines.delay(1500L)
                            attempts++
                            val latest = BatchedInteractiveExamEngine.loadSessionFromFile(file) ?: break
                            val status = latest.blueprint.parsedGenerationStatus
                            _workspace.update { prev ->
                                val updatedActive = prev.activeBatchedExam?.let { cur ->
                                    if (cur.blueprint.examId == latest.blueprint.examId) {
                                        latest.copy(
                                            selectedAnswersByIndex = cur.selectedAnswersByIndex + latest.selectedAnswersByIndex,
                                            flaggedIndices = cur.flaggedIndices + latest.flaggedIndices,
                                            currentIndex = cur.currentIndex
                                        )
                                    } else cur
                                }
                                val stillBusy = status == ExamGenerationStatus.GENERATING
                                prev.copy(
                                    activeBatchedExam = updatedActive,
                                    isGeneratingExamBatch = stillBusy,
                                    examBatchError = latest.blueprint.lastGenerationError.takeIf { it.isNotBlank() && !stillBusy }
                                )
                            }
                            if (status != ExamGenerationStatus.GENERATING && status != ExamGenerationStatus.IDLE) {
                                refreshSavedBatchedExams(session.blueprint.subjectId)
                                break
                            }
                        }
                        _workspace.update { it.copy(isGeneratingExamBatch = false) }
                    }
                    return@launch
                }
            }
        }

        batchedExamJob?.cancel()
        batchedExamJob = viewModelScope.launch {
            _workspace.update { it.copy(isGeneratingExamBatch = true, examBatchError = null) }
            try {
                val batchSizeNeeded = (nextRange.last - nextRange.first + 1)
                    .coerceAtMost(BatchedInteractiveExamEngine.SUB_BATCH_MAX_SIZE)
                    .coerceIn(4, 15)
                val allChunks = withContext(Dispatchers.IO) {
                    localDao.getActiveChunksForSubject(session.blueprint.subjectId)
                        .filter { session.blueprint.scopeFileId.isNullOrBlank() || it.pdfFileId == session.blueprint.scopeFileId }
                }
                if (allChunks.isEmpty()) {
                    throw IllegalStateException(
                        if (isAr) "لا توجد مقاطع مفهرسة كافية لتوليد أسئلة مسندة. ارفع ملفات المادة أولاً."
                        else "No indexed study chunks available yet to generate grounded questions."
                    )
                }
                val batchIndex = (nextRange.first - 1) / BatchedInteractiveExamEngine.SUB_BATCH_MAX_SIZE
                val windowSize = 18.coerceAtMost(allChunks.size)
                val startOffset = (batchIndex * windowSize) % allChunks.size
                val rotatedChunks = (0 until windowSize).map { i -> allChunks[(startOffset + i) % allChunks.size] }
                val suppliedSources = rotatedChunks.map { it.fileName to it.pageNumber }.distinct()
                val difficulty = when (session.blueprint.parsedDifficultyPreset) {
                    ExamDifficultyPreset.EASY -> ExamDifficulty.EASY
                    ExamDifficultyPreset.MEDIUM -> ExamDifficulty.MEDIUM
                    ExamDifficultyPreset.HARD -> ExamDifficulty.HARD
                    ExamDifficultyPreset.MIXED -> when (batchIndex % 3) {
                        0 -> ExamDifficulty.MEDIUM
                        1 -> ExamDifficulty.EASY
                        else -> ExamDifficulty.HARD
                    }
                }
                val generated = aiService.generateQuiz(
                    subjectTitle = subject.title,
                    pdfSources = emptyList(),
                    pageSnapshots = emptyList(),
                    chunks = rotatedChunks,
                    questionCount = batchSizeNeeded,
                    language = preferences.value.language,
                    selectedModel = preferences.value.selectedModel,
                    difficulty = difficulty,
                    weakTopicsFocus = weakTopicsFocus
                )
                val allowedTypes = session.blueprint.allowedQuestionTypes.toSet()
                val mappedQuestions = generated.questions.mapIndexedNotNull { idx, q ->
                    if (allowedTypes.isNotEmpty() && q.type.name !in allowedTypes) return@mapIndexedNotNull null
                    val options = when (q.type) {
                        QuizQuestionType.TRUE_FALSE -> q.options.ifEmpty {
                            if (isAr) listOf("صحيح", "خطأ") else listOf("True", "False")
                        }
                        QuizQuestionType.MCQ -> q.options
                        else -> return@mapIndexedNotNull null
                    }
                    val correctIdx = options.indexOfFirst { it.trim().equals(q.correctAnswer.trim(), ignoreCase = true) }
                        .takeIf { it >= 0 } ?: 0
                    val (safeFile, safePage) = BatchedInteractiveExamEngine.sanitizeQuestionSource(
                        reportedFileName = q.fileName,
                        reportedPageNumber = q.pageNumber,
                        suppliedSources = suppliedSources
                    )
                    if (options.size < 2 || q.question.isBlank()) null
                    else InteractiveExamQuestion(
                        id = "bq_${session.blueprint.examId}_${nextRange.first + idx}_${java.util.UUID.randomUUID().toString().take(6)}",
                        index = nextRange.first + idx,
                        topicTitle = q.topicTag.ifBlank { subject.title },
                        questionText = q.question.trim(),
                        options = options,
                        correctOptionIndices = setOf(correctIdx),
                        explanation = q.explanation.trim(),
                        sourceFileName = safeFile,
                        sourcePageNumber = safePage,
                        selectionType = ExamQuestionSelectionType.SINGLE_CHOICE,
                        difficulty = when (difficulty) {
                            ExamDifficulty.EASY -> ExamQuestionDifficulty.EASY
                            ExamDifficulty.MEDIUM -> ExamQuestionDifficulty.MEDIUM
                            ExamDifficulty.HARD -> ExamQuestionDifficulty.HARD
                        },
                        questionType = q.type.name
                    )
                }

                val currentLatest = _workspace.value.activeBatchedExam ?: return@launch
                val updated = BatchedInteractiveExamEngine.appendBatch(currentLatest, mappedQuestions)
                val addedCount = updated.questions.size - currentLatest.questions.size
                _workspace.update {
                    it.copy(
                        activeBatchedExam = updated,
                        isGeneratingExamBatch = false,
                        examBatchError = if (addedCount == 0) {
                            if (isAr) "لم تتوفر أسئلة جديدة غير مكررة في هذه الدفعة. يمكنك حل الأسئلة المتاحة الآن."
                            else "No new unique questions were returned in this batch. You can proceed with the available questions."
                        } else null
                    )
                }
                persistBatchedExamAsync(updated)
                refreshSavedBatchedExams(updated.blueprint.subjectId)
            } catch (e: CancellationException) {
                _workspace.update { it.copy(isGeneratingExamBatch = false) }
                throw e
            } catch (e: Exception) {
                Log.e(VM_TAG, "Batched exam generation failed", e)
                _workspace.update {
                    it.copy(
                        isGeneratingExamBatch = false,
                        examBatchError = formatDetailedError(
                            e,
                            fallbackAr = "تعذّر توليد دفعة الأسئلة التالية. تقدمك محفوظ ويمكنك الاستئناف.",
                            fallbackEn = "Could not generate the next question batch. Your progress is saved."
                        )
                    )
                }
            }
        }
    }

    fun selectBatchedExamAnswer(questionIndex: Int, selectedIndices: Set<Int>) {
        val current = _workspace.value.activeBatchedExam ?: return
        val updated = BatchedInteractiveExamEngine.recordAnswer(current, questionIndex, selectedIndices)
        _workspace.update { it.copy(activeBatchedExam = updated) }
        persistBatchedExamAsync(updated)
    }

    fun toggleBatchedExamFlag(questionIndex: Int) {
        val current = _workspace.value.activeBatchedExam ?: return
        val updated = BatchedInteractiveExamEngine.toggleFlag(current, questionIndex)
        _workspace.update { it.copy(activeBatchedExam = updated) }
        persistBatchedExamAsync(updated)
    }

    fun navigateBatchedExamIndex(index: Int) {
        val current = _workspace.value.activeBatchedExam ?: return
        val clamped = index.coerceIn(0, (current.questions.size - 1).coerceAtLeast(0))
        val updated = current.copy(currentIndex = clamped, updatedAtMillis = System.currentTimeMillis())
        _workspace.update { it.copy(activeBatchedExam = updated) }
        persistBatchedExamAsync(updated)
    }

    fun submitBatchedExam() {
        val current = _workspace.value.activeBatchedExam ?: return
        val activeSubject = _workspace.value.activeSubjectId
        if (!activeSubject.isNullOrBlank() && current.blueprint.subjectId != activeSubject) return
        val graded = BatchedInteractiveExamEngine.submitAndGrade(current)
        _workspace.update { it.copy(activeBatchedExam = graded) }
        persistBatchedExamAsync(graded)
        refreshSavedBatchedExams(graded.blueprint.subjectId)
        onLocalDataMutated()
    }

    fun retestWeakBatchedExamTopics() {
        val current = _workspace.value.activeBatchedExam ?: return
        val weakTopics = current.weakTopicWrongCounts.entries
            .sortedByDescending { it.value }
            .map { it.key }
        if (weakTopics.isEmpty()) return
        startBatchedInteractiveExam(
            subjectId = current.blueprint.subjectId,
            requestedCount = (weakTopics.size * 5).coerceIn(10, 30),
            scopeFileId = current.blueprint.scopeFileId,
            title = if (preferences.value.language == AppLanguage.AR) "إعادة اختبار نقاط الضعف" else "Weak Topics Retest",
            weakTopicsOnly = weakTopics,
            isExplicitAllFilesScope = current.blueprint.isExplicitAllFilesScope || current.blueprint.scopeFileId.isNullOrBlank(),
            allowedQuestionTypes = current.blueprint.allowedQuestionTypes,
            difficultyPreset = current.blueprint.parsedDifficultyPreset
        )
    }

    fun resumeSavedBatchedExam(examId: String) {
        val activeSubject = _workspace.value.activeSubjectId
        val match = _workspace.value.savedBatchedExams.firstOrNull {
            it.blueprint.examId == examId && (activeSubject.isNullOrBlank() || it.blueprint.subjectId == activeSubject)
        } ?: return
        _workspace.update {
            it.copy(
                activeBatchedExam = match,
                showBatchedExamSheet = true,
                examBatchError = null
            )
        }
    }


    /**
     * Live stream of truthful 8-state [DocumentPipelineSnapshot] diagnostics for every active
     * file in [subjectId], exposing partial search readiness and real page counts immediately.
     */
    fun observeDocumentPipelineSnapshots(subjectId: String): Flow<List<DocumentPipelineSnapshot>> {
        val intelDao = docIntelligenceDao
        return if (intelDao == null) {
            localDao.observePdfFiles(subjectId).map { files ->
                files.map { file ->
                    DocumentPipelineStatusResolver.resolveSnapshot(
                        documentId = file.id,
                        subjectId = file.subjectId,
                        documentName = file.displayName,
                        filePageCount = file.pageCount
                    )
                }
            }
        } else {
            kotlinx.coroutines.flow.combine(
                localDao.observePdfFiles(subjectId),
                intelDao.observeProcessingJobsForSubject(subjectId),
                intelDao.observePageCheckpointsForSubject(subjectId),
                intelDao.observeCoverageForSubject(subjectId),
                backgroundTasks
            ) { files, jobs, checkpoints, coverages, tasks ->
                val jobsByDoc = jobs.associateBy { it.documentId }
                val checkpointsByDoc = checkpoints.groupBy { it.documentId }
                val coverageByDoc = coverages.associateBy { it.documentId }
                val latestTaskByDoc = tasks
                    .filter { it.subjectId == subjectId && it.documentId.isNotBlank() }
                    .groupBy { it.documentId }
                    .mapValues { (_, list) -> list.maxByOrNull { it.updatedAtMillis } }

                files.map { file ->
                    val task = latestTaskByDoc[file.id]
                    DocumentPipelineStatusResolver.resolveSnapshot(
                        documentId = file.id,
                        subjectId = file.subjectId,
                        documentName = file.displayName,
                        filePageCount = file.pageCount,
                        job = jobsByDoc[file.id],
                        checkpoints = checkpointsByDoc[file.id].orEmpty(),
                        coverage = coverageByDoc[file.id],
                        activeTaskStatus = task?.status,
                        activeTaskError = task?.errorMessage.orEmpty()
                    )
                }
            }
        }
    }

    /**
     * Aggregated live stream of truthful 8-state [DocumentPipelineSnapshot] diagnostics keyed by
     * `documentId` across every subject, powering Materials Library status badges and filters.
     */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun observeAllDocumentPipelineSnapshots(): Flow<Map<String, DocumentPipelineSnapshot>> {
        return subjectsState.flatMapLatest { state ->
            val userSubjectIds = (state as? DataUiState.Success)?.data?.map { it.id }.orEmpty()
            val subjectIds = (userSubjectIds + com.example.data.local.UNFILED_SUBJECT_ID).distinct()
            kotlinx.coroutines.flow.combine(subjectIds.map { observeDocumentPipelineSnapshots(it) }) { perSubjectLists ->
                buildMap {
                    perSubjectLists.forEach { list ->
                        list.forEach { snap -> put(snap.documentId, snap) }
                    }
                }
            }
        }
    }

    private var selectPdfPageJob: Job? = null
    private var scrollPageSettleJob: Job? = null
    private var lastCloudProgressSyncMs: Long = 0L

    // --- PDF VIEWER & PAGE RENDERING ---
    fun selectPdfFile(
        pdfFileId: String,
        pageNumber: Int? = null,
        isExplicitNavigation: Boolean = pageNumber != null
    ) {
        selectPdfPageJob?.cancel()
        scrollPageSettleJob?.cancel()
        selectPdfPageJob = viewModelScope.launch {
            val previousFileId = _workspace.value.selectedPdfFileId
            if (!previousFileId.isNullOrBlank() && previousFileId != pdfFileId) {
                readingPositionRepository.flushDocumentNow(previousFileId)
            }

            val file = withContext(Dispatchers.IO) { localDao.getPdfFileById(pdfFileId) } ?: return@launch
            val totalPages = file.pageCount.coerceAtLeast(1)
            val isSameFile = _workspace.value.selectedPdfFileId == pdfFileId

            val savedPosition = if (pageNumber == null) {
                readingPositionRepository.getPosition(
                    documentId = pdfFileId,
                    subjectId = file.subjectId,
                    fallbackLastReadPage = file.lastReadPage,
                    maxPageCount = totalPages
                )
            } else {
                val explicitClamped = pageNumber.coerceIn(1, totalPages)
                PdfReadingPositionEntity(
                    documentId = pdfFileId,
                    subjectId = file.subjectId,
                    pageNumber = explicitClamped,
                    visiblePageNumber = explicitClamped,
                    scrollOffsetPx = 0,
                    scrollOffsetFraction = 0f,
                    horizontalOffsetPx = 0,
                    zoomScale = 1f,
                    lastOpenedAtMillis = System.currentTimeMillis()
                )
            }

            val clampedPage = savedPosition.pageNumber.coerceIn(1, totalPages)
            val format = DocumentFormat.fromStored(file.docFormat)
            val restoreNonce = readingPositionRestoreNonceCounter.incrementAndGet()

            val navSnapshot = if (!isSameFile) {
                navStateController.onDocumentOpened(
                    documentId = pdfFileId,
                    initialPage = clampedPage,
                    pageCount = totalPages
                )
            } else if (isExplicitNavigation) {
                navStateController.requestExplicitNavigation(
                    documentId = pdfFileId,
                    targetPage = clampedPage,
                    pageCount = totalPages,
                    reason = com.example.domain.pdf.PdfNavigationReason.EXPLICIT_BUTTON
                )
            } else {
                navStateController.currentSnapshot()
            }

            // Native PDF pages are rendered & cached by PdfContinuousPageSurface via PdfPageRenderer,
            // and standalone IMAGE files are adaptively decoded (2048px -> 4096px) by ImageAndScanViewer.
            val needsFallbackBitmap = false

            _workspace.update {
                val isUnfiledFile = isUnfiledSubject(file.subjectId)
                val followOpenFileScope = isUnfiledFile || (!isSameFile && !it.isExplicitAllFilesScope)
                it.copy(
                    selectedPdfFileId = pdfFileId,
                    scopeFileId = if (followOpenFileScope || (it.scopeFileId.isNullOrBlank() && !it.isExplicitAllFilesScope)) pdfFileId else it.scopeFileId,
                    isExplicitAllFilesScope = if (isUnfiledFile) false else it.isExplicitAllFilesScope,
                    currentPageNumber = navSnapshot.authoritativePage,
                    explicitPageNavNonce = if (isExplicitNavigation || !isSameFile) navSnapshot.sequenceToken else it.explicitPageNavNonce,
                    activeReadingPosition = savedPosition,
                    readingPositionRestoreNonce = if (!isSameFile || pageNumber != null) restoreNonce else it.readingPositionRestoreNonce,
                    isRenderingPage = needsFallbackBitmap,
                    renderedBitmap = if (isSameFile) it.renderedBitmap else null,
                    selectionAiAction = if (isSameFile) it.selectionAiAction else null,
                    selectionAiSelectedText = if (isSameFile) it.selectionAiSelectedText else "",
                    selectionAiResult = if (isSameFile) it.selectionAiResult else "",
                    isRunningSelectionAi = if (isSameFile) it.isRunningSelectionAi else false,
                    selectionAiError = if (isSameFile) it.selectionAiError else null
                )
            }

            val pageEntity = withContext(Dispatchers.IO) {
                localDao.updateLastReadPage(pdfFileId, navSnapshot.authoritativePage)
                localDao.getPage(pdfFileId, navSnapshot.authoritativePage)
            }

            val bitmap = if (needsFallbackBitmap) {
                withContext(Dispatchers.IO) {
                    MultiFormatDocumentExtractor.decodeSampledImageBitmap(File(file.localPath), maxDimensionPx = 1440)
                }
            } else {
                null
            }

            if (navStateController.isAsyncSyncStillValid(pdfFileId, navSnapshot.authoritativePage, navSnapshot.sequenceToken)) {
                _workspace.update {
                    it.copy(
                        renderedBitmap = if (needsFallbackBitmap) bitmap else it.renderedBitmap,
                        isRenderingPage = false,
                        currentPageEntity = pageEntity
                    )
                }
            } else if (needsFallbackBitmap) {
                _workspace.update { it.copy(isRenderingPage = false) }
            }

            // Persist last read file & page + reading progress asynchronously (throttled when same file, skipped for virtual unfiled bucket)
            val sid = file.subjectId
            val nowMs = System.currentTimeMillis()
            if (!isUnfiledSubject(sid) && (!isSameFile || nowMs - lastCloudProgressSyncMs >= 10_000L)) {
                lastCloudProgressSyncMs = nowMs
                val allFiles = withContext(Dispatchers.IO) { localDao.getPdfFiles(sid) }
                val currentSubject = currentSubjectsList().firstOrNull { it.id == sid }
                val updatedPct = computeSubjectProgress(allFiles, currentSubject?.progressPercent ?: 0)
                cloudRepo.updateSubjectProgress(
                    subjectId = sid,
                    lastFileName = file.displayName,
                    lastPageRead = navSnapshot.authoritativePage,
                    progressPercent = updatedPct
                )
            }
        }
    }

    /**
     * Explicit page navigation (Next/Prev buttons, sidebar, citation jump):
     * issues a monotonic [PdfNavigationStateController] sequence token so stale passive
     * scroll callbacks from before/during the scroll are strictly rejected.
     */
    fun goToPage(pageNumber: Int) {
        val currentFileId = _workspace.value.selectedPdfFileId ?: return
        val totalPages = subjectPdfFiles.value
            .firstOrNull { it.id == currentFileId }
            ?.pageCount
            ?.coerceAtLeast(1)
            ?: Int.MAX_VALUE
        val navSnapshot = navStateController.requestExplicitNavigation(
            documentId = currentFileId,
            targetPage = pageNumber,
            pageCount = totalPages,
            reason = com.example.domain.pdf.PdfNavigationReason.EXPLICIT_BUTTON
        )
        _workspace.update {
            it.copy(
                currentPageNumber = navSnapshot.authoritativePage,
                explicitPageNavNonce = navSnapshot.sequenceToken
            )
        }
        scheduleSettledPageSync(
            pdfFileId = currentFileId,
            pageNumber = navSnapshot.authoritativePage,
            debounceMs = 180L,
            expectedToken = navSnapshot.sequenceToken
        )
    }

    fun onProgrammaticNavigationSettled(token: Long) {
        navStateController.confirmProgrammaticSettled(token)
    }

    fun onLayoutResizeAnchorLock(isResizing: Boolean) {
        navStateController.setResizeInProgress(isResizing)
    }

    fun onStylusWritingStateChanged(isWriting: Boolean) {
        navStateController.setStylusWritingActive(isWriting)
    }

    /**
     * Lightweight passive scroll synchronization when the user scrolls the continuous PDF viewer.
     * Guarded by [PdfNavigationStateController] so programmatic jumps, split-screen resizing,
     * and active stylus writing can NEVER be reverted by stale scroll callbacks.
     */
    fun onVisiblePageScrolled(pageNumber: Int) {
        val currentFileId = _workspace.value.selectedPdfFileId ?: return
        val acceptedPage = navStateController.onPassiveScrollCandidate(
            documentId = currentFileId,
            candidatePage = pageNumber
        ) ?: return
        if (_workspace.value.currentPageNumber == acceptedPage) return
        val currentToken = navStateController.sequenceToken
        _workspace.update { it.copy(currentPageNumber = acceptedPage) }
        scheduleSettledPageSync(
            pdfFileId = currentFileId,
            pageNumber = acceptedPage,
            debounceMs = 650L,
            expectedToken = currentToken
        )
    }

    private fun scheduleSettledPageSync(
        pdfFileId: String,
        pageNumber: Int,
        debounceMs: Long,
        expectedToken: Long
    ) {
        scrollPageSettleJob?.cancel()
        scrollPageSettleJob = viewModelScope.launch {
            delay(debounceMs)
            if (!navStateController.isAsyncSyncStillValid(pdfFileId, pageNumber, expectedToken)) {
                return@launch
            }
            if (_workspace.value.selectedPdfFileId != pdfFileId) return@launch
            val file = withContext(Dispatchers.IO) { localDao.getPdfFileById(pdfFileId) } ?: return@launch
            val clamped = pageNumber.coerceIn(1, file.pageCount.coerceAtLeast(1))
            val pageEntity = withContext(Dispatchers.IO) {
                if (file.lastReadPage != clamped) {
                    localDao.updateLastReadPage(pdfFileId, clamped)
                }
                localDao.getPage(pdfFileId, clamped)
            }
            if (navStateController.isAsyncSyncStillValid(pdfFileId, clamped, expectedToken) &&
                _workspace.value.selectedPdfFileId == pdfFileId &&
                _workspace.value.currentPageNumber == clamped
            ) {
                _workspace.update { it.copy(currentPageEntity = pageEntity) }
            }

            // Throttle Firestore subject progress writes to at most once every 12 seconds during reading (skip virtual unfiled bucket)
            val sid = file.subjectId
            val nowMs = System.currentTimeMillis()
            if (!isUnfiledSubject(sid) && nowMs - lastCloudProgressSyncMs >= 12_000L) {
                lastCloudProgressSyncMs = nowMs
                val allFiles = withContext(Dispatchers.IO) { localDao.getPdfFiles(sid) }
                val currentSubject = currentSubjectsList().firstOrNull { it.id == sid }
                val updatedPct = computeSubjectProgress(allFiles, currentSubject?.progressPercent ?: 0)
                cloudRepo.updateSubjectProgress(
                    subjectId = sid,
                    lastFileName = file.displayName,
                    lastPageRead = clamped,
                    progressPercent = updatedPct
                )
            }
        }
    }

    fun jumpToCitation(fileName: String, pageNumber: Int) {
        navigateToSourceAnchor(
            PdfSourceAnchor(
                documentName = fileName,
                pageNumber = pageNumber
            )
        )
    }

    /**
     * Precision AI Source Anchor Navigation:
     * 1. Resolves the exact target PDF document prioritizing `documentId` first, then `documentName`.
     * 2. Saves the user's current reading position (`previousReadingPosition`) so they can return with one tap.
     * 3. Resolves exact line bounding boxes via `PdfSourceNavigator.resolveAnchorAgainstMaterial`
     *    (or falls back honestly to `PAGE_APPROXIMATE` without inventing coordinates).
     * 4. Opens/switches to the target PDF page and triggers `activeSourceHighlight` to center & highlight the region.
     */
    fun navigateToSourceAnchor(anchor: PdfSourceAnchor) {
        viewModelScope.launch {
            val subjectId = _workspace.value.activeSubjectId ?: return@launch
            val files = subjectPdfFiles.value.ifEmpty { localDao.getPdfFiles(subjectId) }
            if (files.isEmpty()) return@launch

            val pages = withContext(Dispatchers.IO) { localDao.getPagesForSubject(subjectId) }
            val chunks = withContext(Dispatchers.IO) { localDao.getChunksForSubject(subjectId) }
            val resolvedAnchor = withContext(Dispatchers.Default) {
                PdfSourceNavigator.resolveAnchorAgainstMaterial(
                    anchor = anchor,
                    files = files,
                    pages = pages,
                    chunks = chunks
                )
            }

            val matchedFile = PdfSourceNavigator.resolveDocument(
                documentId = resolvedAnchor.documentId,
                documentName = resolvedAnchor.documentName,
                files = files
            ) ?: files.firstOrNull() ?: return@launch

            val currentFileId = _workspace.value.selectedPdfFileId
            val currentFile = files.firstOrNull { it.id == currentFileId }
            val currentPage = _workspace.value.currentPageNumber

            val previousEntry = if (currentFile != null &&
                (currentFile.id != matchedFile.id || currentPage != resolvedAnchor.pageNumber)
            ) {
                PdfNavigationUndoEntry(
                    documentId = currentFile.id,
                    documentName = currentFile.displayName,
                    pageNumber = currentPage,
                    zoomScale = 1f,
                    panOffsetX = 0f,
                    panOffsetY = 0f
                )
            } else {
                _workspace.value.previousReadingPosition
            }

            val finalAnchor = resolvedAnchor.copy(
                documentId = matchedFile.id,
                documentName = matchedFile.displayName,
                pageNumber = resolvedAnchor.pageNumber.coerceIn(1, matchedFile.pageCount.coerceAtLeast(1))
            )

            _workspace.update {
                it.copy(
                    selectedPdfFileId = matchedFile.id,
                    currentPageNumber = finalAnchor.pageNumber,
                    previousReadingPosition = previousEntry,
                    activeSourceHighlight = ActiveSourceHighlight(
                        anchor = finalAnchor,
                        previousPosition = previousEntry
                    )
                )
            }

            selectPdfFile(matchedFile.id, finalAnchor.pageNumber)
        }
    }

    fun dismissSourceHighlight() {
        _workspace.update { it.copy(activeSourceHighlight = null) }
    }

    fun returnToPreviousPdfPosition() {
        val prev = _workspace.value.previousReadingPosition ?: return
        _workspace.update {
            it.copy(
                previousReadingPosition = null,
                activeSourceHighlight = null
            )
        }
        selectPdfFile(prev.documentId, prev.pageNumber)
    }

    // --- PEN & ANNOTATION ACTIONS (Off-main-thread persistence + debounced backup sync) ---
    private var annotationSyncDebounceJob: Job? = null

    private fun scheduleDebouncedAnnotationMutationNotice() {
        annotationSyncDebounceJob?.cancel()
        annotationSyncDebounceJob = viewModelScope.launch {
            delay(2_000L)
            onLocalDataMutated()
        }
    }

    fun addPdfAnnotation(annotation: PdfPageAnnotation) {
        val repo = annotationRepository ?: return
        viewModelScope.launch(Dispatchers.IO) {
            repo.addAnnotation(annotation)
            scheduleDebouncedAnnotationMutationNotice()
        }
    }

    fun deletePdfAnnotations(annotations: List<PdfPageAnnotation>) {
        val repo = annotationRepository ?: return
        val fileId = _workspace.value.selectedPdfFileId ?: annotations.firstOrNull()?.pdfFileId ?: return
        viewModelScope.launch(Dispatchers.IO) {
            repo.deleteAnnotations(fileId, annotations)
            scheduleDebouncedAnnotationMutationNotice()
        }
    }

    fun replacePdfAnnotations(
        oldAnnotations: List<PdfPageAnnotation>,
        newAnnotations: List<PdfPageAnnotation>
    ) {
        val repo = annotationRepository ?: return
        val fileId = _workspace.value.selectedPdfFileId
            ?: oldAnnotations.firstOrNull()?.pdfFileId
            ?: newAnnotations.firstOrNull()?.pdfFileId
            ?: return
        viewModelScope.launch(Dispatchers.IO) {
            repo.replaceAnnotations(fileId, oldAnnotations, newAnnotations)
            scheduleDebouncedAnnotationMutationNotice()
        }
    }

    fun clearPageAnnotations(pageNumber: Int) {
        val repo = annotationRepository ?: return
        val fileId = _workspace.value.selectedPdfFileId ?: return
        viewModelScope.launch(Dispatchers.IO) {
            repo.clearPageAnnotations(fileId, pageNumber)
            scheduleDebouncedAnnotationMutationNotice()
        }
    }

    fun updatePenToolSettings(settings: PenToolSettings) {
        annotationRepository?.updateToolSettings(settings)
    }

    fun undoPdfAnnotation() {
        val repo = annotationRepository ?: return
        val fileId = _workspace.value.selectedPdfFileId ?: return
        viewModelScope.launch {
            repo.undo(fileId)
        }
    }

    fun redoPdfAnnotation() {
        val repo = annotationRepository ?: return
        val fileId = _workspace.value.selectedPdfFileId ?: return
        viewModelScope.launch {
            repo.redo(fileId)
        }
    }

    fun updatePdfAnnotation(annotation: PdfPageAnnotation) {
        val repo = annotationRepository ?: return
        viewModelScope.launch(Dispatchers.IO) {
            repo.updateAnnotation(annotation, recordUndo = true)
            scheduleDebouncedAnnotationMutationNotice()
        }
    }

    // --- PER-DOCUMENT PERSISTENT READING POSITION ---
    fun onReadingViewportChanged(
        documentId: String,
        subjectId: String,
        pageNumber: Int,
        visiblePageNumber: Int,
        scrollOffsetPx: Int,
        scrollOffsetFraction: Float,
        horizontalOffsetPx: Int,
        zoomScale: Float,
        immediate: Boolean = false
    ) {
        if (documentId.isBlank() || _workspace.value.selectedPdfFileId != documentId) return
        val position = PdfReadingPositionEntity(
            documentId = documentId,
            subjectId = subjectId,
            pageNumber = pageNumber.coerceAtLeast(1),
            visiblePageNumber = visiblePageNumber.coerceAtLeast(1),
            scrollOffsetPx = scrollOffsetPx.coerceAtLeast(0),
            scrollOffsetFraction = scrollOffsetFraction.coerceIn(0f, 1f),
            horizontalOffsetPx = horizontalOffsetPx,
            zoomScale = zoomScale.coerceIn(1f, 4f),
            lastOpenedAtMillis = System.currentTimeMillis()
        )
        if (immediate) {
            viewModelScope.launch {
                readingPositionRepository.savePositionNow(position)
            }
        } else {
            readingPositionRepository.scheduleDebouncedSave(position)
        }
    }

    fun flushPendingReadingPositions() {
        readingPositionRepository.flushAllPendingAsync()
        refreshEcosystemWidgetsAndShortcuts()
    }

    fun updateKnowledgeBasePosition(
        subjectId: String,
        documentId: String?,
        subTabKey: String,
        listPageNumber: Int,
        firstVisibleItemIndex: Int,
        firstVisibleItemScrollOffset: Int,
        lastOpenedTopicId: String,
        lastOpenedExplanationId: String,
        zoomScale: Float,
        immediate: Boolean
    ) {
        if (subjectId.isBlank()) return
        val scopeKey = com.example.data.local.KnowledgeBasePositionEntity.buildScopeKey(subjectId, documentId)
        val entry = com.example.data.local.KnowledgeBasePositionEntity(
            scopeKey = scopeKey,
            subjectId = subjectId,
            documentId = documentId?.trim().orEmpty(),
            subTabKey = subTabKey,
            listPageNumber = listPageNumber.coerceAtLeast(1),
            firstVisibleItemIndex = firstVisibleItemIndex.coerceAtLeast(0),
            firstVisibleItemScrollOffset = firstVisibleItemScrollOffset.coerceAtLeast(0),
            lastOpenedTopicId = lastOpenedTopicId,
            lastOpenedExplanationId = lastOpenedExplanationId,
            zoomScale = zoomScale.coerceIn(1f, 4f),
            lastReadAtMillis = System.currentTimeMillis()
        )
        _kbPositionsByScope.update { it + (scopeKey to entry) }
    }

    fun updateTopicReadingPosition(
        subjectId: String,
        documentId: String,
        topicId: String,
        explanationId: String,
        firstVisibleItemIndex: Int,
        firstVisibleItemScrollOffset: Int,
        scrollProgressFraction: Float,
        sectionId: String,
        sectionTitle: String,
        sectionIndex: Int,
        zoomScale: Float,
        immediate: Boolean
    ) {
        val topicKey = com.example.data.local.TopicReadingPositionEntity.buildTopicKey(
            documentId = documentId,
            topicId = topicId,
            explanationId = explanationId
        )
        val entry = com.example.data.local.TopicReadingPositionEntity(
            topicKey = topicKey,
            subjectId = subjectId,
            documentId = documentId,
            topicId = topicId,
            explanationId = explanationId,
            firstVisibleItemIndex = firstVisibleItemIndex.coerceAtLeast(0),
            firstVisibleItemScrollOffset = firstVisibleItemScrollOffset.coerceAtLeast(0),
            scrollProgressFraction = scrollProgressFraction.coerceIn(0f, 1f),
            sectionId = sectionId,
            sectionTitle = sectionTitle,
            sectionIndex = sectionIndex.coerceAtLeast(0),
            zoomScale = zoomScale.coerceIn(1f, 4f),
            lastReadAtMillis = System.currentTimeMillis()
        )
        _topicPositionsByKey.update { it + (topicKey to entry) }
    }

    // --- CONTEXTUAL PDF SELECTION AI ACTIONS (IN-PLACE WITHOUT LEAVING READER) ---
    fun dismissSelectionAiPopup() {
        selectionAiJob?.cancel()
        _workspace.update {
            it.copy(
                selectionAiAction = null,
                selectionAiSelectedText = "",
                selectionAiResult = "",
                isRunningSelectionAi = false,
                selectionAiError = null
            )
        }
    }

    fun runDocumentSelectionAiAction(
        action: PdfSelectionAiAction,
        selectedText: String,
        pageNumber: Int,
        surroundingPageText: String
    ) {
        val clean = selectedText.trim()
        if (clean.isEmpty()) return
        val fileId = _workspace.value.selectedPdfFileId ?: return
        val lang = preferences.value.language
        val model = preferences.value.selectedModel
        val docEntity = subjectPdfFiles.value.firstOrNull { it.id == fileId }
        val docName = docEntity?.displayName ?: "Document"

        selectionAiJob?.cancel()
        _workspace.update {
            it.copy(
                selectionAiAction = action,
                selectionAiSelectedText = clean,
                selectionAiPageNumber = pageNumber,
                selectionAiResult = "",
                isRunningSelectionAi = true,
                selectionAiError = null
            )
        }

        selectionAiJob = viewModelScope.launch {
            try {
                val pageCtx = surroundingPageText.ifBlank {
                    withContext(Dispatchers.IO) {
                        localDao.getPage(fileId, pageNumber)?.extractedText.orEmpty()
                    }
                }
                val result = aiService.quickDocumentSelectionAction(
                    action = action,
                    selectedText = clean,
                    documentName = docName,
                    pageNumber = pageNumber,
                    surroundingPageContext = pageCtx,
                    language = lang,
                    userSelectedModel = model,
                    auditContext = com.example.domain.ai.AiCallAuditContext(
                        documentId = fileId,
                        documentFingerprint = docEntity?.contentHash.orEmpty(),
                        stage = "PDF_SELECTION_${action.name}",
                        pageNumbersCsv = pageNumber.toString()
                    )
                )
                _workspace.update {
                    it.copy(
                        isRunningSelectionAi = false,
                        selectionAiResult = result.ifBlank {
                            if (lang == AppLanguage.AR) "لم يرجع الذكاء الاصطناعي نتيجة نصية." else "No text response returned."
                        },
                        selectionAiError = null
                    )
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _workspace.update {
                    it.copy(
                        isRunningSelectionAi = false,
                        selectionAiError = formatDetailedError(
                            e = e,
                            fallbackAr = "تعذر تنفيذ طلب الذكاء الاصطناعي للنص المحدد.",
                            fallbackEn = "Could not complete AI action for the selected text."
                        )
                    )
                }
            }
        }
    }

    fun saveExtractedSelectionNote(
        documentName: String,
        pageNumber: Int,
        extractedText: String
    ) {
        val clean = extractedText.trim()
        val fileId = _workspace.value.selectedPdfFileId ?: return
        if (clean.isEmpty()) return
        val lang = preferences.value.language
        val noteTitle = if (lang == AppLanguage.AR) {
            "مقتطف • $documentName (ص $pageNumber)"
        } else {
            "Excerpt • $documentName (p.$pageNumber)"
        }
        addDocumentMemoryNote(
            title = noteTitle,
            content = clean,
            pageHint = pageNumber,
            pdfFileId = fileId
        )
        _workspace.update {
            it.copy(
                statusBannerMessage = if (lang == AppLanguage.AR) {
                    "تم حفظ المقتطف في ملاحظات المستند (ص $pageNumber)."
                } else {
                    "Saved excerpt to document notes (p.$pageNumber)."
                }
            )
        }
    }

    // --- CUSTOM PEN PRESETS & FAVORITE COLORS ---
    fun saveCustomPenPreset(preset: CustomPenPreset) {
        viewModelScope.launch {
            val current = preferences.value.customPenPresets.toMutableList()
            val idx = current.indexOfFirst { it.id == preset.id }
            if (idx >= 0) current[idx] = preset else current.add(0, preset)
            prefsRepo.setCustomPenPresets(current.take(12))
        }
    }

    fun deleteCustomPenPreset(presetId: String) {
        viewModelScope.launch {
            val updated = preferences.value.customPenPresets.filterNot { it.id == presetId }
            prefsRepo.setCustomPenPresets(updated)
        }
    }

    fun toggleFavoritePenColor(colorArgb: Long) {
        viewModelScope.launch {
            val current = preferences.value.favoritePenColors.toMutableList()
            if (colorArgb in current) {
                if (current.size > 2) current.remove(colorArgb)
            } else {
                current.add(0, colorArgb)
            }
            prefsRepo.setFavoritePenColors(current.take(12))
        }
    }

    fun setPdfPenFloatingCorner(corner: com.example.domain.pdf.PdfFloatingCorner) {
        viewModelScope.launch {
            prefsRepo.setPdfPenFloatingCorner(corner)
        }
    }

    fun setPdfUndoRedoFloatingCorner(corner: com.example.domain.pdf.PdfFloatingCorner) {
        viewModelScope.launch {
            prefsRepo.setPdfUndoRedoFloatingCorner(corner)
        }
    }

    // --- 4-TIER AI MEMORY & CUSTOM INSTRUCTIONS ---
    fun updateGlobalAiMemory(config: GlobalAiMemoryConfig) {
        viewModelScope.launch {
            prefsRepo.setGlobalAiMemory(config)
        }
    }

    fun observeDocumentAiMemory(pdfFileId: String): Flow<DocumentAiMemory?> =
        cloudRepo.observeDocumentAiMemory(pdfFileId).distinctUntilChanged()

    fun updateDocumentAiMemory(
        instructions: String,
        isEnabled: Boolean,
        pdfFileId: String = _workspace.value.selectedPdfFileId.orEmpty(),
        subjectIdOverride: String? = null
    ) {
        val subjectId = subjectIdOverride?.takeIf { it.isNotBlank() }
            ?: _workspace.value.activeSubjectId
            ?: return
        if (pdfFileId.isBlank()) return
        viewModelScope.launch {
            val existing = cloudRepo.getDocumentAiMemory(pdfFileId)
            val updated = DocumentAiMemory(
                pdfFileId = pdfFileId,
                subjectId = subjectId,
                documentInstructions = instructions.trim().take(4000),
                customNotes = existing?.customNotes.orEmpty(),
                isEnabled = isEnabled,
                updatedAtMillis = System.currentTimeMillis()
            )
            cloudRepo.saveDocumentAiMemory(updated)
        }
    }

    fun addDocumentMemoryNote(
        title: String,
        content: String,
        pageHint: Int? = null,
        pdfFileId: String = _workspace.value.selectedPdfFileId.orEmpty(),
        subjectIdOverride: String? = null
    ) {
        val subjectId = subjectIdOverride?.takeIf { it.isNotBlank() }
            ?: _workspace.value.activeSubjectId
            ?: return
        val cleanContent = content.trim()
        if (pdfFileId.isBlank() || cleanContent.isBlank()) return
        viewModelScope.launch {
            val existing = cloudRepo.getDocumentAiMemory(pdfFileId)
            val newNote = CustomMemoryNote(
                title = title.trim().ifBlank { "ملاحظة" }.take(120),
                content = cleanContent.take(1000),
                pageHint = pageHint
            )
            val updated = DocumentAiMemory(
                pdfFileId = pdfFileId,
                subjectId = subjectId,
                documentInstructions = existing?.documentInstructions.orEmpty(),
                customNotes = listOf(newNote) + existing?.customNotes.orEmpty().take(24),
                isEnabled = existing?.isEnabled ?: true,
                updatedAtMillis = System.currentTimeMillis()
            )
            cloudRepo.saveDocumentAiMemory(updated)
        }
    }

    fun deleteDocumentMemoryNote(
        noteId: String,
        pdfFileId: String = _workspace.value.selectedPdfFileId.orEmpty(),
        subjectIdOverride: String? = null
    ) {
        val subjectId = subjectIdOverride?.takeIf { it.isNotBlank() }
            ?: _workspace.value.activeSubjectId
            ?: return
        if (pdfFileId.isBlank() || noteId.isBlank()) return
        viewModelScope.launch {
            val existing = cloudRepo.getDocumentAiMemory(pdfFileId) ?: return@launch
            val updated = existing.copy(
                subjectId = subjectId,
                customNotes = existing.customNotes.filterNot { it.id == noteId },
                updatedAtMillis = System.currentTimeMillis()
            )
            cloudRepo.saveDocumentAiMemory(updated)
        }
    }

    fun exportCurrentAnnotatedPdf(onExportedFileReady: (File) -> Unit = {}) {
        val repo = annotationRepository ?: return
        val fileId = _workspace.value.selectedPdfFileId ?: return
        val fileEntity = subjectPdfFiles.value.firstOrNull { it.id == fileId } ?: return
        val sourceFile = File(fileEntity.localPath)
        val lang = preferences.value.language

        viewModelScope.launch {
            _workspace.update { it.copy(isExportingAnnotatedPdf = true, statusBannerMessage = null) }
            val result = repo.exportAnnotatedPdf(
                sourcePdfFile = sourceFile,
                pdfFileId = fileEntity.id,
                originalFileName = fileEntity.displayName
            )
            result.onSuccess { exportedFile ->
                _workspace.update {
                    it.copy(
                        isExportingAnnotatedPdf = false,
                        statusBannerMessage = if (lang == AppLanguage.AR) {
                            "تم تصدير ملف PDF مع شروحك وملاحظاتك بنجاح: ${exportedFile.name}"
                        } else {
                            "Successfully exported annotated PDF: ${exportedFile.name}"
                        }
                    )
                }
                onExportedFileReady(exportedFile)
            }.onFailure { err ->
                _workspace.update {
                    it.copy(
                        isExportingAnnotatedPdf = false,
                        statusBannerMessage = if (lang == AppLanguage.AR) {
                            "تعذّر تصدير ملف PDF مع الشروح: ${err.localizedMessage.orEmpty()}"
                        } else {
                            "Could not export annotated PDF: ${err.localizedMessage.orEmpty()}"
                        }
                    )
                }
            }
        }
    }

    fun setScopeFileId(fileId: String?) {
        _workspace.update { state ->
            val isUnfiled = isUnfiledSubject(state.activeSubjectId.orEmpty())
            val effectiveFileId = if (isUnfiled) (fileId ?: state.selectedPdfFileId) else fileId
            state.copy(
                scopeFileId = effectiveFileId,
                isExplicitAllFilesScope = !isUnfiled && (effectiveFileId == null),
                selectedStudyTopicIds = emptySet(),
                wholeStudyPartialResumeAvailable = false
            )
        }
    }

    fun toggleStudyTopicSelection(topicId: String) {
        if (topicId.isBlank()) return
        _workspace.update { state ->
            val next = if (topicId in state.selectedStudyTopicIds) {
                state.selectedStudyTopicIds - topicId
            } else {
                state.selectedStudyTopicIds + topicId
            }
            state.copy(
                selectedStudyTopicIds = next,
                wholeStudyPartialResumeAvailable = false
            )
        }
    }

    fun clearStudyTopicSelection() {
        _workspace.update {
            it.copy(
                selectedStudyTopicIds = emptySet(),
                wholeStudyPartialResumeAvailable = false
            )
        }
    }

    fun setSelectedSnippet(snippet: String) {
        _workspace.update { it.copy(selectedSnippet = snippet.trim()) }
    }

    fun runOcrOnCurrentPage() {
        val fileId = _workspace.value.selectedPdfFileId ?: return
        val pageNum = _workspace.value.currentPageNumber
        val lang = preferences.value.language
        if (!networkMonitor.isCurrentlyOnline()) {
            _workspace.update {
                it.copy(
                    statusBannerMessage = if (lang == AppLanguage.AR)
                        "التحليل البصري OCR يتطلب اتصالاً بالإنترنت."
                    else "Vision OCR requires an active internet connection."
                )
            }
            return
        }
        val ctx = appContext
        if (ctx != null) {
            viewModelScope.launch(Dispatchers.IO) {
                val pdfFile = localDao.getPdfFileById(fileId) ?: return@launch
                val payload = org.json.JSONObject().apply {
                    put("languageCode", lang.code)
                    put("modelId", preferences.value.selectedModel.modelId)
                    put("pageNumbers", org.json.JSONArray(listOf(pageNum)))
                    put("bypassCache", false)
                }
                com.example.domain.background.BackgroundTaskCoordinator.enqueueOrAttachTask(
                    context = ctx,
                    request = com.example.domain.background.BackgroundTaskRequest(
                        ownerUserId = backgroundOwnerUserId,
                        taskType = com.example.data.local.BackgroundTaskType.DOCUMENT_OCR,
                        subjectId = pdfFile.subjectId,
                        documentId = pdfFile.id,
                        documentName = pdfFile.displayName,
                        scopeKey = "page_$pageNum",
                        titleAr = "قراءة بصرية (OCR) لصفحة $pageNum",
                        titleEn = "Vision OCR — Page $pageNum",
                        initialStageAr = "تمت الجدولة في الخلفية لصفحة $pageNum...",
                        initialStageEn = "Scheduled in background for page $pageNum...",
                        pageRangeCsv = pageNum.toString(),
                        payloadJson = payload.toString(),
                        totalItems = 1,
                        requiresNetwork = true
                    ),
                    language = lang
                )
                _workspace.update {
                    it.copy(
                        statusBannerMessage = if (lang == AppLanguage.AR)
                            "جارٍ تحليل الصفحة $pageNum في الخلفية — يمكنك متابعة الدراسة أو مغادرة التطبيق بأمان."
                        else "Analyzing page $pageNum in background — safe to switch apps."
                    )
                }
            }
            return
        }
        val reqKey = "ocr_page:$fileId:$pageNum"
        if (!requestCoordinator.tryAcquire(reqKey)) return
        viewModelScope.launch {
            val pdfFile = localDao.getPdfFileById(fileId)
            if (pdfFile == null) {
                requestCoordinator.release(reqKey)
                return@launch
            }
            _workspace.update { it.copy(isRunningPageOcr = true, statusBannerMessage = null) }
            try {
                com.example.domain.intelligence.DocumentProcessingCoordinator.withDocumentLock(pdfFile.id) {
                    ingestionEngine.runVisionOcrForSinglePage(
                        pdfFile = pdfFile,
                        pageNumber = pageNum,
                        language = lang,
                        selectedModel = preferences.value.selectedModel
                    )
                }
                cloudRepo.invalidateSubjectAnalysisCache(pdfFile.subjectId)
                val updatedPage = localDao.getPage(fileId, pageNum)
                refreshExtractionReport(pdfFile.subjectId)
                // Incremental structure refresh: preserves isIndexed on all other pages!
                refreshDocumentIntelligenceStructure(pdfFile.subjectId, forceRebuild = false, targetFileId = pdfFile.id)
                _workspace.update {
                    it.copy(isRunningPageOcr = false, currentPageEntity = updatedPage)
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(VM_TAG, "Single page OCR timed out", e)
                _workspace.update {
                    it.copy(
                        isRunningPageOcr = false,
                        statusBannerMessage = if (preferences.value.language == AppLanguage.AR)
                            "انتهت مهلة التحليل البصري OCR للصفحة. يرجى المحاولة مرة أخرى."
                        else "Vision OCR timed out for this page. Please try again."
                    )
                }
            } catch (e: CancellationException) {
                _workspace.update { it.copy(isRunningPageOcr = false) }
                throw e
            } catch (e: Exception) {
                Log.e(VM_TAG, "Single page OCR failed", e)
                _workspace.update {
                    it.copy(
                        isRunningPageOcr = false,
                        statusBannerMessage = formatDetailedError(
                            e,
                            fallbackAr = "تعذّر إجراء التحليل البصري OCR للصفحة.",
                            fallbackEn = "Vision OCR failed for this page."
                        )
                    )
                }
            } finally {
                requestCoordinator.release(reqKey)
            }
        }
    }

    // --- KNOWLEDGE BASE ENGINE ---
    fun buildSubjectKnowledgeBase(forceRefresh: Boolean = false) {
        val subjectId = _workspace.value.activeSubjectId ?: return
        val subject = resolveSubjectOrUnfiled(subjectId) ?: return
        val isUnfiled = isUnfiledSubject(subjectId)
        val pinnedUnfiledFileId = if (isUnfiled) {
            _workspace.value.selectedPdfFileId ?: _workspace.value.scopeFileId
        } else null
        val reqKey = if (isUnfiled && !pinnedUnfiledFileId.isNullOrBlank()) "kb:$subjectId:$pinnedUnfiledFileId" else "kb:$subjectId"
        if (!requestCoordinator.tryAcquire(reqKey)) return

        viewModelScope.launch {
            _workspace.update { it.copy(isBuildingKnowledgeBase = true, knowledgeBaseError = null) }
            try {
                val lang = preferences.value.language
                val allFiles = localDao.getPdfFiles(subjectId).let { list ->
                    if (isUnfiled && !pinnedUnfiledFileId.isNullOrBlank()) list.filter { it.id == pinnedUnfiledFileId } else list
                }
                val allPages = localDao.getPagesForSubject(subjectId).let { list ->
                    if (isUnfiled && !pinnedUnfiledFileId.isNullOrBlank()) list.filter { it.pdfFileId == pinnedUnfiledFileId } else list
                }
                val allChunks = localDao.getChunksForSubject(subjectId).let { list ->
                    if (isUnfiled && !pinnedUnfiledFileId.isNullOrBlank()) list.filter { it.pdfFileId == pinnedUnfiledFileId } else list
                }
                if (allFiles.isEmpty() && allChunks.isEmpty()) {
                    _workspace.update {
                        it.copy(
                            isBuildingKnowledgeBase = false,
                            knowledgeBaseError = if (lang == AppLanguage.AR)
                                "يرجى رفع ملف PDF واحد على الأقل أولاً."
                            else "Please upload at least one PDF file first."
                        )
                    }
                    return@launch
                }

                val materialHash = ContentHashUtil.computeMaterialHash(allFiles, allPages, scopeFileId = pinnedUnfiledFileId)
                val cacheKey = ContentHashUtil.buildAnalysisCacheKey(
                    subjectId = subjectId,
                    operationType = "KNOWLEDGE_BASE",
                    scopeFileId = pinnedUnfiledFileId,
                    materialHash = materialHash,
                    focusKey = "",
                    languageCode = lang.code
                )

                // Check content-hash cache BEFORE network call (works offline with 0 API requests!)
                if (!forceRefresh && materialHash.isNotBlank()) {
                    val cached = cloudRepo.getCompleteAnalysisCache(cacheKey)
                    val parsedCached = cached?.let { KnowledgeBaseData.fromJsonString(it.resultJson) }
                    if (cached != null && parsedCached != null) {
                        cacheLocalArtifact(
                            subjectId = subjectId,
                            mode = "KNOWLEDGE_BASE",
                            title = cached.title.ifBlank { subject.title },
                            content = cached.resultJson,
                            scopeLabel = if (isUnfiled) (allFiles.firstOrNull()?.displayName ?: "Document") else "Unified"
                        )
                        if (!isUnfiled) {
                            val existingMem = SubjectMemoryData.fromEntity(cloudRepo.getSubjectMemory(subjectId))
                            val mergedMem = SubjectMemoryEngine.mergeFromKnowledgeBase(
                                existing = existingMem,
                                subjectId = subjectId,
                                materialHash = materialHash,
                                kb = parsedCached,
                                pages = allPages
                            )
                            cloudRepo.saveSubjectMemory(mergedMem.toEntity())
                        }
                        recordCacheHitTelemetry(
                            subjectId = subjectId,
                            operationName = "KnowledgeBase",
                            modelId = cached.modelUsed.ifBlank { preferences.value.selectedModel.modelId }
                        )
                        _workspace.update { it.copy(isBuildingKnowledgeBase = false) }
                        return@launch
                    }
                }

                // Fast-fail immediately if offline before launching API cascade
                if (!networkMonitor.isCurrentlyOnline()) {
                    _workspace.update {
                        it.copy(
                            isBuildingKnowledgeBase = false,
                            knowledgeBaseError = if (lang == AppLanguage.AR)
                                "لا يوجد اتصال بالإنترنت لتحديث قاعدة المعرفة."
                            else "No internet connection to build Knowledge Base."
                        )
                    }
                    return@launch
                }

                val selectedChunks = RagRetriever.selectRepresentativeChunks(
                    allChunks = allChunks,
                    maxTotalChars = TaskBudgetProfile.KNOWLEDGE_BASE.maxSourceChars
                )
                val (pdfSources, pageSnapshots) = resolveSelectiveMultimodalContext(
                    subjectId = subjectId,
                    scopeFileId = pinnedUnfiledFileId,
                    files = allFiles,
                    pages = allPages,
                    chunks = allChunks,
                    maxSnapshots = 4
                )
                if (allChunks.isEmpty() && pdfSources.isEmpty()) {
                    _workspace.update {
                        it.copy(
                            isBuildingKnowledgeBase = false,
                            knowledgeBaseError = if (lang == AppLanguage.AR)
                                "يرجى رفع ملف PDF واحد على الأقل أولاً."
                            else "Please upload at least one PDF file first."
                        )
                    }
                    return@launch
                }

                val usedModel = preferences.value.selectedModel
                val kb = aiService.buildKnowledgeBase(
                    subjectTitle = if (isUnfiled) (allFiles.firstOrNull()?.displayName ?: subject.title) else subject.title,
                    pdfSources = pdfSources,
                    pageSnapshots = pageSnapshots,
                    chunks = selectedChunks,
                    language = lang,
                    selectedModel = usedModel
                )
                val kbJson = kb.toJsonString()
                val scopeLabel = if (isUnfiled) (allFiles.firstOrNull()?.displayName ?: "Document") else "Unified"
                cacheLocalArtifact(
                    subjectId = subjectId,
                    mode = "KNOWLEDGE_BASE",
                    title = if (isUnfiled) scopeLabel else subject.title,
                    content = kbJson,
                    scopeLabel = scopeLabel
                )
                val existingKbId = subjectArtifacts.value.firstOrNull { it.mode == "KNOWLEDGE_BASE" }?.id
                cloudRepo.saveArtifact(
                    subjectId = subjectId,
                    mode = "KNOWLEDGE_BASE",
                    title = if (isUnfiled) scopeLabel else subject.title,
                    content = kbJson,
                    scopeLabel = scopeLabel,
                    existingArtifactId = existingKbId
                )
                if (materialHash.isNotBlank() && (kb.units.isNotEmpty() || kb.concepts.isNotEmpty() || kb.overview.isNotBlank())) {
                    cloudRepo.saveAnalysisCache(
                        AiAnalysisCacheEntity(
                            cacheKey = cacheKey,
                            subjectId = subjectId,
                            operationType = "KNOWLEDGE_BASE",
                            scopeFileId = pinnedUnfiledFileId ?: "ALL",
                            materialHash = materialHash,
                            focusKey = "",
                            languageCode = lang.code,
                            title = if (isUnfiled) scopeLabel else subject.title,
                            resultJson = kbJson,
                            modelUsed = usedModel.modelId,
                            isComplete = true
                        )
                    )
                }
                if (!isUnfiled) {
                    val existingMem = SubjectMemoryData.fromEntity(cloudRepo.getSubjectMemory(subjectId))
                    val mergedMem = SubjectMemoryEngine.mergeFromKnowledgeBase(
                        existing = existingMem,
                        subjectId = subjectId,
                        materialHash = materialHash,
                        kb = kb,
                        pages = allPages
                    )
                    cloudRepo.saveSubjectMemory(mergedMem.toEntity())

                    val nextPct = (subject.progressPercent + 15).coerceAtMost(100)
                    cloudRepo.updateSubjectProgress(
                        subjectId = subjectId,
                        knowledgeSummary = kb.overview.take(8000),
                        progressPercent = nextPct
                    )
                    cloudRepo.recordActivity(
                        subjectId = subjectId,
                        subjectTitle = subject.title,
                        activityType = "ANALYZE",
                        detail = if (lang == AppLanguage.AR)
                            "تم بناء قاعدة المعرفة (${kb.units.size} وحدة، ${kb.concepts.size} مفهوم)"
                        else "Built Knowledge Base (${kb.units.size} units, ${kb.concepts.size} concepts)"
                    )
                }
                _workspace.update { it.copy(isBuildingKnowledgeBase = false) }
            } catch (e: TimeoutCancellationException) {
                Log.e(VM_TAG, "Knowledge Base timed out", e)
                _workspace.update {
                    it.copy(
                        isBuildingKnowledgeBase = false,
                        knowledgeBaseError = if (preferences.value.language == AppLanguage.AR)
                            "انتهت مهلة التحليل بالذكاء الاصطناعي. يرجى المحاولة مرة أخرى."
                        else "Analysis timed out. Please try again."
                    )
                }
            } catch (e: CancellationException) {
                _workspace.update { it.copy(isBuildingKnowledgeBase = false) }
                throw e
            } catch (e: Exception) {
                Log.e(VM_TAG, "Knowledge Base generation failed", e)
                _workspace.update {
                    it.copy(
                        isBuildingKnowledgeBase = false,
                        knowledgeBaseError = formatDetailedError(
                            e,
                            fallbackAr = "فشل بناء قاعدة المعرفة عبر جيميناي.",
                            fallbackEn = "Failed to build Knowledge Base with Gemini."
                        )
                    )
                }
            } finally {
                requestCoordinator.release(reqKey)
            }
        }
    }

    private fun modeStateKey(subjectId: String, mode: StudyMode): String = "$subjectId:${mode.key}"

    private fun updateModeGenerationState(
        subjectId: String,
        mode: StudyMode,
        isGenerating: Boolean? = null,
        streamingText: String? = null,
        clearStreamingText: Boolean = false,
        error: String? = null,
        clearError: Boolean = false
    ) {
        val key = modeStateKey(subjectId, mode)
        _workspace.update { state ->
            val nextGenerating = when (isGenerating) {
                true -> state.generatingStudyKeys + key
                false -> state.generatingStudyKeys - key
                null -> state.generatingStudyKeys
            }
            val nextStreaming = when {
                clearStreamingText -> state.streamingStudyTextByKey - key
                streamingText != null -> state.streamingStudyTextByKey + (key to streamingText)
                else -> state.streamingStudyTextByKey
            }
            val nextErrors = when {
                clearError -> state.studyErrorByKey - key
                error != null -> state.studyErrorByKey + (key to error)
                else -> state.studyErrorByKey
            }
            if (state.activeSubjectId == subjectId && state.activeStudyMode == mode) {
                state.copy(
                    generatingStudyKeys = nextGenerating,
                    streamingStudyTextByKey = nextStreaming,
                    studyErrorByKey = nextErrors,
                    isGeneratingStudy = key in nextGenerating,
                    streamingStudyText = nextStreaming[key],
                    studyError = nextErrors[key]
                )
            } else {
                state.copy(
                    generatingStudyKeys = nextGenerating,
                    streamingStudyTextByKey = nextStreaming,
                    studyErrorByKey = nextErrors
                )
            }
        }
    }

    // --- 9 STUDY MODES ---
    fun selectStudyMode(mode: StudyMode) {
        _workspace.update { state ->
            var nextQuiz = state.activeQuiz
            if (mode == StudyMode.QUIZ && nextQuiz.quiz == null) {
                val savedQuizJson = state.localArtifactsCache[StudyMode.QUIZ.key]?.content
                    ?: subjectArtifacts.value.firstOrNull { it.mode == StudyMode.QUIZ.key }?.content
                val parsed = savedQuizJson?.let { GeneratedQuiz.fromJsonString(it) }
                if (parsed != null) {
                    nextQuiz = ActiveQuizUiState(quiz = parsed)
                }
            }
            val key = state.activeSubjectId?.let { modeStateKey(it, mode) }
            state.copy(
                activeStudyMode = mode,
                studyError = key?.let { state.studyErrorByKey[it] },
                streamingStudyText = key?.let { state.streamingStudyTextByKey[it] },
                isGeneratingStudy = key != null && key in state.generatingStudyKeys,
                activeQuiz = nextQuiz
            )
        }
    }

    fun generateActiveStudyMode(
        comparisonFocus: String = "",
        quizQuestionCount: Int = 8,
        forceRefresh: Boolean = false
    ) {
        val subjectId = _workspace.value.activeSubjectId ?: return
        val subject = resolveSubjectOrUnfiled(subjectId) ?: return
        val mode = _workspace.value.activeStudyMode
        val scopeId = if (isUnfiledSubject(subjectId)) {
            _workspace.value.scopeFileId ?: _workspace.value.selectedPdfFileId
        } else {
            _workspace.value.scopeFileId
        }
        val reqKey = "mode:$subjectId:${mode.key}"
        if (!requestCoordinator.tryAcquire(reqKey)) return

        val scopeLabel = subjectPdfFiles.value.firstOrNull { it.id == scopeId }?.displayName
            ?: if (preferences.value.language == AppLanguage.AR) "جميع الملفات" else "All Files"

        val job = viewModelScope.launch {
            updateModeGenerationState(
                subjectId = subjectId,
                mode = mode,
                isGenerating = true,
                clearStreamingText = true,
                clearError = true
            )
            try {
                val lang = preferences.value.language
                val activeModel = preferences.value.selectedModel
                val allFiles = localDao.getPdfFiles(subjectId)
                val allPages = localDao.getPagesForSubject(subjectId)
                val allChunks = localDao.getChunksForSubject(subjectId)

                if (allFiles.isEmpty() && allChunks.isEmpty()) {
                    updateModeGenerationState(
                        subjectId = subjectId,
                        mode = mode,
                        isGenerating = false,
                        error = if (lang == AppLanguage.AR)
                            "يرجى رفع ملف PDF للمادة أولاً ليتمكن جيميناي من الشرح."
                        else "Please upload a PDF file first so Gemini can explain it."
                    )
                    return@launch
                }

                val selectedTopicIdsForScope = _workspace.value.selectedStudyTopicIds
                val materialHash = ContentHashUtil.computeMaterialHash(allFiles, allPages, scopeFileId = scopeId)
                val focusKey = when (mode) {
                    StudyMode.COMPARISON, StudyMode.EXPLAIN_3D, StudyMode.WHITEBOARD -> comparisonFocus.trim()
                    StudyMode.QUIZ -> quizQuestionCount.toString()
                    else -> if (selectedTopicIdsForScope.isEmpty()) "" else "topics:${selectedTopicIdsForScope.sorted().joinToString(",")}"
                }
                val cacheKey = ContentHashUtil.buildAnalysisCacheKey(
                    subjectId = subjectId,
                    operationType = mode.key,
                    scopeFileId = scopeId,
                    materialHash = materialHash,
                    focusKey = focusKey,
                    languageCode = lang.code
                )

                // Check content-hash cache BEFORE hitting network or Gemini!
                val totalScopedSourceChars = allChunks
                    .filter { scopeId == null || it.pdfFileId == scopeId }
                    .sumOf { it.text.length }
                if (!forceRefresh && materialHash.isNotBlank()) {
                    val cached = cloudRepo.getCompleteAnalysisCache(cacheKey)
                    if (cached != null && cached.resultJson.isNotBlank()) {
                        var cacheSatisfied = false
                        when (mode) {
                            StudyMode.QUIZ -> {
                                val parsedQuiz = GeneratedQuiz.fromJsonString(cached.resultJson)
                                if (parsedQuiz != null) {
                                    cacheLocalArtifact(subjectId, mode.key, cached.title, cached.resultJson, scopeLabel)
                                    _workspace.update {
                                        it.copy(
                                            activeQuiz = ActiveQuizUiState(
                                                quiz = parsedQuiz,
                                                selectedAnswers = emptyMap(),
                                                submitted = false,
                                                score = 0
                                            )
                                        )
                                    }
                                    cacheSatisfied = true
                                }
                            }
                            StudyMode.FLASHCARDS -> {
                                if (subjectFlashcards.value.isNotEmpty()) {
                                    cacheSatisfied = true
                                }
                            }
                            else -> {
                                // Auto-heal any previously poisoned 1-2 line truncated stub in cache
                                if (isStudyResultComplete(mode, cached.resultJson, totalScopedSourceChars)) {
                                    cacheLocalArtifact(subjectId, mode.key, cached.title, cached.resultJson, scopeLabel)
                                    if (subjectArtifacts.value.none { it.mode == mode.key }) {
                                        cloudRepo.saveArtifact(
                                            subjectId = subjectId,
                                            mode = mode.key,
                                            title = cached.title.ifBlank { "${mode.key} - $scopeLabel" },
                                            content = cached.resultJson,
                                            scopeLabel = scopeLabel,
                                            existingArtifactId = null
                                        )
                                    }
                                    cacheSatisfied = true
                                }
                            }
                        }
                        if (cacheSatisfied) {
                            if (!isUnfiledSubject(subjectId)) {
                                val existingMem = SubjectMemoryData.fromEntity(cloudRepo.getSubjectMemory(subjectId))
                                val mergedMem = SubjectMemoryEngine.mergeFromModeResult(
                                    existing = existingMem,
                                    subjectId = subjectId,
                                    materialHash = materialHash,
                                    modeKey = mode.key,
                                    resultContent = cached.resultJson,
                                    pages = allPages
                                )
                                cloudRepo.saveSubjectMemory(mergedMem.toEntity())
                            }
                            recordCacheHitTelemetry(
                                subjectId = subjectId,
                                operationName = "StudyMode:${mode.key}",
                                modelId = cached.modelUsed.ifBlank { activeModel.modelId }
                            )
                            updateModeGenerationState(
                                subjectId = subjectId,
                                mode = mode,
                                isGenerating = false,
                                clearStreamingText = true,
                                clearError = true
                            )
                            return@launch
                        }
                    }
                }

                // Offline fast-fail before attempting API calls
                if (!networkMonitor.isCurrentlyOnline()) {
                    updateModeGenerationState(
                        subjectId = subjectId,
                        mode = mode,
                        isGenerating = false,
                        error = if (lang == AppLanguage.AR)
                            "لا يوجد اتصال بالإنترنت لتوليد محتوى جديد."
                        else "No internet connection to generate new content."
                    )
                    return@launch
                }

                val budget = when (mode) {
                    StudyMode.SUMMARY -> TaskBudgetProfile.SUMMARY
                    StudyMode.SIMPLIFIED -> TaskBudgetProfile.SIMPLIFIED
                    StudyMode.EXPLAIN, StudyMode.EXAM_REVIEW -> TaskBudgetProfile.EXPLAIN
                    StudyMode.DETAILED -> TaskBudgetProfile.DETAILED
                    StudyMode.QA -> TaskBudgetProfile.QA
                    StudyMode.COMPARISON -> TaskBudgetProfile.COMPARISON
                    StudyMode.QUIZ -> TaskBudgetProfile.QUIZ
                    StudyMode.FLASHCARDS -> TaskBudgetProfile.FLASHCARDS
                    StudyMode.EXPLAIN_3D -> TaskBudgetProfile.EXPLAIN_3D
                    StudyMode.WHITEBOARD -> TaskBudgetProfile.WHITEBOARD
                }

                val selectedChunks = if (comparisonFocus.isNotBlank() &&
                    (mode == StudyMode.COMPARISON || mode == StudyMode.EXPLAIN_3D || mode == StudyMode.WHITEBOARD)
                ) {
                    RagRetriever.retrieveRelevantChunks(allChunks, comparisonFocus, scopeId, topK = budget.topKChunks)
                } else {
                    RagRetriever.selectRepresentativeChunks(allChunks, scopeId, maxTotalChars = budget.maxSourceChars)
                }
                val (pdfSources, pageSnapshots) = resolveSelectiveMultimodalContext(
                    subjectId = subjectId,
                    scopeFileId = scopeId,
                    files = allFiles,
                    pages = allPages,
                    chunks = allChunks,
                    maxSnapshots = 4
                )
                if (allChunks.isEmpty() && pdfSources.isEmpty()) {
                    updateModeGenerationState(
                        subjectId = subjectId,
                        mode = mode,
                        isGenerating = false,
                        error = if (lang == AppLanguage.AR)
                            "يرجى رفع ملف PDF للمادة أولاً ليتمكن جيميناي من الشرح."
                        else "Please upload a PDF file first so Gemini can explain it."
                    )
                    return@launch
                }

                var generatedContentForCache = ""
                var generatedTitleForCache = "${mode.key} - $scopeLabel"
                var cacheShouldBeSaved = false

                when (mode) {
                    StudyMode.EXPLAIN, StudyMode.SUMMARY, StudyMode.SIMPLIFIED,
                    StudyMode.DETAILED, StudyMode.EXAM_REVIEW -> {
                        val activeFileIdForMem = scopeId ?: _workspace.value.selectedPdfFileId
                        val activeFileNameForMem = allFiles.firstOrNull { it.id == activeFileIdForMem }?.displayName
                        val docMem = activeFileIdForMem?.let { cloudRepo.getDocumentAiMemory(it) }
                        val customMemoryPromptBlock = AiMemoryPromptComposer.composeMemoryPromptBlock(
                            globalConfig = preferences.value.globalAiMemory,
                            documentMemory = docMem,
                            activePdfFileId = activeFileIdForMem,
                            activePdfFileName = activeFileNameForMem,
                            language = lang
                        )

                        val knowledgeTopics = withContext(Dispatchers.IO) {
                            val dao = docIntelligenceDao ?: return@withContext emptyList()
                            if (scopeId != null) {
                                val map = dao.getKnowledgeMapForDocument(scopeId)
                                if (map != null) dao.getTopicsForMap(map.mapId)
                                else dao.getTopicsForSubject(subjectId).filter { it.documentId == scopeId }
                            } else {
                                dao.getTopicsForSubject(subjectId)
                            }
                        }

                        val targetScopeFile = scopeId?.let { id -> allFiles.firstOrNull { it.id == id } }
                        val validSelectedTopics = knowledgeTopics.filter { it.topicId in selectedTopicIdsForScope }
                        val studyScope: com.example.domain.intelligence.DocumentStudyScope = when {
                            targetScopeFile != null && validSelectedTopics.size == 1 -> {
                                val t = validSelectedTopics.first()
                                com.example.domain.intelligence.DocumentStudyScope.SingleTopic(
                                    documentId = targetScopeFile.id,
                                    documentName = targetScopeFile.displayName,
                                    topicId = t.topicId,
                                    topicTitle = t.title
                                )
                            }
                            targetScopeFile != null && validSelectedTopics.size > 1 -> {
                                com.example.domain.intelligence.DocumentStudyScope.SelectedTopics(
                                    documentId = targetScopeFile.id,
                                    documentName = targetScopeFile.displayName,
                                    topicIds = validSelectedTopics.map { it.topicId },
                                    topicTitles = validSelectedTopics.map { it.title }
                                )
                            }
                            targetScopeFile != null -> {
                                com.example.domain.intelligence.DocumentStudyScope.EntireDocument(
                                    documentId = targetScopeFile.id,
                                    documentName = targetScopeFile.displayName
                                )
                            }
                            else -> {
                                com.example.domain.intelligence.DocumentStudyScope.EntireSubject(
                                    subjectId = subjectId,
                                    subjectTitle = subject.title
                                )
                            }
                        }

                        // Persistent background continuation via WorkManager when appContext is available:
                        // survives Home, app switch, screen lock, and Activity destruction!
                        val bgCtx = appContext
                        if (bgCtx != null) {
                            val payload = org.json.JSONObject().apply {
                                put("languageCode", lang.code)
                                put("modelId", activeModel.modelId)
                                put("modeKey", mode.key)
                                put("scopeFileId", scopeId.orEmpty())
                                put("subjectTitle", subject.title)
                                put("forceRefresh", forceRefresh)
                                put("selectedTopicIds", org.json.JSONArray(selectedTopicIdsForScope.toList()))
                            }
                            com.example.domain.background.BackgroundTaskCoordinator.enqueueOrAttachTask(
                                context = bgCtx,
                                request = com.example.domain.background.BackgroundTaskRequest(
                                    ownerUserId = backgroundOwnerUserId,
                                    taskType = com.example.data.local.BackgroundTaskType.STUDY_MODE_GENERATION,
                                    subjectId = subjectId,
                                    documentId = scopeId.orEmpty(),
                                    documentName = targetScopeFile?.displayName ?: subject.title,
                                    scopeKey = "${mode.key}|${scopeId.orEmpty()}|${selectedTopicIdsForScope.sorted().joinToString(",")}",
                                    titleAr = "توليد وضع الدراسة (${mode.key}) — ${studyScope.displayLabel}",
                                    titleEn = "Study Mode (${mode.key}) — ${studyScope.displayLabel}",
                                    initialStageAr = "جارٍ تجهيز خطة الشرح الكامل في الخلفية...",
                                    initialStageEn = "Preparing full study generation in background...",
                                    payloadJson = payload.toString(),
                                    requiresNetwork = true
                                ),
                                language = lang
                            )
                            updateModeGenerationState(
                                subjectId = subjectId,
                                mode = mode,
                                isGenerating = false,
                                clearError = true
                            )
                            _workspace.update {
                                it.copy(
                                    statusBannerMessage = if (lang == AppLanguage.AR)
                                        "بدأ التوليد في الخلفية عبر مركز المهام — سيستمر العمل حتى لو غادرت التطبيق."
                                    else "Generation started in Background Task Center — continues even if you leave KNOWRA."
                                )
                            }
                            return@launch
                        }

                        val freshPlan = withContext(Dispatchers.Default) {
                            com.example.domain.intelligence.WholeDocumentStudyEngine.buildStudyPlan(
                                subjectId = subjectId,
                                mode = mode,
                                scope = studyScope,
                                materialHash = materialHash,
                                language = lang,
                                files = allFiles,
                                pages = allPages,
                                chunks = allChunks,
                                knowledgeTopics = knowledgeTopics
                            )
                        }

                        if (freshPlan.units.isEmpty()) {
                            // Fallback for scanned/image-only PDFs that have no extracted text yet
                            var finalContent = ""
                            aiService.streamProseStudyMode(
                                mode = mode,
                                subjectTitle = subject.title,
                                scopeLabel = studyScope.displayLabel,
                                pdfSources = pdfSources,
                                pageSnapshots = pageSnapshots,
                                chunks = selectedChunks,
                                language = lang,
                                selectedModel = activeModel,
                                lazyPageSnapshots = {
                                    renderCompactPageSnapshots(subjectId, scopeFileId = scopeId, maxPages = 4)
                                },
                                customMemoryPromptBlock = customMemoryPromptBlock
                            ).collect { partial ->
                                finalContent = partial
                            }
                            val title = "${mode.key} - ${studyScope.displayLabel}"
                            cacheLocalArtifact(subjectId, mode.key, title, finalContent, studyScope.displayLabel)
                            val existingId = subjectArtifacts.value.firstOrNull { it.mode == mode.key }?.id
                            cloudRepo.saveArtifact(subjectId, mode.key, title, finalContent, studyScope.displayLabel, existingId)
                            recordStudyProgress(subject, "STUDY_MODE", mode.key)
                            generatedContentForCache = finalContent
                            generatedTitleForCache = title
                            cacheShouldBeSaved = true
                        } else {
                            val persistedEntity = withContext(Dispatchers.IO) {
                                cloudRepo.getAnyAnalysisCache(freshPlan.ledgerKey)
                            }
                            val sourceLookup = freshPlan.units.associate { it.unitId to it.sourceText }
                            val persistedLedger = persistedEntity?.resultJson?.let { raw ->
                                com.example.domain.intelligence.DocumentStudyCoverageLedger.fromJsonString(raw, sourceLookup)
                            }
                            val startLedger = com.example.domain.intelligence.WholeDocumentStudyEngine.reconcileForResume(
                                freshPlan = freshPlan,
                                persistedLedger = persistedLedger,
                                forceRefresh = forceRefresh
                            )

                            val completedLedger = com.example.domain.intelligence.WholeDocumentStudyEngine.executeOrResume(
                                initialLedger = startLedger,
                                mode = mode,
                                language = lang,
                                onPersistLedger = { updatedLedger ->
                                    withContext(Dispatchers.IO) {
                                        cloudRepo.saveResumableAnalysisCache(
                                            AiAnalysisCacheEntity(
                                                cacheKey = updatedLedger.ledgerKey,
                                                subjectId = subjectId,
                                                operationType = com.example.domain.intelligence.WholeDocumentStudyEngine.ledgerOperationType(mode),
                                                scopeFileId = scopeId.orEmpty(),
                                                materialHash = materialHash,
                                                focusKey = updatedLedger.scopeKey,
                                                languageCode = lang.code,
                                                title = "${mode.key} - ${updatedLedger.scopeLabel}",
                                                resultJson = updatedLedger.toJsonString(),
                                                modelUsed = activeModel.modelId,
                                                isComplete = updatedLedger.isFullyCompleted,
                                                updatedAtMillis = System.currentTimeMillis()
                                            )
                                        )
                                    }
                                },
                                onProgress = { progress ->
                                    _workspace.update {
                                        it.copy(
                                            wholeStudyProgress = progress,
                                            wholeStudyPartialResumeAvailable = false
                                        )
                                    }
                                },
                                executeBatch = { unit, unitIndex, totalUnits, priorOutline ->
                                    aiService.generateWholeStudyBatch(
                                        mode = mode,
                                        subjectTitle = subject.title,
                                        scopeLabel = studyScope.displayLabel,
                                        unit = unit,
                                        unitIndex = unitIndex,
                                        totalUnits = totalUnits,
                                        priorHeadingsOutline = priorOutline,
                                        language = lang,
                                        selectedModel = activeModel,
                                        customMemoryPromptBlock = customMemoryPromptBlock,
                                        auditContext = com.example.domain.ai.AiCallAuditContext(
                                            documentId = unit.documentId,
                                            documentFingerprint = allFiles.firstOrNull { it.id == unit.documentId }?.contentHash.orEmpty(),
                                            stage = "WHOLE_STUDY_${mode.key}",
                                            pageNumbersCsv = unit.pageNumbers.joinToString(","),
                                            batchIndex = unitIndex
                                        )
                                    )
                                },
                                synthesizeIntegratedReview = { _, orderedOutline ->
                                    aiService.generateWholeStudyIntegratedRecap(
                                        mode = mode,
                                        scopeLabel = studyScope.displayLabel,
                                        orderedOutline = orderedOutline,
                                        language = lang,
                                        selectedModel = activeModel,
                                        auditContext = com.example.domain.ai.AiCallAuditContext(
                                            documentId = scopeId.orEmpty(),
                                            stage = "WHOLE_STUDY_RECAP_${mode.key}"
                                        )
                                    )
                                },
                                repairMissingPages = { unit, missingPages, missingSourceText, _ ->
                                    aiService.repairWholeStudyMissingPages(
                                        mode = mode,
                                        subjectTitle = subject.title,
                                        unit = unit,
                                        missingPages = missingPages,
                                        missingSourceText = missingSourceText,
                                        language = lang,
                                        selectedModel = activeModel,
                                        auditContext = com.example.domain.ai.AiCallAuditContext(
                                            documentId = unit.documentId,
                                            documentFingerprint = allFiles.firstOrNull { it.id == unit.documentId }?.contentHash.orEmpty(),
                                            stage = "WHOLE_STUDY_PAGE_REPAIR_${mode.key}",
                                            pageNumbersCsv = missingPages.joinToString(",")
                                        )
                                    )
                                }
                            )

                            _workspace.update { it.copy(wholeStudyProgress = null) }

                            if (!completedLedger.isFullyCompleted) {
                                val done = completedLedger.completedUnitsCount
                                val total = completedLedger.totalUnitsCount
                                val partialMsg = if (lang == AppLanguage.AR) {
                                    "توقفت المعالجة عند الدفعة ${done + 1} من $total. تم حفظ الدفعات المكتملة ($done/$total) ويمكنك الضغط على استئناف لإكمال الباقي دون إعادة المعالجة."
                                } else {
                                    "Processing paused at batch ${done + 1} of $total. Completed batches ($done/$total) are saved — tap Resume to continue without re-running completed sections."
                                }
                                _workspace.update {
                                    it.copy(wholeStudyPartialResumeAvailable = done > 0)
                                }
                                updateModeGenerationState(
                                    subjectId = subjectId,
                                    mode = mode,
                                    isGenerating = false,
                                    error = partialMsg
                                )
                                return@launch
                            }

                            val finalContent = completedLedger.mergedMarkdown
                            val title = "${mode.key} - ${studyScope.displayLabel}"
                            cacheLocalArtifact(
                                subjectId = subjectId,
                                mode = mode.key,
                                title = title,
                                content = finalContent,
                                scopeLabel = studyScope.displayLabel
                            )
                            val existingId = subjectArtifacts.value.firstOrNull { it.mode == mode.key }?.id
                            cloudRepo.saveArtifact(
                                subjectId = subjectId,
                                mode = mode.key,
                                title = title,
                                content = finalContent,
                                scopeLabel = studyScope.displayLabel,
                                existingArtifactId = existingId
                            )
                            recordStudyProgress(subject, "STUDY_MODE", mode.key)
                            _workspace.update { it.copy(wholeStudyPartialResumeAvailable = false) }
                            generatedContentForCache = finalContent
                            generatedTitleForCache = title
                            cacheShouldBeSaved = true
                        }
                    }

                    StudyMode.WHITEBOARD -> {
                        val boardJson = aiService.generateWhiteboardLessonJson(
                            subjectTitle = subject.title,
                            scopeLabel = scopeLabel,
                            pdfSources = pdfSources,
                            pageSnapshots = pageSnapshots,
                            chunks = selectedChunks,
                            focusTopic = comparisonFocus,
                            language = lang,
                            selectedModel = activeModel
                        )
                        val title = comparisonFocus.ifBlank { "Smartboard - $scopeLabel" }
                        cacheLocalArtifact(
                            subjectId = subjectId,
                            mode = mode.key,
                            title = title,
                            content = boardJson,
                            scopeLabel = scopeLabel
                        )
                        val existingId = subjectArtifacts.value.firstOrNull { it.mode == mode.key }?.id
                        cloudRepo.saveArtifact(
                            subjectId = subjectId,
                            mode = mode.key,
                            title = title,
                            content = boardJson,
                            scopeLabel = scopeLabel,
                            existingArtifactId = existingId
                        )
                        _workspace.update {
                            it.copy(
                                whiteboardTurns = emptyMap(),
                                whiteboardFeedbackError = null,
                                latestProfessorReplyEventId = null
                            )
                        }
                        recordStudyProgress(subject, "STUDY_MODE", "Professor Smartboard")
                        generatedContentForCache = boardJson
                        generatedTitleForCache = title
                        cacheShouldBeSaved = WhiteboardLesson.fromJson(boardJson) != null
                    }

                    StudyMode.EXPLAIN_3D -> {
                        val sceneJson = aiService.generate3DExplanationJson(
                            subjectTitle = subject.title,
                            pdfSources = pdfSources,
                            pageSnapshots = pageSnapshots,
                            chunks = selectedChunks,
                            focusTopic = comparisonFocus,
                            language = lang,
                            selectedModel = activeModel
                        )
                        val title = comparisonFocus.ifBlank { "3D - $scopeLabel" }
                        cacheLocalArtifact(
                            subjectId = subjectId,
                            mode = mode.key,
                            title = title,
                            content = sceneJson,
                            scopeLabel = scopeLabel
                        )
                        val existingId = subjectArtifacts.value.firstOrNull { it.mode == mode.key }?.id
                        cloudRepo.saveArtifact(
                            subjectId = subjectId,
                            mode = mode.key,
                            title = title,
                            content = sceneJson,
                            scopeLabel = scopeLabel,
                            existingArtifactId = existingId
                        )
                        recordStudyProgress(subject, "STUDY_MODE", "3D Explanation")
                        generatedContentForCache = sceneJson
                        generatedTitleForCache = title
                        cacheShouldBeSaved = Explanation3DScene.fromJson(sceneJson) != null
                    }

                    StudyMode.QA -> {
                        val qaJson = aiService.generateQaBankJson(
                            subjectTitle = subject.title,
                            pdfSources = pdfSources,
                            pageSnapshots = pageSnapshots,
                            chunks = selectedChunks,
                            language = lang,
                            selectedModel = activeModel
                        )
                        val title = "Q&A - $scopeLabel"
                        cacheLocalArtifact(
                            subjectId = subjectId,
                            mode = mode.key,
                            title = title,
                            content = qaJson,
                            scopeLabel = scopeLabel
                        )
                        val existingId = subjectArtifacts.value.firstOrNull { it.mode == mode.key }?.id
                        cloudRepo.saveArtifact(
                            subjectId = subjectId,
                            mode = mode.key,
                            title = title,
                            content = qaJson,
                            scopeLabel = scopeLabel,
                            existingArtifactId = existingId
                        )
                        recordStudyProgress(subject, "STUDY_MODE", "Q&A")
                        generatedContentForCache = qaJson
                        generatedTitleForCache = title
                        cacheShouldBeSaved = QaItem.listFromJson(qaJson).isNotEmpty()
                    }

                    StudyMode.COMPARISON -> {
                        val compJson = aiService.generateComparisonJson(
                            subjectTitle = subject.title,
                            pdfSources = pdfSources,
                            pageSnapshots = pageSnapshots,
                            chunks = selectedChunks,
                            focusTopic = comparisonFocus,
                            language = lang,
                            selectedModel = activeModel
                        )
                        val title = comparisonFocus.ifBlank { "Comparison - $scopeLabel" }
                        cacheLocalArtifact(
                            subjectId = subjectId,
                            mode = mode.key,
                            title = title,
                            content = compJson,
                            scopeLabel = scopeLabel
                        )
                        val existingId = subjectArtifacts.value.firstOrNull { it.mode == mode.key }?.id
                        cloudRepo.saveArtifact(
                            subjectId = subjectId,
                            mode = mode.key,
                            title = title,
                            content = compJson,
                            scopeLabel = scopeLabel,
                            existingArtifactId = existingId
                        )
                        recordStudyProgress(subject, "STUDY_MODE", "Comparison")
                        generatedContentForCache = compJson
                        generatedTitleForCache = title
                        cacheShouldBeSaved = ComparisonTableData.fromJson(compJson) != null
                    }

                    StudyMode.QUIZ -> {
                        val quiz = aiService.generateQuiz(
                            subjectTitle = subject.title,
                            pdfSources = pdfSources,
                            pageSnapshots = pageSnapshots,
                            chunks = selectedChunks,
                            questionCount = quizQuestionCount,
                            language = lang,
                            selectedModel = activeModel
                        )
                        val quizJson = quiz.toJsonString()
                        val title = quiz.quizTitle.ifBlank { "Quiz - $scopeLabel" }
                        cacheLocalArtifact(
                            subjectId = subjectId,
                            mode = mode.key,
                            title = title,
                            content = quizJson,
                            scopeLabel = scopeLabel
                        )
                        val existingId = subjectArtifacts.value.firstOrNull { it.mode == mode.key }?.id
                        cloudRepo.saveArtifact(
                            subjectId = subjectId,
                            mode = mode.key,
                            title = title,
                            content = quizJson,
                            scopeLabel = scopeLabel,
                            existingArtifactId = existingId
                        )
                        _workspace.update {
                            it.copy(
                                activeQuiz = ActiveQuizUiState(
                                    quiz = quiz,
                                    selectedAnswers = emptyMap(),
                                    submitted = false,
                                    score = 0
                                )
                            )
                        }
                        generatedContentForCache = quizJson
                        generatedTitleForCache = title
                        cacheShouldBeSaved = quiz.questions.isNotEmpty()
                    }

                    StudyMode.FLASHCARDS -> {
                        val cards = aiService.generateFlashcards(
                            subjectTitle = subject.title,
                            pdfSources = pdfSources,
                            pageSnapshots = pageSnapshots,
                            chunks = selectedChunks,
                            count = 10,
                            language = lang,
                            selectedModel = activeModel
                        )
                        cloudRepo.addFlashcards(subjectId, cards)
                        recordStudyProgress(subject, "FLASHCARD", "${cards.size} cards")
                        generatedContentForCache = "${cards.size} flashcards"
                        generatedTitleForCache = "Flashcards - $scopeLabel"
                        cacheShouldBeSaved = cards.isNotEmpty()
                    }
                }

                if (cacheShouldBeSaved && materialHash.isNotBlank() && generatedContentForCache.isNotBlank()) {
                    cloudRepo.saveAnalysisCache(
                        AiAnalysisCacheEntity(
                            cacheKey = cacheKey,
                            subjectId = subjectId,
                            operationType = mode.key,
                            scopeFileId = scopeId ?: "ALL",
                            materialHash = materialHash,
                            focusKey = focusKey,
                            languageCode = lang.code,
                            title = generatedTitleForCache,
                            resultJson = generatedContentForCache,
                            modelUsed = activeModel.modelId,
                            isComplete = true
                        )
                    )
                    if (!isUnfiledSubject(subjectId)) {
                        val existingMem = SubjectMemoryData.fromEntity(cloudRepo.getSubjectMemory(subjectId))
                        val mergedMem = SubjectMemoryEngine.mergeFromModeResult(
                            existing = existingMem,
                            subjectId = subjectId,
                            materialHash = materialHash,
                            modeKey = mode.key,
                            resultContent = generatedContentForCache,
                            pages = allPages
                        )
                        cloudRepo.saveSubjectMemory(mergedMem.toEntity())
                    }
                }

                updateModeGenerationState(
                    subjectId = subjectId,
                    mode = mode,
                    isGenerating = false,
                    clearStreamingText = true,
                    clearError = true
                )
            } catch (e: IncompleteStreamException) {
                Log.w(VM_TAG, "Study stream interrupted before completion (${e.reason})", e)
                updateModeGenerationState(
                    subjectId = subjectId,
                    mode = mode,
                    isGenerating = false,
                    streamingText = e.partialText.ifBlank { null },
                    clearStreamingText = e.partialText.isBlank(),
                    error = if (preferences.value.language == AppLanguage.AR)
                        "انقطع البث قبل اكتمال الشرح أو التلخيص (${e.reason}). تم إبقاء الجزء الظاهر على الشاشة دون حفظه كملف مكتمل — اضغط «إعادة المحاولة» لإنتاج شرح كامل."
                    else
                        "Response was interrupted before completing (${e.reason}). Partial output was kept on screen without saving — tap Retry to generate a complete response."
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(VM_TAG, "Study generation timed out", e)
                updateModeGenerationState(
                    subjectId = subjectId,
                    mode = mode,
                    isGenerating = false,
                    error = if (preferences.value.language == AppLanguage.AR)
                        "انتهت مهلة طلب الذكاء الاصطناعي. يرجى المحاولة مرة أخرى."
                    else "AI request timed out. Please retry."
                )
            } catch (e: CancellationException) {
                updateModeGenerationState(subjectId = subjectId, mode = mode, isGenerating = false)
                throw e
            } catch (e: Exception) {
                Log.e(VM_TAG, "Study generation failed", e)
                updateModeGenerationState(
                    subjectId = subjectId,
                    mode = mode,
                    isGenerating = false,
                    error = formatDetailedError(
                        e,
                        fallbackAr = "فشل التوليد عبر جيميناي.",
                        fallbackEn = "Failed to generate study content with Gemini."
                    )
                )
            } finally {
                requestCoordinator.release(reqKey)
            }
        }
        requestCoordinator.trackJob(reqKey, job)
    }

    // --- INTERACTIVE PROFESSOR SMARTBOARD DIALOGUE ---
    fun submitWhiteboardStudentTurn(
        slideIndex: Int,
        slide: WhiteboardSlide,
        studentInput: String,
        isStudentQuestion: Boolean
    ) {
        val trimmed = studentInput.trim()
        if (trimmed.isEmpty()) return
        val subjectId = _workspace.value.activeSubjectId ?: return
        val subject = resolveSubjectOrUnfiled(subjectId) ?: return
        val scopeId = if (isUnfiledSubject(subjectId)) {
            _workspace.value.scopeFileId ?: _workspace.value.selectedPdfFileId
        } else {
            _workspace.value.scopeFileId
        }
        val reqKey = "wb_turn:$subjectId:$slideIndex"
        if (!requestCoordinator.tryAcquire(reqKey)) return

        viewModelScope.launch {
            _workspace.update {
                it.copy(
                    isProfessorEvaluating = true,
                    whiteboardFeedbackError = null
                )
            }
            try {
                if (!networkMonitor.isCurrentlyOnline()) {
                    _workspace.update {
                        it.copy(
                            isProfessorEvaluating = false,
                            whiteboardFeedbackError = if (preferences.value.language == AppLanguage.AR)
                                "لا يوجد اتصال بالإنترنت للتواصل مع الأستاذ."
                            else "No internet connection to reach the professor."
                        )
                    }
                    return@launch
                }
                val allFiles = localDao.getPdfFiles(subjectId)
                val allPages = localDao.getPagesForSubject(subjectId)
                val allChunks = localDao.getChunksForSubject(subjectId)
                val queryForRag = "${slide.title} $trimmed"
                val relevantChunks = RagRetriever.retrieveRelevantChunks(
                    allChunks = allChunks,
                    query = queryForRag,
                    scopeFileId = scopeId,
                    topK = 4
                )
                val (pdfSources, pageSnapshots) = resolveSelectiveMultimodalContext(
                    subjectId = subjectId,
                    scopeFileId = scopeId,
                    files = allFiles,
                    pages = allPages,
                    chunks = allChunks,
                    maxSnapshots = 3
                )
                val recentTurns = _workspace.value.whiteboardTurns[slideIndex].orEmpty()

                val feedback = aiService.evaluateWhiteboardStudentTurn(
                    subjectTitle = subject.title,
                    slide = slide,
                    studentInput = trimmed,
                    isStudentQuestion = isStudentQuestion,
                    recentTurns = recentTurns,
                    pdfSources = pdfSources,
                    pageSnapshots = pageSnapshots,
                    chunks = relevantChunks,
                    language = preferences.value.language,
                    selectedModel = preferences.value.selectedModel
                )
                val entryId = "wb_${System.currentTimeMillis()}_${slideIndex}"
                val newEntry = WhiteboardInteractionEntry(
                    id = entryId,
                    studentInput = trimmed,
                    isStudentQuestion = isStudentQuestion,
                    feedback = feedback
                )
                _workspace.update { state ->
                    val updatedList = state.whiteboardTurns[slideIndex].orEmpty() + newEntry
                    state.copy(
                        isProfessorEvaluating = false,
                        whiteboardTurns = state.whiteboardTurns + (slideIndex to updatedList),
                        latestProfessorReplyEventId = entryId
                    )
                }
            } catch (e: CancellationException) {
                _workspace.update { it.copy(isProfessorEvaluating = false) }
                throw e
            } catch (e: Exception) {
                Log.e(VM_TAG, "Whiteboard professor evaluation failed", e)
                _workspace.update {
                    it.copy(
                        isProfessorEvaluating = false,
                        whiteboardFeedbackError = formatDetailedError(
                            e,
                            fallbackAr = "تعذّر تواصل الأستاذ مع Gemini الآن. حاول مجدداً.",
                            fallbackEn = "The professor could not reach Gemini right now. Please try again."
                        )
                    )
                }
            } finally {
                requestCoordinator.release(reqKey)
            }
        }
    }

    fun consumeLatestProfessorReplyEvent() {
        _workspace.update { it.copy(latestProfessorReplyEventId = null) }
    }

    // --- INTERACTIVE QUIZ ---
    fun setQuizAnswer(questionId: Int, answer: String) {
        _workspace.update { state ->
            if (state.activeQuiz.submitted) return@update state
            state.copy(
                activeQuiz = state.activeQuiz.copy(
                    selectedAnswers = state.activeQuiz.selectedAnswers + (questionId to answer)
                )
            )
        }
    }

    fun submitActiveQuiz() {
        val subjectId = _workspace.value.activeSubjectId ?: return
        val subject = resolveSubjectOrUnfiled(subjectId) ?: return
        val quizState = _workspace.value.activeQuiz
        val quiz = quizState.quiz ?: return
        if (quizState.submitted) return

        val (correct, topicStats) = gradeQuizQuestions(quiz.questions, quizState.selectedAnswers)

        _workspace.update {
            it.copy(
                activeQuiz = it.activeQuiz.copy(
                    submitted = true,
                    score = correct,
                    topicAccuracyMap = topicStats
                )
            )
        }

        viewModelScope.launch {
            val total = quiz.questions.size.coerceAtLeast(1)
            val pct = (correct * 100) / total
            val summary = if (preferences.value.language == AppLanguage.AR)
                "أجاب على $correct من $total بشكل صحيح"
            else "Scored $correct/$total ($pct%)"
            cloudRepo.recordQuizResult(subjectId, quiz.quizTitle, correct, total, summary)
            cloudRepo.recordTopicMasteryBatch(subjectId, topicStats)
            recordStudyProgress(subject, "QUIZ", "${quiz.quizTitle} ($pct%)")
            onLocalDataMutated()
        }
    }

    fun resetQuiz() {
        _workspace.update { it.copy(activeQuiz = ActiveQuizUiState()) }
    }

    // --- FLASHCARDS & SM-2 SPACED REPETITION ---
    fun toggleFlashcardMastery(card: StudyFlashcard, mastered: Boolean) {
        viewModelScope.launch {
            cloudRepo.updateFlashcardMastery(card.id, mastered, card.reviewCount + 1)
            onLocalDataMutated()
        }
    }

    fun rateFlashcardSm2(cardId: String, quality: RecallQuality) {
        viewModelScope.launch {
            cloudRepo.rateFlashcardSm2(cardId, quality)
            onLocalDataMutated()
        }
    }

    fun setTutorTeachingStyle(style: TutorTeachingStyle) {
        _workspace.update { it.copy(tutorTeachingStyle = style) }
    }

    // --- TIMED EXAM LAB & WEAK-TOPIC REMEDIATION ---
    fun generateTimedExam(
        subjectId: String,
        questionCount: Int,
        difficulty: ExamDifficulty,
        timerMinutes: Int,
        feedbackMode: ExamFeedbackMode,
        weakTopicsOnly: Boolean = false
    ) {
        val subject = resolveSubjectOrUnfiled(subjectId) ?: return
        val reqKey = "exam:$subjectId"
        if (!requestCoordinator.tryAcquire(reqKey)) return
        examTimerJob?.cancel()

        viewModelScope.launch {
            _examLabState.value = ActiveQuizUiState(
                subjectId = subjectId,
                difficulty = difficulty,
                timerMinutes = timerMinutes,
                remainingSeconds = timerMinutes * 60,
                feedbackMode = feedbackMode,
                isGenerating = true
            )
            try {
                val lang = preferences.value.language
                val activeModel = preferences.value.selectedModel
                val allFiles = localDao.getPdfFiles(subjectId)
                val allPages = localDao.getPagesForSubject(subjectId)
                val allChunks = localDao.getChunksForSubject(subjectId)

                if (allFiles.isEmpty() && allChunks.isEmpty()) {
                    _examLabState.update {
                        it.copy(
                            isGenerating = false,
                            errorMessage = if (lang == AppLanguage.AR)
                                "يرجى رفع ملف دراسي واحد على الأقل لهذه المادة أولاً."
                            else "Please upload at least one study document to this subject first."
                        )
                    }
                    return@launch
                }

                val materialHash = ContentHashUtil.computeMaterialHash(allFiles, allPages, scopeFileId = null)
                val focusKey = "${questionCount}_${difficulty.name}_${if (weakTopicsOnly) "WEAK" else "ALL"}"
                val cacheKey = ContentHashUtil.buildAnalysisCacheKey(
                    subjectId = subjectId,
                    operationType = "TIMED_EXAM",
                    scopeFileId = null,
                    materialHash = materialHash,
                    focusKey = focusKey,
                    languageCode = lang.code
                )

                if (!weakTopicsOnly && materialHash.isNotBlank()) {
                    val cached = cloudRepo.getCompleteAnalysisCache(cacheKey)
                    val parsedQuiz = cached?.let { GeneratedQuiz.fromJsonString(it.resultJson) }
                    if (cached != null && parsedQuiz != null) {
                        recordCacheHitTelemetry(
                            subjectId = subjectId,
                            operationName = "TimedExam",
                            modelId = cached.modelUsed.ifBlank { activeModel.modelId }
                        )
                        _examLabState.update {
                            it.copy(
                                quiz = parsedQuiz,
                                isGenerating = false,
                                errorMessage = null,
                                remainingSeconds = timerMinutes * 60
                            )
                        }
                        if (timerMinutes > 0) {
                            startExamCountdown()
                        }
                        return@launch
                    }
                }

                if (!networkMonitor.isCurrentlyOnline()) {
                    _examLabState.update {
                        it.copy(
                            isGenerating = false,
                            errorMessage = if (lang == AppLanguage.AR)
                                "لا يوجد اتصال بالإنترنت لإنشاء الامتحان."
                            else "No internet connection to generate the exam."
                        )
                    }
                    return@launch
                }

                val weakTopics = if (weakTopicsOnly) {
                    allTopicMastery.value
                        .filter { it.subjectId == subjectId && it.accuracyPercent < 70 }
                        .map { it.topicLabel }
                        .take(5)
                } else emptyList()

                val selectedChunks = if (weakTopics.isNotEmpty()) {
                    RagRetriever.retrieveRelevantChunks(allChunks, weakTopics.joinToString(" "), null, topK = 6)
                } else {
                    RagRetriever.selectRepresentativeChunks(
                        allChunks = allChunks,
                        scopeFileId = null,
                        maxTotalChars = TaskBudgetProfile.TIMED_EXAM.maxSourceChars
                    )
                }
                val (pdfSources, snapshots) = resolveSelectiveMultimodalContext(
                    subjectId = subjectId,
                    scopeFileId = null,
                    files = allFiles,
                    pages = allPages,
                    chunks = allChunks,
                    maxSnapshots = 3
                )
                if (allChunks.isEmpty() && pdfSources.isEmpty()) {
                    _examLabState.update {
                        it.copy(
                            isGenerating = false,
                            errorMessage = if (lang == AppLanguage.AR)
                                "يرجى رفع ملف دراسي واحد على الأقل لهذه المادة أولاً."
                            else "Please upload at least one study document to this subject first."
                        )
                    }
                    return@launch
                }

                val quiz = aiService.generateQuiz(
                    subjectTitle = subject.title,
                    pdfSources = pdfSources,
                    pageSnapshots = snapshots,
                    chunks = selectedChunks,
                    questionCount = questionCount,
                    language = lang,
                    selectedModel = activeModel,
                    difficulty = difficulty,
                    weakTopicsFocus = weakTopics
                )
                if (!weakTopicsOnly && materialHash.isNotBlank() && quiz.questions.isNotEmpty()) {
                    val quizJson = quiz.toJsonString()
                    cloudRepo.saveAnalysisCache(
                        AiAnalysisCacheEntity(
                            cacheKey = cacheKey,
                            subjectId = subjectId,
                            operationType = "TIMED_EXAM",
                            scopeFileId = "ALL",
                            materialHash = materialHash,
                            focusKey = focusKey,
                            languageCode = lang.code,
                            title = quiz.quizTitle,
                            resultJson = quizJson,
                            modelUsed = activeModel.modelId,
                            isComplete = true
                        )
                    )
                    if (!isUnfiledSubject(subjectId)) {
                        val existingMem = SubjectMemoryData.fromEntity(cloudRepo.getSubjectMemory(subjectId))
                        val mergedMem = SubjectMemoryEngine.mergeFromModeResult(
                            existing = existingMem,
                            subjectId = subjectId,
                            materialHash = materialHash,
                            modeKey = "QUIZ",
                            resultContent = quizJson,
                            pages = allPages,
                            weakTopics = weakTopics
                        )
                        cloudRepo.saveSubjectMemory(mergedMem.toEntity())
                    }
                }
                _examLabState.update {
                    it.copy(
                        quiz = quiz,
                        isGenerating = false,
                        errorMessage = null,
                        remainingSeconds = timerMinutes * 60
                    )
                }
                if (timerMinutes > 0) {
                    startExamCountdown()
                }
            } catch (e: CancellationException) {
                _examLabState.update { it.copy(isGenerating = false) }
                throw e
            } catch (e: Exception) {
                Log.e(VM_TAG, "Timed exam generation failed", e)
                _examLabState.update {
                    it.copy(
                        isGenerating = false,
                        errorMessage = formatDetailedError(
                            e,
                            fallbackAr = "فشل إنشاء الامتحان عبر Gemini.",
                            fallbackEn = "Failed to generate exam with Gemini."
                        )
                    )
                }
            } finally {
                requestCoordinator.release(reqKey)
            }
        }
    }

    private fun startExamCountdown() {
        examTimerJob?.cancel()
        examTimerJob = viewModelScope.launch {
            while (true) {
                delay(1000L)
                val current = _examLabState.value
                if (current.submitted || current.quiz == null) break
                if (current.remainingSeconds <= 1) {
                    _examLabState.update { it.copy(remainingSeconds = 0, timedOut = true) }
                    submitTimedExam()
                    break
                } else {
                    _examLabState.update { it.copy(remainingSeconds = it.remainingSeconds - 1) }
                }
            }
        }
    }

    fun setExamLabAnswer(questionId: Int, answer: String) {
        _examLabState.update { state ->
            if (state.submitted) return@update state
            state.copy(selectedAnswers = state.selectedAnswers + (questionId to answer))
        }
    }

    fun submitTimedExam() {
        examTimerJob?.cancel()
        val state = _examLabState.value
        val quiz = state.quiz ?: return
        if (state.submitted) return
        val subjectId = state.subjectId ?: return
        val subject = currentSubjectsList().firstOrNull { it.id == subjectId }

        val (correct, topicStats) = gradeQuizQuestions(quiz.questions, state.selectedAnswers)
        _examLabState.update {
            it.copy(
                submitted = true,
                score = correct,
                topicAccuracyMap = topicStats
            )
        }
        viewModelScope.launch {
            val total = quiz.questions.size.coerceAtLeast(1)
            val pct = (correct * 100) / total
            val summary = if (preferences.value.language == AppLanguage.AR)
                "امتحان موقوت: $correct من $total ($pct%)"
            else "Timed Exam: $correct/$total ($pct%)"
            cloudRepo.recordQuizResult(subjectId, quiz.quizTitle, correct, total, summary)
            cloudRepo.recordTopicMasteryBatch(subjectId, topicStats)
            if (subject != null) {
                recordStudyProgress(subject, "QUIZ", "${quiz.quizTitle} ($pct%)")
            }
        }
    }

    fun resetTimedExam() {
        examTimerJob?.cancel()
        _examLabState.value = ActiveQuizUiState()
    }

    fun generateWeakTopicsRevisionPlan(subjectId: String) {
        val subject = resolveSubjectOrUnfiled(subjectId) ?: return
        viewModelScope.launch {
            _examLabState.update { it.copy(isGeneratingRevisionPlan = true, revisionPlanText = "") }
            try {
                val weakList = allTopicMastery.value
                    .filter { it.subjectId == subjectId }
                    .sortedBy { it.accuracyPercent }
                    .take(8)
                val summary = if (weakList.isNotEmpty()) {
                    weakList.joinToString("\n") { "- ${it.topicLabel}: ${it.correctCount}/${it.totalCount} (${it.accuracyPercent}%)" }
                } else {
                    "General review of core exam concepts."
                }
                val allChunks = localDao.getChunksForSubject(subjectId)
                val relevant = RagRetriever.retrieveRelevantChunks(
                    allChunks,
                    weakList.joinToString(" ") { it.topicLabel },
                    null,
                    topK = 5
                )
                aiService.streamWeakTopicsRevisionPlan(
                    subjectTitle = subject.title,
                    weakTopicsSummary = summary,
                    chunks = relevant,
                    language = preferences.value.language,
                    selectedModel = preferences.value.selectedModel
                ).collect { partial ->
                    _examLabState.update { it.copy(revisionPlanText = partial) }
                }
                _examLabState.update { it.copy(isGeneratingRevisionPlan = false) }
            } catch (e: CancellationException) {
                _examLabState.update { it.copy(isGeneratingRevisionPlan = false) }
                throw e
            } catch (e: Exception) {
                _examLabState.update {
                    it.copy(
                        isGeneratingRevisionPlan = false,
                        errorMessage = formatDetailedError(
                            e,
                            fallbackAr = "تعذّر إنشاء خطة المراجعة حالياً.",
                            fallbackEn = "Could not generate revision plan right now."
                        )
                    )
                }
            }
        }
    }

    // --- AI HOMEWORK SOLVER ---
    fun solveHomework(
        problemText: String,
        imageUri: Uri?,
        subjectTag: HomeworkSubjectTag,
        context: Context
    ) {
        val cleanText = problemText.trim()
        if (cleanText.isEmpty() && imageUri == null) return
        val reqKey = "homework_solve"
        if (!requestCoordinator.tryAcquire(reqKey)) return

        requestCoordinator.trackJob(
            reqKey,
            viewModelScope.launch {
                if (!networkMonitor.isCurrentlyOnline()) {
                requestCoordinator.release(reqKey)
                _solverState.value = HomeworkSolverUiState(
                    isSolving = false,
                    solverError = if (preferences.value.language == AppLanguage.AR)
                        "لا يوجد اتصال بالإنترنت لحل المسألة."
                    else "No internet connection to solve the problem."
                )
                return@launch
            }
            _solverState.value = HomeworkSolverUiState(isSolving = true)
            try {
                val bitmap: Bitmap? = if (imageUri != null) {
                    withContext(Dispatchers.IO) {
                        val tempFile = File(context.cacheDir, "solver_input_${System.currentTimeMillis()}.jpg")
                        context.contentResolver.openInputStream(imageUri)?.use { input ->
                            tempFile.outputStream().use { output -> input.copyTo(output) }
                        }
                        val decoded = MultiFormatDocumentExtractor.decodeSampledImageBitmap(tempFile, maxDimensionPx = 1280)
                        tempFile.delete()
                        decoded
                    }
                } else null

                val solution = try {
                    aiService.solveHomeworkProblem(
                        problemText = cleanText,
                        imageBitmap = bitmap,
                        subjectTag = subjectTag,
                        language = preferences.value.language,
                        selectedModel = preferences.value.selectedModel
                    )
                } finally {
                    bitmap?.recycle()
                }
                val newId = "hw_${System.currentTimeMillis()}"
                val entity = HomeworkSolutionEntity(
                    id = newId,
                    subjectTag = subjectTag.name,
                    problemText = solution.recognizedProblem.ifBlank { cleanText }.take(500),
                    imagePath = "",
                    solutionJson = solution.toJsonString(),
                    followUpsJson = "[]",
                    createdAtMillis = System.currentTimeMillis()
                )
                cloudRepo.saveHomeworkSolution(entity)
                _solverState.value = HomeworkSolverUiState(
                    activeSolutionId = newId,
                    activeSolution = solution,
                    isSolving = false
                )
            } catch (e: CancellationException) {
                _solverState.update { it.copy(isSolving = false) }
                throw e
            } catch (e: Exception) {
                Log.e(VM_TAG, "Homework solver failed", e)
                _solverState.update {
                    it.copy(
                        isSolving = false,
                        solverError = formatDetailedError(
                            e,
                            fallbackAr = "تعذّر حل المسألة عبر Gemini. تأكد من الاتصال أو وضوح الصورة.",
                            fallbackEn = "Failed to solve problem with Gemini. Check connection or image clarity."
                        )
                    )
                }
            } finally {
                requestCoordinator.release(reqKey)
            }
        })
    }

    fun askHomeworkFollowUp(question: String) {
        val cleanQ = question.trim()
        val currentState = _solverState.value
        val activeSol = currentState.activeSolution ?: return
        if (cleanQ.isEmpty() || currentState.isFollowUpResponding) return

        val updatedHistory = currentState.followUpTurns + HomeworkFollowUpTurn(isUser = true, text = cleanQ)
        _solverState.update {
            it.copy(
                followUpTurns = updatedHistory,
                isFollowUpResponding = true,
                streamingFollowUp = null,
                solverError = null
            )
        }

        viewModelScope.launch {
            try {
                // Accumulate follow-up answer silently in background and render ONCE when complete
                var reply = ""
                aiService.streamHomeworkFollowUp(
                    solution = activeSol,
                    followUpQuestion = cleanQ,
                    history = updatedHistory,
                    language = preferences.value.language,
                    selectedModel = preferences.value.selectedModel
                ).collect { partial ->
                    reply = partial
                }
                val finalTurns = updatedHistory + HomeworkFollowUpTurn(isUser = false, text = reply)
                _solverState.update {
                    it.copy(
                        followUpTurns = finalTurns,
                        streamingFollowUp = null,
                        isFollowUpResponding = false
                    )
                }
                val activeId = _solverState.value.activeSolutionId
                val existingEntity = homeworkHistory.value.firstOrNull { it.id == activeId }
                if (existingEntity != null) {
                    cloudRepo.saveHomeworkSolution(
                        existingEntity.copy(followUpsJson = HomeworkFollowUpTurn.listToJson(finalTurns))
                    )
                }
            } catch (e: CancellationException) {
                _solverState.update { it.copy(isFollowUpResponding = false, streamingFollowUp = null) }
                throw e
            } catch (e: Exception) {
                _solverState.update {
                    it.copy(
                        isFollowUpResponding = false,
                        streamingFollowUp = null,
                        solverError = formatDetailedError(
                            e,
                            fallbackAr = "تعذّر الرد على سؤال المتابعة.",
                            fallbackEn = "Could not answer follow-up question."
                        )
                    )
                }
            }
        }
    }

    fun loadHomeworkFromHistory(entity: HomeworkSolutionEntity) {
        val parsed = HomeworkSolutionData.fromJson(entity.solutionJson) ?: return
        val turns = HomeworkFollowUpTurn.listFromJson(entity.followUpsJson)
        _solverState.value = HomeworkSolverUiState(
            activeSolutionId = entity.id,
            activeSolution = parsed,
            followUpTurns = turns
        )
    }

    fun deleteHomeworkSolution(id: String) {
        viewModelScope.launch {
            cloudRepo.deleteHomeworkSolution(id)
            if (_solverState.value.activeSolutionId == id) {
                _solverState.value = HomeworkSolverUiState()
            }
        }
    }

    fun clearActiveHomework() {
        _solverState.value = HomeworkSolverUiState()
    }

    private fun gradeQuizQuestions(
        questions: List<QuizQuestion>,
        selectedAnswers: Map<Int, String>
    ): Pair<Int, Map<String, Pair<Int, Int>>> {
        var correct = 0
        val topicStats = LinkedHashMap<String, Pair<Int, Int>>()

        for (q in questions) {
            val userAns = selectedAnswers[q.id].orEmpty().trim()
            val expected = q.correctAnswer.trim()
            val isRight = when (q.type) {
                QuizQuestionType.MCQ, QuizQuestionType.TRUE_FALSE ->
                    userAns.equals(expected, ignoreCase = true)
                QuizQuestionType.FILL_BLANK -> {
                    val normUser = RagRetriever.normalizeForSearch(userAns)
                    val normExp = RagRetriever.normalizeForSearch(expected)
                    normUser.isNotBlank() && (normUser == normExp || normUser.contains(normExp) || normExp.contains(normUser))
                }
                QuizQuestionType.SHORT_ANSWER -> {
                    val normUser = RagRetriever.normalizeForSearch(userAns)
                    val normExp = RagRetriever.normalizeForSearch(expected)
                    if (normUser.isBlank()) false
                    else {
                        val expTokens = normExp.split(" ").filter { it.length >= 3 }.distinct()
                        if (expTokens.isEmpty()) normUser.contains(normExp)
                        else expTokens.count { normUser.contains(it) } >= (expTokens.size * 0.4).toInt().coerceAtLeast(1)
                    }
                }
                QuizQuestionType.MATCHING -> {
                    if (q.matchingPairs.isEmpty()) false
                    else {
                        val chosenMap = userAns.split(";;").mapNotNull { entry ->
                            val parts = entry.split("=>")
                            if (parts.size == 2) parts[0].trim() to parts[1].trim() else null
                        }.toMap()
                        val matchedCount = q.matchingPairs.count { (l, r) ->
                            chosenMap[l]?.equals(r, ignoreCase = true) == true
                        }
                        matchedCount >= q.matchingPairs.size
                    }
                }
            }
            if (isRight) correct++
            val tag = q.topicTag.ifBlank { "General" }
            val prev = topicStats[tag] ?: (0 to 0)
            topicStats[tag] = (prev.first + if (isRight) 1 else 0) to (prev.second + 1)
        }
        return correct to topicStats
    }

    // --- AI TUTOR & CONVERSATION HISTORY ---
    fun selectConversation(conversationId: String) {
        val subjectId = _workspace.value.activeSubjectId ?: return
        if (conversationId.isBlank()) return
        _activeConversationIdBySubject.update { it + (subjectId to conversationId) }
        _workspace.update { it.copy(streamingTutorReply = null, tutorError = null) }
        viewModelScope.launch(Dispatchers.IO) {
            val total = runCatching { cloudRepo.countConversationMessages(conversationId) }.getOrDefault(0)
            _totalMessageCountByConversation.update { it + (conversationId to total) }
        }
    }

    fun startNewConversation(title: String = "") {
        val subjectId = _workspace.value.activeSubjectId ?: return
        if (_workspace.value.isTutorResponding) return
        val scopeId = _workspace.value.scopeFileId
        val scopeName = subjectPdfFiles.value.firstOrNull { it.id == scopeId }?.displayName.orEmpty()
        viewModelScope.launch(Dispatchers.IO) {
            val defaultTitle = title.ifBlank {
                if (preferences.value.language == AppLanguage.AR) "محادثة جديدة" else "New Conversation"
            }
            val created = cloudRepo.createConversation(
                subjectId = subjectId,
                title = defaultTitle,
                linkedDocumentId = scopeId.orEmpty(),
                linkedDocumentName = scopeName
            ).getOrNull() ?: return@launch
            _activeConversationIdBySubject.update { it + (subjectId to created.id) }
            _totalMessageCountByConversation.update { it + (created.id to 0) }
            _olderMessagesByConversation.update { it - created.id }
            _workspace.update { it.copy(streamingTutorReply = null, tutorError = null) }
            onLocalDataMutated()
        }
    }

    fun renameConversation(conversationId: String, newTitle: String) {
        val clean = newTitle.trim()
        if (conversationId.isBlank() || clean.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            cloudRepo.renameConversation(conversationId, clean)
            onLocalDataMutated()
        }
    }

    fun togglePinConversation(conversationId: String, isPinned: Boolean) {
        if (conversationId.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            cloudRepo.togglePinConversation(conversationId, isPinned)
            onLocalDataMutated()
        }
    }

    fun deleteConversation(conversationId: String) {
        val subjectId = _workspace.value.activeSubjectId ?: return
        if (conversationId.isBlank() || _workspace.value.isTutorResponding) return
        viewModelScope.launch(Dispatchers.IO) {
            cloudRepo.deleteConversation(conversationId)
            _olderMessagesByConversation.update { it - conversationId }
            _totalMessageCountByConversation.update { it - conversationId }
            val remaining = cloudRepo.getConversations(subjectId)
            val nextId = remaining.firstOrNull()?.id
            _activeConversationIdBySubject.update { map ->
                if (nextId != null) map + (subjectId to nextId) else map - subjectId
            }
            _workspace.update { it.copy(streamingTutorReply = null, tutorError = null) }
            onLocalDataMutated()
        }
    }

    fun loadOlderMessagesForActiveConversation() {
        val convId = activeConversationId.value ?: return
        val currentLoaded = subjectChatMessages.value
        val oldestTs = currentLoaded.firstOrNull()?.createdAt?.toDate()?.time ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val olderBatch = cloudRepo.loadOlderConversationMessages(
                conversationId = convId,
                beforeMillis = oldestTs,
                limit = CONVERSATION_PAGE_SIZE
            )
            val total = runCatching { cloudRepo.countConversationMessages(convId) }.getOrDefault(currentLoaded.size)
            _totalMessageCountByConversation.update { it + (convId to total) }
            if (olderBatch.isNotEmpty()) {
                _olderMessagesByConversation.update { map ->
                    val merged = (olderBatch + map[convId].orEmpty())
                        .distinctBy { it.id }
                        .sortedBy { it.createdAt }
                    map + (convId to merged)
                }
            }
        }
    }

    fun sendTutorQuestion(questionText: String) {
        onLocalDataMutated()
        sendTutorQuestionInternal(questionText = questionText)
    }

    fun sendSmartTeacherPrompt(
        prompt: String,
        intent: AssistantIntentKind,
        styleOverride: TutorTeachingStyle? = null
    ) {
        if (styleOverride != null) {
            _workspace.update { it.copy(tutorTeachingStyle = styleOverride) }
        }
        onLocalDataMutated()
        sendTutorQuestionInternal(
            questionText = prompt,
            intentOverride = intent
        )
    }

    fun retryLastTutorQuestion() {
        val subjectId = _workspace.value.activeSubjectId ?: return
        val remembered = lastTutorPromptBySubject[subjectId]
        val messages = subjectChatMessages.value
        val lastUserIndex = messages.indexOfLast { it.senderRole == "USER" }
        val lastTutorIndex = messages.indexOfLast { it.senderRole == "TUTOR" }
        val lastUserMsg = messages.getOrNull(lastUserIndex)
        val questionToRetry = remembered?.first ?: lastUserMsg?.content.orEmpty()
        if (questionToRetry.isBlank()) return
        val hasPendingUserBubble = lastUserIndex >= 0 && lastUserIndex > lastTutorIndex
        sendTutorQuestionInternal(
            questionText = questionToRetry,
            snippetOverride = remembered?.second,
            skipPersistingUserMessage = hasPendingUserBubble
        )
    }

    private fun sendTutorQuestionInternal(
        questionText: String,
        snippetOverride: String? = null,
        skipPersistingUserMessage: Boolean = false,
        intentOverride: AssistantIntentKind? = null,
        selectedFileNameOverride: String? = null,
        selectedPageOverride: Int? = null
    ) {
        val cleanQuestion = questionText.trim()
        val subjectId = _workspace.value.activeSubjectId ?: return
        val subject = resolveSubjectOrUnfiled(subjectId) ?: return
        if (cleanQuestion.isEmpty()) return
        val reqKey = "chat:$subjectId"
        if (!requestCoordinator.tryAcquire(reqKey)) return

        val isUnfiled = isUnfiledSubject(subjectId)
        val subjectFileIds = subjectPdfFiles.value.map { it.id }.toSet()
        val scopeId = if (isUnfiled) {
            _workspace.value.selectedPdfFileId ?: _workspace.value.scopeFileId
        } else {
            com.example.domain.assistant.SmartTeacherEngine.resolveEffectiveScopeFileId(
                scopeFileId = _workspace.value.scopeFileId,
                selectedPdfFileId = _workspace.value.selectedPdfFileId,
                isExplicitAllFilesScope = _workspace.value.isExplicitAllFilesScope,
                subjectFileIds = subjectFileIds
            )
        }
        val scopeName = selectedFileNameOverride?.takeIf { it.isNotBlank() }
            ?: subjectPdfFiles.value.firstOrNull { it.id == scopeId }?.displayName.orEmpty()
        val snippet = snippetOverride?.takeIf { it.isNotBlank() }
            ?: _workspace.value.selectedSnippet.takeIf { it.isNotBlank() }
        lastTutorPromptBySubject[subjectId] = cleanQuestion to snippet

        requestCoordinator.trackJob(
            reqKey,
            viewModelScope.launch {
                if (!networkMonitor.isCurrentlyOnline()) {
                requestCoordinator.release(reqKey)
                _workspace.update {
                    it.copy(
                        isTutorResponding = false,
                        tutorError = if (preferences.value.language == AppLanguage.AR)
                            "لا يوجد اتصال بالإنترنت لإرسال السؤال للمدرّس الذكي."
                        else "No internet connection to reach AI Tutor."
                    )
                }
                return@launch
            }

            _workspace.update {
                it.copy(
                    isTutorResponding = true,
                    tutorError = null,
                    streamingTutorReply = null,
                    selectedSnippet = ""
                )
            }

            val resolvedConversationId = activeConversationId.value ?: run {
                val conv = cloudRepo.ensureActiveConversation(
                    subjectId = subjectId,
                    defaultTitle = cleanQuestion.take(60),
                    linkedDocumentId = scopeId.orEmpty(),
                    linkedDocumentName = scopeName
                )
                _activeConversationIdBySubject.update { it + (subjectId to conv.id) }
                conv.id
            }

            val priorMessagesSnapshot = subjectChatMessages.value

            if (!skipPersistingUserMessage) {
                val userMsgBody = if (snippet != null) {
                    "$cleanQuestion\n\n> \"${snippet.take(400)}\""
                } else cleanQuestion

                cloudRepo.addChatMessage(
                    subjectId = subjectId,
                    senderRole = "USER",
                    content = userMsgBody,
                    citations = emptyList(),
                    scopeFileName = scopeName,
                    conversationId = resolvedConversationId
                )
            }

            try {
                val allFiles = localDao.getPdfFiles(subjectId)
                val allPages = localDao.getPagesForSubject(subjectId)
                val allChunks = localDao.getChunksForSubject(subjectId)
                val (pdfSources, pageSnapshots) = resolveSelectiveMultimodalContext(
                    subjectId = subjectId,
                    scopeFileId = scopeId,
                    files = allFiles,
                    pages = allPages,
                    chunks = allChunks,
                    maxSnapshots = 2
                )
                val queryForRag = if (snippet != null) "$cleanQuestion $snippet" else cleanQuestion
                val analyzedQuery = QueryUnderstandingEngine.analyze(
                    rawQuery = queryForRag,
                    recentHistory = priorMessagesSnapshot
                )
                val workflowIntent = WorkflowIntentClassifier.classify(cleanQuestion)
                val activeFileIdForDoc = scopeId ?: _workspace.value.selectedPdfFileId

                // WORKFLOW A (Page-based) vs WORKFLOW B (Full-Document Topic Knowledge Assembly) + Hybrid RAG
                var intelligenceContextBonus = ""

                suspend fun runHybridRag(): List<PdfChunkEntity> {
                    val scopedPool = allChunks.filter { scopeId.isNullOrBlank() || it.pdfFileId == scopeId }
                    val lexicalPreCandidates = RagRetriever.retrieveRankedChunks(
                        allChunks = scopedPool,
                        query = analyzedQuery.effectiveSearchQuery,
                        scopeFileId = scopeId,
                        topK = 18,
                        expandedTerms = analyzedQuery.expandedTerms
                    ).map { it.chunk }
                    val candidatePool = if (lexicalPreCandidates.isNotEmpty()) lexicalPreCandidates else scopedPool.take(16)
                    val customKey = prefsRepo.getCustomGeminiApiKeyNow()
                    val semanticOutcome = if (customKey.isNotBlank() && candidatePool.isNotEmpty()) {
                        SemanticEmbeddingEngine.scoreCandidatesSemantically(
                            apiKey = customKey,
                            subjectId = subjectId,
                            query = analyzedQuery.effectiveSearchQuery,
                            candidateChunks = candidatePool,
                            repository = cloudRepo,
                            scopeFileId = scopeId
                        )
                    } else {
                        null
                    }
                    val hybrid = RagRetriever.retrieveHybrid(
                        allChunks = scopedPool,
                        analyzedQuery = analyzedQuery,
                        scopeFileId = scopeId,
                        semanticScoresByChunkKey = semanticOutcome?.scoresByChunkKey.orEmpty(),
                        embeddingModelUsed = semanticOutcome?.modelUsed.orEmpty(),
                        topK = analyzedQuery.recommendedTopK.coerceAtMost(TaskBudgetProfile.CHAT_QA.topKChunks + 4)
                    )
                    if (hybrid.sufficiency != EvidenceSufficiency.STRONG && !hybrid.insufficientReason.isNullOrBlank()) {
                        intelligenceContextBonus += buildString {
                            appendLine("\n[RAG EVIDENCE SUFFICIENCY: ${hybrid.sufficiency.name}]")
                            appendLine(hybrid.insufficientReason)
                            appendLine("If the imported material does not contain complete evidence for part of the question, state that honestly and do NOT fabricate page numbers or document quotes.")
                        }
                    }
                    return hybrid.chunks
                }

                val relevantChunks: List<PdfChunkEntity> = when (workflowIntent) {
                    is QueryWorkflowIntent.PageRequest -> {
                        val targetFile = allFiles.firstOrNull { it.id == activeFileIdForDoc } ?: allFiles.firstOrNull()
                        val pageBlocks = if (targetFile != null && docIntelligenceDao != null) {
                            val existing = docIntelligenceDao.getBlocksForPage(targetFile.id, workflowIntent.pageNumber)
                            if (existing.isEmpty() && docIntelligenceEngine != null) {
                                val filePages = allPages.filter { it.pdfFileId == targetFile.id }
                                runCatching {
                                    docIntelligenceEngine.ensureExtractedStructure(targetFile, filePages, forceRebuild = false)
                                }
                                docIntelligenceDao.getBlocksForPage(targetFile.id, workflowIntent.pageNumber)
                            } else existing
                        } else emptyList()

                        if (pageBlocks.isNotEmpty() && targetFile != null) {
                            intelligenceContextBonus = buildString {
                                appendLine("\n[WORKFLOW A — COMPLETE PAGE RETRIEVAL]")
                                appendLine("All ${pageBlocks.size} extracted blocks of Page ${workflowIntent.pageNumber} (${targetFile.displayName}) are provided below.")
                                appendLine("Explain EVERY concept, definition, equation, table, figure caption, and detail on this page thoroughly without skipping anything.")
                                appendLine("Mark facts clearly: [Document Fact — ${targetFile.displayName} p.${workflowIntent.pageNumber}], [AI Explanation], and only if helpful [External Knowledge].")
                            }
                            pageBlocks.mapIndexed { idx, block ->
                                PdfChunkEntity(
                                    pdfFileId = block.documentId,
                                    subjectId = block.subjectId,
                                    fileName = block.fileName,
                                    pageNumber = block.pageNumber,
                                    chunkIndex = idx,
                                    text = "[${block.blockType} | ${block.blockId}] ${block.content}",
                                    normalizedText = block.content.lowercase()
                                )
                            }
                        } else {
                            val exactPageChunks = allChunks.filter { c ->
                                c.pageNumber == workflowIntent.pageNumber &&
                                    (activeFileIdForDoc == null || c.pdfFileId == activeFileIdForDoc)
                            }
                            exactPageChunks.ifEmpty { runHybridRag() }
                        }
                    }

                    is QueryWorkflowIntent.TopicRequest -> {
                        val assembledPkg = deepTopicTeachingEngine?.let { engine ->
                            runCatching {
                                engine.assembleTopicPackage(
                                    subjectId = subjectId,
                                    documentId = scopeId,
                                    topicQuery = workflowIntent.topicQuery
                                )
                            }.getOrNull()
                        }

                        if (assembledPkg != null && assembledPkg.orderedBlocks.isNotEmpty()) {
                            intelligenceContextBonus = buildString {
                                appendLine("\n[WORKFLOW B — FULL-DOCUMENT TOPIC KNOWLEDGE ASSEMBLY]")
                                appendLine("Topic: ${assembledPkg.resolvedTitle}")
                                appendLine("Assembled ${assembledPkg.orderedBlocks.size} blocks across pages: ${assembledPkg.sourcePages.joinToString(", ")}")
                                if (assembledPkg.relatedCrossReferences.isNotEmpty()) {
                                    appendLine("Cross-chapter links: ${assembledPkg.relatedCrossReferences.take(8).joinToString(" | ")}")
                                }
                                if (assembledPkg.missingOrOcrPendingPages.isNotEmpty()) {
                                    appendLine("Coverage gap warning: OCR-pending/failed pages in document: ${assembledPkg.missingOrOcrPendingPages.joinToString(", ")}")
                                }
                                appendLine("Teach ALL assembled blocks in extreme academic depth — never shorten to a brief summary. Clearly separate Document Facts (with clickable citations), AI Explanations, and any External Knowledge.")
                            }
                            assembledPkg.orderedBlocks.take(32).mapIndexed { idx, block ->
                                PdfChunkEntity(
                                    pdfFileId = block.documentId,
                                    subjectId = block.subjectId,
                                    fileName = block.fileName,
                                    pageNumber = block.pageNumber,
                                    chunkIndex = idx,
                                    text = "[${block.blockType} | ${block.blockId}] ${block.content}",
                                    normalizedText = block.content.lowercase()
                                )
                            }
                        } else {
                            runHybridRag()
                        }
                    }
                }
                val memoryData = if (isUnfiled) null else SubjectMemoryData.fromEntity(cloudRepo.getSubjectMemory(subjectId))
                val contextBundle = SubjectMemoryEngine.selectContextForQuestion(
                    memory = memoryData,
                    question = cleanQuestion,
                    recentMessages = priorMessagesSnapshot
                )
                val globalAiMem = preferences.value.globalAiMemory
                val activeFileIdForMemory = scopeId ?: _workspace.value.selectedPdfFileId
                val activeFileNameForMemory = subjectPdfFiles.value.firstOrNull { it.id == activeFileIdForMemory }?.displayName
                val docAiMem = activeFileIdForMemory?.let { cloudRepo.getDocumentAiMemory(it) }
                val customMemoryBlock = AiMemoryPromptComposer.composeMemoryPromptBlock(
                    globalConfig = globalAiMem,
                    documentMemory = docAiMem,
                    activePdfFileId = activeFileIdForMemory,
                    activePdfFileName = activeFileNameForMemory,
                    language = preferences.value.language
                )
                val useSessionContext = globalAiMem.sessionContextEnabled
                val unifiedScope = if (!scopeId.isNullOrBlank()) {
                    KnowledgeQueryScope.SpecificFile(subjectId = subjectId, fileId = scopeId)
                } else {
                    KnowledgeQueryScope.SubjectOnly(subjectId = subjectId)
                }
                val unifiedSearchResult = runCatching {
                    searchUnifiedKnowledge(
                        query = queryForRag,
                        filter = KnowledgeSearchFilter(scope = unifiedScope, topK = 8)
                    )
                }.getOrNull() ?: UnifiedKnowledgeSearchResult(
                    query = queryForRag,
                    scope = unifiedScope,
                    items = emptyList(),
                    distinctSubjectIds = emptySet(),
                    distinctFileIds = emptySet(),
                    analyzedQuery = analyzedQuery
                )
                val assistantIntent = intentOverride ?: CentralAssistantOrchestrator.classifyIntent(
                    query = cleanQuestion,
                    hasSelectedText = !snippet.isNullOrBlank()
                )
                val assistantSufficiency = CentralAssistantOrchestrator.evaluateEvidenceSufficiency(unifiedSearchResult)
                val assistantRequest = CentralAssistantRequest(
                    query = cleanQuestion,
                    scope = unifiedScope,
                    subjectTitle = subject.title,
                    language = preferences.value.language,
                    allowGeneralKnowledge = true,
                    selectedText = snippet.orEmpty(),
                    selectedPageNumber = selectedPageOverride ?: _workspace.value.currentPageNumber
                )
                val groundedOrchestratorDirectives = CentralAssistantOrchestrator.buildGroundedPrompt(
                    request = assistantRequest,
                    intent = assistantIntent,
                    sufficiency = assistantSufficiency,
                    searchResult = unifiedSearchResult
                )
                val indexCoverage = com.example.domain.assistant.SmartTeacherEngine.assessDocumentIndexCoverage(
                    files = allFiles,
                    pages = allPages,
                    effectiveScopeFileId = scopeId,
                    subjectId = subjectId
                )
                val coverageDirective = if (indexCoverage.isEmpty || indexCoverage.isPartial) {
                    buildString {
                        appendLine("\n[DOCUMENT EXTRACTION COVERAGE — BE HONEST]")
                        appendLine("Indexed ${indexCoverage.indexedPages}/${indexCoverage.totalPages} pages in active scope.")
                        appendLine("Do NOT pretend the entire file was read. Clearly label any general knowledge you add beyond indexed pages.")
                    }
                } else ""
                val combinedSubjectMemory = buildString {
                    if (contextBundle.targetedMemoryBlock.isNotBlank()) appendLine(contextBundle.targetedMemoryBlock)
                    if (coverageDirective.isNotBlank()) appendLine(coverageDirective)
                    if (intelligenceContextBonus.isNotBlank()) appendLine(intelligenceContextBonus)
                    appendLine(groundedOrchestratorDirectives)
                }.trim()

                val requestedModelId = preferences.value.selectedModel.modelId
                // Stream chunks progressively to the chat UI (throttled ~45ms so rapid token bursts never freeze Compose)
                var fullReply = ""
                var lastUiEmitMs = 0L
                aiService.streamTutorReply(
                    subjectTitle = subject.title,
                    question = cleanQuestion,
                    selectedSnippet = snippet,
                    scopeFileName = scopeName.ifBlank { null },
                    pdfSources = pdfSources,
                    pageSnapshots = pageSnapshots,
                    retrievedChunks = relevantChunks,
                    recentHistory = if (useSessionContext) contextBundle.trimmedRecentHistory else emptyList(),
                    language = preferences.value.language,
                    selectedModel = preferences.value.selectedModel,
                    teachingStyle = _workspace.value.tutorTeachingStyle,
                    subjectMemoryContext = combinedSubjectMemory,
                    earlierConversationSummary = if (useSessionContext) contextBundle.earlierConversationSummary else "",
                    customMemoryPromptBlock = customMemoryBlock
                ).collect { partial ->
                    if (partial.length >= fullReply.length) {
                        fullReply = partial
                        val now = System.currentTimeMillis()
                        if (now - lastUiEmitMs >= 45L || lastUiEmitMs == 0L) {
                            lastUiEmitMs = now
                            _workspace.update { state ->
                                if (state.streamingTutorReply == partial) state
                                else state.copy(streamingTutorReply = partial)
                            }
                        }
                    }
                }
                // Flush final streamed snapshot immediately before finalizing
                if (fullReply.isNotBlank() && _workspace.value.streamingTutorReply != fullReply) {
                    _workspace.update { it.copy(streamingTutorReply = fullReply) }
                }

                val tutorTruncReason = AiCompletenessValidator.detectTruncationReason(
                    text = fullReply,
                    finishReason = "STOP",
                    isStream = false,
                    requireSubstantiveProse = false
                )
                if (fullReply.isBlank() || tutorTruncReason != null) {
                    throw IncompleteStreamException(
                        partialText = fullReply,
                        reason = tutorTruncReason ?: "IncompleteReply"
                    )
                }

                val allFilesForAnchors = subjectPdfFiles.value.ifEmpty { allFiles }
                val parsedTextWithAnchors = PdfSourceNavigator.parseTextWithInlineSourceAnchors(
                    rawText = fullReply,
                    files = allFilesForAnchors,
                    pages = allPages,
                    chunks = relevantChunks
                )
                val verifiedAnchors = RagRetriever.validateSourceAnchors(
                    anchors = parsedTextWithAnchors.anchors,
                    files = allFilesForAnchors,
                    pages = allPages,
                    evidenceChunks = relevantChunks,
                    scopeFileId = scopeId
                )
                val executedModelId = aiUsageStats.value.lastModelId.ifBlank { requestedModelId }

                val verifiedCitations = verifiedAnchors.mapIndexed { idx, anchor ->
                    val matchedHit = unifiedSearchResult.items.firstOrNull {
                        it.fileName.equals(anchor.documentName, ignoreCase = true) && it.pageNumber == anchor.pageNumber
                    } ?: unifiedSearchResult.items.getOrNull(idx)
                    com.example.domain.assistant.CentralAssistantSourceCitation(
                        subjectId = subjectId,
                        subjectTitle = subject.title,
                        fileId = matchedHit?.fileId ?: allFilesForAnchors.firstOrNull { it.displayName == anchor.documentName }?.id.orEmpty(),
                        fileName = anchor.documentName,
                        pageNumber = anchor.pageNumber,
                        sectionTitle = matchedHit?.sectionTitle.orEmpty(),
                        versionFingerprint = matchedHit?.versionFingerprint.orEmpty(),
                        snippet = matchedHit?.snippet.orEmpty()
                    )
                }.ifEmpty {
                    CentralAssistantOrchestrator.buildCitations(unifiedSearchResult, maxCitations = 6)
                }
                val structuredResponse = CentralAssistantOrchestrator.buildStructuredResponse(
                    id = "resp_${System.currentTimeMillis()}",
                    request = assistantRequest,
                    intent = assistantIntent,
                    sufficiency = assistantSufficiency,
                    citations = verifiedCitations,
                    generatedMarkdown = fullReply
                )
                val msgKey = fullReply.trim().take(120)

                cloudRepo.addChatMessage(
                    subjectId = subjectId,
                    senderRole = "TUTOR",
                    content = fullReply,
                    citations = verifiedAnchors.map { it.toStorageString() },
                    scopeFileName = scopeName,
                    conversationId = resolvedConversationId,
                    modelUsed = executedModelId,
                    requestedModelId = requestedModelId
                )
                val updatedCount = runCatching { cloudRepo.countConversationMessages(resolvedConversationId) }.getOrDefault(0)
                _totalMessageCountByConversation.update { it + (resolvedConversationId to updatedCount) }
                recordStudyProgress(subject, "TUTOR", cleanQuestion.take(80))

                _workspace.update {
                    it.copy(
                        isTutorResponding = false,
                        streamingTutorReply = null,
                        centralAssistantResponsesByMsgKey = it.centralAssistantResponsesByMsgKey + (msgKey to structuredResponse)
                    )
                }
            } catch (e: IncompleteStreamException) {
                Log.w(VM_TAG, "AI Tutor stream interrupted before completion (${e.reason})", e)
                _workspace.update {
                    it.copy(
                        isTutorResponding = false,
                        streamingTutorReply = e.partialText.ifBlank { null },
                        tutorError = if (preferences.value.language == AppLanguage.AR)
                            "انقطع الرد قبل الاكتمال (${e.reason}) وتم الاحتفاظ بالجزء الذي وصل. اضغط «إعادة المحاولة» لإنتاج رد كامل."
                        else "Tutor reply was interrupted before completion (${e.reason}); partial text was preserved. Tap Retry for a complete answer."
                    )
                }
            } catch (e: com.example.data.ai.AiStreamingInterruptedException) {
                Log.w(VM_TAG, "AI Tutor transport stream interrupted (${e.reason})", e)
                _workspace.update {
                    it.copy(
                        isTutorResponding = false,
                        streamingTutorReply = e.partialText.ifBlank { null },
                        tutorError = if (preferences.value.language == AppLanguage.AR)
                            "انقطع البث المباشر أثناء التوليد (${e.reason}) وتم الاحتفاظ بالجزء الذي وصل."
                        else "Live stream interrupted mid-generation (${e.reason}); received partial text was preserved."
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(VM_TAG, "AI Tutor timed out", e)
                _workspace.update {
                    it.copy(
                        isTutorResponding = false,
                        streamingTutorReply = it.streamingTutorReply?.takeIf { s -> s.isNotBlank() },
                        tutorError = if (preferences.value.language == AppLanguage.AR)
                            "انتهت مهلة رد المدرّس الذكي. يرجى المحاولة مرة أخرى."
                        else "AI Tutor timed out. Please try again."
                    )
                }
            } catch (e: CancellationException) {
                _workspace.update { it.copy(isTutorResponding = false, streamingTutorReply = null) }
                throw e
            } catch (e: Exception) {
                Log.e(VM_TAG, "AI Tutor failed", e)
                _workspace.update {
                    it.copy(
                        isTutorResponding = false,
                        streamingTutorReply = it.streamingTutorReply?.takeIf { s -> s.isNotBlank() },
                        tutorError = formatDetailedError(
                            e,
                            fallbackAr = "تعذّر الحصول على رد من المدرّس الذكي.",
                            fallbackEn = "AI Tutor failed to respond."
                        )
                    )
                }
            } finally {
                if (_workspace.value.isTutorResponding) {
                    _workspace.update { it.copy(isTutorResponding = false) }
                }
                requestCoordinator.release(reqKey)
            }
        })
    }

    fun clearSubjectChat() {
        val subjectId = _workspace.value.activeSubjectId ?: return
        if (_workspace.value.isTutorResponding) return
        val activeConvId = activeConversationId.value
        viewModelScope.launch(Dispatchers.IO) {
            if (!activeConvId.isNullOrBlank()) {
                cloudRepo.clearConversationMessages(activeConvId)
                _olderMessagesByConversation.update { it - activeConvId }
                _totalMessageCountByConversation.update { it + (activeConvId to 0) }
            } else {
                cloudRepo.clearChatMessages(subjectId)
            }
            _workspace.update {
                it.copy(
                    streamingTutorReply = null,
                    tutorError = null
                )
            }
        }
    }

    // --- HELPERS ---
    private suspend fun recordCacheHitTelemetry(
        subjectId: String,
        operationName: String,
        modelId: String
    ) {
        val cleanModel = modelId.ifBlank { preferences.value.selectedModel.modelId }
        prefsRepo.recordAiUsage(
            AiUsageEvent(
                modelId = cleanModel,
                taskLabel = operationName,
                promptTokens = 0,
                outputTokens = 0,
                totalTokens = 0,
                usageMetadataAvailable = false,
                apiRequestCount = 0,
                durationMs = 1L,
                usedCache = true,
                reusedPreviousResult = true,
                status = "CACHE_HIT",
                subjectId = subjectId
            )
        )
        cloudRepo.recordAiUsageLog(
            AiUsageLogEntity(
                id = "log_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}",
                operationName = operationName,
                subjectId = subjectId,
                modelId = cleanModel,
                apiRequestCount = 0,
                inputTokens = 0,
                outputTokens = 0,
                totalTokens = 0,
                hasActualUsageMetadata = false,
                durationMs = 1L,
                usedCache = true,
                reusedPreviousResult = true,
                retried = false,
                retryReason = "",
                status = "CACHE_HIT"
            )
        )
    }

    internal fun isStudyResultComplete(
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

    private suspend fun resolveSelectiveMultimodalContext(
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

    private fun cacheLocalArtifact(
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

    private suspend fun resolvePdfSources(subjectId: String, scopeFileId: String?): List<PdfInlineSource> {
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

    private suspend fun renderCompactPageSnapshots(
        subjectId: String,
        scopeFileId: String?,
        maxPages: Int = 4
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

            for (pageNum in candidatePages.take(remaining)) {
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

    private fun formatDetailedError(e: Throwable, fallbackAr: String, fallbackEn: String): String =
        StudyErrorFormatter.formatDetailedError(
            error = e,
            isArabic = preferences.value.language == AppLanguage.AR,
            hasCustomApiKey = preferences.value.providerApiKeys.hasAnyKey(),
            fallbackAr = fallbackAr,
            fallbackEn = fallbackEn
        )

    private suspend fun recordStudyProgress(subject: StudySubject, type: String, detail: String) {
        if (isUnfiledSubject(subject.id)) return
        val nextPct = (subject.progressPercent + 6).coerceAtMost(100)
        cloudRepo.updateSubjectProgress(subjectId = subject.id, progressPercent = nextPct)
        cloudRepo.recordActivity(subject.id, subject.title, type, detail)
    }

    private fun computeSubjectProgress(files: List<PdfFileEntity>, existingPct: Int): Int {
        if (files.isEmpty()) return existingPct
        val totalPages = files.sumOf { it.pageCount }.coerceAtLeast(1)
        val readPages = files.sumOf { it.lastReadPage.coerceAtMost(it.pageCount) }
        val readPct = ((readPages.toFloat() / totalPages.toFloat()) * 60f).toInt()
        return maxOf(existingPct, readPct).coerceIn(0, 100)
    }

    private fun currentSubjectsList(): List<StudySubject> =
        (subjectsState.value as? DataUiState.Success)?.data ?: emptyList()

    private fun <T> Flow<T>.asSafeUiState(fallbackMsg: String): StateFlow<DataUiState<T>> =
        this.map<T, DataUiState<T>> { DataUiState.Success(it) }
            .catch { error ->
                val root = unwrapOrRethrow(error)
                Log.w(VM_TAG, fallbackMsg, root)
                emit(DataUiState.Error(root.message ?: fallbackMsg))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = DataUiState.Loading
            )

    // --- AUTONOMOUS AI PRIVATE TUTOR ENGINE ---
    private fun attachAutonomousObservers(subjectId: String) {
        autonomousObserversJob?.cancel()
        autonomousObserversJob = viewModelScope.launch {
            launch {
                cloudRepo.observeCourseTopics(subjectId).collectLatest { topics ->
                    _autonomousTutorState.update { st ->
                        val activeId = st.activeTopicId.takeIf { id -> topics.any { it.id == id } }
                            ?: topics.firstOrNull { it.coverageStatus != TopicCoverageStatus.MASTERED.key }?.id
                            ?: topics.firstOrNull()?.id.orEmpty()
                        st.copy(syllabusTopics = topics, activeTopicId = activeId)
                    }
                }
            }
            launch {
                cloudRepo.observeExtractionReport(subjectId).collectLatest { report ->
                    _autonomousTutorState.update { it.copy(extractionReport = report) }
                }
            }
            launch {
                val restored = withContext(Dispatchers.IO) {
                    val savedSession = cloudRepo.getAutonomousSession(subjectId) ?: return@withContext null
                    val envelope = AutonomousTeachingSessionEnvelope.fromJsonString(savedSession.interruptStackJson)
                    val restoredBoards = envelope.classroomBoards
                    val restoredActiveBoard = restoredBoards.firstOrNull { it.id == envelope.activeBoardId }
                        ?: restoredBoards.firstOrNull()
                    val restoredBusy = LessonPreparationEngine.buildGroundedBusyActivities(
                        boards = restoredBoards,
                        plan = envelope.preparationPlan,
                        language = preferences.value.language
                    )
                    val fallbackElements = restoredActiveBoard?.boardElements?.ifEmpty {
                        SmartboardElement.listFromJson(savedSession.boardElementsJson)
                    } ?: SmartboardElement.listFromJson(savedSession.boardElementsJson)
                    val fallbackSegments = restoredActiveBoard?.segments?.ifEmpty {
                        SpokenBoardSegment.listFromJson(savedSession.segmentsHistoryJson)
                    } ?: SpokenBoardSegment.listFromJson(savedSession.segmentsHistoryJson)
                    Triple(savedSession, envelope, Pair(restoredActiveBoard, Pair(restoredBusy, Pair(fallbackElements, fallbackSegments))))
                }
                if (restored != null) {
                    val (savedSession, envelope, bundle) = restored
                    val (restoredActiveBoard, inner) = bundle
                    val (restoredBusy, media) = inner
                    val (fallbackElements, fallbackSegments) = media
                    val restoredBoards = envelope.classroomBoards
                    _autonomousTutorState.update { st ->
                        st.copy(
                            sessionId = envelope.sessionId.ifBlank { "session_${subjectId.take(10)}" },
                            activeTopicId = savedSession.activeTopicId.ifBlank { st.activeTopicId },
                            preferredStyle = AutonomousTeachingStyle.fromKey(savedSession.preferredStyleKey),
                            teachingState = if (envelope.teachingState == AutonomousTeachingState.GENERATING ||
                                envelope.teachingState == AutonomousTeachingState.EVALUATING
                            ) AutonomousTeachingState.RESUMING else envelope.teachingState,
                            isAutopilotEnabled = envelope.isAutopilotEnabled,
                            isVoiceAutoListenEnabled = envelope.isVoiceAutoListenEnabled,
                            turnCount = savedSession.turnCount,
                            currentHeadline = envelope.currentHeadline.ifBlank {
                                restoredActiveBoard?.title ?: st.currentHeadline
                            },
                            currentSubConcept = envelope.currentSubConcept,
                            boardElements = fallbackElements,
                            segments = fallbackSegments,
                            interruptStack = envelope.interruptStack,
                            completedObjectivesList = envelope.completedObjectives,
                            remainingObjectivesList = envelope.remainingObjectives,
                            rollingContextSummary = envelope.rollingContextSummary,
                            qaHistory = envelope.qaHistory,
                            latestAnswerEvaluation = envelope.qaHistory.lastOrNull(),
                            askedQuestionsHistory = envelope.askedQuestionsHistory,
                            reteachAttemptsByConcept = envelope.reteachAttemptsByConcept,
                            checkpointQuestion = envelope.checkpointQuestion,
                            checkpointHint = envelope.checkpointHint,
                            questionType = envelope.questionType,
                            preparationPlan = envelope.preparationPlan,
                            classroomBoards = restoredBoards,
                            activeBoardId = restoredActiveBoard?.id.orEmpty(),
                            activeSegmentIndexSaved = envelope.activeSegmentIndexSaved.coerceAtLeast(0),
                            showProfessorInBoard = envelope.showProfessorInBoard,
                            professorDockSide = envelope.professorDockSide,
                            previousBoardIdBeforeQuiz = envelope.previousBoardIdBeforeQuiz,
                            inBoardQuiz = envelope.inBoardQuiz,
                            busyActivities = restoredBusy
                        )
                    }
                }
            }
        }
    }

    private suspend fun refreshExtractionReport(subjectId: String) {
        runCatching {
            val report = ingestionEngine.computeExtractionReport(subjectId)
            cloudRepo.saveExtractionReport(report)
        }.onFailure { err ->
            Log.w(VM_TAG, "Failed computing extraction report", err)
        }
    }

    fun runRemainingOcrForActiveSubject() {
        val subjectId = _workspace.value.activeSubjectId ?: return
        if (_autonomousTutorState.value.isRunningRemainingOcr) return
        val lang = preferences.value.language
        if (!networkMonitor.isCurrentlyOnline()) {
            val msg = if (lang == AppLanguage.AR)
                "التحليل البصري OCR يتطلب اتصالاً بالإنترنت."
            else "Vision OCR requires an active internet connection."
            _autonomousTutorState.update { it.copy(errorMessage = msg) }
            _workspace.update { it.copy(statusBannerMessage = msg) }
            return
        }
        viewModelScope.launch {
            _autonomousTutorState.update { it.copy(isRunningRemainingOcr = true, errorMessage = null) }
            _workspace.update { it.copy(statusBannerMessage = null) }
            try {
                ingestionEngine.runRemainingVisionOcrForSubject(
                    subjectId = subjectId,
                    language = lang,
                    selectedModel = preferences.value.selectedModel,
                    maxPagesPerPass = 25,
                    onProgress = { prog -> _workspace.update { it.copy(ingestionProgress = prog) } }
                )
                cloudRepo.invalidateSubjectAnalysisCache(subjectId)
                refreshExtractionReport(subjectId)
                refreshDocumentIntelligenceStructure(subjectId, forceRebuild = true)
                val activeFileId = _workspace.value.selectedPdfFileId
                val activePageNum = _workspace.value.currentPageNumber
                if (!activeFileId.isNullOrBlank()) {
                    val refreshedPage = localDao.getPage(activeFileId, activePageNum)
                    if (refreshedPage != null) {
                        _workspace.update { it.copy(currentPageEntity = refreshedPage) }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val formatted = formatDetailedError(
                    e,
                    fallbackAr = "تعذّر إكمال التحليل البصري OCR لبعض الصفحات.",
                    fallbackEn = "Could not finish remaining Vision OCR."
                )
                _autonomousTutorState.update { it.copy(errorMessage = formatted) }
                _workspace.update { it.copy(statusBannerMessage = formatted) }
            } finally {
                _workspace.update { it.copy(ingestionProgress = null) }
                _autonomousTutorState.update { it.copy(isRunningRemainingOcr = false) }
            }
        }
    }

    /**
     * Executes the complete 11-stage Material Processing & Lesson Generation pipeline:
     *  1. PDF_IMPORT
     *  2. PDF_VALIDATION
     *  3. NATIVE_TEXT_EXTRACTION
     *  4. SELECTIVE_VISION_OCR
     *  5. TEXT_CLEANING
     *  6. INTELLIGENT_CHUNKING
     *  7. RAG_INDEXING
     *  8. COURSE_STRUCTURE_GENERATION
     *  9. TOPIC_EXTRACTION
     * 10. LESSON_GENERATION
     * 11. PROFESSOR_TEACHING_MODE
     *
     * Automatically selects the first curriculum topic after syllabus creation, generates the first
     * complete interactive lesson (spoken segments + smartboard elements), verifies non-empty output,
     * and launches Professor Teaching Mode with voice narration.
     * Supports resuming directly from [resumeFromStage] without re-extracting or re-analyzing PDFs.
     */
    fun buildFullCourseSyllabus(resumeFromStage: MaterialPipelineStage? = null) {
        val subjectId = _workspace.value.activeSubjectId ?: return
        val subject = resolveSubjectOrUnfiled(subjectId) ?: return
        val currentSt = _autonomousTutorState.value
        if (currentSt.isBuildingSyllabus || currentSt.isGeneratingTurn || syllabusPipelineJob?.isActive == true) {
            return
        }
        val reqKey = "syllabus:$subjectId"
        if (!requestCoordinator.tryAcquire(reqKey)) return

        tutorTurnJob?.cancel()
        syllabusPipelineJob = viewModelScope.launch {
            val lang = preferences.value.language
            val isAr = lang == AppLanguage.AR
            val completed = mutableSetOf<MaterialPipelineStage>()

            fun emitStage(
                stage: MaterialPipelineStage,
                fraction: Float,
                detailAr: String,
                detailEn: String,
                buildingSyllabus: Boolean = stage.stepNumber <= MaterialPipelineStage.TOPIC_EXTRACTION.stepNumber,
                generatingTurn: Boolean = stage.stepNumber >= MaterialPipelineStage.LESSON_GENERATION.stepNumber
            ) {
                MaterialPipelineStage.entries
                    .filter { it.stepNumber < stage.stepNumber }
                    .forEach { completed.add(it) }
                _autonomousTutorState.update {
                    it.copy(
                        isBuildingSyllabus = buildingSyllabus,
                        isGeneratingTurn = generatingTurn,
                        errorMessage = null,
                        pipelineState = MaterialPipelineState(
                            currentStage = stage,
                            completedStages = completed.toSet(),
                            progressFraction = fraction.coerceIn(0.05f, 1f),
                            statusDetail = if (isAr) detailAr else detailEn,
                            isRunning = true,
                            failedStage = null,
                            failureReason = null
                        )
                    )
                }
            }

            var activeStage = MaterialPipelineStage.PDF_IMPORT
            try {
                // Stages 1..7: Verify cached PDF pages & RAG chunks in Room (or re-chunk if chunks were missing)
                emitStage(
                    stage = MaterialPipelineStage.PDF_IMPORT,
                    fraction = 0.09f,
                    detailAr = "التحقق من ملفات المادة المستوردة...",
                    detailEn = "Checking imported study files..."
                )
                val files = localDao.getPdfFiles(subjectId)
                var pages = localDao.getPagesForSubject(subjectId)
                if (files.isEmpty() && pages.isEmpty()) {
                    val msg = if (isAr) {
                        "يرجى رفع ملف دراسي واحد على الأقل قبل تحليل المادة وإنشاء الدرس."
                    } else {
                        "Please upload at least one study file before analyzing material and generating a lesson."
                    }
                    _autonomousTutorState.update {
                        it.copy(
                            isBuildingSyllabus = false,
                            isGeneratingTurn = false,
                            errorMessage = msg,
                            pipelineState = MaterialPipelineState(
                                currentStage = null,
                                completedStages = emptySet(),
                                progressFraction = 0f,
                                isRunning = false,
                                failedStage = MaterialPipelineStage.PDF_IMPORT,
                                failureReason = msg
                            )
                        )
                    }
                    return@launch
                }

                activeStage = MaterialPipelineStage.PDF_VALIDATION
                emitStage(
                    stage = MaterialPipelineStage.PDF_VALIDATION,
                    fraction = 0.18f,
                    detailAr = "التحقق من سلامة ${files.size} ملف و${pages.size} صفحة...",
                    detailEn = "Validating ${files.size} file(s) and ${pages.size} page(s)..."
                )

                activeStage = MaterialPipelineStage.NATIVE_TEXT_EXTRACTION
                emitStage(
                    stage = MaterialPipelineStage.NATIVE_TEXT_EXTRACTION,
                    fraction = 0.27f,
                    detailAr = "فحص النصوص المستخرجة محلياً من الصفحات...",
                    detailEn = "Inspecting natively extracted page text..."
                )

                // If any file exists on disk whose pages weren't extracted yet, extract them now
                if (pages.isEmpty() && files.isNotEmpty()) {
                    for (pdfFile in files) {
                        val diskFile = File(pdfFile.localPath)
                        if (diskFile.exists() && pdfFile.docFormat.equals("PDF", ignoreCase = true)) {
                            val drafts = NativePdfTextExtractor().extractPages(diskFile, pdfFile.pageCount.coerceAtLeast(1))
                            val entities = drafts.map { d ->
                                PdfPageEntity(
                                    subjectId = subjectId,
                                    pdfFileId = pdfFile.id,
                                    fileName = pdfFile.displayName,
                                    pageNumber = d.pageNumber,
                                    extractedText = d.text,
                                    headings = d.headings,
                                    hasDiagramOrImage = d.hasDiagramOrImage,
                                    ocrProcessed = false
                                )
                            }
                            localDao.insertPages(entities)
                        }
                    }
                    pages = localDao.getPagesForSubject(subjectId)
                }

                activeStage = MaterialPipelineStage.SELECTIVE_VISION_OCR
                val readablePagesCount = pages.count { it.extractedText.trim().length >= 25 }
                if (readablePagesCount == 0 && isOnline.value && files.isNotEmpty()) {
                    emitStage(
                        stage = MaterialPipelineStage.SELECTIVE_VISION_OCR,
                        fraction = 0.36f,
                        detailAr = "قراءة الصفحات المصوّرة بالرؤية الذكية (Vision OCR)...",
                        detailEn = "Running selective Vision OCR on scanned pages..."
                    )
                    runCatching {
                        ingestionEngine.runRemainingVisionOcrForSubject(
                            subjectId = subjectId,
                            language = lang,
                            selectedModel = preferences.value.selectedModel,
                            maxPagesPerPass = 3,
                            onProgress = {}
                        )
                    }
                    pages = localDao.getPagesForSubject(subjectId)
                }

                activeStage = MaterialPipelineStage.TEXT_CLEANING
                emitStage(
                    stage = MaterialPipelineStage.TEXT_CLEANING,
                    fraction = 0.45f,
                    detailAr = "تنظيف وتوحيد النص العلمي والرموز...",
                    detailEn = "Cleaning and normalizing scientific text..."
                )
                refreshExtractionReport(subjectId)

                activeStage = MaterialPipelineStage.INTELLIGENT_CHUNKING
                emitStage(
                    stage = MaterialPipelineStage.INTELLIGENT_CHUNKING,
                    fraction = 0.54f,
                    detailAr = "تقطيع المحتوى إلى مقاطع دلالية مترابطة...",
                    detailEn = "Segmenting content into semantic chunks..."
                )
                var allChunks = localDao.getChunksForSubject(subjectId)
                if (allChunks.isEmpty() && pages.isNotEmpty()) {
                    val rebuiltChunks = pages.flatMap { page ->
                        RagRetriever.chunkPageText(
                            subjectId = subjectId,
                            pdfFileId = page.pdfFileId,
                            fileName = page.fileName,
                            pageNumber = page.pageNumber,
                            pageText = page.extractedText
                        )
                    }
                    if (rebuiltChunks.isNotEmpty()) {
                        localDao.insertChunks(rebuiltChunks)
                        allChunks = rebuiltChunks
                    }
                }

                activeStage = MaterialPipelineStage.RAG_INDEXING
                emitStage(
                    stage = MaterialPipelineStage.RAG_INDEXING,
                    fraction = 0.63f,
                    detailAr = "فهرسة ${allChunks.size} مقطع في محرك الاسترجاع (RAG)...",
                    detailEn = "Indexed ${allChunks.size} chunks in RAG engine..."
                )

                val report = cloudRepo.getExtractionReport(subjectId)
                val unextractable = parseJsonStringList(report?.unextractablePagesJson ?: "[]")

                // Stage 8 & 9: Course Structure Generation & Topic Extraction
                // Skip syllabus regeneration if resuming directly from LESSON_GENERATION and topics already exist!
                val effectiveResumeStage = resumeFromStage ?: currentSt.pipelineState.failedStage
                val existingTopics = _autonomousTutorState.value.syllabusTopics.ifEmpty {
                    cloudRepo.getCourseTopics(subjectId)
                }
                val skipSyllabusGeneration = (effectiveResumeStage == MaterialPipelineStage.LESSON_GENERATION ||
                    effectiveResumeStage == MaterialPipelineStage.PROFESSOR_TEACHING_MODE) &&
                    existingTopics.isNotEmpty()

                val entities: List<CourseTopicEntity> = if (skipSyllabusGeneration) {
                    existingTopics
                } else {
                    activeStage = MaterialPipelineStage.COURSE_STRUCTURE_GENERATION
                    emitStage(
                        stage = MaterialPipelineStage.COURSE_STRUCTURE_GENERATION,
                        fraction = 0.74f,
                        detailAr = "تحليل المادة عبر Gemini وبناء هيكل المنهج الدراسي...",
                        detailEn = "Analyzing material with Gemini to build course structure..."
                    )

                    val blueprint = aiService.autonomousTutorClient.generateCourseSyllabus(
                        subjectTitle = subject.title,
                        pages = pages,
                        unextractablePages = unextractable,
                        language = lang,
                        selectedModel = preferences.value.selectedModel
                    )

                    activeStage = MaterialPipelineStage.TOPIC_EXTRACTION
                    emitStage(
                        stage = MaterialPipelineStage.TOPIC_EXTRACTION,
                        fraction = 0.84f,
                        detailAr = "استخراج المواضيع والأهداف التعليمية (${blueprint.topics.size} موضوع)...",
                        detailEn = "Extracting topics and learning objectives (${blueprint.topics.size} topics)..."
                    )

                    val now = System.currentTimeMillis()
                    val mapped = blueprint.topics.mapIndexed { idx, t ->
                        CourseTopicEntity(
                            id = "topic_${subjectId.take(10)}_${idx}_${UUID.randomUUID().toString().take(6)}",
                            subjectId = subjectId,
                            orderIndex = idx,
                            chapterTitle = t.chapterTitle,
                            unitTitle = t.unitTitle,
                            topicTitle = t.topicTitle,
                            subConceptsJson = encodeStringList(t.subConcepts),
                            objectivesJson = encodeStringList(t.learningObjectives),
                            prerequisitesJson = encodeStringList(t.prerequisites),
                            sourceFileName = t.sourceFileName,
                            startPage = t.startPage,
                            endPage = t.endPage,
                            coverageStatus = TopicCoverageStatus.NOT_STARTED.key,
                            objectivesCoveredCount = 0,
                            objectivesTotalCount = t.learningObjectives.size.coerceAtLeast(1),
                            understandingScore = 0,
                            updatedAtMillis = now
                        )
                    }
                    if (mapped.isEmpty()) {
                        throw IllegalStateException(
                            if (isAr) "لم يتم استخراج أي مواضيع صالحة من الملفات."
                            else "No valid curriculum topics were extracted from the material."
                        )
                    }
                    cloudRepo.replaceCourseTopics(subjectId, mapped)
                    mapped
                }

                val firstTopic = entities.firstOrNull { it.id == _autonomousTutorState.value.activeTopicId }
                    ?: entities.firstOrNull()
                    ?: throw IllegalStateException(
                        if (isAr) "لا يوجد موضوع صالح لبدء الدرس."
                        else "No valid topic found to start the lesson."
                    )

                _autonomousTutorState.update {
                    it.copy(
                        syllabusTopics = entities,
                        activeTopicId = firstTopic.id,
                        boardElements = emptyList(),
                        segments = emptyList(),
                        checkpointQuestion = "",
                        checkpointHint = "",
                        interruptStack = emptyList(),
                        suggestNextTopic = false,
                        isBuildingSyllabus = false,
                        isGeneratingTurn = true
                    )
                }
                persistAutonomousSession(subjectId)

                // Stage 10: LESSON_GENERATION — Automatically generate the first interactive lesson turn!
                activeStage = MaterialPipelineStage.LESSON_GENERATION
                emitStage(
                    stage = MaterialPipelineStage.LESSON_GENERATION,
                    fraction = 0.92f,
                    detailAr = "توليد الدرس الأول والشرح التفاعلي للموضوع: ${firstTopic.topicTitle}...",
                    detailEn = "Generating first interactive lesson for: ${firstTopic.topicTitle}...",
                    buildingSyllabus = false,
                    generatingTurn = true
                )

                val topicChunks = selectChunksForTopic(allChunks, firstTopic, null)
                val firstTurn = aiService.autonomousTutorClient.generateAutonomousTutorTurn(
                    subjectTitle = subject.title,
                    activeTopic = firstTopic,
                    topicChunks = topicChunks,
                    unextractablePages = unextractable,
                    currentBoard = emptyList(),
                    recentSegments = emptyList(),
                    preferredStyle = _autonomousTutorState.value.preferredStyle,
                    studentInput = null,
                    isInterruptQuestion = false,
                    activeInterruptAnchor = null,
                    language = lang,
                    selectedModel = preferences.value.selectedModel,
                    turnContext = AutonomousTurnContext(
                        completedObjectives = emptyList(),
                        remainingObjectives = parseJsonStringList(firstTopic.objectivesJson),
                        currentSubConcept = parseJsonStringList(firstTopic.subConceptsJson).firstOrNull().orEmpty(),
                        turnNumber = 0,
                        isAutopilotMode = _autonomousTutorState.value.isAutopilotEnabled
                    )
                )

                if (firstTurn.segments.isEmpty() && firstTurn.boardOperations.isEmpty()) {
                    throw IllegalStateException(
                        if (isAr) "أعاد النموذج درساً فارغاً دون فقرات شرح أو عناصر سبورة."
                        else "AI model returned an empty lesson without spoken segments or board elements."
                    )
                }

                // Stage 11: PROFESSOR_TEACHING_MODE — Apply lesson and auto-start voice narration + smartboard
                activeStage = MaterialPipelineStage.PROFESSOR_TEACHING_MODE
                completed.addAll(MaterialPipelineStage.entries)
                applyAutonomousTurnResult(
                    subjectId = subjectId,
                    subject = subject,
                    activeTopic = firstTopic,
                    turn = firstTurn,
                    nextInterruptStack = emptyList(),
                    hadStudentAnswer = false
                )
                _autonomousTutorState.update {
                    it.copy(
                        isBuildingSyllabus = false,
                        isGeneratingTurn = false,
                        pipelineState = MaterialPipelineState(
                            currentStage = MaterialPipelineStage.PROFESSOR_TEACHING_MODE,
                            completedStages = MaterialPipelineStage.entries.toSet(),
                            progressFraction = 1f,
                            statusDetail = if (isAr) "بدأ الأستاذ بشرح الدرس الأول على السبورة الذكية" else "Professor teaching mode active",
                            isRunning = false,
                            failedStage = null,
                            failureReason = null,
                            targetTopicId = firstTopic.id
                        )
                    )
                }

                if (!isUnfiledSubject(subjectId)) {
                    cloudRepo.recordActivity(
                        subjectId = subjectId,
                        subjectTitle = subject.title,
                        activityType = "AUTONOMOUS_SYLLABUS",
                        detail = if (isAr)
                            "تم بناء خريطة المنهج (${entities.size} موضوع) وبدء الدرس الأول: ${firstTopic.topicTitle}"
                        else "Built curriculum map (${entities.size} topics) and started lesson: ${firstTopic.topicTitle}"
                    )
                }
            } catch (e: CancellationException) {
                _autonomousTutorState.update {
                    it.copy(
                        isBuildingSyllabus = false,
                        isGeneratingTurn = false,
                        pipelineState = it.pipelineState.copy(isRunning = false)
                    )
                }
                throw e
            } catch (e: Exception) {
                Log.e(VM_TAG, "Material processing pipeline failed at stage $activeStage", e)
                val formattedErr = formatDetailedError(
                    e,
                    fallbackAr = if (activeStage == MaterialPipelineStage.LESSON_GENERATION) {
                        "تم بناء خريطة المنهج بنجاح، لكن تعذّر توليد الدرس الأول. اضغط إعادة المحاولة لتوليد الدرس فوراً دون إعادة تحليل الملفات."
                    } else {
                        "فشل بناء خريطة المنهج من المادة في مرحلة: ${activeStage.labelAr}."
                    },
                    fallbackEn = if (activeStage == MaterialPipelineStage.LESSON_GENERATION) {
                        "Syllabus was built, but initial lesson generation failed. Tap Retry to generate the lesson immediately without re-analyzing PDFs."
                    } else {
                        "Material processing failed at stage: ${activeStage.labelEn}."
                    }
                )
                _autonomousTutorState.update {
                    it.copy(
                        isBuildingSyllabus = false,
                        isGeneratingTurn = false,
                        errorMessage = formattedErr,
                        pipelineState = MaterialPipelineState(
                            currentStage = activeStage,
                            completedStages = completed.toSet(),
                            progressFraction = (activeStage.stepNumber.toFloat() / MaterialPipelineStage.TOTAL_STAGES).coerceIn(0.1f, 0.95f),
                            statusDetail = formattedErr,
                            isRunning = false,
                            failedStage = activeStage,
                            failureReason = formattedErr,
                            targetTopicId = it.activeTopicId
                        )
                    )
                }
            } finally {
                requestCoordinator.release(reqKey)
            }
        }
    }

    /**
     * Resumes the Material Processing & Lesson Generation pipeline directly from the stage that failed,
     * skipping already-completed PDF extraction and syllabus generation when possible.
     */
    fun resumePipelineFromFailedStage() {
        val st = _autonomousTutorState.value
        val failed = st.pipelineState.failedStage
        if (failed == MaterialPipelineStage.LESSON_GENERATION && st.syllabusTopics.isNotEmpty()) {
            requestNextAutonomousTurn(studentInput = null, isInterrupt = false)
        } else {
            buildFullCourseSyllabus(resumeFromStage = failed)
        }
    }

    fun selectAutonomousTopic(topicId: String, autoStartLesson: Boolean = true) {
        val subjectId = _workspace.value.activeSubjectId ?: return
        tutorTurnJob?.cancel()
        autopilotAdvanceJob?.cancel()
        val chosenTopic = _autonomousTutorState.value.syllabusTopics.firstOrNull { it.id == topicId }
        val topicObjectives = chosenTopic?.let { parseJsonStringList(it.objectivesJson) }.orEmpty()
        _autonomousTutorState.update {
            it.copy(
                activeTopicId = topicId,
                teachingState = AutonomousTeachingState.PLANNING,
                isLessonPaused = false,
                boardElements = emptyList(),
                segments = emptyList(),
                checkpointQuestion = "",
                checkpointHint = "",
                latestAnswerEvaluation = null,
                completedObjectivesList = emptyList(),
                remainingObjectivesList = topicObjectives,
                currentSubConcept = "",
                rollingContextSummary = "",
                askedQuestionsHistory = emptyList(),
                reteachAttemptsByConcept = emptyMap(),
                suggestNextTopic = false,
                autoListenTriggerId = null,
                errorMessage = null
            )
        }
        viewModelScope.launch {
            persistAutonomousSession(subjectId)
            if (autoStartLesson) {
                requestNextAutonomousTurn(studentInput = null, isInterrupt = false)
            }
        }
    }

    fun toggleAutonomousAutopilot() {
        val subjectId = _workspace.value.activeSubjectId ?: return
        autopilotAdvanceJob?.cancel()
        _autonomousTutorState.update { st ->
            st.copy(isAutopilotEnabled = !st.isAutopilotEnabled)
        }
        viewModelScope.launch { persistAutonomousSession(subjectId) }
    }

    fun toggleAutonomousVoiceAutoListen() {
        val subjectId = _workspace.value.activeSubjectId ?: return
        _autonomousTutorState.update { st ->
            st.copy(isVoiceAutoListenEnabled = !st.isVoiceAutoListenEnabled)
        }
        viewModelScope.launch { persistAutonomousSession(subjectId) }
    }

    fun toggleAutonomousLessonPause() {
        autopilotAdvanceJob?.cancel()
        _autonomousTutorState.update { st ->
            val nextPaused = !st.isLessonPaused
            st.copy(
                isLessonPaused = nextPaused,
                teachingState = if (nextPaused) AutonomousTeachingState.IDLE else AutonomousTeachingState.RESUMING
            )
        }
        val st = _autonomousTutorState.value
        if (!st.isLessonPaused && st.isAutopilotEnabled && !st.isGeneratingTurn &&
            st.checkpointQuestion.isBlank() && !st.suggestNextTopic && st.syllabusTopics.isNotEmpty()
        ) {
            requestNextAutonomousTurn(studentInput = null, isInterrupt = false)
        }
    }

    fun consumeAutoListenTrigger() {
        _autonomousTutorState.update { it.copy(autoListenTriggerId = null) }
    }

    fun setAutonomousListeningState(listening: Boolean) {
        _autonomousTutorState.update { st ->
            val nextState = when {
                listening -> AutonomousTeachingState.LISTENING
                st.isGeneratingTurn -> st.teachingState
                st.checkpointQuestion.isNotBlank() -> AutonomousTeachingState.LISTENING
                st.suggestNextTopic -> AutonomousTeachingState.COMPLETED
                else -> AutonomousTeachingState.IDLE
            }
            st.copy(teachingState = nextState)
        }
    }

    /**
     * Called when the professor finishes speaking all segments of the current turn.
     * Drives the Autonomous Teaching Engine loop:
     * - If the turn ends with a checkpointQuestion -> enters LISTENING & emits autoListenTriggerId
     *   so the microphone opens automatically AFTER the professor stops speaking.
     * - If no checkpointQuestion and objectives remain & Autopilot is ON -> automatically generates
     *   the next sub-concept turn after a brief natural pacing pause without manual button taps!
     * - If topic objectives are complete -> transitions to COMPLETED.
     */
    fun onAutonomousTurnPresentationFinished(turnEventId: String) {
        if (turnEventId.isNotBlank() && turnEventId == lastCompletedPresentationEventId) return
        lastCompletedPresentationEventId = turnEventId
        val st = _autonomousTutorState.value
        val decision = AutonomousTeachingStateMachine.decideAfterPresentation(
            isLessonPaused = st.isLessonPaused,
            isGeneratingTurn = st.isGeneratingTurn,
            isAutopilotEnabled = st.isAutopilotEnabled,
            checkpointQuestion = st.checkpointQuestion,
            isTopicCompleted = st.suggestNextTopic,
            hasActiveInterrupt = st.interruptStack.isNotEmpty()
        )

        when (decision) {
            PostPresentationDecision.START_LISTENING_FOR_ANSWER -> {
                _autonomousTutorState.update {
                    it.copy(
                        teachingState = AutonomousTeachingState.LISTENING,
                        tutorExpression = TutorExpression.LISTENING,
                        autoListenTriggerId = if (it.isVoiceAutoListenEnabled) "listen_${System.currentTimeMillis()}" else null
                    )
                }
            }
            PostPresentationDecision.COMPLETE_TOPIC -> {
                _autonomousTutorState.update {
                    it.copy(
                        teachingState = AutonomousTeachingState.COMPLETED,
                        tutorExpression = TutorExpression.ENCOURAGING
                    )
                }
            }
            PostPresentationDecision.AUTO_ADVANCE_NEXT_STEP -> {
                autopilotAdvanceJob?.cancel()
                _autonomousTutorState.update {
                    it.copy(teachingState = AutonomousTeachingState.RESUMING)
                }
                autopilotAdvanceJob = viewModelScope.launch {
                    delay(950L)
                    val fresh = _autonomousTutorState.value
                    if (!fresh.isLessonPaused && fresh.isAutopilotEnabled &&
                        !fresh.isGeneratingTurn && !fresh.isBuildingSyllabus &&
                        fresh.checkpointQuestion.isBlank() && !fresh.suggestNextTopic
                    ) {
                        requestNextAutonomousTurn(studentInput = null, isInterrupt = false)
                    }
                }
            }
            PostPresentationDecision.PAUSE_OR_IDLE -> {
                _autonomousTutorState.update {
                    if (!it.isGeneratingTurn && it.teachingState == AutonomousTeachingState.PRESENTING) {
                        it.copy(teachingState = AutonomousTeachingState.IDLE)
                    } else it
                }
            }
        }
    }

    fun updateAutonomousTopicStatus(topicId: String, status: TopicCoverageStatus) {
        val subjectId = _workspace.value.activeSubjectId ?: return
        val topic = _autonomousTutorState.value.syllabusTopics.firstOrNull { it.id == topicId } ?: return
        viewModelScope.launch {
            val updated = topic.copy(
                coverageStatus = status.key,
                objectivesCoveredCount = if (status == TopicCoverageStatus.MASTERED) topic.objectivesTotalCount else topic.objectivesCoveredCount,
                understandingScore = if (status == TopicCoverageStatus.MASTERED) 100 else topic.understandingScore,
                updatedAtMillis = System.currentTimeMillis()
            )
            cloudRepo.upsertCourseTopic(updated)
            if (!isUnfiledSubject(subjectId)) {
                val updatedTopics = _autonomousTutorState.value.syllabusTopics.map { if (it.id == topicId) updated else it }
                val newPct = computeAutonomousCoveragePercent(updatedTopics)
                cloudRepo.updateSubjectProgress(subjectId = subjectId, progressPercent = newPct)
            }
        }
    }

    fun setAutonomousTeachingStyle(style: AutonomousTeachingStyle) {
        val subjectId = _workspace.value.activeSubjectId ?: return
        _autonomousTutorState.update { it.copy(preferredStyle = style) }
        viewModelScope.launch { persistAutonomousSession(subjectId) }
    }

    fun consumeAutonomousTurnEvent() {
        _autonomousTutorState.update { it.copy(latestTurnEventId = null) }
    }

    fun clearAutonomousSmartboard() {
        val subjectId = _workspace.value.activeSubjectId ?: return
        _autonomousTutorState.update { it.copy(boardElements = emptyList()) }
        viewModelScope.launch { persistAutonomousSession(subjectId) }
    }

    fun requestNextAutonomousTurn(
        studentInput: String? = null,
        isInterrupt: Boolean = false
    ) {
        val subjectId = _workspace.value.activeSubjectId ?: return
        val subject = resolveSubjectOrUnfiled(subjectId) ?: return
        val st = _autonomousTutorState.value
        if (st.isGeneratingTurn || st.isBuildingSyllabus || tutorTurnJob?.isActive == true) {
            return
        }
        val activeTopic = st.activeTopic ?: return
        val lang = preferences.value.language
        val isAr = lang == AppLanguage.AR
        if (!networkMonitor.isCurrentlyOnline()) {
            _autonomousTutorState.update {
                it.copy(
                    isGeneratingTurn = false,
                    teachingState = AutonomousTeachingState.ERROR,
                    errorMessage = if (isAr) "لا يوجد اتصال بالإنترنت لتشغيل الدرس التفاعلي."
                    else "No internet connection for interactive lesson generation."
                )
            }
            return
        }
        val reqKey = "tutor_turn:$subjectId"
        if (!requestCoordinator.tryAcquire(reqKey)) return
        autopilotAdvanceJob?.cancel()

        val hasAnswer = !studentInput.isNullOrBlank() && !isInterrupt
        val initialTeachingState = when {
            hasAnswer -> AutonomousTeachingState.EVALUATING
            isInterrupt -> AutonomousTeachingState.GENERATING
            else -> AutonomousTeachingState.GENERATING
        }

        tutorTurnJob = viewModelScope.launch {
            _autonomousTutorState.update {
                it.copy(
                    isGeneratingTurn = true,
                    isLessonPaused = false,
                    teachingState = initialTeachingState,
                    autoListenTriggerId = null,
                    errorMessage = null,
                    tutorExpression = TutorExpression.THINKING,
                    pipelineState = it.pipelineState.copy(
                        currentStage = MaterialPipelineStage.LESSON_GENERATION,
                        progressFraction = 0.92f,
                        statusDetail = if (hasAnswer) {
                            if (isAr) "الأستاذ يحلل إجابتك علمياً ويجهز التغذية الراجعة على السبورة..." else "Professor is semantically evaluating your answer..."
                        } else {
                            if (isAr) "جاري تحضير خطوة الشرح والسبورة: ${activeTopic.topicTitle}..." else "Generating lesson turn for ${activeTopic.topicTitle}..."
                        },
                        isRunning = true,
                        failedStage = null,
                        failureReason = null
                    )
                )
            }
            try {
                // Push interrupt anchor BEFORE answering an out-of-flow student interrupt
                val updatedStack = if (isInterrupt && !studentInput.isNullOrBlank()) {
                    val anchor = InterruptAnchor(
                        topicId = activeTopic.id,
                        topicTitle = activeTopic.topicTitle,
                        turnNumber = st.turnCount,
                        resumeNote = st.currentHeadline.ifBlank { activeTopic.topicTitle },
                        savedBoardJson = SmartboardElement.listToJson(st.boardElements)
                    )
                    (st.interruptStack + anchor).takeLast(4)
                } else {
                    st.interruptStack
                }

                val allChunks = localDao.getChunksForSubject(subjectId)
                val topicChunks = selectChunksForTopic(allChunks, activeTopic, studentInput)
                val unextractable = parseJsonStringList(st.extractionReport?.unextractablePagesJson ?: "[]")

                val allObjectives = parseJsonStringList(activeTopic.objectivesJson)
                val completedObjs = st.completedObjectivesList
                val remainingObjs = st.remainingObjectivesList.ifEmpty {
                    allObjectives.filter { o -> completedObjs.none { it.equals(o, ignoreCase = true) } }
                }
                val conceptKey = st.currentSubConcept.ifBlank { activeTopic.topicTitle }.trim().lowercase()
                val reteachCount = st.reteachAttemptsByConcept[conceptKey] ?: 0

                val turn = aiService.autonomousTutorClient.generateAutonomousTutorTurn(
                    subjectTitle = subject.title,
                    activeTopic = activeTopic,
                    topicChunks = topicChunks,
                    unextractablePages = unextractable,
                    currentBoard = st.boardElements,
                    recentSegments = st.segments,
                    preferredStyle = st.preferredStyle,
                    studentInput = studentInput,
                    isInterruptQuestion = isInterrupt,
                    activeInterruptAnchor = null,
                    language = lang,
                    selectedModel = preferences.value.selectedModel,
                    turnContext = AutonomousTurnContext(
                        completedObjectives = completedObjs,
                        remainingObjectives = remainingObjs,
                        currentSubConcept = st.currentSubConcept,
                        rollingContextSummary = st.rollingContextSummary,
                        askedQuestionsHistory = st.askedQuestionsHistory,
                        pendingCheckpointQuestion = st.checkpointQuestion,
                        reteachAttemptCount = reteachCount,
                        forceAdvanceAfterReteach = reteachCount >= AutonomousTeachingStateMachine.MAX_RETEACH_ATTEMPTS,
                        turnNumber = st.turnCount,
                        isAutopilotMode = st.isAutopilotEnabled
                    )
                )

                if (turn.segments.isEmpty() && turn.boardOperations.isEmpty()) {
                    throw IllegalStateException(
                        if (isAr) "أعاد النموذج استجابة فارغة دون شرح أو رسوم سبورة."
                        else "AI Tutor returned an empty turn without spoken segments or board items."
                    )
                }

                applyAutonomousTurnResult(
                    subjectId = subjectId,
                    subject = subject,
                    activeTopic = activeTopic,
                    turn = turn,
                    nextInterruptStack = if (isInterrupt && turn.resumeAnchorNote.isNotBlank() && updatedStack.isNotEmpty()) {
                        updatedStack.dropLast(1) + updatedStack.last().copy(resumeNote = turn.resumeAnchorNote)
                    } else updatedStack,
                    hadStudentAnswer = hasAnswer
                )
                _autonomousTutorState.update {
                    it.copy(
                        pipelineState = MaterialPipelineState(
                            currentStage = MaterialPipelineStage.PROFESSOR_TEACHING_MODE,
                            completedStages = MaterialPipelineStage.entries.toSet(),
                            progressFraction = 1f,
                            statusDetail = if (isAr) "الأستاذ يشرح الآن على السبورة الذكية" else "Professor teaching mode active",
                            isRunning = false,
                            failedStage = null,
                            failureReason = null,
                            targetTopicId = activeTopic.id
                        )
                    )
                }
            } catch (e: CancellationException) {
                _autonomousTutorState.update {
                    it.copy(
                        isGeneratingTurn = false,
                        teachingState = AutonomousTeachingState.IDLE,
                        pipelineState = it.pipelineState.copy(isRunning = false)
                    )
                }
                throw e
            } catch (e: Exception) {
                Log.e(VM_TAG, "Autonomous tutor turn failed", e)
                val errText = formatDetailedError(
                    e,
                    fallbackAr = "تعذّر توليد خطوة الشرح من المدرّس الذكي.",
                    fallbackEn = "Failed to generate tutor teaching step."
                )
                _autonomousTutorState.update {
                    it.copy(
                        isGeneratingTurn = false,
                        teachingState = AutonomousTeachingState.ERROR,
                        errorMessage = errText,
                        pipelineState = it.pipelineState.copy(
                            currentStage = MaterialPipelineStage.LESSON_GENERATION,
                            isRunning = false,
                            failedStage = MaterialPipelineStage.LESSON_GENERATION,
                            failureReason = errText
                        )
                    )
                }
            } finally {
                requestCoordinator.release(reqKey)
            }
        }
    }

    fun resumeFromInterrupt() {
        val subjectId = _workspace.value.activeSubjectId ?: return
        val subject = resolveSubjectOrUnfiled(subjectId) ?: return
        val st = _autonomousTutorState.value
        val anchor = st.interruptStack.lastOrNull() ?: return
        val remainingStack = st.interruptStack.dropLast(1)
        val restoredBoard = SmartboardElement.listFromJson(anchor.savedBoardJson)
        val targetTopic = st.syllabusTopics.firstOrNull { it.id == anchor.topicId } ?: st.activeTopic ?: return
        autopilotAdvanceJob?.cancel()

        viewModelScope.launch {
            _autonomousTutorState.update {
                it.copy(
                    isGeneratingTurn = true,
                    teachingState = AutonomousTeachingState.RESUMING,
                    activeTopicId = targetTopic.id,
                    boardElements = restoredBoard,
                    interruptStack = remainingStack,
                    errorMessage = null
                )
            }
            try {
                val allChunks = localDao.getChunksForSubject(subjectId)
                val topicChunks = selectChunksForTopic(allChunks, targetTopic, null)
                val unextractable = parseJsonStringList(st.extractionReport?.unextractablePagesJson ?: "[]")

                val turn = aiService.autonomousTutorClient.generateAutonomousTutorTurn(
                    subjectTitle = subject.title,
                    activeTopic = targetTopic,
                    topicChunks = topicChunks,
                    unextractablePages = unextractable,
                    currentBoard = restoredBoard,
                    recentSegments = st.segments,
                    preferredStyle = st.preferredStyle,
                    studentInput = null,
                    isInterruptQuestion = false,
                    activeInterruptAnchor = anchor,
                    language = preferences.value.language,
                    selectedModel = preferences.value.selectedModel,
                    turnContext = AutonomousTurnContext(
                        completedObjectives = st.completedObjectivesList,
                        remainingObjectives = st.remainingObjectivesList,
                        currentSubConcept = st.currentSubConcept,
                        rollingContextSummary = st.rollingContextSummary,
                        askedQuestionsHistory = st.askedQuestionsHistory,
                        turnNumber = st.turnCount,
                        isAutopilotMode = st.isAutopilotEnabled
                    )
                )
                applyAutonomousTurnResult(
                    subjectId = subjectId,
                    subject = subject,
                    activeTopic = targetTopic,
                    turn = turn,
                    nextInterruptStack = remainingStack,
                    hadStudentAnswer = false
                )
            } catch (e: CancellationException) {
                _autonomousTutorState.update {
                    it.copy(isGeneratingTurn = false, teachingState = AutonomousTeachingState.IDLE)
                }
                throw e
            } catch (e: Exception) {
                _autonomousTutorState.update {
                    it.copy(
                        isGeneratingTurn = false,
                        teachingState = AutonomousTeachingState.ERROR,
                        errorMessage = formatDetailedError(
                            e,
                            fallbackAr = "تعذّر استئناف الدرس بعد المقاطعة.",
                            fallbackEn = "Failed to resume lesson after interrupt."
                        )
                    )
                }
            }
        }
    }

    private suspend fun applyAutonomousTurnResult(
        subjectId: String,
        subject: StudySubject,
        activeTopic: CourseTopicEntity,
        turn: com.example.data.ai.AutonomousTutorTurn,
        nextInterruptStack: List<InterruptAnchor>,
        hadStudentAnswer: Boolean = false
    ) {
        val currentState = _autonomousTutorState.value
        val nextTurnNumber = currentState.turnCount + 1
        val lang = preferences.value.language
        val enrichedOps = SmartboardValidator.enrichBoardOperationsForTurn(
            turn = turn,
            turnNumber = nextTurnNumber,
            language = lang
        )
        val nextBoard = SmartboardValidator.applyOperations(currentState.boardElements, enrichedOps)

        // Ensure spoken segments link cleanly to synthesized checkpoint / evaluation board elements
        val patchedSegments = turn.segments.mapIndexed { idx, seg ->
            if (idx == turn.segments.lastIndex && turn.checkpointQuestion.isNotBlank()) {
                val qElId = nextBoard.lastOrNull { it.type == BoardElementType.CHECKPOINT_QUESTION }?.id
                if (!qElId.isNullOrBlank() && qElId !in seg.linkedElementIds) {
                    seg.copy(linkedElementIds = seg.linkedElementIds + qElId)
                } else seg
            } else if (idx == 0 && turn.answerEvaluation?.isEvaluated == true) {
                val eElId = nextBoard.lastOrNull { it.type == BoardElementType.ANSWER_EVALUATION }?.id
                if (!eElId.isNullOrBlank() && eElId !in seg.linkedElementIds) {
                    seg.copy(linkedElementIds = listOf(eElId) + seg.linkedElementIds)
                } else seg
            } else seg
        }

        val allObjectives = parseJsonStringList(activeTopic.objectivesJson)
        val progression = AutonomousTeachingStateMachine.computePostTurnProgression(
            allTopicObjectives = allObjectives,
            priorCompletedObjectives = currentState.completedObjectivesList,
            priorReteachAttempts = currentState.reteachAttemptsByConcept,
            turn = turn,
            hadStudentAnswer = hadStudentAnswer
        )

        val totalObjectivesCount = allObjectives.size.coerceAtLeast(activeTopic.objectivesTotalCount.coerceAtLeast(1))
        val nextCoveredCount = progression.completedObjectives.size.coerceIn(0, totalObjectivesCount)
        val isCompleted = progression.isTopicCompleted

        val updatedTopic = activeTopic.copy(
            coverageStatus = when {
                isCompleted -> TopicCoverageStatus.MASTERED.key
                else -> TopicCoverageStatus.IN_PROGRESS.key
            },
            objectivesCoveredCount = nextCoveredCount,
            objectivesTotalCount = totalObjectivesCount,
            understandingScore = if (turn.weakConceptDetected.isNotBlank()) {
                (activeTopic.understandingScore - 15).coerceIn(25, 100)
            } else {
                ((nextCoveredCount * 100) / totalObjectivesCount).coerceIn(30, 100)
            },
            updatedAtMillis = System.currentTimeMillis()
        )
        cloudRepo.upsertCourseTopic(updatedTopic)

        if (turn.weakConceptDetected.isNotBlank()) {
            cloudRepo.recordTopicMasteryBatch(subjectId, mapOf(turn.weakConceptDetected to (0 to 1)))
        } else if (turn.coveredObjectives.isNotEmpty()) {
            cloudRepo.recordTopicMasteryBatch(subjectId, mapOf(activeTopic.topicTitle to (1 to 1)))
        }

        val updatedQaHistory = if (turn.answerEvaluation?.isEvaluated == true) {
            (currentState.qaHistory + turn.answerEvaluation).takeLast(12)
        } else {
            currentState.qaHistory
        }
        val updatedAskedQuestions = if (turn.checkpointQuestion.isNotBlank()) {
            (currentState.askedQuestionsHistory + turn.checkpointQuestion).distinct().takeLast(15)
        } else {
            currentState.askedQuestionsHistory
        }
        val nextRollingSummary = turn.rollingSummary.ifBlank {
            listOf(currentState.rollingContextSummary, turn.turnHeadline)
                .filter { it.isNotBlank() }
                .joinToString(" -> ")
                .takeLast(600)
        }

        val eventId = "turn_${System.currentTimeMillis()}"
        _autonomousTutorState.update { st ->
            st.copy(
                sessionId = st.sessionId.ifBlank { "session_${subjectId.take(10)}" },
                preferredStyle = turn.chosenStyle,
                teachingState = progression.nextTeachingState,
                turnCount = nextTurnNumber,
                currentHeadline = turn.turnHeadline,
                currentSubConcept = turn.currentSubConcept.ifBlank { st.currentSubConcept },
                stageFocus = turn.stageFocus,
                tutorExpression = turn.tutorExpression,
                recommended3DConcept = turn.recommended3DConcept,
                boardElements = nextBoard,
                segments = patchedSegments,
                latestTurnEventId = eventId,
                checkpointQuestion = turn.checkpointQuestion,
                checkpointHint = turn.checkpointHint,
                questionType = turn.questionType,
                latestAnswerEvaluation = turn.answerEvaluation?.takeIf { it.isEvaluated },
                qaHistory = updatedQaHistory,
                completedObjectivesList = progression.completedObjectives,
                remainingObjectivesList = progression.remainingObjectives,
                rollingContextSummary = nextRollingSummary,
                askedQuestionsHistory = updatedAskedQuestions,
                reteachAttemptsByConcept = progression.updatedReteachAttempts,
                interruptStack = nextInterruptStack,
                suggestNextTopic = isCompleted,
                isGeneratingTurn = false,
                errorMessage = null
            )
        }
        persistAutonomousSession(subjectId)

        if (!isUnfiledSubject(subjectId)) {
            val refreshedTopics = cloudRepo.getCourseTopics(subjectId)
            val realPct = computeAutonomousCoveragePercent(refreshedTopics)
            if (realPct > subject.progressPercent) {
                cloudRepo.updateSubjectProgress(subjectId = subjectId, progressPercent = realPct)
            }
        }

        // Trigger async Gemini scientific image generation for any new AI_SCIENTIFIC_IMAGE element lacking cache
        nextBoard.filter {
            it.type == BoardElementType.AI_SCIENTIFIC_IMAGE &&
                it.imageCachePath.isBlank() &&
                it.imagePrompt.isNotBlank()
        }.forEach { elem ->
            generateScientificImageForElement(subjectId, elem.id, elem.imagePrompt)
        }
    }

    fun retryScientificImage(elementId: String) {
        val subjectId = _workspace.value.activeSubjectId ?: return
        val elem = _autonomousTutorState.value.boardElements.firstOrNull { it.id == elementId } ?: return
        if (elem.imagePrompt.isBlank()) return
        generateScientificImageForElement(subjectId, elementId, elem.imagePrompt)
    }

    private fun generateScientificImageForElement(
        subjectId: String,
        elementId: String,
        imagePrompt: String
    ) {
        viewModelScope.launch {
            _autonomousTutorState.update { st ->
                st.copy(
                    generatingImageElementIds = st.generatingImageElementIds + elementId,
                    imageErrorsByElementId = st.imageErrorsByElementId - elementId
                )
            }
            try {
                val bitmap = aiService.autonomousTutorClient.generateScientificIllustration(
                    scientificPrompt = imagePrompt,
                    language = preferences.value.language
                )
                val cachedFile = storageManager.saveSmartboardImage(subjectId, elementId, bitmap)
                bitmap.recycle()
                _autonomousTutorState.update { st ->
                    st.copy(
                        boardElements = st.boardElements.map { el ->
                            if (el.id == elementId) el.copy(imageCachePath = cachedFile.absolutePath) else el
                        },
                        generatingImageElementIds = st.generatingImageElementIds - elementId
                    )
                }
                persistAutonomousSession(subjectId)
            } catch (e: CancellationException) {
                _autonomousTutorState.update { st ->
                    st.copy(generatingImageElementIds = st.generatingImageElementIds - elementId)
                }
                throw e
            } catch (e: Exception) {
                Log.w(VM_TAG, "Scientific image generation failed for $elementId", e)
                _autonomousTutorState.update { st ->
                    st.copy(
                        generatingImageElementIds = st.generatingImageElementIds - elementId,
                        imageErrorsByElementId = st.imageErrorsByElementId + (
                            elementId to formatDetailedError(
                                e,
                                fallbackAr = "فشل توليد الصورة العلمية عبر Gemini.",
                                fallbackEn = "Failed to generate scientific illustration."
                            )
                        )
                    )
                }
            }
        }
    }

    suspend fun renderSourcePageSnapshot(fileName: String, pageNumber: Int): Bitmap? = withContext(Dispatchers.IO) {
        val files = subjectPdfFiles.value
        val matched = files.firstOrNull {
            it.displayName.equals(fileName, ignoreCase = true) ||
                it.displayName.contains(fileName.removeSuffix(".pdf"), ignoreCase = true)
        } ?: files.firstOrNull() ?: return@withContext null
        val file = File(matched.localPath)
        if (!file.exists()) return@withContext null
        when (DocumentFormat.fromStored(matched.docFormat)) {
            DocumentFormat.PDF -> pageRenderer.renderPageBitmap(file, (pageNumber - 1).coerceAtLeast(0), targetWidthPx = 960)
            DocumentFormat.IMAGE -> MultiFormatDocumentExtractor.decodeSampledImageBitmap(file, maxDimensionPx = 960)
            else -> null
        }
    }

    suspend fun synthesizeProfessorCloudSpeech(text: String, language: AppLanguage): CloudTtsResult {
        return aiService.autonomousTutorClient.synthesizeCloudSpeech(text, language)
    }

    private suspend fun persistAutonomousSession(subjectId: String) {
        val st = _autonomousTutorState.value
        val envelope = AutonomousTeachingSessionEnvelope(
            sessionId = st.sessionId.ifBlank { "session_${subjectId.take(10)}" },
            topicId = st.activeTopicId,
            interruptStack = st.interruptStack,
            completedObjectives = st.completedObjectivesList,
            remainingObjectives = st.remainingObjectivesList,
            currentSubConcept = st.currentSubConcept,
            stageIndex = st.turnCount,
            lastBoardElementId = st.boardElements.lastOrNull()?.id.orEmpty(),
            lastExplanationPoint = st.segments.lastOrNull()?.displayCaption.orEmpty().take(220),
            rollingContextSummary = st.rollingContextSummary,
            qaHistory = st.qaHistory,
            askedQuestionsHistory = st.askedQuestionsHistory,
            reteachAttemptsByConcept = st.reteachAttemptsByConcept,
            teachingState = st.teachingState,
            resumePointNote = st.currentHeadline,
            checkpointQuestion = st.checkpointQuestion,
            checkpointHint = st.checkpointHint,
            questionType = st.questionType,
            currentHeadline = st.currentHeadline,
            isAutopilotEnabled = st.isAutopilotEnabled,
            isVoiceAutoListenEnabled = st.isVoiceAutoListenEnabled,
            preparationPlan = st.preparationPlan,
            classroomBoards = st.classroomBoards,
            activeBoardId = st.activeBoardId,
            activeSegmentIndexSaved = st.activeSegmentIndexSaved,
            showProfessorInBoard = st.showProfessorInBoard,
            professorDockSide = st.professorDockSide,
            previousBoardIdBeforeQuiz = st.previousBoardIdBeforeQuiz,
            inBoardQuiz = st.inBoardQuiz
        )
        runCatching {
            cloudRepo.saveAutonomousSession(
                AutonomousTutorSessionEntity(
                    subjectId = subjectId,
                    activeTopicId = st.activeTopicId,
                    preferredStyleKey = st.preferredStyle.key,
                    turnCount = st.turnCount,
                    boardElementsJson = SmartboardElement.listToJson(st.boardElements),
                    segmentsHistoryJson = SpokenBoardSegment.listToJson(st.segments),
                    interruptStackJson = envelope.toJsonString(),
                    lastSegmentIndex = st.activeSegmentIndexSaved,
                    updatedAtMillis = System.currentTimeMillis()
                )
            )
        }
    }

    // --- INTERACTIVE MULTI-BOARD CLASSROOM, 3-PHASE PREPARATION & IN-BOARD QUIZ ---

    /**
     * Runs the 3-phase smart pre-preparation flow for the active topic:
     *  - Phase 1 & 2: Full content analysis -> ordered lesson blueprint, sub-points, definitions, relations, starter Qs
     *  - Build dynamic multi-boards (Intro, Idea 1..N, Comparison, Practice Q&A, Quiz)
     *  - Phase 3: Deeply prepare Idea #1 and immediately begin teaching it
     *  - Background Prefetch: Automatically prepare Idea #2, #3... while the professor teaches,
     *    updating grounded busy-time learning activities and persisting progress after each idea.
     */
    fun prepareFullLessonForActiveTopic(forceRebuild: Boolean = false) {
        val subjectId = _workspace.value.activeSubjectId ?: return
        val subject = resolveSubjectOrUnfiled(subjectId) ?: return
        val currentSt = _autonomousTutorState.value
        val activeTopic = currentSt.activeTopic
        if (currentSt.isGeneratingTurn || currentSt.isApplyingProfessorAction) return
        if (!forceRebuild && currentSt.classroomBoards.isNotEmpty() &&
            currentSt.preparationPlan.topicId == (activeTopic?.id ?: subjectId)
        ) {
            return
        }
        if (!networkMonitor.isCurrentlyOnline()) {
            val isAr = preferences.value.language == AppLanguage.AR
            _autonomousTutorState.update {
                it.copy(
                    isGeneratingTurn = false,
                    errorMessage = if (isAr) "لا يوجد اتصال بالإنترنت لتحضير اللوح التفاعلي."
                    else "No internet connection to prepare interactive boards."
                )
            }
            return
        }
        val reqKey = "prepare_lesson:$subjectId"
        if (!requestCoordinator.tryAcquire(reqKey)) return

        lessonPrefetchJob?.cancel()
        professorActionJob?.cancel()
        tutorTurnJob?.cancel()

        tutorTurnJob = viewModelScope.launch {
            val lang = preferences.value.language
            val isAr = lang == AppLanguage.AR
            val topicId = activeTopic?.id ?: "topic_$subjectId"
            val topicTitle = activeTopic?.topicTitle ?: subject.title

            _autonomousTutorState.update { st ->
                st.copy(
                    isGeneratingTurn = true,
                    errorMessage = null,
                    teachingState = AutonomousTeachingState.GENERATING,
                    tutorExpression = TutorExpression.THINKING,
                    preparationPlan = st.preparationPlan.copy(
                        topicId = topicId,
                        lessonTitle = topicTitle,
                        stage = PreparationStage.ANALYZING_MATERIAL
                    ),
                    prefetchStatusLabel = if (isAr) "المرحلة 1/3: تحليل محتوى الدرس بالكامل..." else "Phase 1/3: Analyzing full lesson content..."
                )
            }

            try {
                val allChunks = localDao.getChunksForSubject(subjectId)
                val topicChunks = if (activeTopic != null) {
                    selectChunksForTopic(allChunks, activeTopic, null)
                } else {
                    allChunks.take(16)
                }
                if (topicChunks.isEmpty()) {
                    throw IllegalStateException(
                        if (isAr) "لا يوجد نص مستخرج بعد. ارفع ملفاً دراسياً أو حلّل المادة أولاً."
                        else "No extracted text available yet. Upload a study file or analyze material first."
                    )
                }

                // Phase 1 & 2: Blueprint + Educational Structure
                _autonomousTutorState.update { st ->
                    st.copy(
                        preparationPlan = st.preparationPlan.copy(stage = PreparationStage.BUILDING_STRUCTURE),
                        prefetchStatusLabel = if (isAr) "المرحلة 2/3: بناء مخطط الأفكار والألواح المتعددة..." else "Phase 2/3: Building lesson outline & multi-boards..."
                    )
                }
                val (blueprintPlan, starterQuestions) = aiService.autonomousTutorClient.generateLessonBlueprint(
                    subjectTitle = subject.title,
                    topicId = topicId,
                    topicTitle = topicTitle,
                    chunks = topicChunks,
                    language = lang,
                    selectedModel = preferences.value.selectedModel
                )
                val initialBoards = LessonPreparationEngine.buildInitialBoardsFromPlan(
                    plan = blueprintPlan,
                    language = lang,
                    starterQuestions = starterQuestions
                )
                val initialBusy = LessonPreparationEngine.buildGroundedBusyActivities(
                    boards = initialBoards,
                    plan = blueprintPlan,
                    language = lang
                )

                // Publish blueprint + intro immediately so student can inspect outline & busy activities during Phase 3!
                _autonomousTutorState.update { st ->
                    st.copy(
                        preparationPlan = blueprintPlan.copy(stage = PreparationStage.PREPARING_FIRST_IDEA),
                        classroomBoards = initialBoards,
                        activeBoardId = LessonPreparationEngine.BOARD_ID_INTRO,
                        busyActivities = initialBusy,
                        currentHeadline = blueprintPlan.lessonTitle,
                        prefetchStatusLabel = if (isAr) "المرحلة 3/3: تحضير الفكرة الأولى بعمق للبدء بالشرح..." else "Phase 3/3: Deeply preparing Idea #1..."
                    )
                }
                persistAutonomousSession(subjectId)

                // Phase 3: Deeply prepare Idea #1 so professor starts explaining richly right away
                val firstIdeaIndex = blueprintPlan.mainIdeas.firstOrNull()?.ideaIndex ?: 0
                val preparedFirstBoard = aiService.autonomousTutorClient.generatePreparedIdeaBoard(
                    subjectTitle = subject.title,
                    plan = blueprintPlan,
                    ideaIndex = firstIdeaIndex,
                    chunks = topicChunks,
                    preferredStyle = _autonomousTutorState.value.preferredStyle,
                    language = lang,
                    selectedModel = preferences.value.selectedModel
                ).copy(
                    teachingStatus = IdeaTeachingStatus.TEACHING,
                    isExplained = false
                )

                val mergedBoards = LessonPreparationEngine.mergePreparedIdeaBoard(
                    existingBoards = _autonomousTutorState.value.classroomBoards,
                    preparedBoard = preparedFirstBoard
                )
                val updatedMainIdeas = blueprintPlan.mainIdeas.map { node ->
                    if (node.ideaIndex == firstIdeaIndex) {
                        node.copy(
                            isPrepared = true,
                            isExplained = false,
                            status = IdeaTeachingStatus.TEACHING,
                            questionCount = preparedFirstBoard.questions.size
                        )
                    } else node
                }
                val updatedPlan = blueprintPlan.copy(
                    stage = if (updatedMainIdeas.size > 1) PreparationStage.PREFETCHING_NEXT_IDEAS else PreparationStage.FULLY_PREPARED,
                    preparedCount = updatedMainIdeas.count { it.isPrepared },
                    mainIdeas = updatedMainIdeas
                )
                val refreshedBusy = LessonPreparationEngine.buildGroundedBusyActivities(
                    boards = mergedBoards,
                    plan = updatedPlan,
                    language = lang
                )
                val turnEventId = UUID.randomUUID().toString()

                _autonomousTutorState.update { st ->
                    st.copy(
                        preparationPlan = updatedPlan,
                        classroomBoards = mergedBoards,
                        activeBoardId = preparedFirstBoard.id,
                        activeSegmentIndexSaved = 0,
                        boardElements = preparedFirstBoard.boardElements,
                        segments = preparedFirstBoard.segments,
                        currentHeadline = preparedFirstBoard.title,
                        currentSubConcept = preparedFirstBoard.summary,
                        latestTurnEventId = turnEventId,
                        teachingState = AutonomousTeachingState.PRESENTING,
                        tutorExpression = TutorExpression.EXPLAINING,
                        isGeneratingTurn = false,
                        busyActivities = refreshedBusy,
                        errorMessage = null,
                        prefetchStatusLabel = if (updatedPlan.mainIdeas.size > 1) {
                            if (isAr) "الأستاذ يحضّر الفكرة التالية في الخلفية..." else "Professor is preparing the next idea in the background..."
                        } else ""
                    )
                }
                persistAutonomousSession(subjectId)

                // Launch non-blocking background prefetch for Ideas #2..N while professor explains Idea #1
                if (updatedPlan.mainIdeas.size > 1) {
                    launchBackgroundIdeaPrefetch(
                        subjectId = subjectId,
                        subjectTitle = subject.title,
                        plan = updatedPlan,
                        chunks = topicChunks,
                        language = lang
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _autonomousTutorState.update { st ->
                    st.copy(
                        isGeneratingTurn = false,
                        teachingState = AutonomousTeachingState.IDLE,
                        tutorExpression = TutorExpression.IDLE,
                        prefetchStatusLabel = "",
                        errorMessage = formatDetailedError(
                            e,
                            fallbackAr = "تعذّر تحضير هيكل الدرس والألواح التفاعلية.",
                            fallbackEn = "Could not prepare interactive lesson boards."
                        )
                    )
                }
            } finally {
                requestCoordinator.release(reqKey)
            }
        }
    }

    private fun launchBackgroundIdeaPrefetch(
        subjectId: String,
        subjectTitle: String,
        plan: LessonPreparationPlan,
        chunks: List<com.example.data.local.PdfChunkEntity>,
        language: AppLanguage
    ) {
        lessonPrefetchJob?.cancel()
        lessonPrefetchJob = viewModelScope.launch(Dispatchers.IO) {
            val isAr = language == AppLanguage.AR
            val remainingIdeas = plan.mainIdeas.filter { !it.isPrepared }
            if (remainingIdeas.isEmpty()) return@launch

            _autonomousTutorState.update { it.copy(isPrefetchingNextIdea = true) }
            try {
                for (idea in remainingIdeas) {
                    // Stop cleanly if user switched subject or topic
                    if (_workspace.value.activeSubjectId != subjectId) break
                    if (_autonomousTutorState.value.preparationPlan.topicId != plan.topicId) break
                    val alreadyPrepared = _autonomousTutorState.value.classroomBoards
                        .firstOrNull { it.conceptIndex == idea.ideaIndex }?.isPrepared == true
                    if (alreadyPrepared) continue

                    _autonomousTutorState.update {
                        it.copy(
                            isPrefetchingNextIdea = true,
                            preparationPlan = it.preparationPlan.copy(currentlyPreparingIdeaTitle = idea.title),
                            prefetchStatusLabel = if (isAr) {
                                "الأستاذ يحضّر الفكرة ${idea.ideaIndex + 1} (${idea.title}) في الخلفية..."
                            } else {
                                "Professor is preparing Idea ${idea.ideaIndex + 1} (${idea.title}) in background..."
                            }
                        )
                    }

                    val prepared = runCatching {
                        aiService.autonomousTutorClient.generatePreparedIdeaBoard(
                            subjectTitle = subjectTitle,
                            plan = _autonomousTutorState.value.preparationPlan,
                            ideaIndex = idea.ideaIndex,
                            chunks = chunks,
                            preferredStyle = _autonomousTutorState.value.preferredStyle,
                            language = language,
                            selectedModel = preferences.value.selectedModel
                        )
                    }.getOrNull() ?: continue

                    _autonomousTutorState.update { st ->
                        if (st.preparationPlan.topicId != plan.topicId) return@update st
                        val merged = LessonPreparationEngine.mergePreparedIdeaBoard(st.classroomBoards, prepared)
                        val updatedMainIdeas = st.preparationPlan.mainIdeas.map { node ->
                            if (node.ideaIndex == idea.ideaIndex) {
                                val nextStatus = if (node.status == IdeaTeachingStatus.COMPLETED) {
                                    IdeaTeachingStatus.COMPLETED
                                } else {
                                    IdeaTeachingStatus.READY
                                }
                                node.copy(
                                    isPrepared = true,
                                    status = nextStatus,
                                    questionCount = prepared.questions.size
                                )
                            } else node
                        }
                        val preparedCount = updatedMainIdeas.count { it.isPrepared }
                        val allDone = updatedMainIdeas.isNotEmpty() && preparedCount >= updatedMainIdeas.size
                        val nextPlan = st.preparationPlan.copy(
                            preparedCount = preparedCount,
                            currentlyPreparingIdeaTitle = if (allDone) "" else st.preparationPlan.currentlyPreparingIdeaTitle,
                            stage = if (allDone) PreparationStage.FULLY_PREPARED else PreparationStage.PREFETCHING_NEXT_IDEAS,
                            mainIdeas = updatedMainIdeas
                        )
                        val nextBusy = LessonPreparationEngine.buildGroundedBusyActivities(merged, nextPlan, language)
                        st.copy(
                            preparationPlan = nextPlan,
                            classroomBoards = merged,
                            busyActivities = nextBusy
                        )
                    }
                    persistAutonomousSession(subjectId)
                    // Polite pause between background calls to preserve API quota & keep UI smooth
                    delay(1200L)
                }
            } finally {
                _autonomousTutorState.update { st ->
                    val allReady = st.preparationPlan.mainIdeas.isNotEmpty() &&
                        st.preparationPlan.mainIdeas.all { it.isPrepared }
                    st.copy(
                        isPrefetchingNextIdea = false,
                        preparationPlan = st.preparationPlan.copy(currentlyPreparingIdeaTitle = ""),
                        prefetchStatusLabel = if (allReady) {
                            if (isAr) "جميع أفكار الدرس جاهزة للشرح الفوري" else "All lesson ideas are prepared and ready"
                        } else ""
                    )
                }
            }
        }
    }

    fun switchClassroomBoard(boardId: String, autoSpeak: Boolean = false) {
        val subjectId = _workspace.value.activeSubjectId ?: return
        val st = _autonomousTutorState.value
        val target = st.classroomBoards.firstOrNull { it.id == boardId } ?: return

        // If this concept board is not yet prepared by background prefetch, prepare it on-demand now
        if (target.kind == ClassroomBoardKind.CONCEPT && !target.isPrepared && target.conceptIndex >= 0) {
            prepareSingleIdeaOnDemand(target.conceptIndex, autoSpeak = true)
            return
        }

        // Never prematurely mark an idea COMPLETED on tab switch; only transition READY -> TEACHING when opened/spoken.
        val updatedBoards = st.classroomBoards.map { b ->
            if (b.id == boardId && (b.kind == ClassroomBoardKind.CONCEPT || b.kind == ClassroomBoardKind.INTRO)) {
                val nextStatus = when {
                    b.teachingStatus == IdeaTeachingStatus.COMPLETED || b.isExplained -> IdeaTeachingStatus.COMPLETED
                    autoSpeak || b.spokenSegmentIndices.isNotEmpty() -> IdeaTeachingStatus.TEACHING
                    b.isPrepared -> IdeaTeachingStatus.READY
                    else -> b.teachingStatus
                }
                b.copy(
                    teachingStatus = nextStatus,
                    isExplained = nextStatus == IdeaTeachingStatus.COMPLETED
                )
            } else b
        }
        val updatedTarget = updatedBoards.firstOrNull { it.id == boardId } ?: target
        val updatedPlan = if (target.conceptIndex >= 0) {
            st.preparationPlan.copy(
                mainIdeas = st.preparationPlan.mainIdeas.map { node ->
                    if (node.ideaIndex == target.conceptIndex) {
                        node.copy(
                            status = updatedTarget.teachingStatus,
                            isExplained = updatedTarget.teachingStatus == IdeaTeachingStatus.COMPLETED
                        )
                    } else node
                }
            )
        } else st.preparationPlan

        val nextEventId = if (autoSpeak && target.segments.isNotEmpty()) UUID.randomUUID().toString() else st.latestTurnEventId
        val nextBusy = LessonPreparationEngine.buildGroundedBusyActivities(
            boards = updatedBoards,
            plan = updatedPlan,
            language = preferences.value.language
        )

        _autonomousTutorState.update { cur ->
            cur.copy(
                classroomBoards = updatedBoards,
                preparationPlan = updatedPlan,
                activeBoardId = boardId,
                activeSegmentIndexSaved = target.lastSpokenSegmentIndex.coerceIn(0, (target.segments.size - 1).coerceAtLeast(0)),
                boardElements = target.boardElements,
                segments = target.segments,
                currentHeadline = target.title,
                currentSubConcept = target.summary,
                latestTurnEventId = nextEventId,
                pendingIncompleteGuardTargetBoardId = null,
                pendingIncompleteGuardMissingPoints = emptyList(),
                teachingState = if (target.kind == ClassroomBoardKind.PRACTICE_QA || target.kind == ClassroomBoardKind.QUIZ) {
                    AutonomousTeachingState.LISTENING
                } else {
                    AutonomousTeachingState.PRESENTING
                },
                tutorExpression = if (target.kind == ClassroomBoardKind.PRACTICE_QA || target.kind == ClassroomBoardKind.QUIZ) {
                    TutorExpression.QUESTIONING
                } else {
                    TutorExpression.EXPLAINING
                },
                showLessonOutlineSheet = false,
                busyActivities = nextBusy
            )
        }
        viewModelScope.launch { persistAutonomousSession(subjectId) }
    }

    private fun prepareSingleIdeaOnDemand(ideaIndex: Int, autoSpeak: Boolean) {
        val subjectId = _workspace.value.activeSubjectId ?: return
        val subject = resolveSubjectOrUnfiled(subjectId) ?: return
        val st = _autonomousTutorState.value
        val plan = st.preparationPlan
        val lang = preferences.value.language
        val isAr = lang == AppLanguage.AR
        val boardId = LessonPreparationEngine.conceptBoardId(ideaIndex)

        professorActionJob?.cancel()
        professorActionJob = viewModelScope.launch {
            _autonomousTutorState.update { cur ->
                cur.copy(
                    activeBoardId = boardId,
                    showLessonOutlineSheet = false,
                    isApplyingProfessorAction = true,
                    tutorExpression = TutorExpression.THINKING,
                    prefetchStatusLabel = if (isAr) "الأستاذ يجهّز هذه الفكرة الآن..." else "Professor is preparing this idea now..."
                )
            }
            try {
                val allChunks = localDao.getChunksForSubject(subjectId)
                val topicChunks = st.activeTopic?.let { selectChunksForTopic(allChunks, it, null) } ?: allChunks.take(16)
                val prepared = aiService.autonomousTutorClient.generatePreparedIdeaBoard(
                    subjectTitle = subject.title,
                    plan = plan,
                    ideaIndex = ideaIndex,
                    chunks = topicChunks,
                    preferredStyle = st.preferredStyle,
                    language = lang,
                    selectedModel = preferences.value.selectedModel
                ).copy(
                    teachingStatus = IdeaTeachingStatus.TEACHING,
                    isExplained = false
                )

                _autonomousTutorState.update { cur ->
                    val merged = LessonPreparationEngine.mergePreparedIdeaBoard(cur.classroomBoards, prepared)
                    val updatedMainIdeas = cur.preparationPlan.mainIdeas.map { node ->
                        if (node.ideaIndex == ideaIndex) {
                            node.copy(
                                isPrepared = true,
                                isExplained = false,
                                status = IdeaTeachingStatus.TEACHING,
                                questionCount = prepared.questions.size
                            )
                        } else node
                    }
                    val nextPlan = cur.preparationPlan.copy(
                        preparedCount = updatedMainIdeas.count { it.isPrepared },
                        mainIdeas = updatedMainIdeas
                    )
                    val nextBusy = LessonPreparationEngine.buildGroundedBusyActivities(merged, nextPlan, lang)
                    cur.copy(
                        preparationPlan = nextPlan,
                        classroomBoards = merged,
                        activeBoardId = prepared.id,
                        activeSegmentIndexSaved = 0,
                        boardElements = prepared.boardElements,
                        segments = prepared.segments,
                        currentHeadline = prepared.title,
                        currentSubConcept = prepared.summary,
                        latestTurnEventId = if (autoSpeak && prepared.segments.isNotEmpty()) UUID.randomUUID().toString() else cur.latestTurnEventId,
                        teachingState = AutonomousTeachingState.PRESENTING,
                        tutorExpression = TutorExpression.EXPLAINING,
                        isApplyingProfessorAction = false,
                        prefetchStatusLabel = "",
                        busyActivities = nextBusy
                    )
                }
                persistAutonomousSession(subjectId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _autonomousTutorState.update { cur ->
                    cur.copy(
                        isApplyingProfessorAction = false,
                        prefetchStatusLabel = "",
                        errorMessage = formatDetailedError(
                            e,
                            fallbackAr = "تعذّر تحضير هذه الفكرة الآن.",
                            fallbackEn = "Could not prepare this idea right now."
                        )
                    )
                }
            }
        }
    }

    fun jumpToOutlineIdea(ideaIndex: Int) {
        switchClassroomBoard(LessonPreparationEngine.conceptBoardId(ideaIndex), autoSpeak = true)
    }

    fun goToNextIdeaBoard(forceAdvance: Boolean = false) {
        val st = _autonomousTutorState.value
        val boards = st.classroomBoards
        if (boards.isEmpty()) {
            requestNextAutonomousTurn(studentInput = null, isInterrupt = false)
            return
        }
        val currentIdx = boards.indexOfFirst { it.id == st.activeBoardId }.coerceAtLeast(0)
        val currentBoard = boards.getOrNull(currentIdx)
        val nextBoard = boards.getOrNull(currentIdx + 1) ?: return

        // Strict Idea Completeness Guard: never advance past an unfinished CONCEPT idea without explicit confirmation
        if (!forceAdvance && currentBoard != null && currentBoard.kind == ClassroomBoardKind.CONCEPT && currentBoard.isPrepared) {
            val ideaNode = st.preparationPlan.mainIdeas.firstOrNull { it.ideaIndex == currentBoard.conceptIndex }
            val audit = ClassroomTimelineEngine.evaluateIdeaCompleteness(
                board = currentBoard,
                ideaNode = ideaNode,
                activeSegmentIndex = st.activeSegmentIndexSaved
            )
            if (!audit.canAutoAdvance) {
                val isAr = preferences.value.language == AppLanguage.AR
                val missing = buildList {
                    addAll(audit.missingPoints)
                    val remainingSegs = (audit.totalSegmentsCount - audit.spokenSegmentsCount).coerceAtLeast(0)
                    if (remainingSegs > 0) {
                        add(
                            if (isAr) "تبقّى $remainingSegs فقرة شرح صوتي لم تُكتمل بعد"
                            else "$remainingSegs spoken explanation segment(s) remaining"
                        )
                    }
                    if (!audit.visualDrawn) {
                        add(
                            if (isAr) "لم يكتمل رسم المخطط التوضيحي على اللوح بعد"
                            else "Whiteboard diagram drawing has not completed yet"
                        )
                    }
                }.distinct()
                _autonomousTutorState.update { cur ->
                    cur.copy(
                        pendingIncompleteGuardTargetBoardId = nextBoard.id,
                        pendingIncompleteGuardMissingPoints = missing
                    )
                }
                return
            }
        }

        switchClassroomBoard(nextBoard.id, autoSpeak = true)
    }

    fun confirmForceAdvanceToNextIdea() {
        val targetId = _autonomousTutorState.value.pendingIncompleteGuardTargetBoardId
        _autonomousTutorState.update {
            it.copy(
                pendingIncompleteGuardTargetBoardId = null,
                pendingIncompleteGuardMissingPoints = emptyList()
            )
        }
        if (!targetId.isNullOrBlank()) {
            switchClassroomBoard(targetId, autoSpeak = true)
        } else {
            goToNextIdeaBoard(forceAdvance = true)
        }
    }

    fun dismissIncompleteGuard() {
        _autonomousTutorState.update {
            it.copy(
                pendingIncompleteGuardTargetBoardId = null,
                pendingIncompleteGuardMissingPoints = emptyList()
            )
        }
    }

    fun completeRemainingPointsForActiveIdea() {
        val st = _autonomousTutorState.value
        val activeBoard = st.activeClassroomBoard ?: return
        val firstUnspoken = (0 until activeBoard.segments.size)
            .firstOrNull { it !in activeBoard.spokenSegmentIndices }
            ?: 0
        _autonomousTutorState.update { cur ->
            cur.copy(
                pendingIncompleteGuardTargetBoardId = null,
                pendingIncompleteGuardMissingPoints = emptyList(),
                activeSegmentIndexSaved = firstUnspoken,
                segments = activeBoard.segments,
                latestTurnEventId = UUID.randomUUID().toString(),
                teachingState = AutonomousTeachingState.PRESENTING,
                tutorExpression = TutorExpression.EXPLAINING
            )
        }
    }

    fun goToPreviousIdeaBoard() {
        val st = _autonomousTutorState.value
        val boards = st.classroomBoards
        if (boards.isEmpty()) return
        val currentIdx = boards.indexOfFirst { it.id == st.activeBoardId }.coerceAtLeast(0)
        val prevBoard = boards.getOrNull(currentIdx - 1) ?: return
        switchClassroomBoard(prevBoard.id, autoSpeak = false)
    }

    fun jumpToQuestionsBoard() {
        val st = _autonomousTutorState.value
        val currentId = st.activeBoardId
        val targetId = st.classroomBoards.firstOrNull { it.kind == ClassroomBoardKind.PRACTICE_QA }?.id
            ?: st.classroomBoards.firstOrNull { it.kind == ClassroomBoardKind.QUIZ }?.id
            ?: return
        if (currentId != targetId) {
            _autonomousTutorState.update { it.copy(previousBoardIdBeforeQuiz = currentId) }
        }
        switchClassroomBoard(targetId, autoSpeak = false)
    }

    fun returnToExplanationFromQuestions() {
        val st = _autonomousTutorState.value
        val backId = st.previousBoardIdBeforeQuiz.takeIf { id ->
            st.classroomBoards.any { it.id == id }
        } ?: st.classroomBoards.firstOrNull { it.kind == ClassroomBoardKind.CONCEPT }?.id
            ?: st.classroomBoards.firstOrNull()?.id
            ?: return
        switchClassroomBoard(backId, autoSpeak = false)
    }

    fun toggleProfessorInBoard() {
        val subjectId = _workspace.value.activeSubjectId
        _autonomousTutorState.update { it.copy(showProfessorInBoard = !it.showProfessorInBoard) }
        if (subjectId != null) {
            viewModelScope.launch { persistAutonomousSession(subjectId) }
        }
    }

    fun flipProfessorDockSide() {
        val subjectId = _workspace.value.activeSubjectId
        _autonomousTutorState.update { st ->
            val nextSide = if (st.professorDockSide == ProfessorDockSide.RIGHT) {
                ProfessorDockSide.LEFT
            } else {
                ProfessorDockSide.RIGHT
            }
            st.copy(professorDockSide = nextSide)
        }
        if (subjectId != null) {
            viewModelScope.launch { persistAutonomousSession(subjectId) }
        }
    }

    fun setBoardFullscreen(fullscreen: Boolean) {
        val st = _autonomousTutorState.value
        _autonomousTutorState.update { it.copy(isBoardFullscreen = fullscreen) }
        // If student enters Fullscreen Virtual Classroom on an empty chalkboard, automatically start
        // preparing & explaining directly on the chalkboard so the professor writes right away!
        if (fullscreen &&
            st.classroomBoards.isEmpty() &&
            st.segments.isEmpty() &&
            st.boardElements.isEmpty() &&
            !st.isGeneratingTurn &&
            !st.isBuildingSyllabus
        ) {
            val subjectId = _workspace.value.activeSubjectId
            val hasMaterial = subjectId != null &&
                (subjectPdfFiles.value.isNotEmpty() || st.syllabusTopics.isNotEmpty())
            if (hasMaterial) {
                prepareFullLessonForActiveTopic(forceRebuild = false)
            }
        }
    }

    fun setLessonOutlineSheetVisible(visible: Boolean) {
        _autonomousTutorState.update { it.copy(showLessonOutlineSheet = visible) }
    }

    fun setVoicePickerSheetVisible(visible: Boolean) {
        _autonomousTutorState.update { it.copy(showVoicePickerSheet = visible) }
    }

    fun redrawActiveBoardDiagrams() {
        val st = _autonomousTutorState.value
        val activeBoard = st.activeClassroomBoard
        val effectiveElements = activeBoard?.boardElements ?: st.boardElements
        val effectiveSegments = activeBoard?.segments?.ifEmpty { st.segments } ?: st.segments
        if (activeBoard == null && effectiveElements.isEmpty() && effectiveSegments.isEmpty()) return

        val hasVectorDiagram = effectiveElements.any {
            it.type == BoardElementType.VECTOR_PRIMITIVE || it.type == BoardElementType.SVG_PATH
        }
        if (hasVectorDiagram || activeBoard == null) {
            // Replay progressive drawing & synchronized narration from segment 0
            _autonomousTutorState.update { cur ->
                cur.copy(
                    redrawTriggerCounter = cur.redrawTriggerCounter + 1,
                    activeSegmentIndexSaved = 0,
                    segments = effectiveSegments,
                    latestTurnEventId = UUID.randomUUID().toString(),
                    teachingState = AutonomousTeachingState.PRESENTING,
                    tutorExpression = TutorExpression.EXPLAINING
                )
            }
        } else {
            runProfessorControlAction(ProfessorControlAction.REDRAW_DIAGRAM, activeBoard.summary)
        }
    }

    fun recordActiveBoardSegmentPosition(boardId: String, segmentIndex: Int) {
        val subjectId = _workspace.value.activeSubjectId ?: return
        val clamped = segmentIndex.coerceAtLeast(0)
        _autonomousTutorState.update { st ->
            st.copy(
                activeSegmentIndexSaved = clamped,
                classroomBoards = st.classroomBoards.map { b ->
                    if (b.id == boardId) {
                        val nextStatus = if (b.teachingStatus == IdeaTeachingStatus.READY || b.teachingStatus == IdeaTeachingStatus.NOT_STARTED) {
                            IdeaTeachingStatus.TEACHING
                        } else b.teachingStatus
                        b.copy(lastSpokenSegmentIndex = clamped, teachingStatus = nextStatus)
                    } else b
                }
            )
        }
        viewModelScope.launch { persistAutonomousSession(subjectId) }
    }

    fun markClassroomSegmentCompleted(boardId: String, segmentIndex: Int) {
        val subjectId = _workspace.value.activeSubjectId ?: return
        _autonomousTutorState.update { st ->
            val target = st.classroomBoards.firstOrNull { it.id == boardId } ?: return@update st
            val ideaNode = st.preparationPlan.mainIdeas.firstOrNull { it.ideaIndex == target.conceptIndex }
            val updatedBoard = ClassroomTimelineEngine.applySegmentCompleted(
                board = target,
                completedSegmentIndex = segmentIndex,
                ideaNode = ideaNode
            )
            val updatedBoards = st.classroomBoards.map { if (it.id == boardId) updatedBoard else it }
            val updatedMainIdeas = if (target.conceptIndex >= 0) {
                st.preparationPlan.mainIdeas.map { node ->
                    if (node.ideaIndex == target.conceptIndex) {
                        node.copy(
                            status = updatedBoard.teachingStatus,
                            isExplained = updatedBoard.teachingStatus == IdeaTeachingStatus.COMPLETED,
                            checklist = updatedBoard.checklist
                        )
                    } else node
                }
            } else st.preparationPlan.mainIdeas
            st.copy(
                classroomBoards = updatedBoards,
                preparationPlan = st.preparationPlan.copy(mainIdeas = updatedMainIdeas),
                activeSegmentIndexSaved = updatedBoard.lastSpokenSegmentIndex
            )
        }
        viewModelScope.launch { persistAutonomousSession(subjectId) }
    }

    fun runProfessorControlAction(action: ProfessorControlAction, currentSegmentText: String) {
        when (action) {
            ProfessorControlAction.NEXT_IDEA -> {
                goToNextIdeaBoard(forceAdvance = false)
                return
            }
            ProfessorControlAction.PREVIOUS_IDEA -> {
                goToPreviousIdeaBoard()
                return
            }
            ProfessorControlAction.JUMP_TO_QUESTIONS -> {
                jumpToQuestionsBoard()
                return
            }
            ProfessorControlAction.RETURN_TO_EXPLANATION -> {
                returnToExplanationFromQuestions()
                return
            }
            else -> Unit
        }

        val subjectId = _workspace.value.activeSubjectId ?: return
        val st = _autonomousTutorState.value
        val activeBoard = st.activeClassroomBoard
        if (activeBoard == null) {
            val lang = preferences.value.language
            val prompt = when (action) {
                ProfessorControlAction.RE_EXPLAIN_CURRENT ->
                    if (lang == AppLanguage.AR) "أعد شرح النقطة الحالية بأسلوب أوضح ومختلف دون إعادة الدرس من البداية."
                    else "Re-explain the current point in a clearer way without restarting the lesson."
                ProfessorControlAction.EXTRA_EXAMPLE ->
                    if (lang == AppLanguage.AR) "أعطني مثالاً تطبيقياً إضافياً على هذه الفكرة."
                    else "Give me an extra worked example for this idea."
                ProfessorControlAction.SIMPLIFY_IDEA ->
                    if (lang == AppLanguage.AR) "بسّط هذه الفكرة بمستوى سهل جداً وتشبيه واضح."
                    else "Simplify this idea with beginner-friendly language and a clear analogy."
                ProfessorControlAction.MORE_DETAIL ->
                    if (lang == AppLanguage.AR) "اشرح هذه الفكرة بتفصيل أكاديمي أعمق."
                    else "Explain this idea in deeper academic detail."
                ProfessorControlAction.SUMMARIZE_IDEA ->
                    if (lang == AppLanguage.AR) "لخّص هذه الفكرة في نقاط مركزة."
                    else "Summarize this idea into concise key takeaways."
                else -> ""
            }
            if (prompt.isNotBlank()) requestNextAutonomousTurn(studentInput = prompt, isInterrupt = true)
            return
        }

        if (st.isApplyingProfessorAction) return
        professorActionJob?.cancel()
        professorActionJob = viewModelScope.launch {
            val lang = preferences.value.language
            val isAr = lang == AppLanguage.AR
            _autonomousTutorState.update { cur ->
                cur.copy(
                    isApplyingProfessorAction = true,
                    tutorExpression = TutorExpression.THINKING,
                    prefetchStatusLabel = if (isAr) "الأستاذ يجهّز استجابة مخصّصة لطلبك..." else "Professor is preparing your targeted explanation..."
                )
            }
            try {
                val allChunks = localDao.getChunksForSubject(subjectId)
                val topicChunks = st.activeTopic?.let { selectChunksForTopic(allChunks, it, currentSegmentText) }
                    ?: allChunks.take(12)
                val (newSegments, newElements, addedExample) = aiService.autonomousTutorClient.generateTargetedBoardAction(
                    action = action,
                    board = activeBoard,
                    currentSegmentText = currentSegmentText,
                    chunks = topicChunks,
                    language = lang,
                    selectedModel = preferences.value.selectedModel
                )
                val updatedBoard = activeBoard.copy(
                    boardElements = (activeBoard.boardElements + newElements).distinctBy { it.id },
                    segments = if (newSegments.isNotEmpty()) activeBoard.segments + newSegments else activeBoard.segments,
                    examples = if (addedExample.isNotBlank()) (activeBoard.examples + addedExample).distinct() else activeBoard.examples
                )
                val startPlayIdx = activeBoard.segments.size.coerceAtMost((updatedBoard.segments.size - 1).coerceAtLeast(0))

                _autonomousTutorState.update { cur ->
                    cur.copy(
                        classroomBoards = cur.classroomBoards.map { if (it.id == activeBoard.id) updatedBoard else it },
                        boardElements = updatedBoard.boardElements,
                        segments = newSegments.ifEmpty { updatedBoard.segments },
                        activeSegmentIndexSaved = startPlayIdx,
                        latestTurnEventId = UUID.randomUUID().toString(),
                        teachingState = AutonomousTeachingState.PRESENTING,
                        tutorExpression = TutorExpression.EXPLAINING,
                        isApplyingProfessorAction = false,
                        prefetchStatusLabel = ""
                    )
                }
                persistAutonomousSession(subjectId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _autonomousTutorState.update { cur ->
                    cur.copy(
                        isApplyingProfessorAction = false,
                        prefetchStatusLabel = "",
                        errorMessage = formatDetailedError(
                            e,
                            fallbackAr = "تعذّر تنفيذ طلب الأستاذ حالياً.",
                            fallbackEn = "Could not complete the professor action."
                        )
                    )
                }
            }
        }
    }

    fun revealInBoardQuestionHint(boardId: String, questionId: String) {
        val subjectId = _workspace.value.activeSubjectId ?: return
        _autonomousTutorState.update { st ->
            st.copy(
                classroomBoards = st.classroomBoards.map { board ->
                    if (board.id == boardId || board.kind == ClassroomBoardKind.PRACTICE_QA) {
                        board.copy(
                            questions = board.questions.map { q ->
                                if (q.id == questionId) q.copy(hintRevealed = true) else q
                            }
                        )
                    } else board
                }
            )
        }
        viewModelScope.launch { persistAutonomousSession(subjectId) }
    }

    fun retryInBoardQuestion(boardId: String, questionId: String) {
        val subjectId = _workspace.value.activeSubjectId ?: return
        _autonomousTutorState.update { st ->
            st.copy(
                classroomBoards = st.classroomBoards.map { board ->
                    if (board.id == boardId || board.kind == ClassroomBoardKind.PRACTICE_QA) {
                        board.copy(
                            questions = board.questions.map { q ->
                                if (q.id == questionId) {
                                    q.copy(studentAnswer = "", isSubmitted = false, isCorrect = null, aiFeedback = "")
                                } else q
                            }
                        )
                    } else board
                }
            )
        }
        viewModelScope.launch { persistAutonomousSession(subjectId) }
    }

    fun submitInBoardQuestionAnswer(boardId: String, questionId: String, studentAnswer: String) {
        val subjectId = _workspace.value.activeSubjectId ?: return
        val cleaned = studentAnswer.trim()
        if (cleaned.isEmpty()) return
        val st = _autonomousTutorState.value
        val question = st.classroomBoards
            .flatMap { it.questions }
            .firstOrNull { it.id == questionId } ?: return
        val lang = preferences.value.language
        val isAr = lang == AppLanguage.AR

        val localGrade = LessonPreparationEngine.evaluateObjectiveAnswerLocally(question, cleaned)
        if (localGrade != null) {
            val feedback = if (localGrade) {
                if (isAr) "أحسنت! إجابة صحيحة تماماً. ${question.explanation}"
                else "Excellent! That is completely correct. ${question.explanation}"
            } else {
                if (isAr) "محاولة جيدة، لكن الإجابة الأدق هي: ${question.correctAnswer}. ${question.explanation}"
                else "Good attempt! The accurate answer is: ${question.correctAnswer}. ${question.explanation}"
            }
            applyInBoardQuestionEvaluation(subjectId, questionId, cleaned, localGrade, feedback)
            return
        }

        // Open-ended question -> semantic evaluation via Gemini
        viewModelScope.launch {
            _autonomousTutorState.update { cur ->
                cur.copy(
                    evaluatingQuestionIds = cur.evaluatingQuestionIds + questionId,
                    tutorExpression = TutorExpression.THINKING
                )
            }
            try {
                val chunks = localDao.getChunksForSubject(subjectId).take(10)
                val (isCorrect, feedback) = aiService.autonomousTutorClient.evaluateInBoardQuestionAnswer(
                    question = question,
                    studentAnswer = cleaned,
                    chunks = chunks,
                    language = lang,
                    selectedModel = preferences.value.selectedModel
                )
                applyInBoardQuestionEvaluation(subjectId, questionId, cleaned, isCorrect, feedback)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val fallbackFeedback = if (isAr) {
                    "الإجابة المرجعية: ${question.correctAnswer}. ${question.explanation}"
                } else {
                    "Reference answer: ${question.correctAnswer}. ${question.explanation}"
                }
                applyInBoardQuestionEvaluation(subjectId, questionId, cleaned, false, fallbackFeedback)
            } finally {
                _autonomousTutorState.update { cur ->
                    cur.copy(evaluatingQuestionIds = cur.evaluatingQuestionIds - questionId)
                }
            }
        }
    }

    private fun applyInBoardQuestionEvaluation(
        subjectId: String,
        questionId: String,
        studentAnswer: String,
        isCorrect: Boolean,
        feedback: String
    ) {
        _autonomousTutorState.update { st ->
            st.copy(
                classroomBoards = st.classroomBoards.map { board ->
                    board.copy(
                        questions = board.questions.map { q ->
                            if (q.id == questionId) {
                                q.copy(
                                    studentAnswer = studentAnswer,
                                    isSubmitted = true,
                                    isCorrect = isCorrect,
                                    aiFeedback = feedback
                                )
                            } else q
                        }
                    )
                },
                tutorExpression = if (isCorrect) TutorExpression.ENCOURAGING else TutorExpression.ANSWERING
            )
        }
        viewModelScope.launch { persistAutonomousSession(subjectId) }
    }

    // --- IN-BOARD MULTI-QUESTION QUIZ ENGINE ---

    fun updateInBoardQuizConfig(count: Int, difficulty: ExamDifficulty, ideaIndices: List<Int>) {
        _autonomousTutorState.update { st ->
            st.copy(
                inBoardQuiz = st.inBoardQuiz.copy(
                    selectedQuestionCount = count.coerceIn(3, 15),
                    selectedDifficulty = difficulty.name,
                    selectedIdeaIndices = ideaIndices.toSet()
                )
            )
        }
    }

    fun generateInBoardMultiQuiz() {
        val subjectId = _workspace.value.activeSubjectId ?: return
        val subject = resolveSubjectOrUnfiled(subjectId) ?: return
        val st = _autonomousTutorState.value
        if (st.inBoardQuiz.isGenerating) return

        viewModelScope.launch {
            val lang = preferences.value.language
            _autonomousTutorState.update { cur ->
                cur.copy(
                    inBoardQuiz = cur.inBoardQuiz.copy(isGenerating = true, errorMessage = null, isCompleted = false),
                    tutorExpression = TutorExpression.THINKING
                )
            }
            try {
                val allChunks = localDao.getChunksForSubject(subjectId)
                val topicChunks = st.activeTopic?.let { selectChunksForTopic(allChunks, it, null) } ?: allChunks.take(16)
                val effectivePlan = if (st.preparationPlan.mainIdeas.isNotEmpty()) {
                    st.preparationPlan
                } else {
                    LessonPreparationPlan(
                        topicId = st.activeTopicId.ifBlank { subjectId },
                        lessonTitle = st.activeTopic?.topicTitle ?: subject.title
                    )
                }
                val quizCfg = st.inBoardQuiz
                val resolvedDifficulty = ExamDifficulty.entries.firstOrNull {
                    it.name.equals(quizCfg.selectedDifficulty, ignoreCase = true)
                } ?: ExamDifficulty.MEDIUM
                val questions = aiService.autonomousTutorClient.generateInBoardMultiQuiz(
                    subjectTitle = subject.title,
                    plan = effectivePlan,
                    ideaIndices = quizCfg.selectedIdeaIndices.toList(),
                    questionCount = quizCfg.selectedQuestionCount,
                    difficulty = resolvedDifficulty,
                    chunks = topicChunks,
                    language = lang,
                    selectedModel = preferences.value.selectedModel
                )
                if (questions.isEmpty()) {
                    throw IllegalStateException(
                        if (lang == AppLanguage.AR) "لم يتم توليد أسئلة اختبار صالحة."
                        else "No valid quiz questions were generated."
                    )
                }
                _autonomousTutorState.update { cur ->
                    cur.copy(
                        inBoardQuiz = cur.inBoardQuiz.copy(
                            questions = questions,
                            currentIndex = 0,
                            isCompleted = false,
                            isGenerating = false,
                            errorMessage = null
                        ),
                        tutorExpression = TutorExpression.QUESTIONING
                    )
                }
                persistAutonomousSession(subjectId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _autonomousTutorState.update { cur ->
                    cur.copy(
                        inBoardQuiz = cur.inBoardQuiz.copy(
                            isGenerating = false,
                            errorMessage = formatDetailedError(
                                e,
                                fallbackAr = "تعذّر إنشاء الاختبار التفاعلي حالياً.",
                                fallbackEn = "Could not generate the interactive quiz."
                            )
                        )
                    )
                }
            }
        }
    }

    fun selectInBoardQuizQuestion(index: Int) {
        _autonomousTutorState.update { st ->
            val maxIdx = (st.inBoardQuiz.questions.size - 1).coerceAtLeast(0)
            st.copy(inBoardQuiz = st.inBoardQuiz.copy(currentIndex = index.coerceIn(0, maxIdx)))
        }
    }

    fun revealInBoardQuizHint(questionId: String) {
        val subjectId = _workspace.value.activeSubjectId ?: return
        _autonomousTutorState.update { st ->
            st.copy(
                inBoardQuiz = st.inBoardQuiz.copy(
                    questions = st.inBoardQuiz.questions.map { q ->
                        if (q.id == questionId) q.copy(hintRevealed = true) else q
                    }
                )
            )
        }
        viewModelScope.launch { persistAutonomousSession(subjectId) }
    }

    fun submitInBoardQuizAnswer(questionId: String, studentAnswer: String) {
        val subjectId = _workspace.value.activeSubjectId ?: return
        val cleaned = studentAnswer.trim()
        if (cleaned.isEmpty()) return
        val st = _autonomousTutorState.value
        val question = st.inBoardQuiz.questions.firstOrNull { it.id == questionId } ?: return
        val lang = preferences.value.language
        val isAr = lang == AppLanguage.AR

        val localGrade = LessonPreparationEngine.evaluateObjectiveAnswerLocally(question, cleaned)
        if (localGrade != null) {
            val feedback = if (localGrade) {
                if (isAr) "إجابة ممتازة وصحيحة! ${question.explanation}"
                else "Great job, that is correct! ${question.explanation}"
            } else {
                if (isAr) "الإجابة الصحيحة هي: ${question.correctAnswer}. ${question.explanation}"
                else "Correct answer: ${question.correctAnswer}. ${question.explanation}"
            }
            applyQuizQuestionEvaluation(subjectId, questionId, cleaned, localGrade, feedback)
            return
        }

        viewModelScope.launch {
            _autonomousTutorState.update { cur ->
                cur.copy(evaluatingQuestionIds = cur.evaluatingQuestionIds + questionId)
            }
            try {
                val chunks = localDao.getChunksForSubject(subjectId).take(10)
                val (isCorrect, feedback) = aiService.autonomousTutorClient.evaluateInBoardQuestionAnswer(
                    question = question,
                    studentAnswer = cleaned,
                    chunks = chunks,
                    language = lang,
                    selectedModel = preferences.value.selectedModel
                )
                applyQuizQuestionEvaluation(subjectId, questionId, cleaned, isCorrect, feedback)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                applyQuizQuestionEvaluation(subjectId, questionId, cleaned, false, question.explanation)
            } finally {
                _autonomousTutorState.update { cur ->
                    cur.copy(evaluatingQuestionIds = cur.evaluatingQuestionIds - questionId)
                }
            }
        }
    }

    private fun applyQuizQuestionEvaluation(
        subjectId: String,
        questionId: String,
        studentAnswer: String,
        isCorrect: Boolean,
        feedback: String
    ) {
        _autonomousTutorState.update { st ->
            st.copy(
                inBoardQuiz = st.inBoardQuiz.copy(
                    questions = st.inBoardQuiz.questions.map { q ->
                        if (q.id == questionId) {
                            q.copy(
                                studentAnswer = studentAnswer,
                                isSubmitted = true,
                                isCorrect = isCorrect,
                                aiFeedback = feedback
                            )
                        } else q
                    }
                ),
                tutorExpression = if (isCorrect) TutorExpression.ENCOURAGING else TutorExpression.ANSWERING
            )
        }
        viewModelScope.launch { persistAutonomousSession(subjectId) }
    }

    fun finishInBoardMultiQuiz() {
        val subjectId = _workspace.value.activeSubjectId ?: return
        _autonomousTutorState.update { st ->
            val weakTitles = st.inBoardQuiz.questions
                .filter { it.isSubmitted && it.isCorrect == false }
                .mapNotNull { q ->
                    q.conceptTitle.ifBlank {
                        st.preparationPlan.mainIdeas.firstOrNull { it.ideaIndex == q.conceptIndex }?.title.orEmpty()
                    }.takeIf { it.isNotBlank() }
                }
                .distinct()
            st.copy(
                inBoardQuiz = st.inBoardQuiz.copy(
                    isCompleted = true,
                    weakConceptsToReview = weakTitles
                )
            )
        }
        viewModelScope.launch { persistAutonomousSession(subjectId) }
    }

    fun resetInBoardMultiQuiz() {
        val subjectId = _workspace.value.activeSubjectId ?: return
        _autonomousTutorState.update { st ->
            st.copy(
                inBoardQuiz = st.inBoardQuiz.copy(
                    questions = emptyList(),
                    currentIndex = 0,
                    pendingSelections = emptyMap(),
                    isCompleted = false,
                    errorMessage = null
                )
            )
        }
        viewModelScope.launch { persistAutonomousSession(subjectId) }
    }

    fun selectPendingInBoardQuizOption(questionId: String, optionText: String) {
        _autonomousTutorState.update { st ->
            st.copy(
                inBoardQuiz = st.inBoardQuiz.copy(
                    pendingSelections = st.inBoardQuiz.pendingSelections + (questionId to optionText)
                )
            )
        }
    }

    fun retestWeakInBoardQuizIdeas() {
        val st = _autonomousTutorState.value
        val weakIndices = st.inBoardQuiz.questions
            .filter { it.isSubmitted && it.isCorrect == false }
            .map { it.conceptIndex }
            .toSet()
            .ifEmpty { st.inBoardQuiz.selectedIdeaIndices }
        _autonomousTutorState.update { cur ->
            cur.copy(
                inBoardQuiz = cur.inBoardQuiz.copy(
                    selectedIdeaIndices = weakIndices,
                    pendingSelections = emptyMap(),
                    isCompleted = false,
                    errorMessage = null
                )
            )
        }
        generateInBoardMultiQuiz()
    }

    private fun selectChunksForTopic(
        allChunks: List<com.example.data.local.PdfChunkEntity>,
        topic: CourseTopicEntity,
        studentInput: String?
    ): List<com.example.data.local.PdfChunkEntity> {
        val pageFiltered = allChunks.filter { c ->
            val fileMatch = topic.sourceFileName.isBlank() ||
                c.fileName.equals(topic.sourceFileName, ignoreCase = true) ||
                c.fileName.contains(topic.sourceFileName.removeSuffix(".pdf"), ignoreCase = true)
            fileMatch && c.pageNumber in topic.startPage..topic.endPage
        }
        val query = listOfNotNull(topic.topicTitle, studentInput).joinToString(" ")
        val semantic = RagRetriever.retrieveRelevantChunks(allChunks, query, scopeFileId = null, topK = 5)
        return (pageFiltered + semantic).distinctBy { "${it.pdfFileId}_${it.pageNumber}_${it.chunkIndex}" }.take(8)
    }

    private fun computeAutonomousCoveragePercent(topics: List<CourseTopicEntity>): Int {
        if (topics.isEmpty()) return 0
        val total = topics.size * 100
        val earned = topics.sumOf { t ->
            when (TopicCoverageStatus.fromKey(t.coverageStatus)) {
                TopicCoverageStatus.MASTERED -> 100
                TopicCoverageStatus.IN_PROGRESS -> ((t.objectivesCoveredCount.toFloat() / t.objectivesTotalCount.coerceAtLeast(1)) * 85f).toInt().coerceIn(15, 85)
                else -> 0
            }
        }
        return ((earned * 100) / total).coerceIn(0, 100)
    }

    private fun encodeStringList(items: List<String>): String {
        val arr = JSONArray()
        items.forEach { arr.put(it) }
        return arr.toString()
    }

    private fun parseJsonStringList(raw: String): List<String> = runCatching {
        val arr = JSONArray(raw)
        (0 until arr.length()).mapNotNull { arr.optString(it).trim().takeIf { s -> s.isNotEmpty() } }
    }.getOrDefault(emptyList())

    private fun unwrapOrRethrow(error: Throwable): Throwable {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        return firestoreError ?: error
    }

    // --- FULL DOCUMENT INTELLIGENCE & DEEP TOPIC TEACHING PIPELINE ---

    private suspend fun refreshDocumentIntelligenceStructure(
        subjectId: String,
        forceRebuild: Boolean = false,
        targetFileId: String? = null
    ) {
        val engine = docIntelligenceEngine ?: return
        val files = localDao.getPdfFiles(subjectId).let { list ->
            if (targetFileId.isNullOrBlank()) list else list.filter { it.id == targetFileId }
        }
        if (files.isEmpty()) return
        files.forEach { pdf ->
            runCatching {
                val healedPages = ingestionEngine.ensureAllPdfPageRowsExist(pdf)
                val existingCoverage = docIntelligenceDao?.getCoverageForDocument(pdf.id)
                val needsRefresh = forceRebuild ||
                    existingCoverage == null ||
                    existingCoverage.failedPages > 0 ||
                    existingCoverage.totalPages != pdf.pageCount
                engine.ensureExtractedStructure(
                    pdfFile = pdf,
                    pages = healedPages,
                    forceRebuild = needsRefresh
                )
            }
        }
    }

    /**
     * Builds or resumes the complete persistent hierarchical Knowledge Map for the active PDF
     * (or all PDFs in the active subject) in resumable, checkpointed batches.
     *
     * For scanned/image-heavy PDFs with OCR-pending pages, automatically self-heals any missing
     * page rows and runs fast 3x-parallel rolling Vision OCR waves (9 pages per wave -> re-extract
     * blocks -> incrementally index new Knowledge Map batches -> checkpoint) until 100% of pages
     * are read and indexed.
     */
    fun buildOrResumeDocumentKnowledgeMap(
        pdfFileId: String? = null,
        forceRebuild: Boolean = false
    ) {
        val subjectId = _workspace.value.activeSubjectId ?: return
        val engine = docIntelligenceEngine ?: return
        val lang = preferences.value.language
        if (!networkMonitor.isCurrentlyOnline()) {
            _docIntelControl.update {
                it.copy(
                    indexingError = if (lang == AppLanguage.AR)
                        "بناء خريطة المعرفة الكاملة يتطلب اتصالاً بالإنترنت."
                    else "Building the complete Document Knowledge Map requires an active internet connection."
                )
            }
            return
        }
        val bgCtx = appContext
        if (bgCtx != null) {
            viewModelScope.launch(Dispatchers.IO) {
                val allFiles = localDao.getPdfFiles(subjectId)
                val targetFileId = pdfFileId ?: _workspace.value.scopeFileId ?: _workspace.value.selectedPdfFileId
                val targetFile = allFiles.firstOrNull { it.id == targetFileId } ?: allFiles.firstOrNull()
                if (targetFile == null) {
                    _docIntelControl.update {
                        it.copy(
                            indexingError = if (lang == AppLanguage.AR)
                                "يرجى رفع ملف PDF واحد على الأقل لبناء خريطة المعرفة."
                            else "Please upload at least one PDF file to build its Knowledge Map."
                        )
                    }
                    return@launch
                }
                _docIntelControl.update { it.copy(indexingError = null) }
                val payload = org.json.JSONObject().apply {
                    put("languageCode", lang.code)
                    put("modelId", preferences.value.selectedModel.modelId)
                    put("forceRebuild", forceRebuild)
                }
                com.example.domain.background.BackgroundTaskCoordinator.enqueueOrAttachTask(
                    context = bgCtx,
                    request = com.example.domain.background.BackgroundTaskRequest(
                        ownerUserId = backgroundOwnerUserId,
                        taskType = com.example.data.local.BackgroundTaskType.KNOWLEDGE_MAP_INDEX,
                        subjectId = subjectId,
                        documentId = targetFile.id,
                        documentName = targetFile.displayName,
                        scopeKey = if (forceRebuild) "rebuild" else "resume",
                        titleAr = "بناء خريطة المعرفة: ${targetFile.displayName}",
                        titleEn = "Knowledge Map: ${targetFile.displayName}",
                        initialStageAr = "جارٍ بدء الفهرسة والقراءة البصرية في الخلفية...",
                        initialStageEn = "Starting indexing & Vision OCR in background...",
                        payloadJson = payload.toString(),
                        totalItems = targetFile.pageCount.coerceAtLeast(1),
                        requiresNetwork = true
                    ),
                    language = lang
                )
            }
            return
        }
        if (knowledgeMapIndexingJob?.isActive == true) return

        // Synchronous immediate UI response on tap (never snap back silently!)
        _docIntelControl.update {
            it.copy(
                isIndexing = true,
                indexingError = null,
                indexingProgress = com.example.domain.intelligence.KnowledgeMapBuildProgress(
                    documentId = pdfFileId.orEmpty(),
                    documentName = "",
                    currentBatch = 0,
                    totalBatches = 0,
                    phaseLabel = if (lang == AppLanguage.AR)
                        "جارٍ فحص صفحات المستند واستخراج البنية..."
                    else "Inspecting document pages & structure...",
                    fraction = 0.05f
                )
            )
        }

        knowledgeMapIndexingJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val allFiles = localDao.getPdfFiles(subjectId)
                val targetFiles = when {
                    !pdfFileId.isNullOrBlank() -> allFiles.filter { it.id == pdfFileId }
                    !_workspace.value.scopeFileId.isNullOrBlank() -> allFiles.filter { it.id == _workspace.value.scopeFileId }
                    !_workspace.value.selectedPdfFileId.isNullOrBlank() -> allFiles.filter { it.id == _workspace.value.selectedPdfFileId }
                    else -> allFiles
                }
                if (targetFiles.isEmpty()) {
                    _docIntelControl.update {
                        it.copy(
                            isIndexing = false,
                            indexingProgress = null,
                            indexingError = if (lang == AppLanguage.AR)
                                "يرجى رفع ملف PDF واحد على الأقل لبناء خريطة المعرفة."
                            else "Please upload at least one PDF file to build its Knowledge Map."
                        )
                    }
                    return@launch
                }

                val selectedModel = preferences.value.selectedModel
                val subject = currentSubjectsList().firstOrNull { it.id == subjectId }
                var terminalNotice: String? = null

                for (pdf in targetFiles) {
                    val executed = com.example.domain.intelligence.DocumentProcessingCoordinator.tryWithDocumentLock(pdf.id) {
                        // Self-heal any missing pdf_pages rows so 100% of 1..pageCount are visible to OCR & structure extraction
                        var docPages = ingestionEngine.ensureAllPdfPageRowsExist(pdf)

                        // PHASE 1 — COMPLETE ALL PENDING VISION OCR WAVES FIRST (0 Knowledge Map rebuilds or cross-link calls between waves!)
                        val maxOcrWaves = ((pdf.pageCount.coerceAtLeast(1) + 8) / 9).coerceIn(1, 60) + 2
                        for (waveIdx in 0 until maxOcrWaves) {
                            currentCoroutineContext().ensureActive()
                            val pendingOcrPages = docPages.count { p ->
                                com.example.domain.intelligence.DocumentStructureExtractor.pageNeedsVisionOcr(p)
                            }
                            if (pendingOcrPages <= 0) break

                            val ocrWave = ingestionEngine.runVisionOcrForDocumentPendingPages(
                                pdfFile = pdf,
                                language = lang,
                                selectedModel = selectedModel,
                                maxPages = 9,
                                maxConcurrency = 3,
                                holdLock = false,
                                onPageProgress = { inWave, waveTotal, pageNum, totalPending ->
                                    val doneBefore = (pdf.pageCount - totalPending).coerceAtLeast(0)
                                    val approxFrac = (((doneBefore + inWave).toFloat() / pdf.pageCount.coerceAtLeast(1)) * 0.45f)
                                        .coerceIn(0.06f, 0.48f)
                                    _docIntelControl.update {
                                        it.copy(
                                            indexingProgress = com.example.domain.intelligence.KnowledgeMapBuildProgress(
                                                documentId = pdf.id,
                                                documentName = pdf.displayName,
                                                currentBatch = doneBefore + inWave,
                                                totalBatches = pdf.pageCount.coerceAtLeast(waveTotal),
                                                phaseLabel = if (lang == AppLanguage.AR)
                                                    "قراءة بصرية (OCR) لصفحة $pageNum من ${pdf.pageCount} (متبقي ${(totalPending - inWave).coerceAtLeast(0)} صفحة)..."
                                                else
                                                    "Vision OCR page $pageNum of ${pdf.pageCount} (${(totalPending - inWave).coerceAtLeast(0)} pages left)...",
                                                fraction = approxFrac
                                            )
                                        )
                                    }
                                }
                            )

                            docPages = localDao.getPagesForSubject(subjectId)
                                .filter { it.pdfFileId == pdf.id }
                                .sortedBy { it.pageNumber }
                            refreshExtractionReport(subjectId)

                            if (ocrWave.processedPages == 0) {
                                val err = ocrWave.lastError
                                if (err != null) throw err
                                break
                            }
                            if (ocrWave.remainingPendingPages <= 0) break
                        }

                        // PHASE 2 — EXTRACT DOCUMENT STRUCTURE ONCE (preserving checkpoints on unchanged pages unless forceRebuild)
                        currentCoroutineContext().ensureActive()
                        engine.ensureExtractedStructure(
                            pdfFile = pdf,
                            pages = docPages,
                            forceRebuild = forceRebuild
                        )

                        // PHASE 3 — BUILD / RESUME KNOWLEDGE MAP & SINGLE FINAL CROSS-LINK SYNTHESIS ONCE
                        currentCoroutineContext().ensureActive()
                        val result = engine.buildOrResumeKnowledgeMap(
                            pdfFile = pdf,
                            pages = docPages,
                            language = lang,
                            userSelectedModel = selectedModel,
                            forceRebuild = forceRebuild,
                            runCrossLinkSynthesis = true,
                            onProgress = { progress ->
                                _docIntelControl.update {
                                    it.copy(
                                        indexingProgress = progress.copy(
                                            fraction = (0.48f + progress.fraction * 0.52f).coerceIn(0.05f, 1f)
                                        )
                                    )
                                }
                            }
                        )
                        if (result.map.lastError.isNotBlank()) {
                            terminalNotice = result.map.lastError
                        }

                        // PHASE 4 — SYNC TO FIRESTORE ONCE AFTER COMPLETION (deduplicated by hash, skipped for virtual unfiled bucket)
                        if (!isUnfiledSubject(subjectId)) {
                            runCatching {
                                cloudRepo.syncKnowledgeMapAndTopics(
                                    map = result.map,
                                    topics = result.topics,
                                    coverage = result.coverage
                                )
                            }
                            if (subject != null && result.map.status == "COMPLETED") {
                                val detail = if (lang == AppLanguage.AR)
                                    "تم بناء خريطة المعرفة الكاملة لملف ${pdf.displayName} (${result.topics.size} موضوع ومفهوم)"
                                else
                                    "Built complete Knowledge Map for ${pdf.displayName} (${result.topics.size} topics & concepts)"
                                runCatching { cloudRepo.recordActivity(subjectId, subject.title, "ANALYZE", detail) }
                            }
                        }
                    }
                    if (executed == null) {
                        terminalNotice = if (lang == AppLanguage.AR) {
                            "جاري معالجة الملف حالياً بالفعل."
                        } else {
                            "This document is already being processed."
                        }
                    }
                }
                _docIntelControl.update {
                    it.copy(isIndexing = false, indexingProgress = null, indexingError = terminalNotice)
                }
            } catch (e: CancellationException) {
                _docIntelControl.update {
                    it.copy(
                        isIndexing = false,
                        indexingProgress = null,
                        indexingError = if (lang == AppLanguage.AR)
                            "تم إيقاف الفهرسة مؤقتاً — تم حفظ آخر دفعة والصفحات المقروءة ويمكنك الاستئناف في أي وقت."
                        else "Indexing paused — progress was saved and you can resume anytime."
                    )
                }
                throw e
            } catch (e: Exception) {
                Log.e(VM_TAG, "Document Knowledge Map indexing failed", e)
                _docIntelControl.update {
                    it.copy(
                        isIndexing = false,
                        indexingProgress = null,
                        indexingError = formatDetailedError(
                            e,
                            fallbackAr = "تعذّر إكمال بناء خريطة المعرفة. تم حفظ الدفعات المكتملة ويمكنك الاستئناف.",
                            fallbackEn = "Knowledge Map indexing paused on error. Completed batches are saved — tap Resume."
                        )
                    )
                }
            }
        }
    }

    fun cancelDocumentKnowledgeMapIndexing() {
        knowledgeMapIndexingJob?.cancel()
        knowledgeMapIndexingJob = null
        val ctx = appContext ?: return
        val activeIndexTasks = backgroundTasks.value.filter {
            it.isActive && (
                it.taskType == com.example.data.local.BackgroundTaskType.KNOWLEDGE_MAP_INDEX ||
                    it.taskType == com.example.data.local.BackgroundTaskType.INCREMENTAL_KB_PAGES
                )
        }
        if (activeIndexTasks.isNotEmpty()) {
            viewModelScope.launch(Dispatchers.IO) {
                activeIndexTasks.forEach { task ->
                    com.example.domain.background.BackgroundTaskCoordinator.cancelTask(ctx, task.taskId)
                }
            }
        }
    }

    fun cancelDeepTopicTeaching() {
        deepTopicTeachingJob?.cancel()
        deepTopicTeachingJob = null
        val ctx = appContext
        if (ctx != null) {
            val activeTeachTasks = backgroundTasks.value.filter {
                it.isActive && (
                    it.taskType == com.example.data.local.BackgroundTaskType.DEEP_TOPIC_TEACHING ||
                        it.taskType == com.example.data.local.BackgroundTaskType.DEEP_TEACH_ALL_FILE_TOPICS ||
                        it.taskType == com.example.data.local.BackgroundTaskType.DOCUMENT_SUMMARY_GENERATION ||
                        it.taskType == com.example.data.local.BackgroundTaskType.COMPLETE_PAGE_EXPLANATION
                    )
            }
            if (activeTeachTasks.isNotEmpty()) {
                viewModelScope.launch(Dispatchers.IO) {
                    activeTeachTasks.forEach { task ->
                        com.example.domain.background.BackgroundTaskCoordinator.cancelTask(ctx, task.taskId)
                    }
                }
            }
        }
        _docIntelControl.update {
            it.copy(isTeachingTopic = false, teachingProgress = null, teachingError = null)
        }
    }

    private suspend fun renderSinglePageSnapshot(
        doc: PdfFileEntity,
        pageNumber: Int
    ): PdfPageSnapshot? = withContext(Dispatchers.IO) {
        val file = File(doc.localPath)
        if (!file.exists() || doc.pageCount <= 0) return@withContext null
        val fmt = DocumentFormat.fromStored(doc.docFormat)
        val bmp: Bitmap? = when (fmt) {
            DocumentFormat.IMAGE -> MultiFormatDocumentExtractor.decodeSampledImageBitmap(file, maxDimensionPx = 1152)
            DocumentFormat.PDF -> pageRenderer.renderPageBitmap(
                file = file,
                pageIndexZeroBased = (pageNumber - 1).coerceIn(0, (doc.pageCount - 1).coerceAtLeast(0)),
                targetWidthPx = 1152,
                useCache = false
            )
            else -> null
        }
        if (bmp == null) return@withContext null
        try {
            val bytes = ByteArrayOutputStream().use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 78, out)
                out.toByteArray()
            }
            if (bytes.isNotEmpty()) PdfPageSnapshot(doc.displayName, pageNumber, bytes) else null
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
        }
    }

    /**
     * WORKFLOW B: Topic-Based Deep Teaching.
     * Assembles ALL relevant blocks across the entire document (non-consecutive pages, nested subtopics,
     * equations, tables, figures, and cross-chapter references), generates a multi-section professor-grade
     * explanation with A/B/C provenance tags, verifies coverage honestly, caches locally, and syncs to Firestore.
     */
    fun teachTopicInExtremeDetail(
        topicQuery: String,
        topicId: String? = null,
        pdfFileId: String? = null,
        forceRegenerate: Boolean = false,
        regenerationReason: String = ""
    ) {
        val subjectId = _workspace.value.activeSubjectId ?: return
        val engine = deepTopicTeachingEngine ?: return
        val cleanQuery = topicQuery.trim()
        if (cleanQuery.isBlank() && topicId.isNullOrBlank()) return
        val lang = preferences.value.language

        val bgCtx = appContext
        if (bgCtx != null) {
            viewModelScope.launch(Dispatchers.IO) {
                val allFiles = localDao.getPdfFiles(subjectId)
                val targetFile = allFiles.firstOrNull { it.id == (pdfFileId ?: _workspace.value.scopeFileId ?: _workspace.value.selectedPdfFileId) }
                    ?: allFiles.firstOrNull()
                    ?: return@launch
                _docIntelControl.update { it.copy(teachingError = null, selectedVersionNumber = null) }
                val payload = org.json.JSONObject().apply {
                    put("languageCode", lang.code)
                    put("modelId", preferences.value.selectedModel.modelId)
                    put("topicQuery", cleanQuery)
                    put("topicId", topicId.orEmpty())
                    put("includeExternalKnowledge", _docIntelControl.value.includeExternalKnowledge)
                    put("forceRegenerate", forceRegenerate)
                    put("regenerationReason", regenerationReason.trim())
                }
                com.example.domain.background.BackgroundTaskCoordinator.enqueueOrAttachTask(
                    context = bgCtx,
                    request = com.example.domain.background.BackgroundTaskRequest(
                        ownerUserId = backgroundOwnerUserId,
                        taskType = com.example.data.local.BackgroundTaskType.DEEP_TOPIC_TEACHING,
                        subjectId = subjectId,
                        documentId = targetFile.id,
                        documentName = targetFile.displayName,
                        scopeKey = topicId?.ifBlank { cleanQuery.lowercase() } ?: cleanQuery.lowercase(),
                        titleAr = if (forceRegenerate) "إعادة شرح: ${cleanQuery.ifBlank { "موضوع محدد" }}" else "شرح عميق: ${cleanQuery.ifBlank { "موضوع محدد" }}",
                        titleEn = if (forceRegenerate) "Re-explain: ${cleanQuery.ifBlank { "Selected Topic" }}" else "Deep Teaching: ${cleanQuery.ifBlank { "Selected Topic" }}",
                        initialStageAr = "جارٍ تجميع مقاطع الموضوع وتوليد الشرح في الخلفية...",
                        initialStageEn = "Assembling topic sections in background...",
                        payloadJson = payload.toString(),
                        totalItems = 1,
                        requiresNetwork = true
                    ),
                    language = lang
                )
            }
            return
        }

        deepTopicTeachingJob?.cancel()
        _docIntelControl.update {
            it.copy(
                isTeachingTopic = true,
                teachingError = null,
                selectedVersionNumber = null,
                teachingProgress = com.example.domain.intelligence.DeepTeachingProgress(
                    topicTitle = cleanQuery,
                    currentSection = 0,
                    totalSections = 1,
                    statusLabel = if (lang == AppLanguage.AR)
                        "جارٍ تجميع كل مقاطع الموضوع من كامل المستند..."
                    else "Assembling all topic sections across the document..."
                )
            )
        }
        deepTopicTeachingJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val allFiles = localDao.getPdfFiles(subjectId)
                val targetFile = allFiles.firstOrNull { it.id == (pdfFileId ?: _workspace.value.scopeFileId ?: _workspace.value.selectedPdfFileId) }
                    ?: allFiles.firstOrNull()
                    ?: throw IllegalStateException(
                        if (lang == AppLanguage.AR) "لا يوجد ملف PDF محدد." else "No PDF file selected."
                    )
                val allPages = localDao.getPagesForSubject(subjectId)
                val filePages = allPages.filter { it.pdfFileId == targetFile.id }

                // Ensure blocks exist before assembling
                refreshDocumentIntelligenceStructure(subjectId, forceRebuild = false, targetFileId = targetFile.id)

                val explanation = engine.teachTopicInExtremeDetail(
                    pdfFile = targetFile,
                    pages = filePages,
                    topicQuery = cleanQuery,
                    topicId = topicId,
                    language = lang,
                    userSelectedModel = preferences.value.selectedModel,
                    includeExternalKnowledge = _docIntelControl.value.includeExternalKnowledge,
                    forceRegenerate = forceRegenerate,
                    regenerationReason = regenerationReason,
                    onProgress = { progress ->
                        _docIntelControl.update { it.copy(teachingProgress = progress) }
                    }
                )

                _docIntelControl.update {
                    it.copy(
                        isTeachingTopic = false,
                        teachingProgress = null,
                        teachingError = null,
                        activeExplanationId = explanation.explanationId,
                        activeExplanationOverride = explanation,
                        selectedVersionNumber = null
                    )
                }
                ensureDuplicateAnalysisForExplanation(explanation)
                onLocalDataMutated()
                runCatching { cloudRepo.syncTopicExplanation(explanation) }
            } catch (e: CancellationException) {
                _docIntelControl.update { it.copy(isTeachingTopic = false, teachingProgress = null) }
                throw e
            } catch (e: Exception) {
                Log.e(VM_TAG, "Deep Topic Teaching failed", e)
                _docIntelControl.update {
                    it.copy(
                        isTeachingTopic = false,
                        teachingProgress = null,
                        teachingError = formatDetailedError(
                            e,
                            fallbackAr = "تعذّر توليد الشرح الأكاديمي العميق للموضوع.",
                            fallbackEn = "Could not generate the deep academic topic explanation."
                        )
                    )
                }
            }
        }
    }

    /**
     * Batch Deep Teaching: sequentially explains EVERY extracted topic of the target file in
     * extreme detail, skipping already-explained topics unless [forceRegenerate] is true so
     * students can press one button instead of clicking each topic manually.
     */
    fun teachAllTopicsInFileDeeply(
        pdfFileId: String? = null,
        forceRegenerate: Boolean = false
    ) {
        val subjectId = _workspace.value.activeSubjectId ?: return
        val engine = deepTopicTeachingEngine ?: return
        val lang = preferences.value.language

        val bgCtx = appContext
        if (bgCtx != null) {
            viewModelScope.launch(Dispatchers.IO) {
                val allFiles = localDao.getPdfFiles(subjectId)
                val targetFile = allFiles.firstOrNull { it.id == (pdfFileId ?: _workspace.value.scopeFileId ?: _workspace.value.selectedPdfFileId) }
                    ?: allFiles.firstOrNull()
                    ?: return@launch

                val activeMap = docIntelligenceDao?.getKnowledgeMapForDocument(targetFile.id)
                val allTopics = if (activeMap != null) {
                    docIntelligenceDao.getTopicsForMap(activeMap.mapId)
                } else {
                    docIntelligenceDao?.getTopicsForDocument(targetFile.id).orEmpty()
                }
                if (allTopics.isEmpty()) {
                    _docIntelControl.update {
                        it.copy(
                            teachingError = if (lang == AppLanguage.AR) {
                                "لا توجد مواضيع مستخرجة لهذا الملف بعد. اضغط «بناء خريطة المعرفة» أولاً."
                            } else {
                                "No extracted topics found yet. Build the Knowledge Map first."
                            }
                        )
                    }
                    return@launch
                }

                val rootTopics = allTopics.filter { it.level == 0 || it.parentTopicId.isBlank() }
                val targetTopics = (if (rootTopics.isNotEmpty()) rootTopics else allTopics)
                    .sortedBy { it.orderIndex }
                val existing = docIntelligenceDao?.getTopicExplanationsForDocument(targetFile.id)
                    .orEmpty()
                    .filter { it.workflowType == "TOPIC" && it.fullMarkdown.isNotBlank() && it.modelUsed.isNotBlank() }
                val pendingCount = if (forceRegenerate) {
                    targetTopics.size
                } else {
                    targetTopics.count { topic ->
                        val cleanTitle = topic.title.trim()
                        existing.none { exp ->
                            exp.topicId == topic.topicId ||
                                (cleanTitle.isNotBlank() && exp.title.trim().equals(cleanTitle, ignoreCase = true))
                        }
                    }
                }
                val effectiveTotal = pendingCount.coerceAtLeast(1)

                _docIntelControl.update { it.copy(teachingError = null, selectedVersionNumber = null) }
                val payload = org.json.JSONObject().apply {
                    put("languageCode", lang.code)
                    put("modelId", preferences.value.selectedModel.modelId)
                    put("includeExternalKnowledge", _docIntelControl.value.includeExternalKnowledge)
                    put("forceRegenerate", forceRegenerate)
                }
                com.example.domain.background.BackgroundTaskCoordinator.enqueueOrAttachTask(
                    context = bgCtx,
                    request = com.example.domain.background.BackgroundTaskRequest(
                        ownerUserId = backgroundOwnerUserId,
                        taskType = com.example.data.local.BackgroundTaskType.DEEP_TEACH_ALL_FILE_TOPICS,
                        subjectId = subjectId,
                        documentId = targetFile.id,
                        documentName = targetFile.displayName,
                        scopeKey = "all_topics_${targetFile.id}",
                        titleAr = if (forceRegenerate) {
                            "إعادة شرح كل مواضيع: ${targetFile.displayName}"
                        } else {
                            "شرح كل مواضيع الملف بعمق ($effectiveTotal)"
                        },
                        titleEn = if (forceRegenerate) {
                            "Re-explain all topics: ${targetFile.displayName}"
                        } else {
                            "Deep Explain All Topics ($effectiveTotal)"
                        },
                        initialStageAr = "جارٍ التحضير لشرح $effectiveTotal موضوعاً على حدة بعمق...",
                        initialStageEn = "Preparing to deeply explain $effectiveTotal topic(s) individually...",
                        payloadJson = payload.toString(),
                        totalItems = effectiveTotal,
                        requiresNetwork = true
                    ),
                    language = lang
                )
            }
            return
        }

        // Fallback path when appContext == null (unit tests)
        deepTopicTeachingJob?.cancel()
        deepTopicTeachingJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val allFiles = localDao.getPdfFiles(subjectId)
                val targetFile = allFiles.firstOrNull { it.id == (pdfFileId ?: _workspace.value.scopeFileId ?: _workspace.value.selectedPdfFileId) }
                    ?: allFiles.firstOrNull()
                    ?: return@launch
                val filePages = localDao.getPagesForSubject(subjectId).filter { it.pdfFileId == targetFile.id }
                val activeMap = docIntelligenceDao?.getKnowledgeMapForDocument(targetFile.id)
                val allTopics = if (activeMap != null) {
                    docIntelligenceDao.getTopicsForMap(activeMap.mapId)
                } else {
                    docIntelligenceDao?.getTopicsForDocument(targetFile.id).orEmpty()
                }
                val rootTopics = allTopics.filter { it.level == 0 || it.parentTopicId.isBlank() }
                val targetTopics = (if (rootTopics.isNotEmpty()) rootTopics else allTopics).sortedBy { it.orderIndex }
                if (targetTopics.isEmpty()) return@launch

                val existing = docIntelligenceDao?.getTopicExplanationsForDocument(targetFile.id)
                    .orEmpty()
                    .filter { it.workflowType == "TOPIC" && it.fullMarkdown.isNotBlank() && it.modelUsed.isNotBlank() }
                val pendingTopics = if (forceRegenerate) {
                    targetTopics
                } else {
                    targetTopics.filterNot { topic ->
                        existing.any { exp ->
                            exp.topicId == topic.topicId ||
                                exp.title.trim().equals(topic.title.trim(), ignoreCase = true)
                        }
                    }
                }
                if (pendingTopics.isEmpty()) return@launch

                _docIntelControl.update {
                    it.copy(isTeachingTopic = true, teachingError = null, selectedVersionNumber = null)
                }

                var lastExplanation: com.example.data.local.TopicExplanationEntity? = null
                pendingTopics.forEachIndexed { idx, topic ->
                    _docIntelControl.update {
                        it.copy(
                            teachingProgress = com.example.domain.intelligence.DeepTeachingProgress(
                                topicTitle = topic.title,
                                currentSection = idx + 1,
                                totalSections = pendingTopics.size,
                                statusLabel = if (lang == AppLanguage.AR) {
                                    "موضوع ${idx + 1}/${pendingTopics.size}: ${topic.title}"
                                } else {
                                    "Topic ${idx + 1}/${pendingTopics.size}: ${topic.title}"
                                }
                            )
                        )
                    }
                    val explanation = engine.teachTopicInExtremeDetail(
                        pdfFile = targetFile,
                        pages = filePages,
                        topicQuery = topic.title,
                        topicId = topic.topicId,
                        language = lang,
                        userSelectedModel = preferences.value.selectedModel,
                        includeExternalKnowledge = _docIntelControl.value.includeExternalKnowledge,
                        forceRegenerate = forceRegenerate
                    )
                    runCatching { cloudRepo.syncTopicExplanation(explanation) }
                    lastExplanation = explanation
                }

                _docIntelControl.update {
                    it.copy(
                        isTeachingTopic = false,
                        teachingProgress = null,
                        activeExplanationId = lastExplanation?.explanationId ?: it.activeExplanationId,
                        activeExplanationOverride = lastExplanation ?: it.activeExplanationOverride
                    )
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                _docIntelControl.update { it.copy(isTeachingTopic = false, teachingProgress = null) }
                throw ce
            } catch (e: Exception) {
                Log.e(VM_TAG, "Batch Deep Topic Teaching failed", e)
                _docIntelControl.update {
                    it.copy(
                        isTeachingTopic = false,
                        teachingProgress = null,
                        teachingError = formatDetailedError(
                            e,
                            fallbackAr = "تعذّر إكمال الشرح العميق لجميع مواضيع الملف.",
                            fallbackEn = "Could not complete deep explanation for all file topics."
                        )
                    )
                }
            }
        }
    }

    /**
     * WORKFLOW A: Complete Page Explanation.
     * Retrieves ALL extracted blocks of [pageNumber] AND attaches a live rendered visual snapshot
     * of the page so diagrams, equations, tables, handwritten notes, and scanned slides are explained
     * accurately without reprocessing the entire PDF.
     */
    fun explainPageCompletely(
        pageNumber: Int,
        pdfFileId: String? = null,
        forceRegenerate: Boolean = false
    ) {
        val subjectId = _workspace.value.activeSubjectId ?: return
        val engine = deepTopicTeachingEngine ?: return
        val lang = preferences.value.language

        val bgCtx = appContext
        if (bgCtx != null) {
            viewModelScope.launch(Dispatchers.IO) {
                val allFiles = localDao.getPdfFiles(subjectId)
                val targetFile = allFiles.firstOrNull { it.id == (pdfFileId ?: _workspace.value.selectedPdfFileId) }
                    ?: allFiles.firstOrNull()
                    ?: return@launch
                val safePage = pageNumber.coerceIn(1, targetFile.pageCount.coerceAtLeast(1))
                _docIntelControl.update { it.copy(teachingError = null) }
                val payload = org.json.JSONObject().apply {
                    put("languageCode", lang.code)
                    put("modelId", preferences.value.selectedModel.modelId)
                    put("pageNumber", safePage)
                    put("forceRegenerate", forceRegenerate)
                }
                com.example.domain.background.BackgroundTaskCoordinator.enqueueOrAttachTask(
                    context = bgCtx,
                    request = com.example.domain.background.BackgroundTaskRequest(
                        ownerUserId = backgroundOwnerUserId,
                        taskType = com.example.data.local.BackgroundTaskType.COMPLETE_PAGE_EXPLANATION,
                        subjectId = subjectId,
                        documentId = targetFile.id,
                        documentName = targetFile.displayName,
                        scopeKey = "page_$safePage",
                        titleAr = "شرح كامل للصفحة $safePage",
                        titleEn = "Complete Explanation — Page $safePage",
                        initialStageAr = "جارٍ قراءة الصفحة $safePage ومخططاتها في الخلفية...",
                        initialStageEn = "Reading page $safePage & diagrams in background...",
                        pageRangeCsv = safePage.toString(),
                        payloadJson = payload.toString(),
                        totalItems = 1,
                        requiresNetwork = true
                    ),
                    language = lang
                )
            }
            return
        }

        deepTopicTeachingJob?.cancel()
        _docIntelControl.update {
            it.copy(
                isTeachingTopic = true,
                teachingError = null,
                teachingProgress = com.example.domain.intelligence.DeepTeachingProgress(
                    topicTitle = if (lang == AppLanguage.AR) "صفحة $pageNumber" else "Page $pageNumber",
                    currentSection = 1,
                    totalSections = 1,
                    statusLabel = if (lang == AppLanguage.AR)
                        "جارٍ قراءة الصفحة $pageNumber ومخططاتها وتوليد الشرح الكامل..."
                    else "Reading page $pageNumber & diagrams to generate complete explanation..."
                )
            )
        }
        deepTopicTeachingJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val allFiles = localDao.getPdfFiles(subjectId)
                val targetFile = allFiles.firstOrNull { it.id == (pdfFileId ?: _workspace.value.selectedPdfFileId) }
                    ?: allFiles.firstOrNull()
                    ?: throw IllegalStateException(
                        if (lang == AppLanguage.AR) "لا يوجد ملف PDF محدد." else "No PDF file selected."
                    )
                val safePage = pageNumber.coerceIn(1, targetFile.pageCount.coerceAtLeast(1))
                val filePages = localDao.getPagesForSubject(subjectId).filter { it.pdfFileId == targetFile.id }

                // Render a crisp visual snapshot of the exact page so Workflow A sees diagrams,
                // handwritten slide annotations, and scanned slides immediately!
                val snapshot = runCatching { renderSinglePageSnapshot(targetFile, safePage) }.getOrNull()

                val explanation = engine.explainCompletePage(
                    pdfFile = targetFile,
                    pages = filePages,
                    pageNumber = safePage,
                    pageSnapshot = snapshot,
                    language = lang,
                    userSelectedModel = preferences.value.selectedModel,
                    forceRegenerate = forceRegenerate
                )

                _docIntelControl.update {
                    it.copy(
                        isTeachingTopic = false,
                        teachingProgress = null,
                        teachingError = null,
                        activeExplanationId = explanation.explanationId,
                        activeExplanationOverride = explanation
                    )
                }
                ensureDuplicateAnalysisForExplanation(explanation)
                onLocalDataMutated()
                runCatching { cloudRepo.syncTopicExplanation(explanation) }
            } catch (e: CancellationException) {
                _docIntelControl.update { it.copy(isTeachingTopic = false, teachingProgress = null) }
                throw e
            } catch (e: Exception) {
                Log.e(VM_TAG, "Complete Page Explanation failed", e)
                _docIntelControl.update {
                    it.copy(
                        isTeachingTopic = false,
                        teachingProgress = null,
                        teachingError = formatDetailedError(
                            e,
                            fallbackAr = "تعذّر توليد الشرح الكامل للصفحة.",
                            fallbackEn = "Could not generate complete page explanation."
                        )
                    )
                }
            }
        }
    }

    fun openCachedTopicExplanation(explanationId: String) {
        val found = documentIntelligenceState.value.cachedExplanations
            .firstOrNull { it.explanationId == explanationId }
        _docIntelControl.update {
            it.copy(
                activeExplanationId = explanationId,
                activeExplanationOverride = found,
                selectedVersionNumber = null,
                teachingError = null
            )
        }
        if (found != null) {
            ensureDuplicateAnalysisForExplanation(found)
        }
    }

    fun selectExplanationVersion(versionNumber: Int?) {
        _docIntelControl.update {
            it.copy(selectedVersionNumber = versionNumber)
        }
    }

    fun dismissActiveTopicExplanation() {
        _docIntelControl.update {
            it.copy(
                activeExplanationId = null,
                activeExplanationOverride = null,
                selectedVersionNumber = null,
                teachingError = null
            )
        }
    }

    fun setIncludeExternalKnowledge(enabled: Boolean) {
        _docIntelControl.update { it.copy(includeExternalKnowledge = enabled) }
    }

    fun setHideRepeatedInformation(hide: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            prefsRepo.setHideRepeatedInformation(hide)
            onLocalDataMutated()
        }
    }

    /**
     * Saves the student's active stopping point ("علّم مكان توقفي" / "Mark as My Stopping Point")
     * using stable IDs (`explanationId`, `sectionId`, `subsectionId`, `contentBlockId`).
     * Preserves all previously completed section statuses and triggers cloud backup sync.
     */
    fun markTeachingStoppingPoint(
        explanation: com.example.data.local.TopicExplanationEntity,
        sectionId: String,
        sectionTitle: String,
        sectionIndex: Int,
        subsectionId: String,
        subsectionTitle: String,
        contentBlockId: String,
        positionLabel: String,
        positionIndex: Int
    ) {
        val dao = docIntelligenceDao ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val existingSections = dao.getSectionProgressForExplanation(explanation.explanationId)
                .associateBy { it.sectionId }
            val (stoppingPoint, updatedSection) = com.example.domain.intelligence.TeachingProgressResolver.buildStoppingPointUpdate(
                explanation = explanation,
                sectionId = sectionId,
                sectionTitle = sectionTitle,
                sectionIndex = sectionIndex,
                subsectionId = subsectionId,
                subsectionTitle = subsectionTitle,
                contentBlockId = contentBlockId,
                positionLabel = positionLabel,
                positionIndex = positionIndex,
                existingSectionProgress = existingSections
            )
            dao.upsertLearningProgress(stoppingPoint)
            dao.upsertSectionProgress(updatedSection)
            onLocalDataMutated()
        }
    }

    /**
     * Manual toggle to mark a Deep Topic Teaching section as Completed or back to In Progress.
     * Sections are NEVER auto-completed merely on open.
     */
    fun toggleTeachingSectionCompleted(
        explanation: com.example.data.local.TopicExplanationEntity,
        sectionId: String,
        sectionTitle: String,
        sectionIndex: Int,
        completed: Boolean
    ) {
        val dao = docIntelligenceDao ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val existing = dao.getSectionProgressForExplanation(explanation.explanationId)
                .firstOrNull { it.sectionId == sectionId }
            val updated = com.example.domain.intelligence.TeachingProgressResolver.buildManualSectionCompletionToggle(
                explanation = explanation,
                sectionId = sectionId,
                sectionTitle = sectionTitle,
                sectionIndex = sectionIndex,
                completed = completed,
                existing = existing
            )
            dao.upsertSectionProgress(updated)
            onLocalDataMutated()
        }
    }

    /**
     * Records a section visit (`NOT_STARTED -> IN_PROGRESS` only; NEVER auto-completes).
     */
    fun markTeachingSectionVisited(
        explanation: com.example.data.local.TopicExplanationEntity,
        sectionId: String,
        sectionTitle: String,
        sectionIndex: Int
    ) {
        val dao = docIntelligenceDao ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val existing = dao.getSectionProgressForExplanation(explanation.explanationId)
                .firstOrNull { it.sectionId == sectionId }
            if (existing != null && (existing.status == com.example.data.local.TeachingSectionStatus.COMPLETED ||
                    existing.status == com.example.data.local.TeachingSectionStatus.IN_PROGRESS)
            ) {
                return@launch
            }
            val updated = com.example.domain.intelligence.TeachingProgressResolver.buildSectionVisitUpdate(
                explanation = explanation,
                sectionId = sectionId,
                sectionTitle = sectionTitle,
                sectionIndex = sectionIndex,
                existing = existing
            )
            dao.upsertSectionProgress(updated)
        }
    }

    /**
     * Post-generation adjacent-section duplicate analysis with persistent Room caching keyed by
     * `(explanationId, contentHash)`. Runs asynchronously on [Dispatchers.Default] and NEVER
     * blocks teaching generation or alters/deletes original explanation content.
     */
    private fun ensureDuplicateAnalysisForExplanation(
        explanation: com.example.data.local.TopicExplanationEntity
    ) {
        val dao = docIntelligenceDao ?: return
        duplicateAnalysisJob?.cancel()
        duplicateAnalysisJob = viewModelScope.launch(Dispatchers.Default) {
            val parsed = com.example.domain.intelligence.DeepTeachingStructureParser.parse(explanation)
            if (parsed.sections.size < 2) {
                _docIntelControl.update { it.copy(isAnalyzingDuplicates = false) }
                return@launch
            }
            if (analyzedDuplicateHashes[explanation.explanationId] == parsed.contentHash) {
                _docIntelControl.update { it.copy(isAnalyzingDuplicates = false) }
                return@launch
            }
            val cached = withContext(Dispatchers.IO) {
                dao.getCachedDuplicateFindings(explanation.explanationId, parsed.contentHash)
            }
            if (cached.isNotEmpty()) {
                analyzedDuplicateHashes[explanation.explanationId] = parsed.contentHash
                _docIntelControl.update { it.copy(isAnalyzingDuplicates = false) }
                return@launch
            }
            _docIntelControl.update { it.copy(isAnalyzingDuplicates = true) }
            try {
                val findings = com.example.domain.intelligence.AdjacentSectionDuplicateDetector.analyze(
                    parsed = parsed,
                    subjectId = explanation.subjectId
                )
                withContext(Dispatchers.IO) {
                    dao.deleteDuplicateFindingsForExplanation(explanation.explanationId)
                    if (findings.isNotEmpty()) {
                        dao.upsertDuplicateFindings(findings)
                    }
                }
                analyzedDuplicateHashes[explanation.explanationId] = parsed.contentHash
            } finally {
                _docIntelControl.update { it.copy(isAnalyzingDuplicates = false) }
            }
        }
    }

    /**
     * Non-destructive incremental Knowledge Base addition for specific page(s)
     * (current page, custom range `36-38`, or missing pages).
     * Never deletes or rebuilds existing KB data; runs cleanly in the background via WorkManager.
     */
    fun addPagesIncrementallyToKnowledgeBase(
        pdfFileId: String,
        pageNumbers: List<Int>,
        generateExplanation: Boolean = false
    ) {
        val cleanPages = pageNumbers.filter { it > 0 }.distinct().sorted()
        if (cleanPages.isEmpty()) return
        val lang = preferences.value.language
        if (!networkMonitor.isCurrentlyOnline()) {
            _workspace.update {
                it.copy(
                    statusBannerMessage = if (lang == AppLanguage.AR)
                        "إضافة الصفحات إلى قاعدة المعرفة تتطلب اتصالاً بالإنترنت."
                    else "Adding pages to the Knowledge Base requires an internet connection."
                )
            }
            return
        }

        val ctx = appContext
        if (ctx != null) {
            viewModelScope.launch(Dispatchers.IO) {
                val pdfFile = localDao.getPdfFileById(pdfFileId) ?: return@launch
                val rangeLabel = if (cleanPages.size <= 3) {
                    cleanPages.joinToString(",")
                } else {
                    "${cleanPages.first()}-${cleanPages.last()} (${cleanPages.size})"
                }
                val payload = org.json.JSONObject().apply {
                    put("languageCode", lang.code)
                    put("modelId", preferences.value.selectedModel.modelId)
                    put("pageNumbers", org.json.JSONArray(cleanPages))
                    put("forceReprocess", false)
                    put("generateExplanation", generateExplanation)
                }
                com.example.domain.background.BackgroundTaskCoordinator.enqueueOrAttachTask(
                    context = ctx,
                    request = com.example.domain.background.BackgroundTaskRequest(
                        ownerUserId = backgroundOwnerUserId,
                        taskType = com.example.data.local.BackgroundTaskType.INCREMENTAL_KB_PAGES,
                        subjectId = pdfFile.subjectId,
                        documentId = pdfFile.id,
                        documentName = pdfFile.displayName,
                        scopeKey = cleanPages.joinToString(","),
                        titleAr = "إضافة تزايدية لقاعدة المعرفة (ص $rangeLabel)",
                        titleEn = "Incremental KB Add (p. $rangeLabel)",
                        initialStageAr = "جارٍ فحص وإضافة الصفحات ($rangeLabel) دون المساس بقاعدة المعرفة الحالية...",
                        initialStageEn = "Adding page(s) ($rangeLabel) incrementally without touching existing KB...",
                        pageRangeCsv = cleanPages.joinToString(","),
                        payloadJson = payload.toString(),
                        totalItems = cleanPages.size,
                        requiresNetwork = true
                    ),
                    language = lang
                )
                _workspace.update {
                    it.copy(
                        statusBannerMessage = if (lang == AppLanguage.AR)
                            "تمت جدولة إضافة الصفحات ($rangeLabel) تزايدياً في الخلفية — لن تُحذف أي بيانات سابقة."
                        else "Scheduled incremental KB addition for page(s) $rangeLabel in background."
                    )
                }
            }
            return
        }

        val engine = docIntelligenceEngine ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val pdfFile = localDao.getPdfFileById(pdfFileId) ?: return@launch
            val pages = localDao.getPagesForSubject(pdfFile.subjectId).filter { it.pdfFileId == pdfFile.id }
            runCatching {
                val res = engine.addPagesIncrementallyToKnowledgeBase(
                    pdfFile = pdfFile,
                    pages = pages,
                    requestedPageNumbers = cleanPages,
                    language = lang,
                    userSelectedModel = preferences.value.selectedModel
                )
                if (res.addedPages.isNotEmpty()) {
                    documentSummaryEngine?.updateSummaryForAffectedPages(
                        pdfFile = pdfFile,
                        pages = pages,
                        affectedPageNumbers = res.addedPages,
                        language = lang,
                        userSelectedModel = preferences.value.selectedModel
                    )
                }
            }
        }
    }

    /**
     * Opens the file's independent Document Summary ("ملخص الملف") instantly with 0 AI calls if
     * already generated and [!forceRegenerate], or generates / updates it in the background.
     */
    fun generateOrOpenDocumentSummary(
        pdfFileId: String? = null,
        forceRegenerate: Boolean = false,
        regenerationReason: String = ""
    ) {
        val subjectId = _workspace.value.activeSubjectId ?: return
        val engine = documentSummaryEngine ?: return
        val lang = preferences.value.language

        viewModelScope.launch(Dispatchers.IO) {
            val allFiles = localDao.getPdfFiles(subjectId)
            val targetFile = allFiles.firstOrNull {
                it.id == (pdfFileId ?: _workspace.value.scopeFileId ?: _workspace.value.selectedPdfFileId)
            } ?: allFiles.firstOrNull() ?: return@launch

            // Zero-cost instant open when a saved Document Summary already exists and regeneration was not requested
            if (!forceRegenerate) {
                val existing = docIntelligenceDao?.getTopicExplanationById(
                    com.example.domain.intelligence.DocumentSummaryEngine.summaryExplanationId(targetFile.id)
                ) ?: docIntelligenceDao?.getLatestExplanationForTopicInDocument(
                    documentId = targetFile.id,
                    topicId = com.example.domain.intelligence.DocumentSummaryEngine.summaryTopicId(targetFile.id),
                    workflowType = com.example.domain.intelligence.DocumentSummaryEngine.WORKFLOW_DOCUMENT_SUMMARY
                )
                if (existing != null && existing.fullMarkdown.isNotBlank() && existing.modelUsed.isNotBlank()) {
                    openCachedTopicExplanation(existing.explanationId)
                    return@launch
                }
            }

            if (!networkMonitor.isCurrentlyOnline()) {
                _docIntelControl.update {
                    it.copy(
                        teachingError = if (lang == AppLanguage.AR) {
                            "إنشاء أو تحديث ملخص الملف يتطلب اتصالاً بالإنترنت."
                        } else {
                            "Generating or updating the Document Summary requires an internet connection."
                        }
                    )
                }
                return@launch
            }

            val bgCtx = appContext
            if (bgCtx != null) {
                _docIntelControl.update { it.copy(teachingError = null, selectedVersionNumber = null) }
                val payload = org.json.JSONObject().apply {
                    put("languageCode", lang.code)
                    put("modelId", preferences.value.selectedModel.modelId)
                    put("forceRegenerate", forceRegenerate)
                    put("regenerationReason", regenerationReason.trim())
                }
                com.example.domain.background.BackgroundTaskCoordinator.enqueueOrAttachTask(
                    context = bgCtx,
                    request = com.example.domain.background.BackgroundTaskRequest(
                        ownerUserId = backgroundOwnerUserId,
                        taskType = com.example.data.local.BackgroundTaskType.DOCUMENT_SUMMARY_GENERATION,
                        subjectId = subjectId,
                        documentId = targetFile.id,
                        documentName = targetFile.displayName,
                        scopeKey = "doc_summary_${targetFile.id}",
                        titleAr = if (forceRegenerate) {
                            "تحديث ملخص الملف: ${targetFile.displayName}"
                        } else {
                            "إنشاء ملخص الملف: ${targetFile.displayName}"
                        },
                        titleEn = if (forceRegenerate) {
                            "Refresh Document Summary: ${targetFile.displayName}"
                        } else {
                            "Generate Document Summary: ${targetFile.displayName}"
                        },
                        initialStageAr = "جارٍ تجميع محتوى الملف وبناء ملخص الملف الشامل...",
                        initialStageEn = "Synthesizing whole-document summary from all pages and Knowledge Map...",
                        payloadJson = payload.toString(),
                        totalItems = 1,
                        requiresNetwork = true
                    ),
                    language = lang
                )
                return@launch
            }

            // Fallback path when appContext == null (unit tests)
            try {
                _docIntelControl.update {
                    it.copy(
                        isTeachingTopic = true,
                        teachingError = null,
                        teachingProgress = DeepTeachingProgress(
                            topicTitle = com.example.domain.intelligence.DocumentSummaryEngine.defaultSummaryTitle(lang),
                            currentSection = 1,
                            totalSections = 1,
                            statusLabel = if (lang == AppLanguage.AR) "جارٍ إنشاء ملخص الملف..." else "Generating Document Summary..."
                        )
                    )
                }
                val docPages = localDao.getPagesForSubject(subjectId).filter { it.pdfFileId == targetFile.id }
                val summaryEntity = engine.generateOrRefreshDocumentSummary(
                    pdfFile = targetFile,
                    pages = docPages,
                    language = lang,
                    userSelectedModel = preferences.value.selectedModel,
                    forceRegenerate = forceRegenerate,
                    regenerationReason = regenerationReason,
                    onProgress = { p ->
                        _docIntelControl.update {
                            it.copy(
                                teachingProgress = DeepTeachingProgress(
                                    topicTitle = com.example.domain.intelligence.DocumentSummaryEngine.defaultSummaryTitle(lang),
                                    currentSection = p.currentStep,
                                    totalSections = p.totalSteps,
                                    statusLabel = p.statusLabel
                                )
                            )
                        }
                    }
                )
                runCatching { cloudRepo.syncTopicExplanation(summaryEntity) }
                _docIntelControl.update {
                    it.copy(
                        isTeachingTopic = false,
                        teachingProgress = null,
                        activeExplanationId = summaryEntity.explanationId,
                        activeExplanationOverride = summaryEntity,
                        selectedVersionNumber = null
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _docIntelControl.update {
                    it.copy(
                        isTeachingTopic = false,
                        teachingProgress = null,
                        teachingError = e.localizedMessage ?: "Failed to generate Document Summary"
                    )
                }
            }
        }
    }

    fun reconcileBackgroundTasks() {
        val ctx = appContext ?: return
        viewModelScope.launch(Dispatchers.IO) {
            com.example.domain.background.BackgroundTaskCoordinator.reconcileInterruptedTasksOnAppStart(
                context = ctx,
                ownerUserId = backgroundOwnerUserId
            )
        }
    }

    fun cancelBackgroundTask(taskId: String) {
        val ctx = appContext ?: return
        viewModelScope.launch(Dispatchers.IO) {
            com.example.domain.background.BackgroundTaskCoordinator.cancelTask(ctx, taskId)
        }
    }

    fun retryOrResumeBackgroundTask(taskId: String) {
        val ctx = appContext ?: return
        val lang = preferences.value.language
        viewModelScope.launch(Dispatchers.IO) {
            com.example.domain.background.BackgroundTaskCoordinator.retryOrResumeTask(ctx, taskId, lang)
        }
    }

    fun dismissBackgroundTask(taskId: String) {
        val ctx = appContext ?: return
        viewModelScope.launch(Dispatchers.IO) {
            com.example.domain.background.BackgroundTaskCoordinator.dismissTaskFromBanner(ctx, taskId)
        }
    }

    fun openBackgroundTaskTarget(task: com.example.data.local.BackgroundTaskEntity) {
        openBackgroundTaskTargetByIds(
            subjectId = task.subjectId,
            documentId = task.documentId,
            pageNumber = task.primaryPageNumber,
            resultReferenceId = task.resultReferenceId,
            taskType = task.taskType
        )
    }

    fun openBackgroundTaskTargetByIds(
        subjectId: String,
        documentId: String,
        pageNumber: Int?,
        resultReferenceId: String = "",
        taskType: String = ""
    ) {
        if (subjectId.isNotBlank()) {
            openSubject(
                subjectId = subjectId,
                initialPdfFileId = documentId.takeIf { it.isNotBlank() },
                initialPageNumber = pageNumber?.coerceAtLeast(1)
            )
        } else if (documentId.isNotBlank()) {
            selectPdfFile(
                pdfFileId = documentId,
                pageNumber = pageNumber?.coerceAtLeast(1),
                isExplicitNavigation = true
            )
        }
        if (taskType == com.example.data.local.BackgroundTaskType.STUDY_MODE_GENERATION && resultReferenceId.isNotBlank()) {
            selectStudyMode(StudyMode.fromKey(resultReferenceId))
        } else if (resultReferenceId.isNotBlank() &&
            (taskType == com.example.data.local.BackgroundTaskType.DEEP_TOPIC_TEACHING ||
                taskType == com.example.data.local.BackgroundTaskType.DEEP_TEACH_ALL_FILE_TOPICS ||
                taskType == com.example.data.local.BackgroundTaskType.DOCUMENT_SUMMARY_GENERATION ||
                taskType == com.example.data.local.BackgroundTaskType.COMPLETE_PAGE_EXPLANATION ||
                taskType == com.example.data.local.BackgroundTaskType.INCREMENTAL_KB_PAGES)
        ) {
            viewModelScope.launch(Dispatchers.IO) {
                val exp = docIntelligenceDao?.getTopicExplanationById(resultReferenceId)
                if (exp != null) {
                    _docIntelControl.update {
                        it.copy(
                            activeExplanationId = exp.explanationId,
                            activeExplanationOverride = exp
                        )
                    }
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        requestCoordinator.cancelAll()
        openSubjectJob?.cancel()
        batchedExamJob?.cancel()
        examTimerJob?.cancel()
        autonomousObserversJob?.cancel()
        syllabusPipelineJob?.cancel()
        tutorTurnJob?.cancel()
        lessonPrefetchJob?.cancel()
        professorActionJob?.cancel()
        autopilotAdvanceJob?.cancel()
        pdfIngestionJob?.cancel()
        selectPdfPageJob?.cancel()
        scrollPageSettleJob?.cancel()
        annotationSyncDebounceJob?.cancel()
        knowledgeMapIndexingJob?.cancel()
        deepTopicTeachingJob?.cancel()
        duplicateAnalysisJob?.cancel()
        selectionAiJob?.cancel()
        documentPreparationScheduler.cancelAll()
        // Flush any dirty reading positions & release open native PdfRenderer sessions cleanly
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO).launch {
            runCatching { readingPositionRepository.flushAllPending() }
            runCatching { pageRenderer.closeAllSessions() }
            runCatching { pageRenderer.renderCache.clear() }
            runCatching { com.example.domain.office.OfficeDocumentCache.clear() }
        }
    }
}
