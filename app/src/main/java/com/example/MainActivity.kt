package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.AppLanguage
import com.example.core.AppPreferences
import com.example.core.NetworkMonitor
import com.example.core.PreferencesRepository
import com.example.core.ThemePreference
import com.example.core.configureAppCheck
import com.example.core.stringsFor
import com.example.data.HybridStudyRepository
import com.example.data.ai.StudyAiService
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfStorageManager
import com.example.data.local.StudyLocalDatabase
import com.example.data.remote.StudyCloudRepository
import com.example.data.remote.StudySubject
import com.example.data.remote.signOutUser
import com.example.domain.pdf.NativePdfTextExtractor
import com.example.domain.pdf.PdfIngestionEngine
import com.example.domain.pdf.PdfPageRenderer
import com.example.ui.components.AccountSignInDialog
import com.example.ui.components.AiModelAndUsageDialog
import com.example.ui.components.PickSubjectForPdfDialog
import com.example.ui.components.SubjectEditorDialog
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.SubjectWorkspaceScreen
import com.example.ui.theme.StudyCompanionTheme
import com.example.ui.viewmodel.DataUiState
import com.example.ui.viewmodel.StudyAppViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Mandatory App Check configuration with launch Intent before UI/ViewModels
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        setContent {
            StudyCompanionRoot()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        configureAppCheck(this, intent)
    }
}

@Composable
private fun StudyCompanionRoot() {
    val context = LocalContext.current
    val prefsRepo = remember { PreferencesRepository(context.applicationContext) }
    val prefs by prefsRepo.preferencesFlow.collectAsStateWithLifecycle(initialValue = AppPreferences())
    val scope = rememberCoroutineScope()

    val isDark = when (prefs.theme) {
        ThemePreference.DARK -> true
        ThemePreference.LIGHT -> false
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
    }
    val layoutDirection = if (prefs.language.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    val strings = remember(prefs.language) { stringsFor(prefs.language) }

    val auth = remember { Firebase.auth }
    var currentUser by remember { mutableStateOf(auth.currentUser) }
    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            currentUser = firebaseAuth.currentUser
        }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }

    CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
        StudyCompanionTheme(darkTheme = isDark) {
            val sessionKey = currentUser?.uid ?: "local_guest"
            key(sessionKey) {
                StudyAppShell(
                    currentUser = currentUser,
                    isDarkTheme = isDark,
                    onAuthSuccess = { signedInUser ->
                        currentUser = signedInUser ?: auth.currentUser
                    },
                    onSignedOut = { currentUser = null }
                )
            }
        }
    }
}

