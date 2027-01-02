package com.example.data.backup

import android.content.Context
import android.os.Build
import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Orchestrates safe, streaming, incremental backup upload:
 * 1. Ensures remote `KNOWRA Backup/` folder hierarchy (reusing persisted IDs).
 * 2. Reads existing `manifest.json` and computes incremental asset diff.
 * 3. Checks remote storage quota before uploading large files.
 * 4. Uploads ONLY new/modified binary assets into `documents/`, `attachments/`, `smartboard/`, `exports/`.
 * 5. Builds and checksums the metadata ZIP archive (`database_export.json` + `preferences_export.json`).
 * 6. Uploads the verified archive to `backups/latest/` and atomically promotes `manifest.json`
 *    (`latest` -> `previous`), keeping at least 2 verified snapshots and NEVER overwriting the
 *    last valid backup if an upload fails mid-way.
 */
class BackupUploader(
    private val context: Context
) {
    companion object {
        private const val TAG = "KNOWRA_Uploader"
    }

    suspend fun performIncrementalBackup(
        provider: CloudStorageProvider,
        cachedFolderIds: RemoteFolderIds,
        firebaseUid: String,
        userEmail: String,
        collected: CollectedBackupData,
        onFolderIdsResolved: suspend (RemoteFolderIds) -> Unit,
        onProgress: (BackupProgress) -> Unit,
        deletedSubjectIds: Set<String> = emptySet(),
        deletedPdfIds: Set<String> = emptySet()
    ): BackupRunResult = withContext(Dispatchers.IO) {
        val stagingDir = File(context.cacheDir, "backup_staging_${UUID.randomUUID().toString().take(8)}")
        stagingDir.mkdirs()
        try {
            onProgress(
                BackupProgress(
                    state = BackupState.PREPARING,
                    fraction = 0.08f,
                    messageAr = "جارٍ تجهيز مجلد النسخ الاحتياطي السحابي...",
                    messageEn = "Preparing cloud backup folders..."
                )
            )

            val folderIds = provider.ensureBackupFolderStructure(cachedFolderIds).getOrThrow()
            onFolderIdsResolved(folderIds)

            val existingManifest = provider.readManifest(folderIds).getOrThrow()
            check(existingManifest == null || existingManifest.firebaseUid == firebaseUid)
            val activeDocs = collected.databaseSnapshot.pdfFiles.filterNot { it.isTrashed }
            val localDocumentPaths = collected.assets.map { it.metadata.relativePath }.toSet()
            check(!BackupInitializationPolicy.wouldReplaceWithIncompleteBackup(
                existingManifest, activeDocs.size, activeDocs.count { it.localPath in localDocumentPaths },
                deletedPdfIds, deletedSubjectIds, collected.databaseSnapshot.pdfFiles.size
            )) { "Cloud backup contains study data; complete restoration before uploading an incomplete device snapshot." }
            val localAssetMetas = collected.assets.map { it.metadata }
            val localAssetFileById = collected.assets.associate { it.metadata.assetId to it.localFile }
            val incrementalPlan = BackupManifestManager.computeIncrementalPlan(localAssetMetas, existingManifest)

            // Build metadata archive locally first so we know exact total upload size
            onProgress(
                BackupProgress(
                    state = BackupState.COMPRESSING,
                    fraction = 0.22f,
                    messageAr = "جارٍ ضغط قاعدة البيانات والمحادثات والإعدادات...",
                    messageEn = "Compressing database, conversations, and settings..."
                )
            )
            val dbExportFile = File(stagingDir, "database_export.json")
            BackupSerializer.writeDatabaseSnapshotToFile(collected.databaseSnapshot, dbExportFile)

            val prefsExportFile = File(stagingDir, "preferences_export.json")
            prefsExportFile.writeText(BackupJsonCodec.encodeStringMap(collected.safePreferences), Charsets.UTF_8)

            val nowMs = System.currentTimeMillis()
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(nowMs))
            val snapshotId = "snap_${stamp}_${UUID.randomUUID().toString().take(6)}"
            val archiveName = "knowra_state_$snapshotId.zip.enc"
            val archiveFile = File(stagingDir, archiveName)

            val plain = BackupCompressor.createZipArchive(
                entries = listOf(
                    ZipSourceEntry("database_export.json", dbExportFile),
                    ZipSourceEntry("preferences_export.json", prefsExportFile)
                ),
                outputZipFile = File(stagingDir, "state.zip")
            )
            val cipher = BackupArchive.forAccount(firebaseUid, snapshotId,
                create = existingManifest?.allAvailableSnapshots().orEmpty().none { it.backupFormatVersion >= 2 })
            cipher.seal(plain.archiveFile, archiveFile)
            val compressed = plain.copy(archiveFile = archiveFile,
                sha256 = BackupVerifier.computeSha256(archiveFile), sizeBytes = archiveFile.length())

            val bytesToUpload = compressed.sizeBytes + incrementalPlan.assetsToUpload.sumOf { it.sizeBytes }
            val quota = provider.getStorageQuota().getOrNull()
            if (quota != null && quota.availableBytes < bytesToUpload + (1024L * 1024L)) {
                return@withContext BackupRunResult(
                    success = false,
                    errorMessageAr = "مساحة التخزين السحابية غير كافية لإكمال النسخ الاحتياطي.",
                    errorMessageEn = "Insufficient cloud storage space to complete this backup."
                )
            }

            // Step 4: Upload ONLY new or modified binary assets incrementally
            val finalAssetMap = LinkedHashMap<String, BackupFileAsset>()
            incrementalPlan.unchangedAssets.forEach { asset ->
                finalAssetMap[asset.assetId] = asset
            }

            var uploadedBytesSoFar = 0L
            val totalUploadAssets = incrementalPlan.assetsToUpload.size
            incrementalPlan.assetsToUpload.forEachIndexed { index, asset ->
                val localFile = localAssetFileById[asset.assetId] ?: return@forEachIndexed
                val baseFraction = 0.30f + (0.50f * (index.toFloat() / totalUploadAssets.coerceAtLeast(1)))
                onProgress(
                    BackupProgress(
                        state = BackupState.UPLOADING,
                        fraction = baseFraction,
                        messageAr = "جارٍ رفع الملف (${index + 1}/$totalUploadAssets): ${asset.fileName}",
                        messageEn = "${com.example.core.uiLabel("Uploading file")} (${index + 1}/$totalUploadAssets): ${asset.fileName}"
                    )
                )
                val targetFolderId = folderIds.folderIdForCategory(asset.category)
                val remoteFileName = "${BackupVerifier.computeSha256(asset.assetId.toByteArray()).take(8)}_${asset.fileName}"
                val remoteId = provider.uploadFileStreaming(
                    parentFolderId = targetFolderId,
                    fileName = remoteFileName,
                    mimeType = guessMimeType(asset.fileName),
                    sourceFile = localFile,
                    existingFileId = null // Never overwrite content referenced by a retained snapshot.
                ).getOrThrow()
                uploadedBytesSoFar += asset.sizeBytes
                finalAssetMap[asset.assetId] = asset.copy(remoteFileId = remoteId)
            }

            // Step 5: Upload new snapshot metadata archive to backups/latest/
            onProgress(
                BackupProgress(
                    state = BackupState.UPLOADING,
                    fraction = 0.84f,
                    messageAr = "جارٍ رفع أرشيف البيانات المشفر بالتحقق...",
                    messageEn = "Uploading verified snapshot archive..."
                )
            )
            val archiveRemoteId = provider.uploadFileStreaming(
                parentFolderId = folderIds.latestFolderId,
                fileName = archiveName,
                mimeType = "application/octet-stream",
                sourceFile = compressed.archiveFile,
                existingFileId = null
            ).getOrThrow()
            uploadedBytesSoFar += compressed.sizeBytes

            // Step 6: Verify & promote manifest atomically (never overwriting last valid backup until here!)
            onProgress(
                BackupProgress(
                    state = BackupState.VERIFYING,
                    fraction = 0.94f,
                    messageAr = "جارٍ التحقق من سلامة النسخة وتحديث الفهرس...",
                    messageEn = "Verifying backup integrity and updating manifest..."
                )
            )

            val totalAssetBytes = finalAssetMap.values.sumOf { it.sizeBytes }
            val newSnapshot = BackupSnapshotEntry(
                snapshotId = snapshotId,
                slot = "latest",
                createdAtMillis = nowMs,
                appVersion = BuildConfig.VERSION_NAME,
                dbSchemaVersion = collected.databaseSnapshot.dbSchemaVersion,
                backupFormatVersion = BackupManifest.CURRENT_BACKUP_FORMAT_VERSION,
                archiveFileName = archiveName,
                archiveRemoteFileId = archiveRemoteId,
                archiveSha256 = compressed.sha256,
                archiveSizeBytes = compressed.sizeBytes,
                totalAssetSizeBytes = totalAssetBytes,
                subjectCount = collected.databaseSnapshot.subjects.size,
                documentCount = collected.databaseSnapshot.pdfFiles.size,
                conversationCount = collected.databaseSnapshot.conversations.size,
                messageCount = collected.databaseSnapshot.chatMessages.size,
                assetCount = finalAssetMap.size,
                deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}".trim().take(80)
            )

            val updatedManifest = BackupManifestManager.promoteNewSnapshot(
                existingManifest = existingManifest,
                firebaseUid = firebaseUid,
                userEmail = userEmail,
                newLatestSnapshot = newSnapshot,
                finalAssetIndex = finalAssetMap,
                nowMillis = nowMs,
                deletedSubjectIds = deletedSubjectIds,
                deletedPdfIds = deletedPdfIds
            )

            val manifestRemoteId = provider.writeManifest(folderIds, updatedManifest).getOrThrow()
            onFolderIdsResolved(folderIds.copy(manifestFileId = manifestRemoteId))

            if (existingManifest != null) {
                try {
                    provider.removeExpiredBackupFiles(folderIds.copy(manifestFileId = manifestRemoteId),
                        existingManifest, updatedManifest)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    Log.w(TAG, "Backup committed, remote cleanup incomplete: ${error.javaClass.simpleName}")
                }
            }

            Log.i(
                TAG,
                "Backup succeeded: snapshot=$snapshotId, uploadedAssets=$totalUploadAssets, skippedUnchanged=${incrementalPlan.unchangedAssets.size}"
            )
            onProgress(
                BackupProgress(
                    state = BackupState.SUCCESS,
                    fraction = 1f,
                    messageAr = "اكتمل النسخ الاحتياطي بنجاح.",
                    messageEn = "Cloud backup completed successfully."
                )
            )

            BackupRunResult(
                success = true,
                snapshot = newSnapshot,
                uploadedAssetsCount = totalUploadAssets,
                skippedUnchangedAssetsCount = incrementalPlan.unchangedAssets.size,
                totalBytesUploaded = uploadedBytesSoFar
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: DriveAuthorizationRequiredException) {
            Log.w(TAG, "Backup paused: Drive authorization required.")
            BackupRunResult(
                success = false,
                errorMessageAr = "انتهت صلاحية ربط Google Drive. يرجى إعادة الربط من الإعدادات.",
                errorMessageEn = "Google Drive authorization expired. Please reconnect in Settings."
            )
        } catch (e: Exception) {
            Log.e(TAG, "Backup failed safely (previous valid backup preserved): ${e.javaClass.simpleName}: ${e.message}")
            val detail = e.localizedMessage?.take(140).orEmpty()
            BackupRunResult(
                success = false,
                errorMessageAr = "فشل النسخ الاحتياطي ($detail). تم الحفاظ على آخر نسخة احتياطية صالحة دون تغيير.",
                errorMessageEn = "${com.example.core.uiLabel("Backup failed")} ($detail). ${com.example.core.uiLabel("Your previous valid backup remains untouched")}."
            )
        } finally {
            stagingDir.deleteRecursively()
        }
    }

    private fun guessMimeType(fileName: String): String = when (fileName.substringAfterLast('.', "").lowercase()) {
        "pdf" -> "application/pdf"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        "epub" -> "application/epub+zip"
        "txt", "md" -> "text/plain"
        "json" -> "application/json"
        "zip" -> "application/zip"
        else -> "application/octet-stream"
    }
}
