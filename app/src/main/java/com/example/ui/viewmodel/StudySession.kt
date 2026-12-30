package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import com.example.core.AppLanguage
import com.example.core.AppLogger
import com.example.core.AppPreferences
import com.example.core.NetworkMonitor
import com.example.core.PreferencesRepository
import com.example.core.StudyErrorFormatter
import com.example.core.ThemePreference
import com.example.data.HybridStudyRepository
import com.example.data.ai.AiUsageStats
import com.example.data.ai.GeminiModelOption
import com.example.data.ai.StudyAiService
import com.example.data.local.AiUsageLogEntity
import com.example.data.local.AnnotationHistoryState
import com.example.data.local.DocumentIntelligenceDao
import com.example.data.local.HomeworkSolutionEntity
import com.example.data.local.LocalFlashcardEntity
import com.example.data.local.LocalQuizResultEntity
import com.example.data.local.PdfAnnotationRepository
import com.example.data.local.PdfChunkEntity
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.data.local.PdfStorageManager
import com.example.data.local.ReadingPositionRepository
import com.example.data.local.StudyLocalDao
import com.example.data.local.TopicMasteryEntity
import com.example.data.local.TutorConversation
import com.example.data.remote.QuizResult
import com.example.data.remote.StudyActivity
import com.example.data.remote.StudyArtifact
import com.example.data.remote.StudyFlashcard
import com.example.data.remote.StudyMode
import com.example.data.remote.StudySubject
import com.example.data.remote.TutorChatMessage
import com.example.domain.ai.DocumentAiMemory
import com.example.domain.ai.InFlightRequestCoordinator
import com.example.domain.intelligence.DeepTopicTeachingEngine
import com.example.domain.intelligence.DocumentIntelligenceEngine
import com.example.domain.intelligence.DocumentKnowledgeLifecycleManager
import com.example.domain.pdf.PdfAnnotationTool
import com.example.domain.pdf.PdfIngestionEngine
import com.example.domain.pdf.PdfPageAnnotation
import com.example.domain.pdf.PdfPageRenderer
import com.example.domain.pdf.PenToolSettings
import com.example.domain.rag.UnifiedKnowledgeSearchResult
import com.google.firebase.firestore.FirebaseFirestoreException
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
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

internal const val VM_TAG = "StudyAppVM"
internal const val CONVERSATION_PAGE_SIZE = 5

