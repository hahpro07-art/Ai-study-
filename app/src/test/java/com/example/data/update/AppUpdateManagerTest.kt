package com.example.data.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppUpdateManagerTest {

    private lateinit var context: Context
    private val testEndpointUrl = "https://updates.scholarai.example.org/update.json"
    private val validDriveFileId = "1AbCdEfGhIjKlMnOpQrStUvWxYz0123456"
    private val installedCertDigest = "a1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90"

    // Fake APK payload starting with valid ZIP magic header PK\x03\x04
    private val validApkBytes: ByteArray = byteArrayOf(
        0x50, 0x4B, 0x03, 0x04, 0x14, 0x00, 0x00, 0x00
    ) + "ScholarAI-Signed-APK-Binary-Payload-v2.5.0".toByteArray(Charsets.UTF_8)

    private val validApkSha256: String by lazy {
        MessageDigest.getInstance("SHA-256")
            .digest(validApkBytes)
            .joinToString("") { "%02x".format(it) }
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences(AppUpdateManager.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        File(context.cacheDir, AppUpdateManager.APK_UPDATES_DIR_NAME).deleteRecursively()
    }

    private fun buildValidManifestJson(
        versionCode: Int = 25,
        versionName: String = "2.5.0",
        apkFileId: String = validDriveFileId,
        apkFileName: String = "ScholarAI-2.5.0.apk",
        sha256: String = validApkSha256,
        fileSizeBytes: Long = validApkBytes.size.toLong(),
        mandatory: Boolean = false,
        minimumSupportedVersion: Int = 1,
        releaseNotes: String = "Improved AI Tutor and PDF handwriting latency.",
        signature: String = ""
    ): String {
        return """
            {
              "versionCode": $versionCode,
              "versionName": "$versionName",
              "apkFileId": "$apkFileId",
              "apkFileName": "$apkFileName",
              "sha256": "$sha256",
              "fileSizeBytes": $fileSizeBytes,
              "downloadUrl": "https://drive.google.com/uc?export=download&id=$apkFileId",
              "mandatory": $mandatory,
              "releaseNotes": "$releaseNotes",
              "minimumSupportedVersion": $minimumSupportedVersion,
              "publishedAt": "2026-12-09T16:00:00Z",
              "signature": "$signature"
            }
        """.trimIndent()
    }

    private fun createMatchingVerifier(
        archivePackageName: String = context.packageName,
        archiveVersionCode: Int = 25,
        archiveCertDigests: Set<String> = setOf(installedCertDigest)
    ): ApkSecurityVerifier {
        return ApkSecurityVerifier(
            installedCertDigestsProvider = { setOf(installedCertDigest) },
            archiveInspectorProvider = { _, _ ->
                ArchivePackageInspection(
                    packageName = archivePackageName,
                    versionCode = archiveVersionCode,
                    signingCertSha256Digests = archiveCertDigests
                )
            }
        )
    }

    // -------------------------------------------------------------------------
    // Scenario 1: No update available (remote versionCode <= installedVersionCode, never versionName)
    // -------------------------------------------------------------------------
    @Test
    fun scenario01_noUpdateAvailable_comparesVersionCodeNotVersionName() = runBlocking {
        // Remote versionName is "99.9.9", but remote versionCode (10) <= installedVersionCode (10)
        val manifestJson = buildValidManifestJson(
            versionCode = 10,
            versionName = "99.9.9"
        )
        val transport = FakeUpdateTransport(
            manifestResult = ManifestTransportResult.Success(manifestJson)
        )
        val manager = AppUpdateManager(
            appContext = context,
            transport = transport,
            verifier = createMatchingVerifier(archiveVersionCode = 10),
            installedVersionCodeOverride = 10,
            installedVersionNameOverride = "1.0.0",
            defaultManifestEndpointOverride = testEndpointUrl
        )

        val outcome = manager.checkForUpdates(isManual = true)
        assertTrue(outcome is UpdateCheckOutcome.UpToDate)
        assertEquals(UpdateProcessStage.UP_TO_DATE, manager.uiState.value.stage)
        assertNull(manager.uiState.value.availableManifest)
        assertFalse(manager.uiState.value.isDialogVisible)
    }

    // -------------------------------------------------------------------------
    // Scenario 2: New update available (remote versionCode > installedVersionCode)
    // -------------------------------------------------------------------------
    @Test
    fun scenario02_newUpdateAvailable_surfacesUpdateAndDefersDuringActiveStudySession() = runBlocking {
        val manifestJson = buildValidManifestJson(
            versionCode = 25,
            versionName = "2.5.0",
            mandatory = false
        )
        val transport = FakeUpdateTransport(
            manifestResult = ManifestTransportResult.Success(manifestJson)
        )
        val manager = AppUpdateManager(
            appContext = context,
            transport = transport,
            verifier = createMatchingVerifier(archiveVersionCode = 25),
            installedVersionCodeOverride = 10,
            installedVersionNameOverride = "1.0.0",
            defaultManifestEndpointOverride = testEndpointUrl
        )

        // When user is actively studying, automatic check defers dialog display
        manager.setStudySessionActive(true)
        val deferredOutcome = manager.checkForUpdates(isManual = false)
        assertTrue(deferredOutcome is UpdateCheckOutcome.DeferredDuringStudySession)
        assertFalse(manager.uiState.value.isDialogVisible)

        // When study session ends, dialog becomes visible automatically
        manager.setStudySessionActive(false)
        assertTrue(manager.uiState.value.isDialogVisible)
        assertEquals(UpdateProcessStage.UPDATE_AVAILABLE, manager.uiState.value.stage)
        assertEquals(25, manager.uiState.value.availableManifest?.versionCode)
        assertEquals("2.5.0", manager.uiState.value.availableManifest?.versionName)
    }

    // -------------------------------------------------------------------------
    // Scenario 3: Mandatory update (mandatory = true or below minimumSupportedVersion)
    // -------------------------------------------------------------------------
    @Test
    fun scenario03_mandatoryUpdate_marksMandatoryAndBypassesRemindLaterSuppression() = runBlocking {
        val manifestJson = buildValidManifestJson(
            versionCode = 25,
            versionName = "2.5.0",
            mandatory = true,
            minimumSupportedVersion = 20
        )
        val transport = FakeUpdateTransport(
            manifestResult = ManifestTransportResult.Success(manifestJson)
        )
        var nowMs = 1_000_000L
        val manager = AppUpdateManager(
            appContext = context,
            transport = transport,
            verifier = createMatchingVerifier(archiveVersionCode = 25),
            installedVersionCodeOverride = 10,
            defaultManifestEndpointOverride = testEndpointUrl,
            clockMillis = { nowMs },
            autoCheckIntervalMs = 1_000L
        )

        val outcome = manager.checkForUpdates(isManual = false)
        assertTrue(outcome is UpdateCheckOutcome.UpdateAvailable)
        assertTrue((outcome as UpdateCheckOutcome.UpdateAvailable).isMandatory)
        assertTrue(manager.uiState.value.isMandatory)
        assertTrue(manager.uiState.value.isDialogVisible)

        // User taps "Remind me later" (does not force-close app, hides dialog for current session)
        manager.remindMeLater()
        assertFalse(manager.uiState.value.isDialogVisible)

        // On next startup check after throttle window, mandatory update STILL shows dialog
        nowMs += 5_000L
        manager.checkForUpdates(isManual = false)
        assertTrue(manager.uiState.value.isDialogVisible)
    }

    // -------------------------------------------------------------------------
    // Scenario 4: Invalid manifest (malformed JSON / invalid SHA-256 / missing fields)
    // -------------------------------------------------------------------------
    @Test
    fun scenario04_invalidManifest_rejectedGracefully() = runBlocking {
        val malformedJson = "{ \"versionCode\": 25, \"versionName\": \"2.5.0\", BROKEN_JSON "
        val transport = FakeUpdateTransport(
            manifestResult = ManifestTransportResult.Success(malformedJson)
        )
        val manager = AppUpdateManager(
            appContext = context,
            transport = transport,
            installedVersionCodeOverride = 1,
            defaultManifestEndpointOverride = testEndpointUrl
        )

        val outcome = manager.checkForUpdates(isManual = true)
        assertTrue(outcome is UpdateCheckOutcome.Failed)
        assertEquals(UpdateErrorCategory.INVALID_MANIFEST, (outcome as UpdateCheckOutcome.Failed).category)
        assertEquals(UpdateProcessStage.ERROR, manager.uiState.value.stage)

        // Also test invalid SHA-256 length in otherwise valid JSON
        val badShaResult = UpdateManifestValidator.parseAndValidate(
            buildValidManifestJson(sha256 = "12345_not_a_64_char_sha256")
        )
        assertTrue(badShaResult is ManifestParseResult.Invalid)
        assertEquals(
            UpdateErrorCategory.INVALID_MANIFEST,
            (badShaResult as ManifestParseResult.Invalid).category
        )
    }

    // -------------------------------------------------------------------------
    // Scenario 5: Network unavailable
    // -------------------------------------------------------------------------
    @Test
    fun scenario05_networkUnavailable_handledGracefullyWithoutCrash() = runBlocking {
        val transport = FakeUpdateTransport(
            manifestResult = ManifestTransportResult.Success(buildValidManifestJson())
        )
        val manager = AppUpdateManager(
            appContext = context,
            transport = transport,
            isOnlineProvider = { false },
            installedVersionCodeOverride = 1,
            defaultManifestEndpointOverride = testEndpointUrl
        )

        val outcome = manager.checkForUpdates(isManual = true)
        assertTrue(outcome is UpdateCheckOutcome.Failed)
        assertEquals(UpdateErrorCategory.NETWORK_UNAVAILABLE, (outcome as UpdateCheckOutcome.Failed).category)
        assertEquals(UpdateProcessStage.ERROR, manager.uiState.value.stage)
        assertEquals(0, transport.manifestFetchCount)
    }

    // -------------------------------------------------------------------------
    // Scenario 6: HTTP 404 / 500 server errors
    // -------------------------------------------------------------------------
    @Test
    fun scenario06_http404And500Errors_classifiedAccurately() = runBlocking {
        val transport404 = FakeUpdateTransport(
            manifestResult = ManifestTransportResult.Failure(
                category = DefaultHttpUpdateNetworkTransport.classifyHttpStatus(404),
                message = "HTTP 404 Not Found",
                httpStatusCode = 404
            )
        )
        val manager404 = AppUpdateManager(
            appContext = context,
            transport = transport404,
            installedVersionCodeOverride = 1,
            defaultManifestEndpointOverride = testEndpointUrl
        )
        val out404 = manager404.checkForUpdates(isManual = true)
        assertTrue(out404 is UpdateCheckOutcome.Failed)
        assertEquals(UpdateErrorCategory.HTTP_NOT_FOUND, (out404 as UpdateCheckOutcome.Failed).category)
        assertEquals(404, out404.httpStatusCode)

        val transport500 = FakeUpdateTransport(
            manifestResult = ManifestTransportResult.Failure(
                category = DefaultHttpUpdateNetworkTransport.classifyHttpStatus(500),
                message = "HTTP 500 Internal Server Error",
                httpStatusCode = 500
            )
        )
        val manager500 = AppUpdateManager(
            appContext = context,
            transport = transport500,
            installedVersionCodeOverride = 1,
            defaultManifestEndpointOverride = testEndpointUrl
        )
        val out500 = manager500.checkForUpdates(isManual = true)
        assertTrue(out500 is UpdateCheckOutcome.Failed)
        assertEquals(UpdateErrorCategory.HTTP_SERVER_ERROR, (out500 as UpdateCheckOutcome.Failed).category)
        assertEquals(500, out500.httpStatusCode)
    }

    // -------------------------------------------------------------------------
    // Scenario 7: Interrupted download & resumable retry
    // -------------------------------------------------------------------------
    @Test
    fun scenario07_interruptedDownload_preservesPartialBytesAndResumesCleanly() = runBlocking {
        val splitOffset = 16
        val firstHalf = validApkBytes.copyOfRange(0, splitOffset)
        val secondHalf = validApkBytes.copyOfRange(splitOffset, validApkBytes.size)
        var attempt = 0
        val recordedResumeOffsets = mutableListOf<Long>()

        val transport = FakeUpdateTransport(
            manifestResult = ManifestTransportResult.Success(buildValidManifestJson()),
            downloadHandler = { _, destFile, resumeFromBytes, onProgress ->
                attempt++
                recordedResumeOffsets.add(resumeFromBytes)
                if (attempt == 1) {
                    // Write first half and simulate mid-stream network drop
                    FileOutputStream(destFile, false).use { it.write(firstHalf) }
                    onProgress(firstHalf.size.toLong(), validApkBytes.size.toLong())
                    ApkDownloadTransportResult.Failure(
                        category = UpdateErrorCategory.DOWNLOAD_INTERRUPTED,
                        message = "Connection reset after $splitOffset bytes",
                        bytesWrittenBeforeFailure = firstHalf.size.toLong()
                    )
                } else {
                    // Resume from splitOffset and append second half
                    FileOutputStream(destFile, true).use { it.write(secondHalf) }
                    onProgress(validApkBytes.size.toLong(), validApkBytes.size.toLong())
                    ApkDownloadTransportResult.Success(
                        file = destFile,
                        totalBytesWritten = validApkBytes.size.toLong(),
                        resumedFromBytes = resumeFromBytes
                    )
                }
            }
        )

        val manager = AppUpdateManager(
            appContext = context,
            transport = transport,
            verifier = createMatchingVerifier(archiveVersionCode = 25),
            installedVersionCodeOverride = 1,
            defaultManifestEndpointOverride = testEndpointUrl
        )

        manager.checkForUpdates(isManual = true)

        // First attempt is interrupted
        val firstResult = manager.downloadAndVerifyUpdate()
        assertTrue(firstResult is ApkVerificationOutcome.Failed)
        assertEquals(
            UpdateErrorCategory.DOWNLOAD_INTERRUPTED,
            (firstResult as ApkVerificationOutcome.Failed).category
        )
        assertTrue(manager.uiState.value.hasPartialResumableDownload)
        assertEquals(splitOffset.toLong(), manager.uiState.value.downloadedBytes)

        // Second attempt resumes from splitOffset and verifies SHA-256
        val secondResult = manager.downloadAndVerifyUpdate()
        assertTrue(secondResult is ApkVerificationOutcome.Verified)
        assertEquals(listOf(0L, splitOffset.toLong()), recordedResumeOffsets)
        assertEquals(UpdateProcessStage.READY_TO_INSTALL, manager.uiState.value.stage)
    }

    // -------------------------------------------------------------------------
    // Scenario 8: Incorrect SHA-256 (hash mismatch rejection + immediate file deletion)
    // -------------------------------------------------------------------------
    @Test
    fun scenario08_incorrectSha256_rejectsAndDeletesCorruptedApkImmediately() = runBlocking {
        val corruptedBytes = validApkBytes.clone().also { it[it.lastIndex] = (it.last() + 1).toByte() }
        val transport = FakeUpdateTransport(
            manifestResult = ManifestTransportResult.Success(buildValidManifestJson(sha256 = validApkSha256)),
            downloadHandler = { _, destFile, _, onProgress ->
                destFile.writeBytes(corruptedBytes)
                onProgress(corruptedBytes.size.toLong(), corruptedBytes.size.toLong())
                ApkDownloadTransportResult.Success(
                    file = destFile,
                    totalBytesWritten = corruptedBytes.size.toLong(),
                    resumedFromBytes = 0L
                )
            }
        )

        val manager = AppUpdateManager(
            appContext = context,
            transport = transport,
            verifier = createMatchingVerifier(archiveVersionCode = 25),
            installedVersionCodeOverride = 1,
            defaultManifestEndpointOverride = testEndpointUrl
        )

        manager.checkForUpdates(isManual = true)
        val outcome = manager.downloadAndVerifyUpdate()

        assertTrue(outcome is ApkVerificationOutcome.Failed)
        assertEquals(UpdateErrorCategory.SHA256_MISMATCH, (outcome as ApkVerificationOutcome.Failed).category)
        assertEquals(UpdateProcessStage.ERROR, manager.uiState.value.stage)
        assertNull(manager.uiState.value.verifiedApkPath)

        // Verify both partial and final APK files were deleted from disk
        val partialFile = manager.getPartialApkFile(25)
        val finalFile = manager.getFinalVerifiedApkFile(25, validApkSha256)
        assertFalse("Corrupted partial APK must be deleted", partialFile.exists())
        assertFalse("Corrupted final APK must not exist", finalFile.exists())
    }

    // -------------------------------------------------------------------------
    // Scenario 9: APK signature mismatch (different signing certificate rejected & deleted)
    // -------------------------------------------------------------------------
    @Test
    fun scenario09_apkSignatureMismatch_rejectsAndDeletesUntrustedApk() = runBlocking {
        val attackerCertDigest = "ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff"
        val mismatchedVerifier = createMatchingVerifier(
            archiveVersionCode = 25,
            archiveCertDigests = setOf(attackerCertDigest)
        )
        val transport = FakeUpdateTransport(
            manifestResult = ManifestTransportResult.Success(buildValidManifestJson()),
            downloadHandler = { _, destFile, _, _ ->
                destFile.writeBytes(validApkBytes)
                ApkDownloadTransportResult.Success(destFile, validApkBytes.size.toLong(), 0L)
            }
        )

        val manager = AppUpdateManager(
            appContext = context,
            transport = transport,
            verifier = mismatchedVerifier,
            installedVersionCodeOverride = 1,
            defaultManifestEndpointOverride = testEndpointUrl
        )

        manager.checkForUpdates(isManual = true)
        val outcome = manager.downloadAndVerifyUpdate()

        assertTrue(outcome is ApkVerificationOutcome.Failed)
        assertEquals(
            UpdateErrorCategory.APK_SIGNATURE_MISMATCH,
            (outcome as ApkVerificationOutcome.Failed).category
        )
        assertEquals(UpdateProcessStage.ERROR, manager.uiState.value.stage)
        assertFalse(manager.getPartialApkFile(25).exists())
        assertFalse(manager.getFinalVerifiedApkFile(25, validApkSha256).exists())
    }

    // -------------------------------------------------------------------------
    // Scenario 10: Installation permission missing (Android 8.0+ REQUEST_INSTALL_PACKAGES)
    // -------------------------------------------------------------------------
    @Test
    fun scenario10_installationPermissionMissing_directsToManageUnknownAppSources() = runBlocking {
        var canInstall = false
        val installer = DefaultAndroidApkInstaller(
            canInstallCheckerOverride = { canInstall },
            uriBuilderOverride = { _, file -> Uri.fromFile(file) },
            intentLauncherOverride = { _, _ -> }
        )
        val transport = FakeUpdateTransport(
            manifestResult = ManifestTransportResult.Success(buildValidManifestJson()),
            downloadHandler = { _, destFile, _, _ ->
                destFile.writeBytes(validApkBytes)
                ApkDownloadTransportResult.Success(destFile, validApkBytes.size.toLong(), 0L)
            }
        )

        val manager = AppUpdateManager(
            appContext = context,
            transport = transport,
            verifier = createMatchingVerifier(archiveVersionCode = 25),
            apkInstaller = installer,
            installedVersionCodeOverride = 1,
            defaultManifestEndpointOverride = testEndpointUrl
        )

        manager.checkForUpdates(isManual = true)
        val verifyRes = manager.downloadAndVerifyUpdate()
        assertTrue(verifyRes is ApkVerificationOutcome.Verified)

        val installOutcome = manager.proceedToInstall(context)
        assertTrue(installOutcome is ApkInstallLaunchOutcome.PermissionRequired)
        val settingsIntent = (installOutcome as ApkInstallLaunchOutcome.PermissionRequired).settingsIntent
        assertEquals(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, settingsIntent.action)
        assertEquals("package:${context.packageName}", settingsIntent.dataString)
        assertEquals(UpdateProcessStage.PERMISSION_REQUIRED, manager.uiState.value.stage)

        // When user grants permission and returns to app, stage transitions to READY_TO_INSTALL
        canInstall = true
        manager.onActivityResumed(context)
        assertEquals(UpdateProcessStage.READY_TO_INSTALL, manager.uiState.value.stage)
    }

    // -------------------------------------------------------------------------
    // Scenario 11: User cancels installation (never falsely claims success, retains verified APK)
    // -------------------------------------------------------------------------
    @Test
    fun scenario11_userCancelsInstallation_transitionsToInstallCancelledAndRetainsVerifiedApk() = runBlocking {
        var launchedIntent: Intent? = null
        val installer = DefaultAndroidApkInstaller(
            canInstallCheckerOverride = { true },
            uriBuilderOverride = { _, file -> Uri.parse("content://${context.packageName}.fileprovider/apk_updates/${file.name}") },
            intentLauncherOverride = { _, intent -> launchedIntent = intent }
        )
        val transport = FakeUpdateTransport(
            manifestResult = ManifestTransportResult.Success(buildValidManifestJson()),
            downloadHandler = { _, destFile, _, _ ->
                destFile.writeBytes(validApkBytes)
                ApkDownloadTransportResult.Success(destFile, validApkBytes.size.toLong(), 0L)
            }
        )

        val manager = AppUpdateManager(
            appContext = context,
            transport = transport,
            verifier = createMatchingVerifier(archiveVersionCode = 25),
            apkInstaller = installer,
            installedVersionCodeOverride = 1,
            defaultManifestEndpointOverride = testEndpointUrl
        )

        manager.checkForUpdates(isManual = true)
        manager.downloadAndVerifyUpdate()

        val launchOutcome = manager.proceedToInstall(context)
        assertTrue(launchOutcome is ApkInstallLaunchOutcome.InstallerLaunched)
        assertNotNull(launchedIntent)
        assertEquals(Intent.ACTION_VIEW, launchedIntent?.action)
        assertEquals("application/vnd.android.package-archive", launchedIntent?.type)
        assertEquals(UpdateProcessStage.INSTALLING, manager.uiState.value.stage)

        // User returns to the app after cancelling the system package installer prompt
        manager.onActivityResumed(context)
        assertEquals(UpdateProcessStage.INSTALL_CANCELLED, manager.uiState.value.stage)
        assertEquals(UpdateErrorCategory.INSTALL_CANCELLED, manager.uiState.value.errorCategory)
        assertNotNull("Verified APK path must remain available for instant retry", manager.uiState.value.verifiedApkPath)
        assertTrue(File(manager.uiState.value.verifiedApkPath!!).exists())
    }

    // -------------------------------------------------------------------------
    // Scenario 12: Duplicate update check & duplicate download prevention
    // -------------------------------------------------------------------------
    @Test
    fun scenario12_duplicateUpdateCheckAndDuplicateDownloadPrevention() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        var downloadCallCount = 0

        val transport = FakeUpdateTransport(
            manifestResult = ManifestTransportResult.Success(buildValidManifestJson()),
            onBeforeManifestReturn = { gate.await() },
            downloadHandler = { _, destFile, _, _ ->
                downloadCallCount++
                destFile.writeBytes(validApkBytes)
                ApkDownloadTransportResult.Success(destFile, validApkBytes.size.toLong(), 0L)
            }
        )

        val manager = AppUpdateManager(
            appContext = context,
            transport = transport,
            verifier = createMatchingVerifier(archiveVersionCode = 25),
            installedVersionCodeOverride = 1,
            defaultManifestEndpointOverride = testEndpointUrl
        )

        val firstCheck = async { manager.checkForUpdates(isManual = true) }
        // Wait briefly until firstCheck enters CHECKING stage
        while (manager.uiState.value.stage != UpdateProcessStage.CHECKING) {
            kotlinx.coroutines.delay(5)
        }

        // Second concurrent check while first is in flight must be skipped immediately
        val duplicateCheck = manager.checkForUpdates(isManual = true)
        assertTrue(duplicateCheck is UpdateCheckOutcome.SkippedDuplicateInFlight)

        gate.complete(Unit)
        assertTrue(firstCheck.await() is UpdateCheckOutcome.UpdateAvailable)
        assertEquals(1, transport.manifestFetchCount)

        // First download writes and verifies the APK
        assertTrue(manager.downloadAndVerifyUpdate() is ApkVerificationOutcome.Verified)
        assertEquals(1, downloadCallCount)

        // Second download call for the same version reuses the verified APK with 0 network downloads
        assertTrue(manager.downloadAndVerifyUpdate() is ApkVerificationOutcome.Verified)
        assertEquals(1, downloadCallCount)
    }

    // -------------------------------------------------------------------------
    // Scenario 13: App restart during download (persisted download state recovery)
    // -------------------------------------------------------------------------
    @Test
    fun scenario13_appRestartDuringDownload_recoversPartialStateAndResumes() = runBlocking {
        val partialBytes = validApkBytes.copyOfRange(0, 12)
        val remainingBytes = validApkBytes.copyOfRange(12, validApkBytes.size)
        val sharedPrefs = context.getSharedPreferences(AppUpdateManager.PREFS_NAME, Context.MODE_PRIVATE)

        val firstTransport = FakeUpdateTransport(
            manifestResult = ManifestTransportResult.Success(buildValidManifestJson()),
            downloadHandler = { _, destFile, _, _ ->
                destFile.writeBytes(partialBytes)
                ApkDownloadTransportResult.Failure(
                    category = UpdateErrorCategory.DOWNLOAD_INTERRUPTED,
                    message = "Process killed mid-download",
                    bytesWrittenBeforeFailure = partialBytes.size.toLong()
                )
            }
        )

        val managerBeforeRestart = AppUpdateManager(
            appContext = context,
            transport = firstTransport,
            verifier = createMatchingVerifier(archiveVersionCode = 25),
            installedVersionCodeOverride = 1,
            defaultManifestEndpointOverride = testEndpointUrl,
            prefsOverride = sharedPrefs
        )
        managerBeforeRestart.checkForUpdates(isManual = true)
        managerBeforeRestart.downloadAndVerifyUpdate()

        // Simulate app restart by instantiating a brand new AppUpdateManager with the same prefs & cacheDir
        var resumedOffsetOnNewInstance = -1L
        val secondTransport = FakeUpdateTransport(
            manifestResult = ManifestTransportResult.Success(buildValidManifestJson()),
            downloadHandler = { _, destFile, resumeFromBytes, _ ->
                resumedOffsetOnNewInstance = resumeFromBytes
                FileOutputStream(destFile, true).use { it.write(remainingBytes) }
                ApkDownloadTransportResult.Success(destFile, validApkBytes.size.toLong(), resumeFromBytes)
            }
        )

        val managerAfterRestart = AppUpdateManager(
            appContext = context,
            transport = secondTransport,
            verifier = createMatchingVerifier(archiveVersionCode = 25),
            installedVersionCodeOverride = 1,
            defaultManifestEndpointOverride = testEndpointUrl,
            prefsOverride = sharedPrefs
        )

        // Verify persisted partial download state was recovered automatically in init
        assertEquals(UpdateProcessStage.UPDATE_AVAILABLE, managerAfterRestart.uiState.value.stage)
        assertTrue(managerAfterRestart.uiState.value.hasPartialResumableDownload)
        assertEquals(partialBytes.size.toLong(), managerAfterRestart.uiState.value.downloadedBytes)
        assertEquals(25, managerAfterRestart.uiState.value.availableManifest?.versionCode)

        // Resuming download on new instance continues from byte 12
        val verifyAfterRestart = managerAfterRestart.downloadAndVerifyUpdate()
        assertTrue(verifyAfterRestart is ApkVerificationOutcome.Verified)
        assertEquals(partialBytes.size.toLong(), resumedOffsetOnNewInstance)
        assertEquals(UpdateProcessStage.READY_TO_INSTALL, managerAfterRestart.uiState.value.stage)
    }

    // -------------------------------------------------------------------------
    // Scenario 14: Failed GitHub upload / CI publish guard & monotonic versionCode validation
    // -------------------------------------------------------------------------
    @Test
    fun scenario14_failedGitHubUploadAndMonotonicVersionCodeGuard_blocksManifestPublishing() {
        // 1. When APK build fails -> blocked
        val buildFailedRes = UpdateManifestValidator.validateCiPublishGuard(
            buildSucceeded = false,
            apkUploadSucceeded = false,
            resolvedDriveApkFileId = validDriveFileId,
            calculatedSha256 = validApkSha256,
            versionCode = 25,
            versionName = "2.5.0",
            previousPublishedVersionCode = 24
        )
        assertTrue(buildFailedRes is ManifestParseResult.Invalid)
        assertEquals(
            UpdateErrorCategory.PUBLISH_GUARD_BLOCKED,
            (buildFailedRes as ManifestParseResult.Invalid).category
        )

        // 2. When rclone Google Drive APK upload fails -> blocked
        val uploadFailedRes = UpdateManifestValidator.validateCiPublishGuard(
            buildSucceeded = true,
            apkUploadSucceeded = false,
            resolvedDriveApkFileId = validDriveFileId,
            calculatedSha256 = validApkSha256,
            versionCode = 25,
            versionName = "2.5.0",
            previousPublishedVersionCode = 24
        )
        assertTrue(uploadFailedRes is ManifestParseResult.Invalid)
        assertEquals(
            UpdateErrorCategory.PUBLISH_GUARD_BLOCKED,
            (uploadFailedRes as ManifestParseResult.Invalid).category
        )

        // 3. When new versionCode <= previousPublishedVersionCode -> blocked by monotonic guard
        val nonMonotonicRes = UpdateManifestValidator.validateCiPublishGuard(
            buildSucceeded = true,
            apkUploadSucceeded = true,
            resolvedDriveApkFileId = validDriveFileId,
            calculatedSha256 = validApkSha256,
            versionCode = 25,
            versionName = "2.5.0",
            previousPublishedVersionCode = 25
        )
        assertTrue(nonMonotonicRes is ManifestParseResult.Invalid)
        assertEquals(
            UpdateErrorCategory.PUBLISH_GUARD_BLOCKED,
            (nonMonotonicRes as ManifestParseResult.Invalid).category
        )

        // 4. When both build and upload succeed and versionCode > previousPublishedVersionCode -> allowed
        val validPublishRes = UpdateManifestValidator.validateCiPublishGuard(
            buildSucceeded = true,
            apkUploadSucceeded = true,
            resolvedDriveApkFileId = validDriveFileId,
            calculatedSha256 = validApkSha256,
            versionCode = 25,
            versionName = "2.5.0",
            previousPublishedVersionCode = 24
        )
        assertTrue(validPublishRes is ManifestParseResult.Valid)
    }

    // -------------------------------------------------------------------------
    // Scenario 15: Invalid or missing Drive APK ID, Full-Field Asymmetric Signature, & Gateway URL routing
    // -------------------------------------------------------------------------
    @Test
    fun scenario15_invalidOrMissingDriveApkId_andFullFieldAsymmetricManifestSignatureCheck() = runBlocking {
        // 1. Missing apkFileId
        val missingIdRes = UpdateManifestValidator.parseAndValidate(
            buildValidManifestJson(apkFileId = "")
        )
        assertTrue(missingIdRes is ManifestParseResult.Invalid)
        assertEquals(
            UpdateErrorCategory.INVALID_DRIVE_FILE_ID,
            (missingIdRes as ManifestParseResult.Invalid).category
        )

        // 2. Placeholder "GOOGLE_DRIVE_FILE_ID" rejected
        val placeholderIdRes = UpdateManifestValidator.parseAndValidate(
            buildValidManifestJson(apkFileId = "GOOGLE_DRIVE_FILE_ID")
        )
        assertTrue(placeholderIdRes is ManifestParseResult.Invalid)
        assertEquals(
            UpdateErrorCategory.INVALID_DRIVE_FILE_ID,
            (placeholderIdRes as ManifestParseResult.Invalid).category
        )

        // 3. Asymmetric SHA256withRSA manifest signature verification over ALL security-critical fields
        val keyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val pubKeyBase64 = Base64.getEncoder().encodeToString(keyPair.public.encoded)
        val fileSize = validApkBytes.size.toLong()
        val canonicalPayload =
            "v1|versionCode=25|versionName=2.5.0|apkFileId=$validDriveFileId|apkFileName=ScholarAI-2.5.0.apk|sha256=$validApkSha256|fileSizeBytes=$fileSize|mandatory=false|minimumSupportedVersion=1|publishedAt=2026-12-09T16:00:00Z"
        val sigBytes = Signature.getInstance("SHA256withRSA").run {
            initSign(keyPair.private)
            update(canonicalPayload.toByteArray(Charsets.UTF_8))
            sign()
        }
        val sigBase64 = Base64.getEncoder().encodeToString(sigBytes)

        val signedJson = buildValidManifestJson(signature = sigBase64)
        val managerSigned = AppUpdateManager(
            appContext = context,
            transport = FakeUpdateTransport(ManifestTransportResult.Success(signedJson)),
            verifier = createMatchingVerifier(archiveVersionCode = 25),
            installedVersionCodeOverride = 1,
            defaultManifestEndpointOverride = "https://scholarai-gateway.example.workers.dev/v1/update/manifest",
            signingPublicKeyBase64Override = pubKeyBase64
        )
        val signedOutcome = managerSigned.checkForUpdates(isManual = true)
        assertTrue(signedOutcome is UpdateCheckOutcome.UpdateAvailable)
        val resolvedManifest = (signedOutcome as UpdateCheckOutcome.UpdateAvailable).manifest
        assertEquals(
            "https://scholarai-gateway.example.workers.dev/v1/update/download?fileId=$validDriveFileId",
            resolvedManifest.resolveDownloadUrl("https://scholarai-gateway.example.workers.dev/v1/update/manifest")
        )

        // Tampering with mandatory flag (or versionCode) invalidates the full-field signature
        val tamperedMandatoryJson = buildValidManifestJson(mandatory = true, signature = sigBase64)
        val managerTampered = AppUpdateManager(
            appContext = context,
            transport = FakeUpdateTransport(ManifestTransportResult.Success(tamperedMandatoryJson)),
            verifier = createMatchingVerifier(archiveVersionCode = 25),
            installedVersionCodeOverride = 1,
            defaultManifestEndpointOverride = testEndpointUrl,
            signingPublicKeyBase64Override = pubKeyBase64
        )
        val tamperedOutcome = managerTampered.checkForUpdates(isManual = true)
        assertTrue(tamperedOutcome is UpdateCheckOutcome.Failed)
        assertEquals(
            UpdateErrorCategory.MANIFEST_SIGNATURE_INVALID,
            (tamperedOutcome as UpdateCheckOutcome.Failed).category
        )
    }

    // -------------------------------------------------------------------------
    // Scenario 16: Google Drive share link auto-conversion (/file/d/<ID>/view -> raw download) & HTML detection
    // -------------------------------------------------------------------------
    @Test
    fun scenario16_googleDriveShareLinkNormalizationAndHtmlDetection() = runBlocking {
        val manager = AppUpdateManager(
            appContext = context,
            transport = FakeUpdateTransport(ManifestTransportResult.Success(buildValidManifestJson())),
            installedVersionCodeOverride = 1
        )

        val expectedRaw = "https://drive.usercontent.google.com/download?id=$validDriveFileId&export=download&confirm=t"

        // 1. Standard Drive share link (/file/d/<ID>/view?usp=sharing) -> converted automatically
        assertEquals(
            expectedRaw,
            manager.normalizeEndpointOrDriveIdToUrl("https://drive.google.com/file/d/$validDriveFileId/view?usp=sharing")
        )
        // 2. Drive open?id= link -> converted automatically
        assertEquals(
            expectedRaw,
            manager.normalizeEndpointOrDriveIdToUrl("https://drive.google.com/open?id=$validDriveFileId")
        )
        // 3. Drive uc?export=download&id= link -> converted automatically
        assertEquals(
            expectedRaw,
            manager.normalizeEndpointOrDriveIdToUrl("https://drive.google.com/uc?export=download&id=$validDriveFileId")
        )
        // 4. Raw Drive File ID -> converted automatically
        assertEquals(
            expectedRaw,
            manager.normalizeEndpointOrDriveIdToUrl(validDriveFileId)
        )
        // 5. HTML <!DOCTYPE response -> detected clearly instead of raw JSONObject crash
        val htmlRes = UpdateManifestValidator.parseAndValidate("<!DOCTYPE html><html><body>Sign in</body></html>")
        assertTrue(htmlRes is ManifestParseResult.Invalid)
        assertTrue((htmlRes as ManifestParseResult.Invalid).reason.contains("HTML"))
    }

    // -------------------------------------------------------------------------
    // Scenario 17: Google Drive manifest URL must resolve APK downloadUrl cleanly
    // -------------------------------------------------------------------------
    @Test
    fun scenario17_googleDriveManifestEndpointResolvesToApkDownloadUrl_neverCorruptsWithWorkerPath() {
        val manifestFileId = "1ManifestJsonDriveFileId9999"
        val apkFileId = "1ApkBinaryDriveFileId8888"
        val normalizedManifestUrl =
            "https://drive.usercontent.google.com/download?id=$manifestFileId&export=download&confirm=t"
        val expectedApkUrl =
            "https://drive.usercontent.google.com/download?id=$apkFileId&export=download&confirm=t"

        val manifest = UpdateManifest(
            versionCode = 136,
            versionName = "1.0.136",
            apkFileId = apkFileId,
            apkFileName = "ScholarAI-1.0.136.apk",
            sha256 = validApkSha256,
            fileSizeBytes = 43_300_000L,
            downloadUrl = expectedApkUrl
        )

        // Direct Google Drive manifest endpoint must resolve to the APK's own download URL
        assertEquals(expectedApkUrl, manifest.resolveDownloadUrl(normalizedManifestUrl))
        assertEquals(
            expectedApkUrl,
            manifest.resolveDownloadUrl("https://drive.google.com/file/d/$manifestFileId/view?usp=sharing")
        )
        // Cloudflare Worker endpoints still route through /v1/update/download?fileId=<apkFileId>
        assertEquals(
            "https://updates.scholarai.workers.dev/v1/update/download?fileId=$apkFileId",
            manifest.resolveDownloadUrl("https://updates.scholarai.workers.dev/v1/update/manifest")
        )
        assertEquals(
            "https://updates.scholarai.workers.dev/v1/update/download?fileId=$apkFileId",
            manifest.resolveDownloadUrl("https://updates.scholarai.workers.dev")
        )
    }

    private class FakeUpdateTransport(
        private val manifestResult: ManifestTransportResult,
        private val onBeforeManifestReturn: (suspend () -> Unit)? = null,
        private val downloadHandler: (suspend (
            url: String,
            destinationFile: File,
            resumeFromBytes: Long,
            onProgress: (Long, Long) -> Unit
        ) -> ApkDownloadTransportResult)? = null
    ) : UpdateNetworkTransport {
        var manifestFetchCount: Int = 0
            private set

        override suspend fun fetchManifest(url: String): ManifestTransportResult {
            manifestFetchCount++
            onBeforeManifestReturn?.invoke()
            return manifestResult
        }

        override suspend fun downloadApk(
            url: String,
            destinationFile: File,
            resumeFromBytes: Long,
            onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
        ): ApkDownloadTransportResult {
            return downloadHandler?.invoke(url, destinationFile, resumeFromBytes, onProgress)
                ?: ApkDownloadTransportResult.Failure(
                    category = UpdateErrorCategory.UNKNOWN,
                    message = "No download handler configured"
                )
        }
    }
}
