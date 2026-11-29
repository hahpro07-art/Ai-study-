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