/** State and jobs owned by one StudyAppViewModel for its entire lifetime. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class StudySession(
    val viewModelScope: kotlinx.coroutines.CoroutineScope,
    val cloudRepo: HybridStudyRepository,
    val localDao: StudyLocalDao,
    val storageManager: PdfStorageManager,
    val ingestionEngine: PdfIngestionEngine,
    val pageRenderer: PdfPageRenderer,
    val aiService: StudyAiService,
    val prefsRepo: PreferencesRepository,
    val networkMonitor: NetworkMonitor,
    val currentUserId: String?,
    val annotationRepository: PdfAnnotationRepository? = null,
    val docIntelligenceDao: DocumentIntelligenceDao? = null,
    val onLocalDataMutated: () -> Unit = {},
    val appContext: android.content.Context? = null
) {
    val navStateController = com.example.domain.pdf.PdfNavigationStateController()

    val readingPositionRepository = ReadingPositionRepository(localDao)

    private val documentPreparationScheduler = com.example.domain.office.DocumentPreparationScheduler(
        scope = viewModelScope,
        pageRenderer = pageRenderer
    )

    val readingPositionRestoreNonceCounter = java.util.concurrent.atomic.AtomicLong(0L)

    val knowledgeLifecycleManager: DocumentKnowledgeLifecycleManager? by lazy {
        val wDao = appContext?.let { com.example.data.local.StudyLocalDatabase.getInstance(it).workspaceLocalDao() }
        val iDao = docIntelligenceDao
        if (wDao != null && iDao != null) {
            DocumentKnowledgeLifecycleManager(localDao, wDao, iDao)
        } else {
            null
        }
    }

    val backgroundOwnerUserId: String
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

    val docIntelligenceEngine: DocumentIntelligenceEngine? =
        docIntelligenceDao?.let { DocumentIntelligenceEngine(it, aiService) }

    val deepTopicTeachingEngine: DeepTopicTeachingEngine? =
        docIntelligenceDao?.let { dao ->
            docIntelligenceEngine?.let { engine -> DeepTopicTeachingEngine(dao, engine, aiService) }
        }

    val documentSummaryEngine: com.example.domain.intelligence.DocumentSummaryEngine? =
        docIntelligenceDao?.let { dao ->
            docIntelligenceEngine?.let { engine ->
                com.example.domain.intelligence.DocumentSummaryEngine(dao, engine, aiService)
            }
        }

    val _docIntelControl = MutableStateFlow(DocIntelControlState())

    val _kbPositionsByScope = MutableStateFlow<Map<String, com.example.data.local.KnowledgeBasePositionEntity>>(emptyMap())

    val kbPositionsByScope: StateFlow<Map<String, com.example.data.local.KnowledgeBasePositionEntity>> = _kbPositionsByScope.asStateFlow()

    val _topicPositionsByKey = MutableStateFlow<Map<String, com.example.data.local.TopicReadingPositionEntity>>(emptyMap())

    val topicPositionsByKey: StateFlow<Map<String, com.example.data.local.TopicReadingPositionEntity>> = _topicPositionsByKey.asStateFlow()

    var knowledgeMapIndexingJob: Job? = null

    var deepTopicTeachingJob: Job? = null

    var duplicateAnalysisJob: Job? = null

    var selectionAiJob: Job? = null

    val analyzedDuplicateHashes = java.util.concurrent.ConcurrentHashMap<String, String>()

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

    val _workspace = MutableStateFlow(WorkspaceUiState())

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
    val knowledge = com.example.domain.intelligence.SubjectKnowledge(localDao, docIntelligenceDao)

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
            else localDao.observePagesForSubject(sid)
                .flowOn(Dispatchers.IO)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val subjectPdfChunks: StateFlow<List<PdfChunkEntity>> = activeSubjectIdFlow
        .flatMapLatest { sid ->
            if (sid.isNullOrBlank()) flowOf(emptyList())
            else localDao.observeChunksForSubject(sid)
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

    val documentIntelligenceState = observeDocumentIntelligence(
        viewModelScope, docIntelligenceDao, prefsRepo, activeSubjectIdFlow,
        subjectPdfFiles, backgroundTasks, _docIntelControl
    )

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

    val _activeConversationIdBySubject = MutableStateFlow<Map<String, String>>(emptyMap())

    val _olderMessagesByConversation = MutableStateFlow<Map<String, List<TutorChatMessage>>>(emptyMap())

    val _totalMessageCountByConversation = MutableStateFlow<Map<String, Int>>(emptyMap())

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

    fun conversationMapKey(subjectId: String, fileId: String?, allFilesScope: Boolean): String =
        when {
            allFilesScope -> "$subjectId::ALL"
            !fileId.isNullOrBlank() -> "$subjectId::$fileId"
            else -> subjectId
        }

    val activeConversationScope: StateFlow<Triple<String?, String?, Boolean>> = combine(
        activeSubjectIdFlow,
        _workspace
    ) { sid, ws ->
        val fileId = ws.selectedPdfFileId?.takeIf { it.isNotBlank() }
            ?: ws.scopeFileId?.takeIf { it.isNotBlank() }
        Triple(sid, fileId, ws.isExplicitAllFilesScope)
    }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), Triple(null, null, false))

    val activeConversationId: StateFlow<String?> = combine(
        activeConversationScope,
        _activeConversationIdBySubject,
        subjectConversations
    ) { (sid, fileId, allFilesScope), selectedMap, conversations ->
        if (sid.isNullOrBlank()) {
            null
        } else {
            val scopeKey = conversationMapKey(sid, fileId, allFilesScope)
            val scopedConversations = when {
                allFilesScope || fileId.isNullOrBlank() -> conversations
                else -> conversations.filter { it.linkedDocumentId == fileId }
            }
            val explicit = selectedMap[scopeKey] ?: if (allFilesScope || fileId.isNullOrBlank()) selectedMap[sid] else null
            if (explicit != null && scopedConversations.any { it.id == explicit }) {
                explicit
            } else {
                scopedConversations.firstOrNull()?.id
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val subjectChatMessages: StateFlow<List<TutorChatMessage>> = combine(
        activeConversationScope,
        activeConversationId,
        _olderMessagesByConversation
    ) { (sid, fileId, allFilesScope), convId, olderMap ->
        Triple(sid, convId to (!allFilesScope && !fileId.isNullOrBlank()), olderMap)
    }
        .flatMapLatest { (sid, convAndPerFile, olderMap) ->
            val (convId, isPerFileScoped) = convAndPerFile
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
                isPerFileScoped -> flowOf(emptyList())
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

    val _solverState = MutableStateFlow(HomeworkSolverUiState())

    val solverState: StateFlow<HomeworkSolverUiState> = _solverState.asStateFlow()

    val _examLabState = MutableStateFlow(ActiveQuizUiState())

    val examLabState: StateFlow<ActiveQuizUiState> = _examLabState.asStateFlow()

    val _autonomousTutorState = MutableStateFlow(AutonomousTutorUiState())

    val autonomousTutorState: StateFlow<AutonomousTutorUiState> = _autonomousTutorState.asStateFlow()

    val requestCoordinator = InFlightRequestCoordinator()

    var examTimerJob: Job? = null

    var examGenerationJob: Job? = null

    var revisionPlanJob: Job? = null

    var autonomousObserversJob: Job? = null

    var syllabusPipelineJob: Job? = null

    var tutorTurnJob: Job? = null

    var lessonPrefetchJob: Job? = null

    var professorActionJob: Job? = null

    var autopilotAdvanceJob: Job? = null

    var lastCompletedPresentationEventId: String? = null

    var pdfIngestionJob: Job? = null

    val lastTutorPromptBySubject = LinkedHashMap<String, Pair<String, String?>>()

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

    var openSubjectJob: Job? = null

    fun isUnfiledSubject(subjectId: String): Boolean =
        subjectId.isBlank() || subjectId == com.example.data.local.UNFILED_SUBJECT_ID

    fun resolveSubjectOrUnfiled(subjectId: String): StudySubject? {
        if (subjectId == com.example.data.local.UNFILED_SUBJECT_ID) {
            val isAr = preferences.value.language == AppLanguage.AR
            return StudySubject(
                id = com.example.data.local.UNFILED_SUBJECT_ID,
                title = if (isAr) "ملفات غير موزعة" else com.example.core.uiLabel("Unfiled Files")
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

    val _globalSearchResults = MutableStateFlow<UnifiedKnowledgeSearchResult?>(null)

    val globalSearchResults: StateFlow<UnifiedKnowledgeSearchResult?> = _globalSearchResults.asStateFlow()

    val _isGlobalSearching = MutableStateFlow(false)

    val isGlobalSearching: StateFlow<Boolean> = _isGlobalSearching.asStateFlow()

    var globalSearchJob: Job? = null

    var batchedExamJob: Job? = null

    var selectPdfPageJob: Job? = null

    var scrollPageSettleJob: Job? = null

    var lastCloudProgressSyncMs: Long = 0L

    // --- PEN & ANNOTATION ACTIONS (Off-main-thread persistence + debounced backup sync) ---
    var annotationSyncDebounceJob: Job? = null

    fun formatDetailedError(e: Throwable, fallbackAr: String, fallbackEn: String): String =
        StudyErrorFormatter.formatDetailedError(
            error = e,
            isArabic = preferences.value.language == AppLanguage.AR,
            hasCustomApiKey = preferences.value.personalKeyEnabled,
            fallbackAr = fallbackAr,
            fallbackEn = fallbackEn
        )

    suspend fun recordStudyProgress(subject: StudySubject, type: String, detail: String) {
        if (isUnfiledSubject(subject.id)) return
        val nextPct = (subject.progressPercent + 6).coerceAtMost(100)
        cloudRepo.updateSubjectProgress(subjectId = subject.id, progressPercent = nextPct)
        cloudRepo.recordActivity(subject.id, subject.title, type, detail)
    }

    fun computeSubjectProgress(files: List<PdfFileEntity>, existingPct: Int): Int {
        if (files.isEmpty()) return existingPct
        val totalPages = files.sumOf { it.pageCount }.coerceAtLeast(1)
        val readPages = files.sumOf { it.lastReadPage.coerceAtMost(it.pageCount) }
        val readPct = ((readPages.toFloat() / totalPages.toFloat()) * 60f).toInt()
        return maxOf(existingPct, readPct).coerceIn(0, 100)
    }

    fun currentSubjectsList(): List<StudySubject> =
        (subjectsState.value as? DataUiState.Success)?.data ?: emptyList()

    private fun <T> Flow<T>.asSafeUiState(fallbackMsg: String): StateFlow<DataUiState<T>> =
        this.map<T, DataUiState<T>> { DataUiState.Success(it) }
            .catch { error ->
                val root = unwrapOrRethrow(error)
                AppLogger.w(VM_TAG, fallbackMsg, root)
                emit(DataUiState.Error(root.message ?: fallbackMsg))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = DataUiState.Loading
            )

    private fun unwrapOrRethrow(error: Throwable): Throwable {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        return firestoreError ?: error
    }

    fun close() {
        globalSearchJob?.cancel()
        requestCoordinator.cancelAll()
        openSubjectJob?.cancel()
        batchedExamJob?.cancel()
        cancelExamJobs()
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
            try {
                runCatching { readingPositionRepository.flushAllPending() }
            } finally {
                readingPositionRepository.close()
            }
            runCatching { pageRenderer.closeAllSessions() }
            runCatching { pageRenderer.renderCache.clear() }
            runCatching { com.example.domain.office.OfficeDocumentCache.clear() }
        }
    }
}
