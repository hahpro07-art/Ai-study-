package com.example.data.backup

import java.io.File

/**
 * Provider-agnostic cloud backup storage contract.
 * Implemented by [GoogleDriveBackupProvider] (PRIMARY) and [OneDriveBackupProvider] (OPTIONAL SECONDARY).
 */
interface CloudStorageProvider {
    val providerType: CloudBackupProviderType

    suspend fun isAuthorized(): Boolean

    suspend fun ensureBackupFolderStructure(cachedIds: RemoteFolderIds): Result<RemoteFolderIds>

    suspend fun readManifest(folderIds: RemoteFolderIds): Result<BackupManifest?>

    suspend fun writeManifest(
        folderIds: RemoteFolderIds,
        manifest: BackupManifest
    ): Result<String>

    suspend fun uploadFileStreaming(
        parentFolderId: String,
        fileName: String,
        mimeType: String,
        sourceFile: File,
        existingFileId: String? = null,
        onProgress: (uploadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): Result<String>

    suspend fun downloadFileStreaming(
        remoteFileId: String,
        destinationFile: File,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): Result<Long>

    suspend fun listFilesInFolder(folderId: String): Result<List<RemoteFileInfo>>

    suspend fun deleteFile(remoteFileId: String): Result<Unit>

    suspend fun getStorageQuota(): Result<StorageQuotaInfo>

    suspend fun disconnect()
}

/** Only remove files listed in the previous manifest, confirmed in the application's own folders. */
internal suspend fun CloudStorageProvider.removeExpiredBackupFiles(
    folders: RemoteFolderIds, before: BackupManifest, after: BackupManifest
) {
    require(before.firebaseUid == after.firebaseUid && after.firebaseUid.isNotBlank())
    val kept = after.allAvailableSnapshots().map { it.archiveRemoteFileId }.toSet() +
        after.allAssets().map { it.remoteFileId } + folders.manifestFileId
    val expired = mutableMapOf<String, MutableMap<String, String>>()
    fun consider(folder: String, id: String, name: String) {
        if (folder.isNotBlank() && id.isNotBlank() && id !in kept && name.isNotBlank())
            expired.getOrPut(folder) { mutableMapOf() }[id] = name
    }
    before.allAvailableSnapshots().forEach {
        consider(folders.latestFolderId, it.archiveRemoteFileId, it.archiveFileName)
        consider(folders.previousFolderId, it.archiveRemoteFileId, it.archiveFileName)
    }
    before.allAssets().forEach {
        val prefix = BackupVerifier.computeSha256(it.assetId.toByteArray()).take(8)
        consider(folders.folderIdForCategory(it.category), it.remoteFileId, "${prefix}_${it.fileName}")
    }
    for ((folder, ids) in expired) {
        for (file in listFilesInFolder(folder).getOrThrow()) {
            if (ids[file.id] == file.name && file.mimeType != "application/vnd.google-apps.folder")
                deleteFile(file.id).getOrThrow()
        }
    }
}
