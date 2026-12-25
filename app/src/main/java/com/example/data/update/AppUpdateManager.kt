package com.example.data.update

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import com.example.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/**
 * Production In-App Auto-Update Manager for ScholarAI.
 *
 * Coordinates:
 * - Throttled startup update checks and manual "Check for updates" from Settings.
 * - Study-session non-interruption (defers non-manual update prompts while the user is reading PDFs or streaming AI).
 * - Strict `versionCode` comparison (never `versionName` as primary decision; blocks downgrades).
 * - Resumable APK downloads into app-specific `cacheDir/apk_updates` with crash/restart state recovery.
 * - Duplicate check & duplicate download prevention.
 * - Mandatory SHA-256 verification and APK signing certificate comparison before installation.
 * - Android 8.0+ (`REQUEST_INSTALL_PACKAGES`) permission flow and `FileProvider` package installer handoff.
 */
class AppUpdateManager(
    private val appContext: Context,
    private val transport: UpdateNetworkTransport = DefaultHttpUpdateNetworkTransport(),
    private val verifier: ApkSecurityVerifier = ApkSecurityVerifier(),
    private val apkInstaller: ApkInstallerDelegate = DefaultAndroidApkInstaller(),
    private val isOnlineProvider: () -> Boolean = { true },
    private val clockMillis: () -> Long = { System.currentTimeMillis() },
    private val installedVersionCodeOverride: Int? = null,
    private val installedVersionNameOverride: String? = null,
    private val defaultManifestEndpointOverride: String? = null,
    private val signingPublicKeyBase64Override: String? = null,
    private val autoCheckIntervalMs: Long = DEFAULT_AUTO_CHECK_INTERVAL_MS,
    prefsOverride: SharedPreferences? = null
) {
    private val prefs: SharedPreferences = prefsOverride
        ?: appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Volatile
    private var onlineProvider: () -> Boolean = isOnlineProvider

    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val operationMutex = Mutex()
    private val updatesDir: File = File(appContext.cacheDir, APK_UPDATES_DIR_NAME)

    @Volatile
    private var studySessionActive: Boolean = false

    @Volatile
    private var deferredManifestForAfterStudy: UpdateManifest? = null

    val installedVersionCode: Int = installedVersionCodeOverride ?: readInstalledVersionCode(appContext)
    val installedVersionName: String = installedVersionNameOverride ?: readInstalledVersionName(appContext)

    private val _uiState = MutableStateFlow(
        UpdateUiState(
            installedVersionCode = installedVersionCode,
            installedVersionName = installedVersionName,
            lastCheckedAtMillis = prefs.getLong(KEY_LAST_CHECKED_AT_MS, 0L),
            configuredManifestEndpoint = resolveConfiguredManifestUrl()
        )
    )
    val uiState: StateFlow<UpdateUiState> = _uiState.asStateFlow()

    init {
        if (prefsOverride != null) {
            // Deterministic synchronous recovery for JVM unit tests
            updatesDir.mkdirs()
            cleanupObsoleteInstalledApkFiles()
            recoverPersistedDownloadState()
        } else {
            // Keep app startup Main thread strictly free of disk I/O and SHA-256 hashing
            backgroundScope.launch {
                runCatching {
                    updatesDir.mkdirs()
                    cleanupObsoleteInstalledApkFiles()
                    recoverPersistedDownloadState()
                }
            }
        }
    }

    fun updateOnlineProvider(provider: () -> Boolean) {
        onlineProvider = provider
    }

    /**
     * Resolves the effective `update.json` HTTPS endpoint from user settings or `BuildConfig`.
     * Never returns hardcoded fake placeholder URLs.
     */
    fun resolveConfiguredManifestUrl(): String {
        val customInput = prefs.getString(KEY_CUSTOM_MANIFEST_ENDPOINT, null)?.trim().orEmpty()
        if (customInput.isNotEmpty()) {
            return normalizeEndpointOrDriveIdToUrl(customInput)
        }

        val overrideInput = defaultManifestEndpointOverride?.trim().orEmpty()
        if (overrideInput.isNotEmpty()) {
            return normalizeEndpointOrDriveIdToUrl(overrideInput)
        }

        val buildConfigUrl = BuildConfig.UPDATE_MANIFEST_URL.trim()
        if (buildConfigUrl.isNotEmpty()) {
            return normalizeEndpointOrDriveIdToUrl(buildConfigUrl)
        }

        val buildConfigDriveId = BuildConfig.UPDATE_MANIFEST_DRIVE_FILE_ID.trim()
        if (buildConfigDriveId.isNotEmpty()) {
            return normalizeEndpointOrDriveIdToUrl(buildConfigDriveId)
        }

        return ""
    }

    /**
     * Allows the user or administrator to configure either a full HTTPS `update.json` URL
     * or the Google Drive File ID of `update.json`.
     */
    fun setCustomManifestEndpoint(endpointOrDriveFileId: String) {
        val cleaned = endpointOrDriveFileId.trim()
        prefs.edit().putString(KEY_CUSTOM_MANIFEST_ENDPOINT, cleaned).apply()
        val resolved = resolveConfiguredManifestUrl()
        _uiState.update {
            it.copy(
                configuredManifestEndpoint = resolved,
                errorMessage = null,
                errorCategory = null
            )
        }
    }

    /**
     * Notifies the update manager whether the user is currently in an active study session
     * (e.g., reading a PDF, taking stylus notes, or streaming an AI tutor response).
     * When the study session ends, any deferred update prompt is surfaced cleanly.
     */
    fun setStudySessionActive(active: Boolean) {
        studySessionActive = active
        if (!active) {
            val deferred = deferredManifestForAfterStudy
            if (deferred != null && deferred.versionCode > installedVersionCode) {
                deferredManifestForAfterStudy = null
                val isMandatory = deferred.isEffectivelyMandatory(installedVersionCode)
                _uiState.update {
                    it.copy(
                        stage = if (it.verifiedApkPath != null) {
                            UpdateProcessStage.READY_TO_INSTALL
                        } else {
                            UpdateProcessStage.UPDATE_AVAILABLE
                        },
                        availableManifest = deferred,
                        isMandatory = isMandatory,
                        isDialogVisible = true
                    )
                }
            }
        }
    }

    /**
     * Checks the configured `update.json` manifest endpoint for a newer `versionCode`.
     *
     * @param isManual `true` when triggered explicitly by the user in Settings; `false` on automatic app startup.
     */
    suspend fun checkForUpdates(
        isManual: Boolean = false,
        bypassThrottle: Boolean = false
    ): UpdateCheckOutcome {
        val currentStage = _uiState.value.stage
        if (currentStage == UpdateProcessStage.CHECKING ||
            currentStage == UpdateProcessStage.DOWNLOADING ||
            currentStage == UpdateProcessStage.VERIFYING
        ) {
            return UpdateCheckOutcome.SkippedDuplicateInFlight(currentStage)
        }

        if (!operationMutex.tryLock()) {
            return UpdateCheckOutcome.SkippedDuplicateInFlight(_uiState.value.stage)
        }

        try {
            val now = clockMillis()
            val lastChecked = prefs.getLong(KEY_LAST_CHECKED_AT_MS, 0L)
            if (!isManual && !bypassThrottle && lastChecked > 0L && (now - lastChecked) < autoCheckIntervalMs) {
                return UpdateCheckOutcome.SkippedThrottled(lastChecked)
            }

            val endpointUrl = resolveConfiguredManifestUrl()
            if (endpointUrl.isBlank()) {
                val msg = "Update manifest endpoint is not configured."
                if (isManual) {
                    _uiState.update {
                        it.copy(
                            stage = UpdateProcessStage.ERROR,
                            errorCategory = UpdateErrorCategory.ENDPOINT_NOT_CONFIGURED,
                            errorMessage = msg
                        )
                    }
                }
                return UpdateCheckOutcome.Failed(
                    category = UpdateErrorCategory.ENDPOINT_NOT_CONFIGURED,
                    message = msg
                )
            }

            if (!onlineProvider()) {
                val msg = "No internet connection available to check for updates."
                if (isManual) {
                    _uiState.update {
                        it.copy(
                            stage = UpdateProcessStage.ERROR,
                            errorCategory = UpdateErrorCategory.NETWORK_UNAVAILABLE,
                            errorMessage = msg
                        )
                    }
                }
                return UpdateCheckOutcome.Failed(
                    category = UpdateErrorCategory.NETWORK_UNAVAILABLE,
                    message = msg
                )
            }

            _uiState.update {
                it.copy(
                    stage = UpdateProcessStage.CHECKING,
                    configuredManifestEndpoint = endpointUrl,
                    errorMessage = null,
                    errorCategory = null
                )
            }

            when (val transportRes = transport.fetchManifest(endpointUrl)) {
                is ManifestTransportResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            stage = UpdateProcessStage.ERROR,
                            errorCategory = transportRes.category,
                            errorMessage = transportRes.message
                        )
                    }
                    return UpdateCheckOutcome.Failed(
                        category = transportRes.category,
                        message = transportRes.message,
                        httpStatusCode = transportRes.httpStatusCode
                    )
                }

                is ManifestTransportResult.Success -> {
                    val parseRes = UpdateManifestValidator.parseAndValidate(transportRes.rawJson)
                    if (parseRes is ManifestParseResult.Invalid) {
                        _uiState.update {
                            it.copy(
                                stage = UpdateProcessStage.ERROR,
                                errorCategory = parseRes.category,
                                errorMessage = parseRes.reason
                            )
                        }
                        return UpdateCheckOutcome.Failed(
                            category = parseRes.category,
                            message = parseRes.reason
                        )
                    }

                    val manifest = (parseRes as ManifestParseResult.Valid).manifest

                    // Asymmetric manifest signature check (mandatory fail-closed in Release builds)
                    val pubKey = signingPublicKeyBase64Override
                        ?: BuildConfig.UPDATE_SIGNING_PUBLIC_KEY_BASE64.trim()
                    val requireManifestSignature = !BuildConfig.DEBUG && signingPublicKeyBase64Override == null
                    if (pubKey.isNotBlank() || requireManifestSignature) {
                        val sigOutcome = verifier.verifyManifestSignature(
                            manifest = manifest,
                            publicKeyBase64 = pubKey,
                            requireSignature = requireManifestSignature
                        )
                        if (sigOutcome is ApkVerificationOutcome.Failed) {
                            _uiState.update {
                                it.copy(
                                    stage = UpdateProcessStage.ERROR,
                                    errorCategory = sigOutcome.category,
                                    errorMessage = sigOutcome.reason
                                )
                            }
                            return UpdateCheckOutcome.Failed(
                                category = sigOutcome.category,
                                message = sigOutcome.reason
                            )
                        }
                    }

                    // Pre-download APK signing certificate compatibility check (prevents Debug vs Release channel mismatch)
                    val certCompat = verifier.verifyManifestSigningCertCompatibility(
                        context = appContext,
                        manifest = manifest,
                        failClosedWhenInstalledCertMissing = !BuildConfig.DEBUG
                    )
                    if (certCompat is ApkVerificationOutcome.Failed) {
                        _uiState.update {
                            it.copy(
                                stage = UpdateProcessStage.ERROR,
                                errorCategory = certCompat.category,
                                errorMessage = certCompat.reason
                            )
                        }
                        return UpdateCheckOutcome.Failed(
                            category = certCompat.category,
                            message = certCompat.reason
                        )
                    }

                    prefs.edit().putLong(KEY_LAST_CHECKED_AT_MS, now).apply()

                    // Primary update decision strictly compares versionCode (NEVER versionName)
                    if (manifest.versionCode <= installedVersionCode) {
                        _uiState.update {
                            it.copy(
                                stage = UpdateProcessStage.UP_TO_DATE,
                                availableManifest = null,
                                isMandatory = false,
                                lastCheckedAtMillis = now,
                                lastRemoteVersionCode = manifest.versionCode,
                                lastRemoteVersionName = manifest.versionName,
                                isDialogVisible = false,
                                errorMessage = null,
                                errorCategory = null
                            )
                        }
                        return UpdateCheckOutcome.UpToDate(
                            installedVersionCode = installedVersionCode,
                            remoteVersionCode = manifest.versionCode
                        )
                    }

                    val isMandatory = manifest.isEffectivelyMandatory(installedVersionCode)
                    val existingVerifiedFile = findAlreadyVerifiedApkForManifest(manifest)
                    val partialFile = getPartialApkFile(manifest.versionCode)
                    val hasPartial = existingVerifiedFile == null && partialFile.exists() && partialFile.length() > 0L

                    // Check if user tapped "Remind me later" for this exact versionCode
                    val remindedLaterVersion = prefs.getInt(KEY_REMIND_LATER_VERSION_CODE, -1)
                    val suppressAutoDialog = !isManual && !isMandatory && (remindedLaterVersion == manifest.versionCode)

                    // Do not interrupt active study session during automatic background check
                    if (!isManual && studySessionActive) {
                        deferredManifestForAfterStudy = manifest
                        _uiState.update {
                            it.copy(
                                stage = if (existingVerifiedFile != null) {
                                    UpdateProcessStage.READY_TO_INSTALL
                                } else {
                                    UpdateProcessStage.UPDATE_AVAILABLE
                                },
                                availableManifest = manifest,
                                isMandatory = isMandatory,
                                verifiedApkPath = existingVerifiedFile?.absolutePath,
                                downloadProgressPercent = if (existingVerifiedFile != null) 100 else 0,
                                downloadedBytes = existingVerifiedFile?.length() ?: (if (hasPartial) partialFile.length() else 0L),
                                totalBytes = manifest.fileSizeBytes,
                                hasPartialResumableDownload = hasPartial,
                                lastCheckedAtMillis = now,
                                lastRemoteVersionCode = manifest.versionCode,
                                lastRemoteVersionName = manifest.versionName,
                                isDialogVisible = false
                            )
                        }
                        return UpdateCheckOutcome.DeferredDuringStudySession(manifest)
                    }

                    _uiState.update {
                        it.copy(
                            stage = if (existingVerifiedFile != null) {
                                UpdateProcessStage.READY_TO_INSTALL
                            } else {
                                UpdateProcessStage.UPDATE_AVAILABLE
                            },
                            availableManifest = manifest,
                            isMandatory = isMandatory,
                            verifiedApkPath = existingVerifiedFile?.absolutePath,
                            downloadProgressPercent = if (existingVerifiedFile != null) 100 else 0,
                            downloadedBytes = existingVerifiedFile?.length() ?: (if (hasPartial) partialFile.length() else 0L),
                            totalBytes = manifest.fileSizeBytes,
                            hasPartialResumableDownload = hasPartial,
                            lastCheckedAtMillis = now,
                            lastRemoteVersionCode = manifest.versionCode,
                            lastRemoteVersionName = manifest.versionName,
                            isDialogVisible = !suppressAutoDialog,
                            errorMessage = null,
                            errorCategory = null
                        )
                    }

                    return UpdateCheckOutcome.UpdateAvailable(
                        manifest = manifest,
                        isMandatory = isMandatory
                    )
                }
            }
        } finally {
            operationMutex.unlock()
        }
    }

    /**
     * Downloads the APK for the currently available [UpdateManifest] (or reuses an already-verified file),
     * verifies SHA-256 and APK signing certificate, and transitions to [UpdateProcessStage.READY_TO_INSTALL].
     */
    suspend fun downloadAndVerifyUpdate(
        manifestOverride: UpdateManifest? = null
    ): ApkVerificationOutcome {
        val manifest = manifestOverride ?: _uiState.value.availableManifest
            ?: return ApkVerificationOutcome.Failed(
                category = UpdateErrorCategory.INVALID_MANIFEST,
                reason = "No update manifest available to download."
            )

        if (manifest.versionCode <= installedVersionCode) {
            return ApkVerificationOutcome.Failed(
                category = UpdateErrorCategory.APK_SIGNATURE_MISMATCH,
                reason = "Refusing to download APK with versionCode (${manifest.versionCode}) <= installed ($installedVersionCode)."
            )
        }

        if (!UpdateManifestValidator.isValidDriveFileId(manifest.apkFileId)) {
            _uiState.update {
                it.copy(
                    stage = UpdateProcessStage.ERROR,
                    errorCategory = UpdateErrorCategory.INVALID_DRIVE_FILE_ID,
                    errorMessage = "Invalid or missing Google Drive APK file ID."
                )
            }
            return ApkVerificationOutcome.Failed(
                category = UpdateErrorCategory.INVALID_DRIVE_FILE_ID,
                reason = "Invalid or missing Google Drive APK file ID."
            )
        }

        if (!operationMutex.tryLock()) {
            return ApkVerificationOutcome.Failed(
                category = UpdateErrorCategory.UNKNOWN,
                reason = "An update operation is already in progress."
            )
        }

        try {
            // 1. Avoid downloading the same version multiple times if already verified on disk
            val existingVerified = findAlreadyVerifiedApkForManifest(manifest)
            if (existingVerified != null) {
                clearInProgressPrefs()
                _uiState.update {
                    it.copy(
                        stage = UpdateProcessStage.READY_TO_INSTALL,
                        availableManifest = manifest,
                        verifiedApkPath = existingVerified.absolutePath,
                        downloadProgressPercent = 100,
                        downloadedBytes = existingVerified.length(),
                        totalBytes = existingVerified.length(),
                        hasPartialResumableDownload = false,
                        errorMessage = null,
                        errorCategory = null
                    )
                }
                return ApkVerificationOutcome.Verified
            }

            if (!onlineProvider()) {
                val msg = "Network unavailable; cannot download update APK."
                _uiState.update {
                    it.copy(
                        stage = UpdateProcessStage.ERROR,
                        errorCategory = UpdateErrorCategory.NETWORK_UNAVAILABLE,
                        errorMessage = msg
                    )
                }
                return ApkVerificationOutcome.Failed(
                    category = UpdateErrorCategory.NETWORK_UNAVAILABLE,
                    reason = msg
                )
            }

            updatesDir.mkdirs()
            val partialFile = getPartialApkFile(manifest.versionCode)
            val finalFile = getFinalVerifiedApkFile(manifest.versionCode, manifest.sha256)

            // Check if a valid partial file for this exact versionCode + sha256 exists for resumption
            val persistedVersion = prefs.getInt(KEY_IN_PROGRESS_VERSION_CODE, -1)
            val persistedSha256 = prefs.getString(KEY_IN_PROGRESS_SHA256, "").orEmpty()
            val resumeOffset = if (partialFile.exists() &&
                partialFile.length() > 0L &&
                persistedVersion == manifest.versionCode &&
                persistedSha256.equals(manifest.sha256, ignoreCase = true)
            ) {
                partialFile.length()
            } else {
                if (partialFile.exists()) partialFile.delete()
                0L
            }

            persistInProgressDownload(manifest, partialFile)

            val initialPct = if (manifest.fileSizeBytes > 0L && resumeOffset > 0L) {
                ((resumeOffset * 100L) / manifest.fileSizeBytes).toInt().coerceIn(0, 99)
            } else {
                0
            }

            _uiState.update {
                it.copy(
                    stage = UpdateProcessStage.DOWNLOADING,
                    availableManifest = manifest,
                    isMandatory = manifest.isEffectivelyMandatory(installedVersionCode),
                    downloadProgressPercent = initialPct,
                    downloadedBytes = resumeOffset,
                    totalBytes = manifest.fileSizeBytes,
                    errorMessage = null,
                    errorCategory = null
                )
            }

            val downloadUrl = manifest.resolveDownloadUrl(resolveConfiguredManifestUrl())
            val downloadResult = transport.downloadApk(
                url = downloadUrl,
                destinationFile = partialFile,
                resumeFromBytes = resumeOffset,
                onProgress = { downloaded, total ->
                    val effectiveTotal = if (total > 0L) total else manifest.fileSizeBytes
                    val pct = if (effectiveTotal > 0L) {
                        ((downloaded * 100L) / effectiveTotal).toInt().coerceIn(0, 99)
                    } else {
                        0
                    }
                    _uiState.update { state ->
                        state.copy(
                            stage = UpdateProcessStage.DOWNLOADING,
                            downloadProgressPercent = pct,
                            downloadedBytes = downloaded,
                            totalBytes = effectiveTotal
                        )
                    }
                }
            )

            if (downloadResult is ApkDownloadTransportResult.Failure) {
                val hasResumableBytes = partialFile.exists() && partialFile.length() > 0L &&
                    downloadResult.category == UpdateErrorCategory.DOWNLOAD_INTERRUPTED
                if (!hasResumableBytes && partialFile.exists()) {
                    partialFile.delete()
                    clearInProgressPrefs()
                }
                _uiState.update {
                    it.copy(
                        stage = UpdateProcessStage.ERROR,
                        errorCategory = downloadResult.category,
                        errorMessage = downloadResult.message,
                        downloadedBytes = if (hasResumableBytes) partialFile.length() else 0L,
                        hasPartialResumableDownload = hasResumableBytes
                    )
                }
                return ApkVerificationOutcome.Failed(
                    category = downloadResult.category,
                    reason = downloadResult.message
                )
            }

            // 2. Enter VERIFYING stage: verify SHA-256 and APK signing certificate
            _uiState.update {
                it.copy(
                    stage = UpdateProcessStage.VERIFYING,
                    downloadProgressPercent = 100
                )
            }

            val sha256Outcome = verifier.verifySha256(partialFile, manifest.sha256)
            if (sha256Outcome is ApkVerificationOutcome.Failed) {
                // CRITICAL: Immediately delete invalid/corrupted APK file!
                partialFile.delete()
                finalFile.delete()
                clearInProgressPrefs()
                _uiState.update {
                    it.copy(
                        stage = UpdateProcessStage.ERROR,
                        verifiedApkPath = null,
                        hasPartialResumableDownload = false,
                        errorCategory = sha256Outcome.category,
                        errorMessage = sha256Outcome.reason
                    )
                }
                return sha256Outcome
            }

            val signatureOutcome = verifier.verifyApkSignatureAndIdentity(
                context = appContext,
                apkFile = partialFile,
                installedVersionCode = installedVersionCode,
                expectedVersionCode = manifest.versionCode
            )
            if (signatureOutcome is ApkVerificationOutcome.Failed) {
                // CRITICAL: Immediately delete APK whose signing certificate or packageName mismatches!
                partialFile.delete()
                finalFile.delete()
                clearInProgressPrefs()
                _uiState.update {
                    it.copy(
                        stage = UpdateProcessStage.ERROR,
                        verifiedApkPath = null,
                        hasPartialResumableDownload = false,
                        errorCategory = signatureOutcome.category,
                        errorMessage = signatureOutcome.reason
                    )
                }
                return signatureOutcome
            }

            // 3. Promote verified partial file to final immutable verified APK filename
            if (finalFile.exists()) {
                finalFile.delete()
            }
            val renamed = partialFile.renameTo(finalFile)
            val verifiedFile = if (renamed) {
                finalFile
            } else {
                partialFile.copyTo(finalFile, overwrite = true)
                partialFile.delete()
                finalFile
            }

            clearInProgressPrefs()
            cleanupStaleApkFilesExcept(verifiedFile)

            _uiState.update {
                it.copy(
                    stage = UpdateProcessStage.READY_TO_INSTALL,
                    availableManifest = manifest,
                    verifiedApkPath = verifiedFile.absolutePath,
                    downloadProgressPercent = 100,
                    downloadedBytes = verifiedFile.length(),
                    totalBytes = verifiedFile.length(),
                    hasPartialResumableDownload = false,
                    errorMessage = null,
                    errorCategory = null
                )
            }
            return ApkVerificationOutcome.Verified
        } finally {
            operationMutex.unlock()
        }
    }

    /**
     * Async-safe installation launcher for UI callers: performs SHA-256 and APK signing certificate
     * verification on [Dispatchers.IO] before launching Android's PackageInstaller on the caller thread.
     */
    suspend fun proceedToInstallAsync(activityOrContext: Context = appContext): ApkInstallLaunchOutcome {
        val state = _uiState.value
        val manifest = state.availableManifest
            ?: return ApkInstallLaunchOutcome.Failed(
                category = UpdateErrorCategory.INVALID_MANIFEST,
                reason = "No active update manifest to install."
            )
        val path = state.verifiedApkPath
        val apkFile = if (!path.isNullOrBlank()) File(path) else getFinalVerifiedApkFile(manifest.versionCode, manifest.sha256)

        _uiState.update { it.copy(stage = UpdateProcessStage.VERIFYING, errorMessage = null, errorCategory = null) }

        val verificationError: ApkVerificationOutcome.Failed? = withContext(Dispatchers.IO) {
            if (!apkFile.exists() || !apkFile.isFile) {
                return@withContext ApkVerificationOutcome.Failed(
                    category = UpdateErrorCategory.DOWNLOAD_INTERRUPTED,
                    reason = "Verified APK file is missing; please download again."
                )
            }
            val shaCheck = verifier.verifySha256(apkFile, manifest.sha256)
            if (shaCheck is ApkVerificationOutcome.Failed) {
                apkFile.delete()
                return@withContext shaCheck
            }
            val sigCheck = verifier.verifyApkSignatureAndIdentity(
                context = appContext,
                apkFile = apkFile,
                installedVersionCode = installedVersionCode,
                expectedVersionCode = manifest.versionCode
            )
            if (sigCheck is ApkVerificationOutcome.Failed) {
                apkFile.delete()
                return@withContext sigCheck
            }
            null
        }

        if (verificationError != null) {
            _uiState.update {
                it.copy(
                    stage = UpdateProcessStage.ERROR,
                    verifiedApkPath = null,
                    errorCategory = verificationError.category,
                    errorMessage = verificationError.reason
                )
            }
            return ApkInstallLaunchOutcome.Failed(
                category = verificationError.category,
                reason = verificationError.reason
            )
        }

        return launchVerifiedApkInstaller(activityOrContext, manifest, apkFile)
    }

    /**
     * Synchronous installation launcher (retained for unit tests and background callers).
     * UI callers should prefer [proceedToInstallAsync] to keep SHA-256 verification off the Main thread.
     */
    fun proceedToInstall(activityOrContext: Context = appContext): ApkInstallLaunchOutcome {
        val state = _uiState.value
        val manifest = state.availableManifest
            ?: return ApkInstallLaunchOutcome.Failed(
                category = UpdateErrorCategory.INVALID_MANIFEST,
                reason = "No active update manifest to install."
            )
        val path = state.verifiedApkPath
        val apkFile = if (!path.isNullOrBlank()) File(path) else getFinalVerifiedApkFile(manifest.versionCode, manifest.sha256)

        if (!apkFile.exists() || !apkFile.isFile) {
            _uiState.update {
                it.copy(
                    stage = UpdateProcessStage.ERROR,
                    verifiedApkPath = null,
                    errorCategory = UpdateErrorCategory.DOWNLOAD_INTERRUPTED,
                    errorMessage = "Verified APK file is missing; please download again."
                )
            }
            return ApkInstallLaunchOutcome.Failed(
                category = UpdateErrorCategory.DOWNLOAD_INTERRUPTED,
                reason = "Verified APK file is missing; please download again."
            )
        }

        // Guard: Never install an APK whose hash or signature does not match the manifest
        val shaCheck = verifier.verifySha256(apkFile, manifest.sha256)
        if (shaCheck is ApkVerificationOutcome.Failed) {
            apkFile.delete()
            _uiState.update {
                it.copy(
                    stage = UpdateProcessStage.ERROR,
                    verifiedApkPath = null,
                    errorCategory = shaCheck.category,
                    errorMessage = shaCheck.reason
                )
            }
            return ApkInstallLaunchOutcome.Failed(
                category = shaCheck.category,
                reason = shaCheck.reason
            )
        }

        val sigCheck = verifier.verifyApkSignatureAndIdentity(
            context = appContext,
            apkFile = apkFile,
            installedVersionCode = installedVersionCode,
            expectedVersionCode = manifest.versionCode
        )
        if (sigCheck is ApkVerificationOutcome.Failed) {
            apkFile.delete()
            _uiState.update {
                it.copy(
                    stage = UpdateProcessStage.ERROR,
                    verifiedApkPath = null,
                    errorCategory = sigCheck.category,
                    errorMessage = sigCheck.reason
                )
            }
            return ApkInstallLaunchOutcome.Failed(
                category = sigCheck.category,
                reason = sigCheck.reason
            )
        }

        return launchVerifiedApkInstaller(activityOrContext, manifest, apkFile)
    }

    private fun launchVerifiedApkInstaller(
        activityOrContext: Context,
        manifest: UpdateManifest,
        apkFile: File
    ): ApkInstallLaunchOutcome {
        return when (val launchOutcome = apkInstaller.launchApkInstall(activityOrContext, apkFile)) {
            is ApkInstallLaunchOutcome.PermissionRequired -> {
                _uiState.update {
                    it.copy(
                        stage = UpdateProcessStage.PERMISSION_REQUIRED,
                        errorCategory = UpdateErrorCategory.PERMISSION_REQUIRED,
                        errorMessage = "Permission to install unknown apps is required to complete the update."
                    )
                }
                launchOutcome
            }

            is ApkInstallLaunchOutcome.InstallerLaunched -> {
                prefs.edit().putInt(KEY_PENDING_INSTALL_VERSION_CODE, manifest.versionCode).apply()
                _uiState.update {
                    it.copy(
                        stage = UpdateProcessStage.INSTALLING,
                        errorMessage = null,
                        errorCategory = null
                    )
                }
                launchOutcome
            }

            is ApkInstallLaunchOutcome.Failed -> {
                _uiState.update {
                    it.copy(
                        stage = UpdateProcessStage.ERROR,
                        errorCategory = launchOutcome.category,
                        errorMessage = launchOutcome.reason
                    )
                }
                launchOutcome
            }
        }
    }

    /**
     * Opens Android's `ACTION_MANAGE_UNKNOWN_APP_SOURCES` settings screen for this package.
     */
    fun openUnknownSourcesPermissionSettings(activityOrContext: Context = appContext) {
        val intent = apkInstaller.createManageUnknownAppSourcesIntent(activityOrContext)
        runCatching { activityOrContext.startActivity(intent) }
    }

    /**
     * Called when the user cancels the Android system package installer dialog or when the app
     * resumes and detects the pending update was not installed.
     * Never claims the installation succeeded if the user cancelled!
     */
    fun onInstallationCancelledOrDeferredByUser() {
        val state = _uiState.value
        val manifest = state.availableManifest ?: return
        prefs.edit().remove(KEY_PENDING_INSTALL_VERSION_CODE).apply()
        val verifiedFile = state.verifiedApkPath?.let { File(it) }?.takeIf { it.exists() }
        _uiState.update {
            it.copy(
                stage = UpdateProcessStage.INSTALL_CANCELLED,
                verifiedApkPath = verifiedFile?.absolutePath,
                errorCategory = UpdateErrorCategory.INSTALL_CANCELLED,
                errorMessage = "Installation was cancelled. The verified update is ready whenever you want to install."
            )
        }
    }

    /**
     * Called from `Activity.onResume()` to reconcile permission changes or installer cancellation.
     */
    fun onActivityResumed(activityOrContext: Context = appContext) {
        val current = _uiState.value
        if (current.stage == UpdateProcessStage.PERMISSION_REQUIRED &&
            apkInstaller.canRequestPackageInstalls(activityOrContext)
        ) {
            _uiState.update {
                it.copy(
                    stage = UpdateProcessStage.READY_TO_INSTALL,
                    errorCategory = null,
                    errorMessage = null
                )
            }
        } else if (current.stage == UpdateProcessStage.INSTALLING) {
            val pendingVersion = prefs.getInt(KEY_PENDING_INSTALL_VERSION_CODE, -1)
            if (pendingVersion > installedVersionCode) {
                // User returned to the app without completing package installation
                onInstallationCancelledOrDeferredByUser()
            }
        }
    }

    /**
     * Suppresses automatic update notifications for the current `versionCode` when the user
     * chooses "Remind me later". Never force-closes the app, even for mandatory updates.
     */
    fun remindMeLater() {
        val currentManifest = _uiState.value.availableManifest
        if (currentManifest != null) {
            prefs.edit()
                .putInt(KEY_REMIND_LATER_VERSION_CODE, currentManifest.versionCode)
                .putLong(KEY_REMIND_LATER_AT_MS, clockMillis())
                .apply()
        }
        _uiState.update {
            it.copy(isDialogVisible = false)
        }
    }

    fun showUpdateDialog() {
        if (_uiState.value.availableManifest != null) {
            _uiState.update { it.copy(isDialogVisible = true) }
        }
    }

    fun dismissUpdateDialog() {
        _uiState.update { it.copy(isDialogVisible = false) }
    }

    /**
     * Recovers persisted download state across app restarts (`init` or explicit call).
     */
    fun recoverPersistedDownloadState() {
        val savedManifestJson = prefs.getString(KEY_IN_PROGRESS_MANIFEST_JSON, null)
        if (savedManifestJson.isNullOrBlank()) return

        val parsed = UpdateManifestValidator.parseAndValidate(savedManifestJson)
        if (parsed !is ManifestParseResult.Valid) {
            clearInProgressPrefs()
            return
        }
        val manifest = parsed.manifest
        if (manifest.versionCode <= installedVersionCode) {
            clearInProgressPrefs()
            cleanupObsoleteInstalledApkFiles()
            return
        }

        val existingVerified = findAlreadyVerifiedApkForManifest(manifest)
        if (existingVerified != null) {
            clearInProgressPrefs()
            _uiState.update {
                it.copy(
                    stage = UpdateProcessStage.READY_TO_INSTALL,
                    availableManifest = manifest,
                    isMandatory = manifest.isEffectivelyMandatory(installedVersionCode),
                    verifiedApkPath = existingVerified.absolutePath,
                    downloadProgressPercent = 100,
                    downloadedBytes = existingVerified.length(),
                    totalBytes = existingVerified.length(),
                    hasPartialResumableDownload = false
                )
            }
            return
        }

        val partialFile = getPartialApkFile(manifest.versionCode)
        if (partialFile.exists() && partialFile.length() > 0L) {
            val pct = if (manifest.fileSizeBytes > 0L) {
                ((partialFile.length() * 100L) / manifest.fileSizeBytes).toInt().coerceIn(0, 99)
            } else {
                0
            }
            _uiState.update {
                it.copy(
                    stage = UpdateProcessStage.UPDATE_AVAILABLE,
                    availableManifest = manifest,
                    isMandatory = manifest.isEffectivelyMandatory(installedVersionCode),
                    downloadProgressPercent = pct,
                    downloadedBytes = partialFile.length(),
                    totalBytes = manifest.fileSizeBytes,
                    hasPartialResumableDownload = true
                )
            }
        } else {
            clearInProgressPrefs()
        }
    }

    private fun findAlreadyVerifiedApkForManifest(manifest: UpdateManifest): File? {
        val candidate = getFinalVerifiedApkFile(manifest.versionCode, manifest.sha256)
        if (!candidate.exists() || !candidate.isFile || candidate.length() <= 0L) return null

        val shaOk = verifier.verifySha256(candidate, manifest.sha256) is ApkVerificationOutcome.Verified
        val sigOk = verifier.verifyApkSignatureAndIdentity(
            context = appContext,
            apkFile = candidate,
            installedVersionCode = installedVersionCode,
            expectedVersionCode = manifest.versionCode
        ) is ApkVerificationOutcome.Verified

        return if (shaOk && sigOk) {
            candidate
        } else {
            candidate.delete()
            null
        }
    }

    internal fun getPartialApkFile(versionCode: Int): File {
        return File(updatesDir, "scholarai-update-vc$versionCode.apk.part")
    }

    internal fun getFinalVerifiedApkFile(versionCode: Int, sha256: String): File {
        val shortHash = sha256.trim().lowercase().take(12)
        return File(updatesDir, "scholarai-update-vc$versionCode-$shortHash.apk")
    }

    private fun persistInProgressDownload(manifest: UpdateManifest, partialFile: File) {
        val json = JSONObject().apply {
            put("versionCode", manifest.versionCode)
            put("versionName", manifest.versionName)
            put("apkFileId", manifest.apkFileId)
            put("apkFileName", manifest.apkFileName)
            put("sha256", manifest.sha256)
            put("fileSizeBytes", manifest.fileSizeBytes)
            put("downloadUrl", manifest.downloadUrl)
            put("mandatory", manifest.mandatory)
            put("releaseNotes", manifest.releaseNotes)
            put("minimumSupportedVersion", manifest.minimumSupportedVersion)
            put("publishedAt", manifest.publishedAt)
            put("signature", manifest.signature)
        }.toString()

        prefs.edit()
            .putInt(KEY_IN_PROGRESS_VERSION_CODE, manifest.versionCode)
            .putString(KEY_IN_PROGRESS_SHA256, manifest.sha256.lowercase())
            .putString(KEY_IN_PROGRESS_PART_PATH, partialFile.absolutePath)
            .putString(KEY_IN_PROGRESS_MANIFEST_JSON, json)
            .apply()
    }

    private fun clearInProgressPrefs() {
        prefs.edit()
            .remove(KEY_IN_PROGRESS_VERSION_CODE)
            .remove(KEY_IN_PROGRESS_SHA256)
            .remove(KEY_IN_PROGRESS_PART_PATH)
            .remove(KEY_IN_PROGRESS_MANIFEST_JSON)
            .apply()
    }

    private fun cleanupObsoleteInstalledApkFiles() {
        val files = updatesDir.listFiles() ?: return
        for (f in files) {
            val vcMatch = Regex("""scholarai-update-vc(\d+)""").find(f.name)
            val fileVc = vcMatch?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (fileVc != null && fileVc <= installedVersionCode) {
                runCatching { f.delete() }
            }
        }
    }

    private fun cleanupStaleApkFilesExcept(keepFile: File) {
        val files = updatesDir.listFiles() ?: return
        for (f in files) {
            if (f.absolutePath != keepFile.absolutePath) {
                runCatching { f.delete() }
            }
        }
    }

    internal fun normalizeEndpointOrDriveIdToUrl(input: String): String {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return ""

        // Detect Google Drive folder links (cannot be read directly as update.json)
        if (trimmed.contains("drive.google.com/drive/", ignoreCase = true) &&
            trimmed.contains("/folders/", ignoreCase = true)
        ) {
            return trimmed
        }

        // Convert Google Drive file viewer/share links to direct raw download URL:
        // e.g. https://drive.google.com/file/d/<FILE_ID>/view?usp=sharing
        val driveFilePathMatch = Regex(
            """https?://drive\.google\.com/file/d/([A-Za-z0-9_\-]{10,128})(?:/[^?\s]*)?(?:\?.*)?$""",
            RegexOption.IGNORE_CASE
        ).find(trimmed)
        if (driveFilePathMatch != null) {
            val fileId = driveFilePathMatch.groupValues[1]
            return "https://drive.usercontent.google.com/download?id=$fileId&export=download&confirm=t"
        }

        // Convert Google Drive open/uc query links to direct raw download URL:
        // e.g. https://drive.google.com/open?id=<FILE_ID> or https://drive.google.com/uc?export=download&id=<FILE_ID>
        if (trimmed.contains("drive.google.com/", ignoreCase = true)) {
            val idParamMatch = Regex("""[?&]id=([A-Za-z0-9_\-]{10,128})""").find(trimmed)
            if (idParamMatch != null) {
                val fileId = idParamMatch.groupValues[1]
                return "https://drive.usercontent.google.com/download?id=$fileId&export=download&confirm=t"
            }
        }

        // Convert GitHub blob links to raw.githubusercontent.com
        val githubBlobMatch = Regex(
            """^https://github\.com/([^/]+)/([^/]+)/blob/(.+)$""",
            RegexOption.IGNORE_CASE
        ).find(trimmed)
        if (githubBlobMatch != null) {
            val owner = githubBlobMatch.groupValues[1]
            val repo = githubBlobMatch.groupValues[2]
            val rest = githubBlobMatch.groupValues[3]
            return "https://raw.githubusercontent.com/$owner/$repo/$rest"
        }

        if (trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("http://127.0.0.1") ||
            trimmed.startsWith("http://localhost")
        ) {
            return trimmed
        }

        if (UpdateManifestValidator.isValidDriveFileId(trimmed)) {
            return "https://drive.usercontent.google.com/download?id=$trimmed&export=download&confirm=t"
        }

        return ""
    }

    companion object {
        const val PREFS_NAME = "scholarai_app_update_prefs"
        const val APK_UPDATES_DIR_NAME = "apk_updates"
        const val DEFAULT_AUTO_CHECK_INTERVAL_MS = 30L * 60L * 1000L // 30 minutes

        private const val KEY_LAST_CHECKED_AT_MS = "last_checked_at_ms"
        private const val KEY_CUSTOM_MANIFEST_ENDPOINT = "custom_manifest_endpoint"
        private const val KEY_REMIND_LATER_VERSION_CODE = "remind_later_version_code"
        private const val KEY_REMIND_LATER_AT_MS = "remind_later_at_ms"
        private const val KEY_PENDING_INSTALL_VERSION_CODE = "pending_install_version_code"

        private const val KEY_IN_PROGRESS_VERSION_CODE = "in_progress_version_code"
        private const val KEY_IN_PROGRESS_SHA256 = "in_progress_sha256"
        private const val KEY_IN_PROGRESS_PART_PATH = "in_progress_part_path"
        private const val KEY_IN_PROGRESS_MANIFEST_JSON = "in_progress_manifest_json"

        @Volatile
        private var INSTANCE: AppUpdateManager? = null

        fun getInstance(
            context: Context,
            isOnlineProvider: (() -> Boolean)? = null
        ): AppUpdateManager {
            val instance = INSTANCE ?: synchronized(this) {
                INSTANCE ?: AppUpdateManager(
                    appContext = context.applicationContext,
                    isOnlineProvider = isOnlineProvider ?: { true }
                ).also { INSTANCE = it }
            }
            if (isOnlineProvider != null) {
                instance.updateOnlineProvider(isOnlineProvider)
            }
            return instance
        }

        @Suppress("DEPRECATION")
        fun readInstalledVersionCode(context: Context): Int {
            return runCatching {
                val pkgInfo = context.packageManager.getPackageInfo(context.packageName, 0)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    pkgInfo.longVersionCode.toInt()
                } else {
                    pkgInfo.versionCode
                }
            }.getOrDefault(BuildConfig.VERSION_CODE)
        }

        fun readInstalledVersionName(context: Context): String {
            return runCatching {
                val pkgInfo = context.packageManager.getPackageInfo(context.packageName, 0)
                pkgInfo.versionName?.takeIf { it.isNotBlank() } ?: BuildConfig.VERSION_NAME
            }.getOrDefault(BuildConfig.VERSION_NAME)
        }
    }
}
