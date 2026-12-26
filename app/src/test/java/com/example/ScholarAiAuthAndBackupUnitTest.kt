package com.example

import com.example.core.AppLanguage
import com.example.core.AppPreferences
import com.example.core.SafePreferencesBackupCodec
import com.example.core.ThemePreference
import com.example.data.ai.GeminiModelOption
import com.example.data.backup.CloudStorageProvider
import com.example.data.backup.RemoteFileInfo
import com.example.data.backup.removeExpiredBackupFiles
import com.example.data.backup.BackupCollector
import com.example.data.backup.BackupCompressor
import com.example.data.backup.BackupDatabaseSnapshot
import com.example.data.backup.BackupFileAsset
import com.example.data.backup.BackupJsonCodec
import com.example.data.backup.BackupManifest
import com.example.data.backup.BackupManifestManager
import com.example.data.backup.BackupSerializer
import com.example.data.backup.BackupSnapshotEntry
import com.example.data.backup.BackupVerifier
import com.example.data.backup.ConflictResolutionStrategy
import com.example.data.backup.OneDriveBackupProvider
import com.example.data.backup.RemoteFolderIds
import com.example.data.backup.RestoreMergeEngine
import com.example.data.backup.ZipSourceEntry
import com.example.data.local.LocalChatMessageEntity
import com.example.data.local.LocalConversationEntity
import com.example.data.local.LocalFlashcardEntity
import com.example.data.local.LocalSubjectEntity
import com.example.data.local.PdfAnnotationEntity
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.data.remote.AuthFailureReason
import com.example.data.remote.AuthTraceStage
import com.example.data.remote.TYPE_GOOGLE_ID_TOKEN_SIWG_CREDENTIAL_COMPAT
import com.example.data.remote.classifyAuthFailure
import com.example.data.remote.isSupportedGoogleIdCredentialType
import com.example.data.remote.sanitizeDiagnosticText
import com.example.data.remote.validateGoogleIdTokenStructure
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ScholarAiAuthAndBackupUnitTest {

    // -------------------------------------------------------------------------
    // 1. PHASE 1 AUTH AUDIT & DIAGNOSTIC CLASSIFIER TESTS
    // -------------------------------------------------------------------------

    @Test
    fun classifyAuthFailure_huaweiWithPlayServicesReady_doesNotHijackSha1Error() {
        val diag = classifyAuthFailure(
            stage = "credential_manager",
            exceptionClassName = "GetCredentialCancellationException",
            errorType = "android.credentials.GetCredentialException.TYPE_USER_CANCELED",
            errorCode = "",
            rawMessage = "[16] Account reauth failed.",
            isPlayServicesReady = true,
            isHuaweiOrHonorDevice = true,
            buildType = "release",
            runtimeSha1 = "AA:BB:CC:DD"
        )
        assertEquals(AuthFailureReason.SHA1_OR_OAUTH_CONFIG_MISMATCH, diag.reason)
        assertTrue(diag.technicalHint.contains("AA:BB:CC:DD"))
        assertTrue(diag.userMessageEn.contains("release", ignoreCase = true))
    }

    @Test
    fun classifyAuthFailure_huaweiWithoutPlayServices_reportsGmsUnavailable() {
        val diag = classifyAuthFailure(
            stage = "credential_manager",
            exceptionClassName = "GetCredentialProviderConfigurationException",
            errorType = "androidx.credentials.TYPE_GET_CREDENTIAL_PROVIDER_CONFIGURATION_EXCEPTION",
            errorCode = "",
            rawMessage = "No credential manager provider available",
            isPlayServicesReady = false,
            isHuaweiOrHonorDevice = true,
            buildType = "debug"
        )
        assertEquals(AuthFailureReason.PLAY_SERVICES_UNAVAILABLE, diag.reason)
    }

    @Test
    fun classifyAuthFailure_pureUserCancellation_neverSilentAndIncludesActionableDiagnostics() {
        val diag = classifyAuthFailure(
            stage = AuthTraceStage.ACCOUNT_SELECTION_INITIATED.code,
            exceptionClassName = "GetCredentialCancellationException",
            errorType = "TYPE_USER_CANCELED",
            errorCode = "",
            rawMessage = "activity is cancelled by the user.",
            isPlayServicesReady = true,
            isHuaweiOrHonorDevice = false,
            buildType = "release",
            runtimeSha1 = "11:22:33:44",
            elapsedMs = 1420L,
            traceSummary = "1:INITIATED"
        )
        assertEquals(AuthFailureReason.CANCELLED, diag.reason)
        assertEquals("CREDENTIAL_CANCELLED", diag.errorCode)
        assertEquals("GetCredentialCancellationException", diag.exceptionClass)
        assertTrue(diag.userMessageAr.isNotBlank())
        assertTrue(diag.userMessageEn.contains("SHA-1", ignoreCase = true))
        assertTrue(diag.technicalHint.contains("11:22:33:44"))
        assertTrue(diag.technicalHint.contains("1420ms"))
        assertEquals("1:INITIATED", diag.traceSummary)
    }

    @Test
    fun googleIdCredentialType_acceptsBothStandardAndSiwgTypes() {
        assertTrue(isSupportedGoogleIdCredentialType(TYPE_GOOGLE_ID_TOKEN_CREDENTIAL))
        assertTrue(isSupportedGoogleIdCredentialType(TYPE_GOOGLE_ID_TOKEN_SIWG_CREDENTIAL_COMPAT))
        assertFalse(isSupportedGoogleIdCredentialType("androidx.credentials.TYPE_PASSWORD_CREDENTIAL"))
        assertFalse(isSupportedGoogleIdCredentialType(""))
    }

    @Test
    fun idTokenValidatorAndSanitizer_validateStructureAndNeverLeakSecrets() {
        val fakeJwt = "eyJhbGciOiJSUzI1NiJ9.eyJzdWIiOiIxMjM0NSJ9.signatureSegmentXYZ"
        val ok = validateGoogleIdTokenStructure(fakeJwt)
        assertTrue(ok.isValid)
        assertEquals(3, ok.segmentCount)
        assertEquals(fakeJwt.length, ok.length)

        val empty = validateGoogleIdTokenStructure("   ")
        assertFalse(empty.isValid)
        assertEquals("EMPTY_ID_TOKEN", empty.reason)

        val bad = validateGoogleIdTokenStructure("not-a-jwt-token")
        assertFalse(bad.isValid)

        val rawLog = "Error with jwt=$fakeJwt and access_token=ya29.secretTokenValue123 and key=AIzaSy1234567890abcdefghijk"
        val sanitized = sanitizeDiagnosticText(rawLog)
        assertFalse(sanitized.contains("eyJhbGciOiJSUzI1NiJ9"))
        assertFalse(sanitized.contains("ya29.secretTokenValue123"))
        assertFalse(sanitized.contains("AIzaSy1234567890"))
        assertTrue(sanitized.contains("[REDACTED_JWT]"))
        assertTrue(sanitized.contains("[REDACTED_KEY]"))
    }

    @Test
    fun authTraceStages_coverAllNineDiagnosticStagesInOrder() {
        val stages = AuthTraceStage.entries
        assertEquals(9, stages.size)
        stages.forEachIndexed { idx, stage ->
            assertEquals(idx + 1, stage.stepNumber)
            assertTrue(stage.labelEn.isNotBlank())
            assertTrue(stage.labelAr.isNotBlank())
        }
    }

    @Test
    fun classifyAuthFailure_noCredentialAndFirebaseAuthErrors_classifiedAccurately() {
        val noCred = classifyAuthFailure(
            stage = "credential_manager",
            exceptionClassName = "NoCredentialException",
            errorType = "TYPE_NO_CREDENTIAL",
            errorCode = "",
            rawMessage = "No credentials available",
            isPlayServicesReady = true,
            isHuaweiOrHonorDevice = false,
            buildType = "release"
        )
        assertEquals(AuthFailureReason.NO_GOOGLE_ACCOUNT, noCred.reason)

        val disabledProvider = classifyAuthFailure(
            stage = "firebase_exchange",
            exceptionClassName = "FirebaseAuthException",
            errorType = "FIREBASE_AUTH",
            errorCode = "ERROR_OPERATION_NOT_ALLOWED",
            rawMessage = "This operation is not allowed",
            isPlayServicesReady = true,
            isHuaweiOrHonorDevice = false,
            buildType = "debug"
        )
        assertEquals(AuthFailureReason.GOOGLE_PROVIDER_DISABLED, disabledProvider.reason)

        val appCheck = classifyAuthFailure(
            stage = "firebase_exchange",
            exceptionClassName = "FirebaseException",
            errorType = "FIREBASE_AUTH",
            errorCode = "",
            rawMessage = "App Check token is invalid",
            isPlayServicesReady = true,
            isHuaweiOrHonorDevice = false,
            buildType = "debug"
        )
        assertEquals(AuthFailureReason.APP_CHECK_REJECTED, appCheck.reason)

        val netErr = classifyAuthFailure(
            stage = "firebase_exchange",
            exceptionClassName = "FirebaseNetworkException",
            errorType = "FIREBASE_NETWORK",
            errorCode = "ERROR_NETWORK_REQUEST_FAILED",
            rawMessage = "A network error has occurred",
            isPlayServicesReady = true,
            isHuaweiOrHonorDevice = false,
            buildType = "debug"
        )
        assertEquals(AuthFailureReason.FIREBASE_NETWORK_ERROR, netErr.reason)
    }

    // -------------------------------------------------------------------------
    // 2. SAFE PREFERENCES BACKUP CODEC (STRICT SECRET EXCLUSION)
    // -------------------------------------------------------------------------

    @Test
    fun safePreferencesCodec_neverExportsOrOverwritesApiKeysOrTokens() {
        val original = AppPreferences(
            language = AppLanguage.EN,
            theme = ThemePreference.DARK,
            selectedModel = GeminiModelOption.GEMINI_3_5_FLASH,
            customGeminiApiKey = "AIzaSySUPER_SECRET_USER_KEY_12345",
            keepScreenOn = true
        )

        val exported = SafePreferencesBackupCodec.toSafeExportMap(original)
        assertFalse(exported.keys.any { it.contains("key", ignoreCase = true) })
        assertFalse(exported.values.any { it.contains("SUPER_SECRET") })
        assertEquals("en", exported["language"])
        assertEquals("dark", exported["theme"])
        assertEquals("true", exported["keep_screen_on"])

        // Simulate tampered backup map attempting to inject secrets
        val injectedMap = exported + mapOf(
            "custom_gemini_api_key" to "EVIL_KEY",
            "access_token" to "STOLEN_TOKEN",
            "password" to "123456"
        )
        val localBeforeRestore = AppPreferences(
            language = AppLanguage.AR,
            theme = ThemePreference.LIGHT,
            customGeminiApiKey = "LOCAL_PRIVATE_KEY_MUST_SURVIVE"
        )
        val restored = SafePreferencesBackupCodec.applySafeExportMap(localBeforeRestore, injectedMap)
        assertEquals(AppLanguage.EN, restored.language)
        assertEquals(ThemePreference.DARK, restored.theme)
        assertEquals(true, restored.keepScreenOn)
        assertEquals("LOCAL_PRIVATE_KEY_MUST_SURVIVE", restored.customGeminiApiKey)
    }

    // -------------------------------------------------------------------------
    // 3. INCREMENTAL BACKUP PLANNER & MANIFEST ROTATION (LATEST + PREVIOUS)
    // -------------------------------------------------------------------------

    @Test
    fun manifestManager_skipsUnchangedAssetsAndRetainsLatestAndPreviousSnapshots() {
        val pdfA = BackupFileAsset(
            assetId = "study_pdfs/neuro.pdf",
            category = "documents",
            relativePath = "study_pdfs/neuro.pdf",
            fileName = "neuro.pdf",
            sha256 = "aaaa1111",
            sizeBytes = 5_000_000L,
            modifiedAtMillis = 1000L,
            remoteFileId = "drive_file_A"
        )
        val pdfB = BackupFileAsset(
            assetId = "study_pdfs/cardio.pdf",
            category = "documents",
            relativePath = "study_pdfs/cardio.pdf",
            fileName = "cardio.pdf",
            sha256 = "bbbb2222",
            sizeBytes = 3_000_000L,
            modifiedAtMillis = 2000L,
            remoteFileId = "drive_file_B"
        )
        val snap1 = BackupSnapshotEntry(
            snapshotId = "snap_1",
            slot = "latest",
            createdAtMillis = 10_000L,
            appVersion = "1.0",
            dbSchemaVersion = 11,
            backupFormatVersion = 1,
            archiveFileName = "snap_1.zip",
            archiveRemoteFileId = "remote_zip_1",
            archiveSha256 = "ziphash1",
            archiveSizeBytes = 120_000L,
            totalAssetSizeBytes = 8_000_000L,
            subjectCount = 2,
            documentCount = 2,
            conversationCount = 3,
            messageCount = 45,
            assetCount = 2
        )
        val manifest1 = BackupManifest(
            firebaseUid = "uid_123",
            userEmail = "student@example.com",
            updatedAtMillis = 10_000L,
            latestSnapshot = snap1,
            previousSnapshot = null,
            history = listOf(snap1),
            assetIndex = mapOf(pdfA.assetId to pdfA, pdfB.assetId to pdfB)
        )

        // Next sync: pdfA unchanged, pdfB modified, smartboardC added
        val pdfBModified = pdfB.copy(sha256 = "bbbb9999", sizeBytes = 3_100_000L, remoteFileId = "")
        val boardC = BackupFileAsset(
            assetId = "smartboard_images/diagram1.png",
            category = "smartboard",
            relativePath = "smartboard_images/diagram1.png",
            fileName = "diagram1.png",
            sha256 = "cccc3333",
            sizeBytes = 250_000L,
            modifiedAtMillis = 3000L
        )
        val plan = BackupManifestManager.computeIncrementalPlan(
            localAssets = listOf(pdfA.copy(remoteFileId = ""), pdfBModified, boardC),
            previousManifest = manifest1
        )
        assertEquals(1, plan.unchangedAssets.size)
        assertEquals("drive_file_A", plan.unchangedAssets.first().remoteFileId)
        assertEquals(2, plan.assetsToUpload.size)
        assertTrue(plan.assetsToUpload.any { it.assetId == pdfB.assetId && it.remoteFileId == "drive_file_B" })
        assertTrue(plan.assetsToUpload.any { it.assetId == boardC.assetId })

        val snap2 = snap1.copy(snapshotId = "snap_2", createdAtMillis = 20_000L, archiveFileName = "snap_2.zip", archiveRemoteFileId = "remote_zip_2")
        val manifest2 = BackupManifestManager.promoteNewSnapshot(
            existingManifest = manifest1,
            firebaseUid = "uid_123",
            userEmail = "student@example.com",
            newLatestSnapshot = snap2,
            finalAssetIndex = mapOf(pdfA.assetId to pdfA, pdfBModified.assetId to pdfBModified.copy(remoteFileId = "drive_file_B"), boardC.assetId to boardC.copy(remoteFileId = "drive_file_C")),
            nowMillis = 20_000L
        )

        assertEquals("snap_2", manifest2.latestSnapshot?.snapshotId)
        assertEquals("latest", manifest2.latestSnapshot?.slot)
        assertEquals("snap_1", manifest2.previousSnapshot?.snapshotId)
        assertEquals("previous", manifest2.previousSnapshot?.slot)

        val rotated = (3..4).fold(manifest2) { current, number ->
            BackupManifestManager.promoteNewSnapshot(current, "uid_123", "student@example.com",
                snap1.copy(snapshotId = "snap_$number", createdAtMillis = number * 10000L,
                    archiveRemoteFileId = "archive_$number"), current.assetIndex)
        }
        assertEquals(listOf("snap_4", "snap_3", "snap_2"), rotated.allAvailableSnapshots().map { it.snapshotId })
        assertEquals(manifest2.assetIndex, rotated.assetIndex)
        val deleted = mutableListOf<String>()
        val storage = object : CloudStorageProvider by OneDriveBackupProvider() {
            override suspend fun listFilesInFolder(folderId: String) = Result.success(listOf(
                RemoteFileInfo("remote_zip_1", "snap_1.zip"), RemoteFileInfo("remote_zip_2", "snap_2.zip"),
                RemoteFileInfo("unrelated", "snap_1.zip")
            ))
            override suspend fun deleteFile(remoteFileId: String): Result<Unit> {
                deleted.add(remoteFileId)
                return Result.success(Unit)
            }
        }
        runBlocking { storage.removeExpiredBackupFiles(RemoteFolderIds(latestFolderId = "backups"), manifest2, rotated) }
        assertEquals(listOf("remote_zip_1"), deleted)

        // Verify pure-Kotlin JSON round-trip of manifest
        val encoded = BackupJsonCodec.encodeManifest(manifest2)
        val decoded = BackupJsonCodec.decodeManifest(encoded)
        assertNotNull(decoded)
        assertEquals("uid_123", decoded!!.firebaseUid)
        assertEquals("snap_2", decoded.latestSnapshot?.snapshotId)
        assertEquals("snap_1", decoded.previousSnapshot?.snapshotId)
        assertEquals(3, decoded.assetIndex.size)
        assertEquals(pdfB.sha256, decoded.assetsFor("snap_1")[pdfB.assetId]?.sha256)
        assertEquals(pdfBModified.sha256, decoded.assetsFor("snap_2")[pdfB.assetId]?.sha256)
        assertEquals(setOf("snap_2", "snap_3"), rotated.historicalAssets.keys)
    }

    // -------------------------------------------------------------------------
    // 4. ZIP COMPRESSION, SHA-256 INTEGRITY & ZIP SLIP PROTECTION
    // -------------------------------------------------------------------------

    @Test
    fun backupCompressorAndVerifier_roundTrip_tamperDetection_andZipSlipGuard() {
        val tempDir = Files.createTempDirectory("scholarai_zip_test").toFile()
        try {
            val src1 = File(tempDir, "database_export.json").apply {
                writeText("{\"subjects\":[{\"id\":\"s1\",\"title\":\"Neuroanatomy\"}]}", Charsets.UTF_8)
            }
            val src2 = File(tempDir, "preferences_export.json").apply {
                writeText("{\"language\":\"ar\",\"theme\":\"dark\"}", Charsets.UTF_8)
            }
            val zipOut = File(tempDir, "backup.zip")
            val compressed = BackupCompressor.createZipArchive(
                entries = listOf(
                    ZipSourceEntry("database_export.json", src1),
                    ZipSourceEntry("preferences_export.json", src2)
                ),
                outputZipFile = zipOut
            )

            assertTrue(BackupVerifier.verifyFileChecksum(zipOut, compressed.sha256).isValid)

            val extractDir = File(tempDir, "extracted")
            val extractedFiles = BackupCompressor.extractZipArchiveSafely(zipOut, extractDir)
            assertEquals(2, extractedFiles.size)
            assertTrue(File(extractDir, "database_export.json").readText().contains("Neuroanatomy"))

            // Corrupt 1 byte and confirm SHA-256 verification catches it
            val tamperedBytes = zipOut.readBytes()
            tamperedBytes[tamperedBytes.size / 2] = (tamperedBytes[tamperedBytes.size / 2].toInt() xor 0xFF).toByte()
            val tamperedZip = File(tempDir, "tampered.zip").apply { writeBytes(tamperedBytes) }
            assertFalse(BackupVerifier.verifyFileChecksum(tamperedZip, compressed.sha256).isValid)

            // Zip Slip attack test
            val evilZip = File(tempDir, "evil.zip")
            ZipOutputStream(FileOutputStream(evilZip)).use { zos ->
                zos.putNextEntry(ZipEntry("../escaped_evil.txt"))
                zos.write("malicious".toByteArray())
                zos.closeEntry()
            }
            try {
                BackupCompressor.extractZipArchiveSafely(evilZip, File(tempDir, "safe_out"))
                fail("Expected SecurityException for Zip Slip entry")
            } catch (_: SecurityException) {
                // Expected!
            }

            assertFalse(BackupVerifier.isSafeRelativePath("../secret.txt"))
            assertFalse(BackupVerifier.isSafeRelativePath("/etc/passwd"))
            assertTrue(BackupVerifier.isSafeRelativePath("study_pdfs/lecture_01.pdf"))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    // -------------------------------------------------------------------------
    // 5. FULL DATABASE SNAPSHOT ROUND-TRIP, CONVERSATION INTEGRITY & MERGE ENGINE
    // -------------------------------------------------------------------------

    @Test
    fun backupSerializerAndMergeEngine_preservesConversationsAndConflictStrategies() {
        val tempDir = Files.createTempDirectory("scholarai_db_test").toFile()
        try {
            val remoteSnapshot = BackupDatabaseSnapshot(
                dbSchemaVersion = 11,
                exportedAtMillis = 50_000L,
                firebaseUid = "uid_abc",
                subjects = listOf(
                    LocalSubjectEntity(
                        id = "subj_1",
                        title = "Physiology (Cloud Newer)",
                        description = "Updated description",
                        updatedAtMillis = 2000L
                    ),
                    LocalSubjectEntity(
                        id = "subj_cloud_only",
                        title = "Biochemistry",
                        updatedAtMillis = 1500L
                    )
                ),
                pdfFiles = listOf(
                    PdfFileEntity(
                        id = "pdf_1",
                        subjectId = "subj_1",
                        displayName = "Chapter 1.pdf",
                        localPath = "study_pdfs/pdf_1.pdf",
                        fileSizeBytes = 1024L,
                        pageCount = 12,
                        sortOrder = 0,
                        addedAtMillis = 1200L
                    )
                ),
                pdfPages = listOf(
                    PdfPageEntity(
                        subjectId = "subj_1",
                        pdfFileId = "pdf_1",
                        fileName = "Chapter 1.pdf",
                        pageNumber = 1,
                        extractedText = "Action potential and resting membrane potential."
                    )
                ),
                pdfAnnotations = listOf(
                    PdfAnnotationEntity(
                        id = "ann_1",
                        subjectId = "subj_1",
                        pdfFileId = "pdf_1",
                        pageNumber = 1,
                        toolType = "HIGHLIGHT",
                        colorArgb = 0xFFFFFF00L,
                        strokeWidthNorm = 0.01f,
                        opacity = 0.4f,
                        pointsJson = "[[0.1,0.2],[0.4,0.2]]",
                        textSnippet = "Key exam equation",
                        updatedAtMillis = 1800L
                    )
                ),
                conversations = listOf(
                    LocalConversationEntity(
                        id = "conv_A",
                        subjectId = "subj_1",
                        userId = "uid_abc",
                        title = "Membrane Potential Chat",
                        updatedAtMillis = 3000L
                    ),
                    LocalConversationEntity(
                        id = "conv_B",
                        subjectId = "subj_1",
                        userId = "uid_abc",
                        title = "Synaptic Transmission Chat",
                        updatedAtMillis = 4000L
                    )
                ),
                chatMessages = listOf(
                    LocalChatMessageEntity(
                        id = "msg_1",
                        subjectId = "subj_1",
                        conversationId = "conv_A",
                        userId = "uid_abc",
                        senderRole = "USER",
                        content = "Explain Nernst equation",
                        createdAtMillis = 3001L
                    ),
                    LocalChatMessageEntity(
                        id = "msg_2",
                        subjectId = "subj_1",
                        conversationId = "conv_B",
                        userId = "uid_abc",
                        senderRole = "TUTOR",
                        content = "Acetylcholine binds nicotinic receptors.",
                        createdAtMillis = 4001L
                    )
                ),
                flashcards = listOf(
                    LocalFlashcardEntity(
                        id = "fc_1",
                        subjectId = "subj_1",
                        front = "What is RMP of neurons?",
                        back = "-70 mV",
                        updatedAtMillis = 2500L
                    )
                )
            )

            val jsonFile = File(tempDir, "database_export.json")
            BackupSerializer.writeDatabaseSnapshotToFile(remoteSnapshot, jsonFile)
            val parsed = BackupSerializer.readDatabaseSnapshotFromFile(jsonFile)

            assertEquals(2, parsed.subjects.size)
            assertEquals(1, parsed.pdfFiles.size)
            assertEquals(1, parsed.pdfAnnotations.size)
            assertEquals(2, parsed.conversations.size)
            assertEquals(2, parsed.chatMessages.size)
            assertEquals("conv_A", parsed.chatMessages.first { it.id == "msg_1" }.conversationId)
            assertEquals("conv_B", parsed.chatMessages.first { it.id == "msg_2" }.conversationId)

            // Conflict resolution tests
            val localSnapshot = BackupDatabaseSnapshot(
                subjects = listOf(
                    LocalSubjectEntity(
                        id = "subj_1",
                        title = "Physiology (Local Older)",
                        updatedAtMillis = 1000L
                    ),
                    LocalSubjectEntity(
                        id = "subj_local_only",
                        title = "Anatomy Local",
                        updatedAtMillis = 5000L
                    )
                )
            )

            val keepNewer = RestoreMergeEngine.mergeDatabaseSnapshots(
                local = localSnapshot,
                remote = parsed,
                strategy = ConflictResolutionStrategy.KEEP_NEWER
            )
            assertEquals(3, keepNewer.subjects.size)
            assertEquals("Physiology (Cloud Newer)", keepNewer.subjects.first { it.id == "subj_1" }.title)

            val skipExisting = RestoreMergeEngine.mergeDatabaseSnapshots(
                local = localSnapshot,
                remote = parsed,
                strategy = ConflictResolutionStrategy.SKIP_EXISTING
            )
            assertEquals(3, skipExisting.subjects.size)
            assertEquals("Physiology (Local Older)", skipExisting.subjects.first { it.id == "subj_1" }.title)

            val replaceLocal = RestoreMergeEngine.mergeDatabaseSnapshots(
                local = localSnapshot,
                remote = parsed,
                strategy = ConflictResolutionStrategy.REPLACE_LOCAL
            )
            assertEquals(2, replaceLocal.subjects.size)
            assertFalse(replaceLocal.subjects.any { it.id == "subj_local_only" })

            // Cross-device portable path remapping
            val portable = BackupCollector.toPortableRelativePath(
                rawPath = "/data/user/0/com.aistudio.studycompanion.kxmvrt/files/study_pdfs/pdf_1.pdf",
                filesRootCanonical = "/data/user/0/com.aistudio.studycompanion.kxmvrt/files"
            )
            assertEquals("study_pdfs/pdf_1.pdf", portable)
            val newDeviceFilesRoot = File(tempDir, "new_device_files").apply { mkdirs() }
            val remapped = BackupCollector.resolveRestoredLocalPath(portable, newDeviceFilesRoot)
            assertTrue(remapped.endsWith("study_pdfs${File.separator}pdf_1.pdf"))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    // -------------------------------------------------------------------------
    // 6. ONEDRIVE CREDENTIAL ISOLATION TEST
    // -------------------------------------------------------------------------

    @Test
    fun oneDriveProvider_rejectsUnauthorizedOperationsWithoutMicrosoftToken() = runBlocking {
        OneDriveBackupProvider.setMicrosoftAccessToken(null)
        val provider = OneDriveBackupProvider()
        assertFalse(provider.isAuthorized())
        val res = provider.ensureBackupFolderStructure(RemoteFolderIds())
        assertTrue(res.isFailure)
        provider.disconnect()
        assertFalse(OneDriveBackupProvider.hasActiveMicrosoftToken())
    }
}
