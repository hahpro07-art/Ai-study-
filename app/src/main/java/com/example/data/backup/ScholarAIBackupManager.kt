package com.example.data.backup

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.core.CloudBackupPreferences
import com.example.core.PreferencesRepository
import com.example.data.local.StudyLocalDatabase
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class BackgroundBackupOutcome {
    SUCCESS,
    SKIPPED_NOT_APPLICABLE,
    RETRYABLE_FAILURE,
    AUTH_OR_PERMANENT_FAILURE
}

/**
 * Central coordinator for ScholarAI Google Account identity binding, Google Drive personal backup
 * (primary), optional Microsoft OneDrive destination (secondary), automatic WorkManager sync,
 * backup history inspection, and safe transactional restoration.
 */
class ScholarAIBackupManager private constructor(
    private val appContext: Context
) {
    companion object {
        private const val TAG = "ScholarAI_BackupMgr"

        @Volatile
        private var INSTANCE: ScholarAIBackupManager? = null

        fun getInstance(context: Context): ScholarAIBackupManager =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: ScholarAIBackupManager(context.applicationContext).also { INSTANCE = it }
            }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val operationMutex = Mutex()
    private val prefsRepo = PreferencesRepository(appContext)
    private val database: StudyLocalDatabase by lazy { StudyLocalDatabase.getInstance(appContext) }
    private val collector: BackupCollector by lazy { BackupCollector(appContext, database, prefsRepo) }
    private val uploader: BackupUploader by lazy { BackupUploader(appContext) }
    private val restorer: BackupRestorer by lazy { BackupRestorer(appContext, database, prefsRepo) }
    private val googleDriveProvider: GoogleDriveBackupProvider by lazy { GoogleDriveBackupProvider(appContext) }
    private val oneDriveProvider: OneDriveBackupProvider by lazy { OneDriveBackupProvider() }

    private val liveAuthUser = MutableStateFlow<FirebaseUser?>(runCatching { Firebase.auth.currentUser }.getOrNull())
    private val liveProgress = MutableStateFlow(BackupProgress())
    private val liveSnapshots = MutableStateFlow<List<BackupSnapshotEntry>>(emptyList())
    private val liveLoadingHistory = MutableStateFlow(false)
    private val liveNeedsDriveReauth = MutableStateFlow(false)
    private val liveAccountSwitchNotice = MutableStateFlow<AccountSwitchNotice?>(null)
    private val changes = BackupChanges(appContext.getSharedPreferences("backup_changes", Context.MODE_PRIVATE))
    private val livePendingLocalChanges = MutableStateFlow(liveAuthUser.value?.uid?.let(changes::pending) == true)

    private data class LiveOverlayState(
        val user: FirebaseUser?,
        val progress: BackupProgress,
        val snapshots: List<BackupSnapshotEntry>,
        val isLoadingHistory: Boolean,
        val needsDriveReauth: Boolean,
        val accountSwitchNotice: AccountSwitchNotice?,
        val hasPendingLocalChanges: Boolean
    )

    private val overlayFlow = combine(
        liveAuthUser,
        liveProgress,
        liveSnapshots,
        liveLoadingHistory,
        liveNeedsDriveReauth
    ) { user, prog, snaps, loading, reauth ->
        LiveOverlayState(user, prog, snaps, loading, reauth, null, false)
    }.combine(liveAccountSwitchNotice) { base, switchNotice ->
        base.copy(accountSwitchNotice = switchNotice)
    }.combine(livePendingLocalChanges) { base, dirty ->
        base.copy(hasPendingLocalChanges = dirty)
    }

    val uiState: StateFlow<CloudBackupUiState> = combine(
        prefsRepo.preferencesFlow,
        overlayFlow
    ) { prefs, overlay ->
        val user = overlay.user
        val cb = prefs.cloudBackup
        CloudBackupUiState(
            isSignedIn = user != null,
            firebaseUid = user?.uid.orEmpty(),
            userEmail = user?.email?.takeIf { it.isNotBlank() } ?: prefs.accountIdentity.lastAccountEmail,
            userDisplayName = user?.displayName?.takeIf { it.isNotBlank() } ?: prefs.accountIdentity.lastAccountDisplayName,
            userPhotoUrl = user?.photoUrl?.toString()?.takeIf { it.isNotBlank() } ?: prefs.accountIdentity.lastAccountPhotoUrl,
            primaryProvider = CloudBackupProviderType.fromKey(cb.primaryProvider),
            googleDriveConnected = user != null && cb.googleDriveConnected,
            googleDriveEmail = cb.googleDriveEmail.ifBlank { user?.email.orEmpty() },
            googleDriveNeedsReauth = overlay.needsDriveReauth || cb.lastBackupStatus == "NEEDS_REAUTH",
            autoBackupEnabled = cb.autoBackupEnabled,
            wifiOnly = cb.wifiOnly,
            frequency = BackupFrequency.fromKey(cb.frequencyKey),
            lastBackupAtMillis = cb.lastBackupAtMillis,
            lastBackupSizeBytes = cb.lastBackupSizeBytes,
            lastBackupDocumentCount = cb.lastBackupDocumentCount,
            lastBackupStatus = cb.lastBackupStatus,
            lastBackupError = cb.lastBackupError,
            progress = overlay.progress,
            availableSnapshots = overlay.snapshots,
            isLoadingHistory = overlay.isLoadingHistory,
            oneDriveConnected = cb.oneDriveConnected && OneDriveBackupProvider.hasActiveMicrosoftToken(),
            oneDriveEmail = cb.oneDriveEmail,
            oneDriveConfigured = OneDriveBackupProvider.hasActiveMicrosoftToken(),
            accountSwitchNotice = overlay.accountSwitchNotice,
            hasPendingLocalChanges = overlay.hasPendingLocalChanges,
            initialRestorePending = user != null && cb.googleDriveConnected && cb.initialRestoreDoneForUid != user.uid
        )
    }.stateIn(
        scope = scope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = CloudBackupUiState()
    )

    /**
     * Synchronizes Firebase Auth state with persistent identity preferences and protects against
     * accidental cross-account local data leakage when a different Google account signs in.
     */
    suspend fun onAuthUserChanged(
        user: FirebaseUser?,
        claimLocalOwnershipAndSync: suspend (String) -> Unit
    ): DriveAuthOutcome.NeedsUserConsent? {
        liveAuthUser.value = user
        livePendingLocalChanges.value = user?.uid?.let(changes::pending) == true
        if (user == null) {
            GoogleDriveAuthManager.clearCachedToken()
            liveAccountSwitchNotice.value = null
            liveSnapshots.value = emptyList()
            return null
        }

        val uid = user.uid
        val email = user.email.orEmpty()
        val displayName = user.displayName.orEmpty()
        val photoUrl = user.photoUrl?.toString().orEmpty()
        val prefs = prefsRepo.getPreferencesNow()
        val existingOwner = prefs.accountIdentity.localDataOwnerUid

        if (existingOwner.isBlank() || existingOwner == uid) {
            liveAccountSwitchNotice.value = null
            prefsRepo.recordAuthenticatedUser(
                uid = uid,
                email = email,
                displayName = displayName,
                photoUrl = photoUrl,
                claimLocalOwnershipIfUnassigned = true
            )
            if (prefs.cloudBackup.initialRestoreDoneForUid != uid) {
                BackupScheduler.cancelAllScheduledBackups(appContext)
            }
            // An existing account can already have the Drive permission on a different device.
            // Obtain a token for this Firebase user's Google email, without copying credentials.
            var consent: DriveAuthOutcome.NeedsUserConsent? = null
            if (prefs.cloudBackup.driveAutoConnectDisabledForUid != uid &&
                !com.example.data.remote.AccountDeletion.started(appContext, uid)) {
                when (val outcome = GoogleDriveAuthManager.requestDriveAuthorization(appContext)) {
                    is DriveAuthOutcome.Authorized -> finalizeGoogleDriveConnected(user)
                    is DriveAuthOutcome.NeedsUserConsent -> {
                        liveNeedsDriveReauth.value = true
                        // A new device can complete the Google consent prompt directly from sign-in.
                        // Established devices use the explicit reconnect button if permission was revoked.
                        if (prefs.cloudBackup.initialRestoreDoneForUid != uid) consent = outcome
                    }
                    is DriveAuthOutcome.Failed -> {
                        liveNeedsDriveReauth.value = true
                    }
                }
            }
            // Do not let Firestore's metadata-only subject rows decide whether Drive restore is needed.
            // The initial restore has already been attempted (or explicitly requires Google consent).
            runCatching { claimLocalOwnershipAndSync(uid) }
                .onFailure { if (it is CancellationException) throw it else Log.w(TAG, "Local ownership sync warning: ${it.javaClass.simpleName}") }
            return consent
        } else {
            // Different Google account signed in on a device that already holds another account's local study data!
            // Block automatic backup until the user explicitly chooses Restore or Claim Local Data.
            Log.w(TAG, "Account switch detected: previous owner=${existingOwner.take(6)}..., new uid=${uid.take(6)}...")
            prefsRepo.recordAuthenticatedUser(
                uid = uid,
                email = email,
                displayName = displayName,
                photoUrl = photoUrl,
                claimLocalOwnershipIfUnassigned = false
            )
            // Clear cached Drive folder IDs from the previous Google account so Drive never cross-links
            prefsRepo.updateGoogleDriveConnection(connected = false, email = "", clearFolderIds = true)
            GoogleDriveAuthManager.clearCachedToken()
            BackupScheduler.cancelAllScheduledBackups(appContext)
            liveAccountSwitchNotice.value = AccountSwitchNotice(
                previousOwnerUid = existingOwner,
                newSignedInUid = uid,
                newAccountEmail = email.ifBlank { displayName }
            )
            return null
        }
    }

    suspend fun onUserSignedOut() {
        BackupScheduler.cancelAllScheduledBackups(appContext)
        GoogleDriveAuthManager.clearCachedToken()
        oneDriveProvider.disconnect()
        prefsRepo.recordExplicitSignOut()
        liveAuthUser.value = null
        liveSnapshots.value = emptyList()
        liveNeedsDriveReauth.value = false
        liveAccountSwitchNotice.value = null
        liveProgress.value = BackupProgress()
    }

    fun acknowledgeAccountSwitchAndClaimLocal(onClaimed: suspend (String) -> Unit) {
        val user = liveAuthUser.value ?: Firebase.auth.currentUser ?: return
        scope.launch {
            prefsRepo.setLocalDataOwnerUid(user.uid)
            runCatching { onClaimed(user.uid) }
            liveAccountSwitchNotice.value = null
        }
    }

    fun dismissAccountSwitchNotice() {
        liveAccountSwitchNotice.value = null
    }

    /**
     * Begins Google Drive personal backup authorization strictly SEPARATE from Google Sign-In.
     * Requests ONLY `https://www.googleapis.com/auth/drive.file`.
     */
    suspend fun beginGoogleDriveConnect(context: Context): DriveAuthOutcome {
        val user = Firebase.auth.currentUser
        if (user == null) {
            return DriveAuthOutcome.Failed(
                errorMessageAr = "يرجى تسجيل الدخول بحساب Google أولاً قبل ربط Google Drive.",
                errorMessageEn = "Please sign in with your Google account first before connecting Google Drive."
            )
        }
        val outcome = GoogleDriveAuthManager.requestDriveAuthorization(context)
        if (outcome is DriveAuthOutcome.Authorized) {
            prefsRepo.setDriveAutoConnectDisabledForUid(null)
            finalizeGoogleDriveConnected(user)
        } else if (outcome is DriveAuthOutcome.Failed) {
            prefsRepo.recordBackupRunStatus(
                status = "ERROR",
                errorMessage = outcome.errorMessageEn
            )
        }
        return outcome
    }

    fun completeGoogleDriveConsent(context: Context, resultData: Intent?) {
        val user = Firebase.auth.currentUser ?: return
        val outcome = GoogleDriveAuthManager.handleAuthorizationActivityResult(context, resultData)
        scope.launch {
            when (outcome) {
                is DriveAuthOutcome.Authorized -> {
                    if (Firebase.auth.currentUser?.uid != user.uid) return@launch
                    prefsRepo.setDriveAutoConnectDisabledForUid(null)
                    finalizeGoogleDriveConnected(user)
                }
                is DriveAuthOutcome.Failed -> {
                    liveNeedsDriveReauth.value = true
                    if (resultData == null) prefsRepo.setDriveAutoConnectDisabledForUid(user.uid)
                    prefsRepo.recordBackupRunStatus(
                        status = "ERROR",
                        errorMessage = outcome.errorMessageEn
                    )
                }
                is DriveAuthOutcome.NeedsUserConsent -> Unit
            }
        }
    }

    private suspend fun finalizeGoogleDriveConnected(user: FirebaseUser) {
        if (Firebase.auth.currentUser?.uid != user.uid ||
            com.example.data.remote.AccountDeletion.started(appContext, user.uid)) return
        liveNeedsDriveReauth.value = false
        prefsRepo.updateGoogleDriveConnection(
            connected = true,
            email = user.email.orEmpty(),
            clearFolderIds = false
        )
        initializeDriveForAccount(user)
    }

    private suspend fun scheduleAfterVerifiedInitialization(user: FirebaseUser) {
        val cb = prefsRepo.getPreferencesNow().cloudBackup
        if (Firebase.auth.currentUser?.uid != user.uid || cb.initialRestoreDoneForUid != user.uid) return
        BackupScheduler.syncPeriodicBackupSchedule(
            context = appContext, enabled = cb.autoBackupEnabled,
            frequency = BackupFrequency.fromKey(cb.frequencyKey), wifiOnly = cb.wifiOnly
        )
    }

    /**
     * Fail closed: only a successfully read manifest (including proven absence) allows upload.
     * A new device may already have subject names from Firebase yet zero local documents.
     */
    private suspend fun legacySources(user: FirebaseUser, sources: List<GoogleDriveBackupProvider.BackupSource>? = null) = googleDriveProvider.verifiedLegacySources(
        user.uid, user.email.orEmpty(),
        user.isEmailVerified && user.providerData.any { it.providerId == "google.com" &&
            LegacyBackupPolicy.sameAccount(user.email.orEmpty(), it.email.orEmpty()) },
        sources
    )

    private fun visibleSnapshots(current: BackupManifest?, legacy: List<GoogleDriveBackupProvider.BackupSource>) =
        (current?.allAvailableSnapshots().orEmpty() + legacy.flatMap { source ->
            source.manifest.allAvailableSnapshots().map { it.copy(slot = "legacy", label = "Legacy backup / نسخة قديمة" +
                it.label.takeIf(String::isNotBlank)?.let { label -> " — $label" }.orEmpty()) }
        }).distinctBy { it.snapshotId }.sortedByDescending { it.createdAtMillis }

    private suspend fun initializeDriveForAccount(user: FirebaseUser) = operationMutex.withLock {
        if (Firebase.auth.currentUser?.uid != user.uid || liveAccountSwitchNotice.value != null) return@withLock
        val prefs = prefsRepo.getPreferencesNow()
        val cb = prefs.cloudBackup
        if (!cb.googleDriveConnected || prefs.accountIdentity.localDataOwnerUid.let { it.isNotBlank() && it != user.uid } ||
            com.example.data.remote.AccountDeletion.started(appContext, user.uid)) return@withLock
        try {
            liveProgress.value = BackupProgress(BackupState.RESTORING, 0.01f,
                "جارٍ البحث عن نسخ حسابك في Google Drive...", "Finding your Google Drive backups...")
            // Discovery and restore are read-only: do not create or mutate a destination
            // until a new backup is actually uploaded.
            val discovered = googleDriveProvider.discoverSources()
            val currentSource = discovered.filter { it.manifest.firebaseUid == user.uid }
                .maxByOrNull { it.manifest.updatedAtMillis }
            val manifest = currentSource?.manifest
            check(Firebase.auth.currentUser?.uid == user.uid)
            val legacy = legacySources(user, discovered)
            liveSnapshots.value = visibleSnapshots(manifest, legacy)
            val localFiles = database.studyLocalDao().getAllPdfFilesForBackup().filterNot { it.isTrashed }
            val presentCount = localFiles.count { file ->
                val path = BackupCollector.resolveRestoredLocalPath(file.localPath, appContext.filesDir, file.id)
                java.io.File(path).let { it.isFile && it.length() > 0L }
            }
            val deletedSubjects = prefsRepo.getDeletedSubjectIdsNow()
            val deletedPdfs = prefsRepo.getDeletedPdfIdsNow()
            val legacySource = if (LegacyBackupPolicy.mayAutoMigrate(manifest) &&
                deletedSubjects.isEmpty() && deletedPdfs.isEmpty() &&
                (cb.initialRestoreDoneForUid != user.uid || (presentCount == 0 &&
                    database.workspaceLocalDao().getAllChatMessagesForBackup().isEmpty()))) {
                legacy.filter { LegacyBackupPolicy.hasContent(BackupInitializationPolicy.preferredSnapshot(it.manifest)) }
                    .maxByOrNull { BackupInitializationPolicy.preferredSnapshot(it.manifest)?.createdAtMillis ?: 0L }
            } else null
            val restoreManifest = legacySource?.manifest ?: manifest
            val candidate = restoreManifest?.let(BackupInitializationPolicy::preferredSnapshot)
            val shouldRestore = legacySource != null || candidate != null && BackupInitializationPolicy.shouldRestore(
                cb.initialRestoreDoneForUid == user.uid, localFiles.size, presentCount,
                deletedSubjects.isNotEmpty() || deletedPdfs.isNotEmpty(), candidate
            )
            if (shouldRestore && candidate != null && restoreManifest != null) {
                // Revoke the old initialization marker too, to repair devices affected by older builds.
                prefsRepo.resetInitialRestoreForUid(user.uid)
                BackupScheduler.cancelAllScheduledBackups(appContext)
                liveProgress.value = BackupProgress(BackupState.RESTORING, 0.04f,
                    "جارٍ استعادة بيانات حسابك من Google Drive", "Restoring your account from Google Drive")
                if (legacySource != null) googleDriveProvider.verifyLegacyFiles(legacySource, candidate)
                val result = restorer.restoreSnapshot(
                    provider = googleDriveProvider, manifest = restoreManifest, snapshot = candidate,
                    strategy = ConflictResolutionStrategy.KEEP_NEWER,
                    onProgress = { prog -> liveProgress.value = prog },
                    folderIds = legacySource?.folders ?: currentSource?.folders?.let { googleDriveProvider.readRestoreFolders(it) }
                        ?: RemoteFolderIds(), localDeletedSubjectIds = deletedSubjects, localDeletedPdfIds = deletedPdfs,
                    isAuthorized = { Firebase.auth.currentUser?.uid == user.uid },
                    legacyTargetUid = user.uid.takeIf { legacySource != null },
                    verifyLegacyAsset = if (legacySource != null) { asset ->
                        googleDriveProvider.verifyOwnedLegacyFile(asset.remoteFileId, asset.fileName)
                    } else null
                )
                check(BackupInitializationPolicy.restoreVerified(result)) {
                    result.errorMessageEn.ifBlank { "Restore incomplete: missing or corrupted documents" }
                }
                check(Firebase.auth.currentUser?.uid == user.uid)
                prefsRepo.setLocalDataOwnerUid(user.uid)
                livePendingLocalChanges.value = false
            }
            // A null manifest is safe only after successful, authenticated discovery above.
            prefsRepo.markInitialRestoreDoneForUid(user.uid)
            if (!shouldRestore) liveProgress.value = BackupProgress()
            val latest = restoreManifest?.latestSnapshot
            prefsRepo.recordBackupRunStatus(
                status = if (latest == null) "CONNECTED" else "SUCCESS",
                timestampMillis = latest?.createdAtMillis,
                sizeBytes = latest?.totalBackupBytes,
                documentCount = latest?.documentCount,
                snapshotId = latest?.snapshotId,
                errorMessage = ""
            )
            scheduleAfterVerifiedInitialization(user)
            // First-ever backup is safe only when Drive positively has no snapshot and the device has real data.
            if (legacySource != null || latest == null && (presentCount > 0 || database.workspaceLocalDao().getAllChatMessagesForBackup().isNotEmpty())) {
                val options = prefsRepo.getPreferencesNow().cloudBackup
                if (options.autoBackupEnabled && BackupFrequency.fromKey(options.frequencyKey) != BackupFrequency.MANUAL_ONLY) {
                    BackupScheduler.enqueueImmediateBackup(appContext, wifiOnly = options.wifiOnly, reason = "initial_connect")
                }
            }
        } catch (e: CancellationException) {
            liveProgress.value = BackupProgress()
            throw e
        } catch (e: Exception) {
            if (Firebase.auth.currentUser?.uid != user.uid) return@withLock
            prefsRepo.resetInitialRestoreForUid(user.uid)
            BackupScheduler.cancelAllScheduledBackups(appContext)
            liveNeedsDriveReauth.value = e is DriveAuthorizationRequiredException
            prefsRepo.recordBackupRunStatus(
                status = if (liveNeedsDriveReauth.value) "NEEDS_REAUTH" else "RESTORE_REQUIRED",
                errorMessage = e.localizedMessage?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
            )
            liveProgress.value = BackupProgress(BackupState.ERROR, 0f,
                "تعذرت استعادة البيانات: ${e.localizedMessage?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName}",
                "Restore failed: ${e.localizedMessage?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName}")
            Log.w(TAG, "Restore initialization blocked: ${e.javaClass.simpleName}")
        }
    }

    /**
     * Triggers an expedited background backup whenever the user leaves/closes the app
     * and there are unsynced local mutations (including deletions).
     */
    fun onAppBackgrounded() {
        val user = liveAuthUser.value ?: runCatching { Firebase.auth.currentUser }.getOrNull() ?: return
        if (liveAccountSwitchNotice.value != null) return
        if (!livePendingLocalChanges.value) return
        scope.launch {
            val prefs = prefsRepo.getPreferencesNow()
            val owner = prefs.accountIdentity.localDataOwnerUid
            if (owner.isNotBlank() && owner != user.uid) return@launch
            val cb = prefs.cloudBackup
            if (!cb.googleDriveConnected || !cb.autoBackupEnabled || cb.initialRestoreDoneForUid != user.uid) return@launch
            if (BackupFrequency.fromKey(cb.frequencyKey) == BackupFrequency.MANUAL_ONLY) return@launch
            BackupScheduler.enqueueImmediateBackup(
                context = appContext,
                wifiOnly = cb.wifiOnly,
                reason = "app_exit",
                replaceExisting = true,
                expedited = true
            )
        }
    }

    fun disconnectGoogleDrive() {
        scope.launch {
            BackupScheduler.cancelAllScheduledBackups(appContext)
            googleDriveProvider.disconnect()
            prefsRepo.updateGoogleDriveConnection(connected = false, email = "", clearFolderIds = false)
            prefsRepo.setDriveAutoConnectDisabledForUid(liveAuthUser.value?.uid)
            liveNeedsDriveReauth.value = false
            liveSnapshots.value = emptyList()
            liveProgress.value = BackupProgress()
        }
    }

    fun setAutoBackupEnabled(enabled: Boolean) {
        scope.launch {
            prefsRepo.setBackupOptions(autoBackupEnabled = enabled)
            val cb = prefsRepo.getPreferencesNow().cloudBackup
            if (cb.googleDriveConnected && cb.initialRestoreDoneForUid == liveAuthUser.value?.uid) {
                BackupScheduler.syncPeriodicBackupSchedule(
                    context = appContext,
                    enabled = enabled,
                    frequency = BackupFrequency.fromKey(cb.frequencyKey),
                    wifiOnly = cb.wifiOnly
                )
            }
        }
    }

    fun setWifiOnly(wifiOnly: Boolean) {
        scope.launch {
            prefsRepo.setBackupOptions(wifiOnly = wifiOnly)
            val cb = prefsRepo.getPreferencesNow().cloudBackup
            if (cb.googleDriveConnected && cb.initialRestoreDoneForUid == liveAuthUser.value?.uid) {
                BackupScheduler.syncPeriodicBackupSchedule(
                    context = appContext,
                    enabled = cb.autoBackupEnabled,
                    frequency = BackupFrequency.fromKey(cb.frequencyKey),
                    wifiOnly = wifiOnly
                )
            }
        }
    }

    fun setBackupFrequency(frequency: BackupFrequency) {
        scope.launch {
            prefsRepo.setBackupOptions(frequencyKey = frequency.key)
            val cb = prefsRepo.getPreferencesNow().cloudBackup
            if (cb.googleDriveConnected && cb.initialRestoreDoneForUid == liveAuthUser.value?.uid) {
                BackupScheduler.syncPeriodicBackupSchedule(
                    context = appContext,
                    enabled = cb.autoBackupEnabled,
                    frequency = frequency,
                    wifiOnly = cb.wifiOnly
                )
            }
        }
    }

    fun notifyImportantDataChanged() {
        val user = liveAuthUser.value ?: runCatching { Firebase.auth.currentUser }.getOrNull() ?: return
        if (liveAccountSwitchNotice.value != null) return
        val alternate = changes.mark(user.uid)
        livePendingLocalChanges.value = true
        scope.launch {
            val prefs = prefsRepo.getPreferencesNow()
            val owner = prefs.accountIdentity.localDataOwnerUid
            if (owner.isNotBlank() && owner != user.uid) return@launch
            val cb = prefs.cloudBackup
            if (!cb.googleDriveConnected || !cb.autoBackupEnabled || cb.initialRestoreDoneForUid != user.uid) return@launch
            if (BackupFrequency.fromKey(cb.frequencyKey) == BackupFrequency.ON_CHANGES) {
                BackupScheduler.scheduleDebouncedChangeBackup(appContext, wifiOnly = cb.wifiOnly, alternate = alternate)
            }
        }
    }

    fun refreshBackupHistory() {
        scope.launch {
            operationMutex.withLock { refreshBackupHistoryInternal() }
        }
    }

    fun editSnapshot(id: String, label: String?, done: (Boolean) -> Unit) {
        scope.launch {
            val success = try {
                operationMutex.withLock {
                    val uid = requireNotNull(Firebase.auth.currentUser?.uid)
                    val cb = prefsRepo.getPreferencesNow().cloudBackup
                    check(cb.googleDriveConnected)
                    val folders = googleDriveProvider.ensureBackupFolderStructure(cb.toRemoteFolderIds()).getOrThrow()
                    val manifest = requireNotNull(googleDriveProvider.readManifest(folders).getOrThrow())
                    check(manifest.firebaseUid == uid)
                    val updated = manifest.editSnapshot(id, label)
                    check(Firebase.auth.currentUser?.uid == uid)
                    googleDriveProvider.writeManifest(folders, updated).getOrThrow()
                    liveSnapshots.value = updated.allAvailableSnapshots()
                    if (label == null) googleDriveProvider.removeExpiredBackupFiles(folders, manifest, updated)
                }
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e is DriveAuthorizationRequiredException) liveNeedsDriveReauth.value = true
                false
            }
            kotlinx.coroutines.withContext(Dispatchers.Main) { done(success) }
        }
    }

    private suspend fun refreshBackupHistoryInternal(): List<BackupSnapshotEntry> {
        val user = Firebase.auth.currentUser ?: return emptyList()
        val prefs = prefsRepo.getPreferencesNow()
        val cb = prefs.cloudBackup
        if (!cb.googleDriveConnected) return emptyList()

        liveLoadingHistory.value = true
        return try {
            val sources = googleDriveProvider.discoverSources()
            val manifest = sources.filter { it.manifest.firebaseUid == user.uid }
                .maxByOrNull { it.manifest.updatedAtMillis }?.manifest
            val list = visibleSnapshots(manifest, legacySources(user, sources))
            check(Firebase.auth.currentUser?.uid == user.uid)
            liveSnapshots.value = list
            if (manifest?.latestSnapshot != null && cb.lastBackupAtMillis == 0L &&
                cb.initialRestoreDoneForUid == user.uid && liveProgress.value.state != BackupState.ERROR) {
                val latest = manifest.latestSnapshot
                prefsRepo.recordBackupRunStatus(
                    status = "SUCCESS",
                    timestampMillis = latest.createdAtMillis,
                    sizeBytes = latest.totalBackupBytes,
                    documentCount = latest.documentCount,
                    snapshotId = latest.snapshotId,
                    errorMessage = ""
                )
            }
            list
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (Firebase.auth.currentUser?.uid == user.uid) {
                if (e is DriveAuthorizationRequiredException) liveNeedsDriveReauth.value = true
                val detail = e.localizedMessage?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
                prefsRepo.recordBackupRunStatus(status = if (liveNeedsDriveReauth.value) "NEEDS_REAUTH" else "RESTORE_REQUIRED",
                    errorMessage = detail)
            }
            Log.w(TAG, "Refresh backup history warning (${user.uid.take(6)}): ${e.javaClass.simpleName}")
            liveSnapshots.value
        } finally {
            liveLoadingHistory.value = false
        }
    }

    fun runManualBackupNow(onComplete: (BackupRunResult) -> Unit = {}) {
        scope.launch {
            val result = executeBackupInternal(isBackground = false)
            onComplete(result)
        }
    }

    suspend fun executeScheduledBackgroundBackup(reason: String): BackgroundBackupOutcome {
        val user = runCatching { Firebase.auth.currentUser }.getOrNull()
            ?: return BackgroundBackupOutcome.SKIPPED_NOT_APPLICABLE
        val prefs = prefsRepo.getPreferencesNow()
        val owner = prefs.accountIdentity.localDataOwnerUid
        if (owner.isNotBlank() && owner != user.uid) {
            Log.w(TAG, "Skipping background backup ($reason): local owner differs from active Firebase user.")
            return BackgroundBackupOutcome.AUTH_OR_PERMANENT_FAILURE
        }
        if (!prefs.cloudBackup.googleDriveConnected || prefs.cloudBackup.initialRestoreDoneForUid != user.uid ||
            !prefs.cloudBackup.autoBackupEnabled) {
            return BackgroundBackupOutcome.SKIPPED_NOT_APPLICABLE
        }
        val result = executeBackupInternal(isBackground = true, reason = reason, expectedUid = user.uid)
        return when {
            result.success -> BackgroundBackupOutcome.SUCCESS
            liveNeedsDriveReauth.value -> BackgroundBackupOutcome.AUTH_OR_PERMANENT_FAILURE
            else -> BackgroundBackupOutcome.RETRYABLE_FAILURE
        }
    }

    private suspend fun executeBackupInternal(isBackground: Boolean, reason: String = "manual", expectedUid: String? = null): BackupRunResult = operationMutex.withLock {
        val user = runCatching { Firebase.auth.currentUser }.getOrNull()
        if (user == null) {
            return@withLock BackupRunResult(
                success = false,
                errorMessageAr = "يرجى تسجيل الدخول بحساب Google أولاً.",
                errorMessageEn = "Please sign in with Google first."
            )
        }
        if (com.example.data.remote.AccountDeletion.started(appContext, user.uid)) {
            return@withLock BackupRunResult(false, errorMessageAr = "حذف الحساب قيد التنفيذ", errorMessageEn = "Account deletion in progress")
        }
        val prefs = prefsRepo.getPreferencesNow()
        val owner = prefs.accountIdentity.localDataOwnerUid
        if (owner.isNotBlank() && owner != user.uid) {
            return@withLock BackupRunResult(
                success = false,
                errorMessageAr = "توجد بيانات محلية لحساب آخر. اختر استعادة نسخة حسابك أو دمج البيانات المحلية أولاً.",
                errorMessageEn = "Local data belongs to a different account. Restore your cloud backup or claim local data first."
            )
        }
        val cb = prefs.cloudBackup
        if (!cb.googleDriveConnected) {
            return@withLock BackupRunResult(
                success = false,
                errorMessageAr = "Google Drive غير متصل بعد.",
                errorMessageEn = "Google Drive is not connected yet."
            )
        }

        if (cb.initialRestoreDoneForUid != user.uid || liveNeedsDriveReauth.value) {
            return@withLock BackupRunResult(false,
                errorMessageAr = "أكمل استعادة حسابك أولاً لحماية النسخة الاحتياطية.",
                errorMessageEn = "Complete account restoration before creating a backup.")
        }

        if (isBackground) {
            val frequency = BackupFrequency.fromKey(cb.frequencyKey)
            if (expectedUid != user.uid || !cb.autoBackupEnabled || frequency == BackupFrequency.MANUAL_ONLY ||
                (reason == "change_debounced" && frequency != BackupFrequency.ON_CHANGES) ||
                (reason in setOf("app_exit", "change_debounced") && !changes.pending(user.uid))) {
                return@withLock BackupRunResult(success = true)
            }
        }
        val revision = changes.begin(user.uid, rotate = reason == "change_debounced")
        try {
            liveProgress.value = BackupProgress(
                state = BackupState.COLLECTING,
                fraction = 0.05f,
                messageAr = "جارٍ جمع بياناتك ومستنداتك ومحادثاتك...",
                messageEn = "Collecting your subjects, PDFs, notes, and conversations..."
            )
            val collected = collector.collectAll(firebaseUid = user.uid)
            val deletedSubjectIds = prefsRepo.getDeletedSubjectIdsNow()
            val deletedPdfIds = prefsRepo.getDeletedPdfIdsNow()

            val runResult = uploader.performIncrementalBackup(
                provider = googleDriveProvider,
                cachedFolderIds = cb.toRemoteFolderIds(),
                firebaseUid = user.uid,
                userEmail = user.email.orEmpty(),
                collected = collected,
                onFolderIdsResolved = { resolved -> persistFolderIds(resolved) },
                onProgress = { prog -> liveProgress.value = prog },
                deletedSubjectIds = deletedSubjectIds,
                deletedPdfIds = deletedPdfIds
            )

            if (runResult.success && runResult.snapshot != null) {
                if (Firebase.auth.currentUser?.uid != user.uid) return@withLock BackupRunResult(false)
                liveNeedsDriveReauth.value = false
                livePendingLocalChanges.value = changes.finish(user.uid, revision)
                prefsRepo.recordBackupRunStatus(
                    status = "SUCCESS",
                    timestampMillis = runResult.snapshot.createdAtMillis,
                    sizeBytes = runResult.snapshot.totalBackupBytes,
                    documentCount = runResult.snapshot.documentCount,
                    snapshotId = runResult.snapshot.snapshotId,
                    errorMessage = ""
                )
                // Optional secondary mirror to OneDrive ONLY if explicitly connected by user with Microsoft OAuth
                if (cb.oneDriveConnected && OneDriveBackupProvider.hasActiveMicrosoftToken()) {
                    runCatching {
                        uploader.performIncrementalBackup(
                            provider = oneDriveProvider,
                            cachedFolderIds = RemoteFolderIds(rootFolderId = cb.oneDriveRootFolderId),
                            firebaseUid = user.uid,
                            userEmail = cb.oneDriveEmail,
                            collected = collected,
                            onFolderIdsResolved = { ids ->
                                prefsRepo.updateOneDriveConnection(
                                    connected = true,
                                    email = cb.oneDriveEmail,
                                    rootFolderId = ids.rootFolderId
                                )
                            },
                            onProgress = {}
                        )
                    }.onFailure {
                        Log.w(TAG, "Optional OneDrive mirror failed safely (Google Drive backup succeeded): ${it.javaClass.simpleName}")
                    }
                }
                if (!isBackground) {
                    refreshBackupHistoryInternal()
                }
            } else {
                val isReauth = runResult.errorMessageEn.contains("authorization", ignoreCase = true) ||
                    runResult.errorMessageEn.contains("reconnect", ignoreCase = true)
                if (isReauth) liveNeedsDriveReauth.value = true
                liveProgress.value = BackupProgress(
                    state = BackupState.ERROR,
                    fraction = 0f,
                    messageAr = runResult.errorMessageAr,
                    messageEn = runResult.errorMessageEn
                )
                prefsRepo.recordBackupRunStatus(
                    status = if (isReauth) "NEEDS_REAUTH" else "ERROR",
                    errorMessage = runResult.errorMessageEn
                )
            }
            runResult
        } catch (e: CancellationException) {
            liveProgress.value = BackupProgress()
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Backup execution error: ${e.javaClass.simpleName}: ${e.message}")
            val errEn = e.localizedMessage ?: "Backup failed"
            liveProgress.value = BackupProgress(
                state = BackupState.ERROR,
                fraction = 0f,
                messageAr = "فشل النسخ الاحتياطي: $errEn",
                messageEn = "${com.example.core.uiLabel("Backup failed")}: $errEn"
            )
            prefsRepo.recordBackupRunStatus(status = "ERROR", errorMessage = errEn)
            BackupRunResult(success = false, errorMessageAr = errEn, errorMessageEn = errEn)
        }
    }

    fun restoreFromDriveLink(link: String, strategy: ConflictResolutionStrategy) =
        restoreSnapshotInternal(null, strategy, link)

    fun restoreSnapshot(snapshot: BackupSnapshotEntry, strategy: ConflictResolutionStrategy,
        onComplete: (RestoreResult) -> Unit = {}) =
        restoreSnapshotInternal(snapshot, strategy, onComplete = onComplete)

    private fun restoreSnapshotInternal(
        snapshot: BackupSnapshotEntry?,
        strategy: ConflictResolutionStrategy,
        link: String? = null,
        onComplete: (RestoreResult) -> Unit = {}
    ) {
        scope.launch {
            val requestedUid = Firebase.auth.currentUser?.uid
            val result = operationMutex.withLock {
                val user = Firebase.auth.currentUser
                if (user == null || user.uid != requestedUid) {
                    return@withLock RestoreResult(false, errorMessageAr = "يرجى تسجيل الدخول مجددًا.",
                        errorMessageEn = "Please sign in again.")
                }
                liveProgress.value = BackupProgress(BackupState.RESTORING, 0.01f,
                    "جارٍ التحقق من النسخة المختارة...", "Checking the selected backup...")
                val outcome = try {
                    val prefs = prefsRepo.getPreferencesNow()
                    check(!com.example.data.remote.AccountDeletion.started(appContext, user.uid)) {
                        "Account deletion is in progress"
                    }
                    check(prefs.accountIdentity.localDataOwnerUid.let { it.isBlank() || it == user.uid } ||
                        strategy == ConflictResolutionStrategy.REPLACE_LOCAL) { "Cannot merge another account's local data" }
                    // Read the actual selected source first. A legacy restore must not depend on
                    // writable destination folder creation or the current empty manifest.
                    val (source, entry) = if (link != null) {
                        googleDriveProvider.linkedBackup(link, user.email.orEmpty(),
                            user.isEmailVerified && user.providerData.any { it.providerId == "google.com" &&
                                LegacyBackupPolicy.sameAccount(user.email.orEmpty(), it.email.orEmpty()) })
                    } else {
                        val selection = requireNotNull(snapshot)
                        val discovered = googleDriveProvider.discoverSources()
                        val legacy = legacySources(user, discovered)
                        val candidates = if (selection.slot == "legacy") legacy else
                            discovered.filter { it.manifest.firebaseUid == user.uid }
                        val matching = candidates.filter { source ->
                            source.manifest.allAvailableSnapshots().any { LegacyBackupPolicy.matchesSelection(it, selection) }
                        }
                        val chosen = matching.firstOrNull() ?: error("Selected backup is unavailable; refresh the backup list")
                        check(matching.all { it == chosen || LegacyBackupPolicy.equivalentSources(chosen.manifest, it.manifest, selection.snapshotId) }) {
                            "Conflicting copies of the selected backup were found"
                        }
                        chosen to chosen.manifest.allAvailableSnapshots().single { LegacyBackupPolicy.matchesSelection(it, selection) }
                    }
                    val manifest = source.manifest
                    val isLegacy = manifest.firebaseUid != user.uid
                    if (isLegacy || link != null) googleDriveProvider.verifyLegacyFiles(source, entry)
                    check(Firebase.auth.currentUser?.uid == user.uid) { "Account changed during restore" }
                    prefsRepo.resetInitialRestoreForUid(user.uid)
                    BackupScheduler.cancelAllScheduledBackups(appContext)
                    val folders = if (isLegacy) source.folders else
                        googleDriveProvider.readRestoreFolders(source.folders)
                    val restored = restorer.restoreSnapshot(
                        provider = googleDriveProvider,
                        manifest = manifest,
                        snapshot = entry,
                        strategy = strategy,
                        onProgress = { prog -> liveProgress.value = prog },
                        folderIds = folders,
                        localDeletedSubjectIds = prefsRepo.getDeletedSubjectIdsNow(),
                        localDeletedPdfIds = prefsRepo.getDeletedPdfIdsNow(),
                        isAuthorized = { Firebase.auth.currentUser?.uid == user.uid },
                        legacyTargetUid = user.uid.takeIf { isLegacy || link != null },
                        verifyLegacyAsset = if (isLegacy || link != null) { asset ->
                            googleDriveProvider.verifyOwnedLegacyFile(asset.remoteFileId, asset.fileName)
                        } else null
                    )
                    if (BackupInitializationPolicy.restoreVerified(restored) && Firebase.auth.currentUser?.uid == user.uid) {
                        prefsRepo.setLocalDataOwnerUid(user.uid)
                        prefsRepo.markInitialRestoreDoneForUid(user.uid)
                        liveAccountSwitchNotice.value = null
                        livePendingLocalChanges.value = false
                        liveNeedsDriveReauth.value = false
                        prefsRepo.recordBackupRunStatus(status = "SUCCESS", timestampMillis = entry.createdAtMillis,
                            sizeBytes = entry.totalBackupBytes, documentCount = entry.documentCount,
                            snapshotId = entry.snapshotId, errorMessage = "")
                        scheduleAfterVerifiedInitialization(user)
                        if (isLegacy) {
                            val options = prefsRepo.getPreferencesNow().cloudBackup
                            if (options.autoBackupEnabled && BackupFrequency.fromKey(options.frequencyKey) != BackupFrequency.MANUAL_ONLY)
                                BackupScheduler.enqueueImmediateBackup(appContext, wifiOnly = options.wifiOnly, reason = "legacy_restore")
                        }
                    }
                    restored
                } catch (e: CancellationException) {
                    liveProgress.value = BackupProgress()
                    throw e
                } catch (e: Exception) {
                    if (e is DriveAuthorizationRequiredException) liveNeedsDriveReauth.value = true
                    val detail = e.localizedMessage?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
                    RestoreResult(false, errorMessageAr = "تعذرت الاستعادة: $detail", errorMessageEn = detail)
                }
                if (Firebase.auth.currentUser?.uid == user.uid && !BackupInitializationPolicy.restoreVerified(outcome)) {
                    val detail = outcome.errorMessageEn.ifBlank { "Restore incomplete: missing or corrupted documents" }
                    liveProgress.value = BackupProgress(BackupState.ERROR, 0f,
                        outcome.errorMessageAr.ifBlank { "تعذرت الاستعادة: $detail" }, detail)
                    try {
                        prefsRepo.recordBackupRunStatus(
                            status = if (liveNeedsDriveReauth.value) "NEEDS_REAUTH" else "RESTORE_REQUIRED",
                            errorMessage = detail
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "Could not persist restore failure status: ${e.javaClass.simpleName}")
                    }
                }
                outcome
            }
            onComplete(result)
        }
    }

    /**
     * On-demand cloud binary recovery: if a restored [com.example.data.local.PdfFileEntity] is opened
     * in the PDF viewer and its local binary file is missing on disk, attempts to download it
     * automatically from the user's Google Drive `ScholarAI Backup/documents/` folder.
     */
    suspend fun recoverMissingPdfFileFromCloudIfPossible(
        pdfFile: com.example.data.local.PdfFileEntity
    ): java.io.File? = kotlinx.coroutines.withContext(Dispatchers.IO) {
        val filesRoot = appContext.filesDir
        val resolvedPath = BackupCollector.resolveRestoredLocalPath(
            storedPath = pdfFile.localPath,
            filesRoot = filesRoot,
            fallbackFileId = pdfFile.id
        )
        val targetFile = java.io.File(resolvedPath)
        if (targetFile.exists() && targetFile.length() > 16L) {
            if (pdfFile.localPath != targetFile.absolutePath) {
                runCatching { database.studyLocalDao().upsertPdfFile(pdfFile.copy(localPath = targetFile.absolutePath)) }
            }
            return@withContext targetFile
        }

        // Check if file exists under study_pdfs/<id>.<ext>
        val studyPdfsDir = java.io.File(filesRoot, "study_pdfs").apply { if (!exists()) mkdirs() }
        val byIdCandidate = studyPdfsDir.listFiles()?.firstOrNull { f ->
            f.isFile && f.length() > 16L && (
                f.name.startsWith("${pdfFile.id}.", ignoreCase = true) ||
                    f.name.equals(targetFile.name, ignoreCase = true)
                )
        }
        if (byIdCandidate != null) {
            if (pdfFile.localPath != byIdCandidate.absolutePath) {
                runCatching { database.studyLocalDao().upsertPdfFile(pdfFile.copy(localPath = byIdCandidate.absolutePath)) }
            }
            return@withContext byIdCandidate
        }

        val user = runCatching { Firebase.auth.currentUser }.getOrNull() ?: return@withContext null
        val prefs = prefsRepo.getPreferencesNow()
        if (!prefs.cloudBackup.googleDriveConnected && !googleDriveProvider.isAuthorized()) {
            return@withContext null
        }

        runCatching {
            val folderIds = googleDriveProvider.ensureBackupFolderStructure(prefs.cloudBackup.toRemoteFolderIds())
                .getOrNull() ?: return@runCatching null
            persistFolderIds(folderIds)
            val manifest = googleDriveProvider.readManifest(folderIds).getOrNull()
            val expectedName = targetFile.name.ifBlank { "${pdfFile.id}.pdf" }

            val remoteIdFromManifest = manifest?.assetIndex?.values?.firstOrNull { a ->
                a.remoteFileId.isNotBlank() && (
                    a.fileName.equals(expectedName, ignoreCase = true) ||
                        a.relativePath.contains(pdfFile.id, ignoreCase = true)
                    )
            }?.remoteFileId

            val remoteIdToDownload = if (!remoteIdFromManifest.isNullOrBlank()) {
                remoteIdFromManifest
            } else if (folderIds.documentsFolderId.isNotBlank()) {
                val remoteDocs = googleDriveProvider.listFilesInFolder(folderIds.documentsFolderId).getOrDefault(emptyList())
                remoteDocs.firstOrNull { rf ->
                    rf.name.equals(expectedName, ignoreCase = true) ||
                        rf.name.endsWith("_$expectedName", ignoreCase = true) ||
                        rf.name.contains(pdfFile.id, ignoreCase = true) ||
                        (pdfFile.displayName.isNotBlank() && rf.name.endsWith("_${pdfFile.displayName}", ignoreCase = true))
                }?.id
            } else {
                null
            }

            if (!remoteIdToDownload.isNullOrBlank()) {
                val downloadTarget = java.io.File(studyPdfsDir, expectedName)
                googleDriveProvider.downloadFileStreaming(remoteIdToDownload, downloadTarget).getOrThrow()
                if (downloadTarget.exists() && downloadTarget.length() > 16L) {
                    database.studyLocalDao().upsertPdfFile(pdfFile.copy(localPath = downloadTarget.absolutePath))
                    Log.i(TAG, "Recovered missing PDF binary from Google Drive for ${pdfFile.id} (${user.uid.take(6)})")
                    return@runCatching downloadTarget
                }
            }
            null
        }.getOrNull()
    }

    fun connectOneDriveWithToken(accessToken: String, accountEmail: String) {
        scope.launch {
            val cleanToken = accessToken.trim()
            if (cleanToken.isBlank()) return@launch
            OneDriveBackupProvider.setMicrosoftAccessToken(cleanToken)
            prefsRepo.updateOneDriveConnection(
                connected = true,
                email = accountEmail.trim()
            )
        }
    }

    fun disconnectOneDrive() {
        scope.launch {
            oneDriveProvider.disconnect()
            prefsRepo.updateOneDriveConnection(connected = false, email = "", rootFolderId = "")
        }
    }

    private suspend fun persistFolderIds(ids: RemoteFolderIds) {
        prefsRepo.saveGoogleDriveFolderIds(
            rootFolderId = ids.rootFolderId,
            backupsFolderId = ids.backupsFolderId,
            latestFolderId = ids.latestFolderId,
            previousFolderId = ids.previousFolderId,
            documentsFolderId = ids.documentsFolderId,
            attachmentsFolderId = ids.attachmentsFolderId,
            smartboardFolderId = ids.smartboardFolderId,
            exportsFolderId = ids.exportsFolderId,
            manifestFileId = ids.manifestFileId
        )
    }

    internal suspend fun removeAccountBackups(uid: String) = operationMutex.withLock {
        val cb = prefsRepo.getPreferencesNow().cloudBackup
        check(Firebase.auth.currentUser?.uid == uid)
        if (!cb.googleDriveConnected) {
            check(cb.googleDriveRootFolderId.isBlank() && cb.lastBackupAtMillis == 0L)
            return@withLock
        }
        BackupScheduler.cancelAllScheduledBackups(appContext)
        val folders = googleDriveProvider.ensureBackupFolderStructure(cb.toRemoteFolderIds()).getOrThrow()
        val manifest = googleDriveProvider.readManifest(folders).getOrThrow()
        if (manifest == null) {
            check(folders.manifestFileId.isBlank())
            return@withLock
        }
        check(manifest.firebaseUid == uid && folders.manifestFileId.isNotBlank())
        val listed = listOf(folders.latestFolderId, folders.previousFolderId, folders.documentsFolderId,
            folders.attachmentsFolderId, folders.smartboardFolderId, folders.exportsFolderId)
            .flatMap { googleDriveProvider.listFilesInFolder(it).getOrThrow() }.associateBy { it.id }
        val targets = manifest.allAvailableSnapshots().associate { it.archiveRemoteFileId to it.archiveFileName } +
            manifest.allAssets().associate {
                it.remoteFileId to "${BackupVerifier.computeSha256(it.assetId.toByteArray()).take(8)}_${it.fileName}"
            }
        for ((id, expected) in targets) {
            if (id.isBlank()) continue
            val file = listed[id] ?: continue
            check(file.name == expected && file.mimeType != "application/vnd.google-apps.folder")
            check(Firebase.auth.currentUser?.uid == uid)
            googleDriveProvider.deleteFile(id).getOrThrow()
        }
        check(Firebase.auth.currentUser?.uid == uid)
        val control = googleDriveProvider.listFilesInFolder(folders.rootFolderId).getOrThrow()
            .single { it.id == folders.manifestFileId && it.name == "manifest.json" }
        googleDriveProvider.deleteFile(control.id).getOrThrow()
        liveSnapshots.value = emptyList()
    }

    private fun CloudBackupPreferences.toRemoteFolderIds(): RemoteFolderIds = RemoteFolderIds(
        rootFolderId = googleDriveRootFolderId,
        backupsFolderId = googleDriveBackupsFolderId,
        latestFolderId = googleDriveLatestFolderId,
        previousFolderId = googleDrivePreviousFolderId,
        documentsFolderId = googleDriveDocumentsFolderId,
        attachmentsFolderId = googleDriveAttachmentsFolderId,
        smartboardFolderId = googleDriveSmartboardFolderId,
        exportsFolderId = googleDriveExportsFolderId,
        manifestFileId = googleDriveManifestFileId
    )
}
