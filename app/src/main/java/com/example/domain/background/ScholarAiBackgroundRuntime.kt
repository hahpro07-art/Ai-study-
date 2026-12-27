package com.example.domain.background

import android.content.Context
import com.example.R
import com.example.core.AiFallbackPolicy
import com.example.core.NetworkMonitor
import com.example.core.PreferencesRepository
import com.example.data.HybridStudyRepository
import com.example.data.ai.StudyAiService
import com.example.data.local.AiUsageLogEntity
import com.example.data.local.BackgroundTaskDao
import com.example.data.local.DocumentIntelligenceDao
import com.example.data.local.PdfStorageManager
import com.example.data.local.StudyLocalDao
import com.example.data.local.StudyLocalDatabase
import com.example.data.remote.StudyCloudRepository
import com.example.domain.ai.AiTaskProfile
import com.example.domain.intelligence.DeepTopicTeachingEngine
import com.example.domain.intelligence.DocumentIntelligenceEngine
import com.example.domain.pdf.NativePdfTextExtractor
import com.example.domain.pdf.PdfIngestionEngine
import com.example.domain.pdf.PdfPageRenderer
import com.google.firebase.firestore.FirebaseFirestore
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Application-scoped dependency container for WorkManager background execution.
 *
 * Completely decoupled from Activity / ViewModel / Composable lifecycles so long-running
 * ScholarAI operations (Knowledge Map indexing, incremental KB page additions, Vision OCR,
 * Deep Topic Teaching, Complete Page Explanation, and Whole-Document Study Mode generation)
 * continue running reliably after the user leaves the app, switches apps, or locks the screen.
 */
class ScholarAiBackgroundRuntime private constructor(
    val appContext: Context,
    val owner: String
) {
    private val telemetryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val localDb: StudyLocalDatabase = StudyLocalDatabase.getInstance(appContext)
    val localDao: StudyLocalDao = localDb.studyLocalDao()
    val docIntelligenceDao: DocumentIntelligenceDao = localDb.documentIntelligenceDao()
    val backgroundTaskDao: BackgroundTaskDao = localDb.backgroundTaskDao()
    val prefsRepo: PreferencesRepository = PreferencesRepository(appContext)
    val networkMonitor: NetworkMonitor = NetworkMonitor(appContext)
    val storageManager: PdfStorageManager = PdfStorageManager(appContext)
    val pageRenderer: PdfPageRenderer = PdfPageRenderer()
    val textExtractor: NativePdfTextExtractor = NativePdfTextExtractor()

    val hybridRepo: HybridStudyRepository = run {
        val databaseId = appContext.getString(R.string.firestore_database_id)
        val firestore = runCatching { FirebaseFirestore.getInstance(databaseId) }.getOrNull()
        val cloudRepo = StudyCloudRepository(firestore)
        HybridStudyRepository(
            cloudRepo = cloudRepo,
            localWorkspaceDao = localDb.workspaceLocalDao(),
            docIntelligenceDao = docIntelligenceDao
        )
    }

    val aiService: StudyAiService = StudyAiService(
        customApiKeyProvider = { prefsRepo.manualKey(owner) },
        isOnlineProvider = { networkMonitor.isCurrentlyOnline() },
        onUsageRecorded = { event ->
            telemetryScope.launch {
                runCatching { prefsRepo.recordAiUsage(event) }
                runCatching {
                    hybridRepo.recordAiUsageLog(
                        AiUsageLogEntity(
                            id = event.requestId.ifBlank {
                                "bglog_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
                            },
                            operationName = event.taskLabel,
                            subjectId = event.subjectId,
                            modelId = event.modelId,
                            apiRequestCount = event.apiRequestCount,
                            inputTokens = event.promptTokens,
                            outputTokens = event.outputTokens,
                            totalTokens = event.totalTokens,
                            hasActualUsageMetadata = event.usageMetadataAvailable,
                            durationMs = event.durationMs,
                            usedCache = event.usedCache,
                            reusedPreviousResult = event.reusedPreviousResult,
                            retried = event.retried,
                            retryReason = event.retryReason,
                            status = event.status,
                            requestId = event.requestId,
                            parentOperationId = event.parentOperationId,
                            documentId = event.documentId,
                            documentFingerprint = event.documentFingerprint,
                            stage = event.stage.ifBlank {
                                AiTaskProfile.inferFromTaskLabel(event.taskLabel).stageName
                            },
                            pageNumbersCsv = event.pageNumbersCsv,
                            batchIndex = event.batchIndex,
                            waveIndex = event.waveIndex,
                            thinkingConfigLabel = event.thinkingConfigLabel,
                            transport = event.transport,
                            retryAttempt = event.retryAttempt,
                            estimatedInputTokens = event.estimatedInputTokens,
                            thoughtsTokens = event.thoughtsTokens,
                            cachedContentTokens = event.cachedContentTokens,
                            finishReason = event.finishReason,
                            payloadHash = event.payloadHash,
                            errorMessage = event.errorMessage
                        )
                    )
                }
            }
        }
    )

    val ingestionEngine: PdfIngestionEngine = PdfIngestionEngine(
        storageManager = storageManager,
        localDao = localDao,
        pageRenderer = pageRenderer,
        textExtractor = textExtractor,
        aiService = aiService,
        docIntelligenceDao = docIntelligenceDao
    )

    val documentIntelligenceEngine: DocumentIntelligenceEngine = DocumentIntelligenceEngine(
        dao = docIntelligenceDao,
        aiService = aiService
    )

    val deepTopicTeachingEngine: DeepTopicTeachingEngine = DeepTopicTeachingEngine(
        dao = docIntelligenceDao,
        structureEngine = documentIntelligenceEngine,
        aiService = aiService
    )

    val documentSummaryEngine: com.example.domain.intelligence.DocumentSummaryEngine =
        com.example.domain.intelligence.DocumentSummaryEngine(
            dao = docIntelligenceDao,
            structureEngine = documentIntelligenceEngine,
            aiService = aiService
        )

    init {
        telemetryScope.launch {
            runCatching {
                val savedExhausted = prefsRepo.getExhaustedModelsNow()
                if (savedExhausted.isNotEmpty()) {
                    AiFallbackPolicy.restoreExhaustedModels(savedExhausted)
                }
            }
            runCatching { PDFBoxResourceLoader.init(appContext) }
        }
    }

    companion object {
        @Volatile
        private var INSTANCE: ScholarAiBackgroundRuntime? = null

        fun getInstance(context: Context): ScholarAiBackgroundRuntime {
            val uid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid ?: "local_guest"
            return INSTANCE?.takeIf { it.owner == uid } ?: synchronized(this) {
                INSTANCE?.takeIf { it.owner == uid } ?: ScholarAiBackgroundRuntime(context.applicationContext, uid).also {
                    INSTANCE = it
                }
            }
        }
    }
}