@Composable
private fun StudyAppShell(
    currentUser: FirebaseUser?,
    isDarkTheme: Boolean,
    onAuthSuccess: (FirebaseUser?) -> Unit,
    onSignedOut: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }
    val sessionKey = currentUser?.uid ?: "local_guest"

    val viewModel: StudyAppViewModel = viewModel(
        key = sessionKey,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val databaseId = app.getString(R.string.firestore_database_id)
                val firestore = FirebaseFirestore.getInstance(databaseId)
                val cloudRepo = StudyCloudRepository(firestore)
                val localDb = StudyLocalDatabase.getInstance(app)
                val localDao = localDb.studyLocalDao()
                val hybridRepo = HybridStudyRepository(
                    cloudRepo = cloudRepo,
                    localWorkspaceDao = localDb.workspaceLocalDao()
                )
                val storageManager = PdfStorageManager(app)
                val pageRenderer = PdfPageRenderer()
                val textExtractor = NativePdfTextExtractor()
                val prefsRepo = PreferencesRepository(app)
                val telemetryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
                val aiService = StudyAiService(
                    customApiKeyProvider = { prefsRepo.getCustomGeminiApiKeyNow() },
                    onUsageRecorded = { event ->
                        telemetryScope.launch {
                            prefsRepo.recordAiUsage(event)
                        }
                    }
                )
                val ingestionEngine = PdfIngestionEngine(
                    storageManager = storageManager,
                    localDao = localDao,
                    pageRenderer = pageRenderer,
                    textExtractor = textExtractor,
                    aiService = aiService
                )
                StudyAppViewModel(
                    cloudRepo = hybridRepo,
                    localDao = localDao,
                    storageManager = storageManager,
                    ingestionEngine = ingestionEngine,
                    pageRenderer = pageRenderer,
                    aiService = aiService,
                    prefsRepo = prefsRepo,
                    networkMonitor = NetworkMonitor(app),
                    currentUserId = currentUser?.uid
                )
            }
        }
    )

    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val aiUsageStats by viewModel.aiUsageStats.collectAsStateWithLifecycle()
    val strings = remember(prefs.language) { stringsFor(prefs.language) }
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val subjectsState by viewModel.subjectsState.collectAsStateWithLifecycle()
    val activitiesState by viewModel.activitiesState.collectAsStateWithLifecycle()
    val workspace by viewModel.workspace.collectAsStateWithLifecycle()
    val subjectPdfFiles by viewModel.subjectPdfFiles.collectAsStateWithLifecycle()
    val subjectArtifacts by viewModel.subjectArtifacts.collectAsStateWithLifecycle()
    val subjectFlashcards by viewModel.subjectFlashcards.collectAsStateWithLifecycle()
    val subjectQuizResults by viewModel.subjectQuizResults.collectAsStateWithLifecycle()
    val subjectChatMessages by viewModel.subjectChatMessages.collectAsStateWithLifecycle()

    var showCreateSubjectDialog by remember { mutableStateOf(false) }
    var subjectToEdit by remember { mutableStateOf<StudySubject?>(null) }
    var showPickSubjectForPdf by remember { mutableStateOf(false) }
    var showAiEngineDialog by remember { mutableStateOf(false) }
    var showAccountDialog by remember { mutableStateOf(false) }
    var pendingUploadSubjectId by remember { mutableStateOf<String?>(null) }
    var pendingReplaceTarget by remember { mutableStateOf<PdfFileEntity?>(null) }

    // Zero-permission SAF Multi-PDF Picker
    val multiPdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        val sid = pendingUploadSubjectId ?: workspace.activeSubjectId
        if (!sid.isNullOrBlank() && uris.isNotEmpty()) {
            viewModel.ingestPdfsForSubject(sid, uris)
        }
        pendingUploadSubjectId = null
    }

    // Zero-permission SAF Single-PDF Replacement Picker
    val replacePdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val target = pendingReplaceTarget
        if (target != null && uri != null) {
            viewModel.ingestPdfsForSubject(
                subjectId = target.subjectId,
                uris = listOf(uri),
                replaceFileId = target.id
            )
        }
        pendingReplaceTarget = null
    }

    val subjects = (subjectsState as? DataUiState.Success)?.data.orEmpty()
    val activeSubject = remember(subjects, workspace.activeSubjectId) {
        subjects.firstOrNull { it.id == workspace.activeSubjectId }
    }

    val mergedArtifacts = remember(subjectArtifacts, workspace.localArtifactsCache) {
        if (workspace.localArtifactsCache.isEmpty()) {
            subjectArtifacts
        } else {
            val byMode = LinkedHashMap<String, com.example.data.remote.StudyArtifact>()
            subjectArtifacts.forEach { byMode[it.mode] = it }
            workspace.localArtifactsCache.forEach { (mode, localArt) ->
                if (!byMode.containsKey(mode) || localArt.content.isNotBlank()) {
                    byMode[mode] = localArt
                }
            }
            byMode.values.toList()
        }
    }

    if (activeSubject != null) {
        SubjectWorkspaceScreen(
            subject = activeSubject,
            strings = strings,
            language = prefs.language,
            workspace = workspace,
            pdfFiles = subjectPdfFiles,
            artifacts = mergedArtifacts,
            flashcards = subjectFlashcards,
            quizResults = subjectQuizResults,
            chatMessages = subjectChatMessages,
            isOnline = isOnline,
            selectedModel = prefs.selectedModel,
            aiUsageStats = aiUsageStats,
            onOpenAiEngineClick = { showAiEngineDialog = true },
            onBack = { viewModel.closeSubject() },
            onUploadPdfs = {
                pendingUploadSubjectId = activeSubject.id
                multiPdfPicker.launch(arrayOf("application/pdf"))
            },
            onReplacePdf = { file ->
                pendingReplaceTarget = file
                replacePdfPicker.launch(arrayOf("application/pdf"))
            },
            onRenamePdf = { id, newName -> viewModel.renamePdfFile(id, newName) },
            onReorderPdf = { id, up -> viewModel.reorderPdfFile(activeSubject.id, id, up) },
            onDeletePdf = { file -> viewModel.deletePdfFile(activeSubject.id, file) },
            onSelectPdf = { id, page -> viewModel.selectPdfFile(id, page) },
            onPageChange = { page -> viewModel.goToPage(page) },
            onJumpToCitation = { fileName, page -> viewModel.jumpToCitation(fileName, page) },
            onSelectScopeFile = { viewModel.setScopeFileId(it) },
            onRunPageOcr = { viewModel.runOcrOnCurrentPage() },
            onBuildKnowledgeBase = { viewModel.buildSubjectKnowledgeBase() },
            onSelectStudyMode = { viewModel.selectStudyMode(it) },
            onGenerateStudyMode = { focus, count -> viewModel.generateActiveStudyMode(focus, count) },
            onSubmitWhiteboardTurn = { idx, slide, input, isQ ->
                viewModel.submitWhiteboardStudentTurn(idx, slide, input, isQ)
            },
            onConsumeLatestProfessorReplyEvent = { viewModel.consumeLatestProfessorReplyEvent() },
            onSelectQuizAnswer = { qid, ans -> viewModel.setQuizAnswer(qid, ans) },
            onSubmitQuiz = { viewModel.submitActiveQuiz() },
            onResetQuiz = { viewModel.resetQuiz() },
            onToggleFlashcardMastery = { card, m -> viewModel.toggleFlashcardMastery(card, m) },
            onSendTutorQuestion = { viewModel.sendTutorQuestion(it) },
            onSetSelectedSnippet = { viewModel.setSelectedSnippet(it) },
            onDismissBanner = { viewModel.dismissBanner() }
        )
    } else {
        HomeDashboardScreen(
            strings = strings,
            subjectsState = subjectsState,
            activitiesState = activitiesState,
            isOnline = isOnline,
            isDarkTheme = isDarkTheme,
            selectedModel = prefs.selectedModel,
            aiUsageStats = aiUsageStats,
            ingestionProgress = workspace.ingestionProgress,
            statusBanner = workspace.statusBannerMessage,
            onDismissBanner = { viewModel.dismissBanner() },
            onOpenAiEngineClick = { showAiEngineDialog = true },
            onOpenSubject = { viewModel.openSubject(it.id) },
            onAddSubjectClick = { showCreateSubjectDialog = true },
            onAddPdfsToExistingClick = { showPickSubjectForPdf = true },
            onEditSubject = { subjectToEdit = it },
            onDeleteSubject = { viewModel.deleteSubject(it.id) },
            onToggleTheme = { viewModel.toggleTheme(isDarkTheme) },
            onToggleLanguage = { viewModel.toggleLanguage() },
            isSignedIn = currentUser != null,
            onOpenAccountClick = { showAccountDialog = true }
        )
    }

    if (showAccountDialog) {
        AccountSignInDialog(
            strings = strings,
            language = prefs.language,
            currentUser = currentUser,
            onAuthSuccess = onAuthSuccess,
            onSignOut = {
                signOutUser(
                    credentialManager = credentialManager,
                    scope = scope,
                    onSignOutComplete = onSignedOut
                )
            },
            onDismiss = { showAccountDialog = false }
        )
    }

    if (showAiEngineDialog) {
        AiModelAndUsageDialog(
            strings = strings,
            language = prefs.language,
            selectedModel = prefs.selectedModel,
            usageStats = aiUsageStats,
            customApiKey = prefs.customGeminiApiKey,
            onSaveApiKey = { viewModel.saveCustomGeminiApiKey(it) },
            onTestApiKey = { viewModel.testCustomGeminiApiKey(it) },
            onSelectModel = { viewModel.selectGeminiModel(it) },
            onResetUsage = { viewModel.resetAiUsageStats() },
            onDismiss = { showAiEngineDialog = false }
        )
    }

    if (showCreateSubjectDialog) {
        SubjectEditorDialog(
            strings = strings,
            onDismiss = { showCreateSubjectDialog = false },
            onConfirm = { title, desc, colorIdx, iconKey ->
                showCreateSubjectDialog = false
                viewModel.createSubject(title, desc, colorIdx, iconKey) { createdId ->
                    viewModel.openSubject(createdId)
                }
            }
        )
    }

    subjectToEdit?.let { editing ->
        SubjectEditorDialog(
            strings = strings,
            existing = editing,
            onDismiss = { subjectToEdit = null },
            onConfirm = { title, desc, colorIdx, iconKey ->
                viewModel.updateSubjectMetadata(editing.id, title, desc, colorIdx, iconKey)
                subjectToEdit = null
            }
        )
    }

    if (showPickSubjectForPdf) {
        PickSubjectForPdfDialog(
            strings = strings,
            subjects = subjects,
            onDismiss = { showPickSubjectForPdf = false },
            onSubjectPicked = { picked ->
                showPickSubjectForPdf = false
                pendingUploadSubjectId = picked.id
                multiPdfPicker.launch(arrayOf("application/pdf"))
            }
        )
    }
}
