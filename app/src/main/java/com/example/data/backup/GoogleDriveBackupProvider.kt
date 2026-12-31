package com.example.data.backup

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Primary Cloud Backup Storage Provider backed by the user's personal Google Drive via REST v3.
 *
 * Folder layout inside user's Google Drive (created & reused via persisted Drive IDs; never duplicated):
 *   KNOWRA Backup/
 *     manifest.json
 *     backups/
 *       latest/
 *       previous/
 *     documents/
 *     attachments/
 *     smartboard/
 *     exports/
 *
 * Uses streaming resumable uploads (`uploadType=resumable`) in 512 KB chunks (multiple of 256 KB)
 * and streaming downloads so large PDFs/archives never load completely into memory.
 */
class GoogleDriveBackupProvider(
    private val context: Context,
    private val tokenProvider: suspend (forceRefresh: Boolean) -> String? = { force ->
        GoogleDriveAuthManager.getValidAccessTokenSilently(context, forceRefresh = force)
    }
) : CloudStorageProvider {

    companion object {
        private const val TAG = "KNOWRA_GDrive"
        private const val DRIVE_API_BASE = "https://www.googleapis.com/drive/v3"
        private const val DRIVE_UPLOAD_BASE = "https://www.googleapis.com/upload/drive/v3"
        private const val FOLDER_MIME = "application/vnd.google-apps.folder"
        private const val ROOT_FOLDER_NAME = "KNOWRA Backup"
        private val LEGACY_ROOT_FOLDER_NAMES = listOf("ScholarAI Backup", "AI School Backup")
        private const val MANIFEST_FILE_NAME = "manifest.json"
        private const val RESUMABLE_CHUNK_BYTES = 512 * 1024 // Exact multiple of 256 KiB per Google Drive spec
        private const val STREAM_BUFFER_BYTES = 32 * 1024
        private const val CONNECT_TIMEOUT_MS = 20_000
        private const val READ_TIMEOUT_MS = 45_000
    }

    override val providerType: CloudBackupProviderType = CloudBackupProviderType.GOOGLE_DRIVE

    override suspend fun isAuthorized(): Boolean = !tokenProvider(false).isNullOrBlank()

    override suspend fun disconnect() {
        GoogleDriveAuthManager.clearCachedToken()
    }

    override suspend fun ensureBackupFolderStructure(cachedIds: RemoteFolderIds): Result<RemoteFolderIds> =
        withContext(Dispatchers.IO) {
            runCatching {
                val rootId = resolveBackupRoot(cachedIds.rootFolderId)
                val ids = if (cachedIds.rootFolderId == rootId) cachedIds else RemoteFolderIds(rootFolderId = rootId)
                val backupsId = ensureFolder("backups", parentId = rootId, cachedId = ids.backupsFolderId)
                val latestId = ensureFolder("latest", parentId = backupsId, cachedId = ids.latestFolderId)
                val previousId = ensureFolder("previous", parentId = backupsId, cachedId = ids.previousFolderId)
                val documentsId = ensureFolder("documents", parentId = rootId, cachedId = ids.documentsFolderId)
                val attachmentsId = ensureFolder("attachments", parentId = rootId, cachedId = ids.attachmentsFolderId)
                val smartboardId = ensureFolder("smartboard", parentId = rootId, cachedId = ids.smartboardFolderId)
                val exportsId = ensureFolder("exports", parentId = rootId, cachedId = ids.exportsFolderId)

                val existingManifestId = findMatchingFileIds(MANIFEST_FILE_NAME, rootId, false)
                    .also { check(it.size <= 1) { "Ambiguous destination manifest" } }.singleOrNull().orEmpty()

                RemoteFolderIds(
                    rootFolderId = rootId,
                    backupsFolderId = backupsId,
                    latestFolderId = latestId,
                    previousFolderId = previousId,
                    documentsFolderId = documentsId,
                    attachmentsFolderId = attachmentsId,
                    smartboardFolderId = smartboardId,
                    exportsFolderId = exportsId,
                    manifestFileId = existingManifestId
                )
            }
        }

    override suspend fun readManifest(folderIds: RemoteFolderIds): Result<BackupManifest?> =
        withContext(Dispatchers.IO) {
            runCatching {
                val manifestId = folderIds.manifestFileId.takeIf { it.isNotBlank() }
                    ?: findFileByName(MANIFEST_FILE_NAME, parentId = folderIds.rootFolderId, isFolder = false)
                    ?: return@runCatching null

                val bytes = executeWithAuthRetry { token ->
                    val conn = openConnection("$DRIVE_API_BASE/files/${urlEncode(manifestId)}?alt=media", "GET", token)
                    try {
                        val code = conn.responseCode
                        if (code !in 200..299) {
                            throw HttpDriveException(code, readErrorBody(conn))
                        }
                        conn.inputStream.use { it.readBytes() }
                    } finally {
                        conn.disconnect()
                    }
                }

                val json = bytes.toString(Charsets.UTF_8)
                requireNotNull(BackupJsonCodec.decodeManifest(json)) { "Backup manifest is unreadable; refusing to create a new backup" }
            }
        }

    override suspend fun writeManifest(folderIds: RemoteFolderIds, manifest: BackupManifest): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val jsonBytes = BackupJsonCodec.encodeManifest(manifest).toByteArray(Charsets.UTF_8)
                val tempManifestFile = File(context.cacheDir, "scholarai_manifest_${System.currentTimeMillis()}.json")
                try {
                    tempManifestFile.writeBytes(jsonBytes)
                    val existingId = folderIds.manifestFileId.takeIf { it.isNotBlank() }
                        ?: findFileByName(MANIFEST_FILE_NAME, parentId = folderIds.rootFolderId, isFolder = false)
                    uploadFileStreaming(
                        parentFolderId = folderIds.rootFolderId,
                        fileName = MANIFEST_FILE_NAME,
                        mimeType = "application/json",
                        sourceFile = tempManifestFile,
                        existingFileId = existingId
                    ).getOrThrow()
                } finally {
                    tempManifestFile.delete()
                }
            }
        }

    override suspend fun uploadFileStreaming(
        parentFolderId: String,
        fileName: String,
        mimeType: String,
        sourceFile: File,
        existingFileId: String?,
        onProgress: (Long, Long) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (!sourceFile.exists() || !sourceFile.isFile) {
                throw IOException("Source file does not exist: ${sourceFile.name}")
            }
            val totalBytes = sourceFile.length().coerceAtLeast(0L)
            val resolvedExistingId = existingFileId?.takeIf { it.isNotBlank() && verifyFileExists(it) }

            // Step 1: Initiate resumable upload session
            val sessionUri = executeWithAuthRetry { token ->
                val url = if (resolvedExistingId != null) {
                    "$DRIVE_UPLOAD_BASE/files/${urlEncode(resolvedExistingId)}?uploadType=resumable&fields=id"
                } else {
                    "$DRIVE_UPLOAD_BASE/files?uploadType=resumable&fields=id"
                }
                val method = if (resolvedExistingId != null) "PATCH" else "POST"
                val metadata = if (resolvedExistingId != null) {
                    "{\"name\":\"${BackupJsonCodec.escapeJson(fileName)}\"}"
                } else {
                    "{\"name\":\"${BackupJsonCodec.escapeJson(fileName)}\",\"parents\":[\"${BackupJsonCodec.escapeJson(parentFolderId)}\"]}"
                }
                val metaBytes = metadata.toByteArray(Charsets.UTF_8)
                val conn = openConnection(url, method, token)
                try {
                    conn.doOutput = true
                    conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    conn.setRequestProperty("X-Upload-Content-Type", mimeType)
                    conn.setRequestProperty("X-Upload-Content-Length", totalBytes.toString())
                    conn.setFixedLengthStreamingMode(metaBytes.size)
                    conn.outputStream.use { it.write(metaBytes) }

                    val code = conn.responseCode
                    if (code !in 200..299) {
                        throw HttpDriveException(code, readErrorBody(conn))
                    }
                    conn.getHeaderField("Location")
                        ?: throw IOException("Google Drive did not return resumable upload Location header.")
                } finally {
                    conn.disconnect()
                }
            }

            // Handle 0-byte edge case
            if (totalBytes == 0L) {
                return@runCatching uploadSingleChunk(sessionUri, ByteArray(0), 0, 0L, 0L, mimeType)
                    ?: throw IOException("Empty file upload did not return Drive file ID.")
            }

            // Step 2: Stream file in 512 KB chunks
            var offset = 0L
            var uploadedFileId: String? = null
            val chunkBuffer = ByteArray(RESUMABLE_CHUNK_BYTES)
            BufferedInputStream(FileInputStream(sourceFile), STREAM_BUFFER_BYTES).use { bis ->
                while (offset < totalBytes) {
                    var filled = 0
                    while (filled < chunkBuffer.size && offset + filled < totalBytes) {
                        val read = bis.read(chunkBuffer, filled, chunkBuffer.size - filled)
                        if (read <= 0) break
                        filled += read
                    }
                    if (filled <= 0) break
                    val responseId = uploadSingleChunk(
                        sessionUri = sessionUri,
                        data = chunkBuffer,
                        length = filled,
                        offset = offset,
                        totalBytes = totalBytes,
                        mimeType = mimeType
                    )
                    offset += filled
                    onProgress(offset, totalBytes)
                    if (!responseId.isNullOrBlank()) {
                        uploadedFileId = responseId
                    }
                }
            }

            uploadedFileId
                ?: resolvedExistingId
                ?: throw IOException("Google Drive resumable upload completed without file ID.")
        }
    }

    private suspend fun uploadSingleChunk(
        sessionUri: String,
        data: ByteArray,
        length: Int,
        offset: Long,
        totalBytes: Long,
        mimeType: String
    ): String? = executeWithAuthRetry { token ->
        val conn = openConnection(sessionUri, "PUT", token)
        try {
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", mimeType)
            if (totalBytes > 0L) {
                val endByte = offset + length - 1
                conn.setRequestProperty("Content-Range", "bytes $offset-$endByte/$totalBytes")
            } else {
                conn.setRequestProperty("Content-Range", "bytes */0")
            }
            conn.setFixedLengthStreamingMode(length)
            if (length > 0) {
                conn.outputStream.use { it.write(data, 0, length) }
            }
            val code = conn.responseCode
            when (code) {
                308 -> null // Resume Incomplete — proceed with next chunk
                in 200..299 -> {
                    val body = conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
                    val parsed = MiniJsonParser(body).parseValue() as? Map<*, *>
                    (parsed?.get("id") as? String).orEmpty()
                }
                else -> throw HttpDriveException(code, readErrorBody(conn))
            }
        } finally {
            conn.disconnect()
        }
    }

    override suspend fun downloadFileStreaming(
        remoteFileId: String,
        destinationFile: File,
        onProgress: (Long, Long) -> Unit
    ): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            destinationFile.parentFile?.mkdirs()
            val tempDest = File(destinationFile.parentFile, "${destinationFile.name}.dlpart")
            try {
                val downloaded = executeWithAuthRetry { token ->
                    val conn = openConnection("$DRIVE_API_BASE/files/${urlEncode(remoteFileId)}?alt=media", "GET", token)
                    try {
                        val code = conn.responseCode
                        if (code !in 200..299) {
                            throw HttpDriveException(code, readErrorBody(conn))
                        }
                        val total = conn.contentLengthLong
                        var written = 0L
                        val buf = ByteArray(STREAM_BUFFER_BYTES)
                        BufferedInputStream(conn.inputStream, STREAM_BUFFER_BYTES).use { bis ->
                            BufferedOutputStream(FileOutputStream(tempDest), STREAM_BUFFER_BYTES).use { bos ->
                                while (true) {
                                    val read = bis.read(buf)
                                    if (read <= 0) break
                                    bos.write(buf, 0, read)
                                    written += read
                                    onProgress(written, total)
                                }
                                bos.flush()
                            }
                        }
                        written
                    } finally {
                        conn.disconnect()
                    }
                }
                if (destinationFile.exists()) destinationFile.delete()
                if (!tempDest.renameTo(destinationFile)) {
                    tempDest.copyTo(destinationFile, overwrite = true)
                    tempDest.delete()
                }
                downloaded
            } catch (e: Exception) {
                tempDest.delete()
                throw e
            }
        }
    }

    override suspend fun listFilesInFolder(folderId: String): Result<List<RemoteFileInfo>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val query = "'${escapeQueryValue(folderId)}' in parents and trashed = false"
                val url = "$DRIVE_API_BASE/files?q=${urlEncode(query)}&fields=files(id,name,mimeType,size,modifiedTime)&pageSize=200"
                executeWithAuthRetry { token ->
                    val conn = openConnection(url, "GET", token)
                    try {
                        val code = conn.responseCode
                        if (code !in 200..299) throw HttpDriveException(code, readErrorBody(conn))
                        val body = conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
                        val root = MiniJsonParser(body).parseValue() as? Map<*, *> ?: return@executeWithAuthRetry emptyList()
                        val files = root["files"] as? List<*> ?: return@executeWithAuthRetry emptyList()
                        files.mapNotNull { item ->
                            val m = item as? Map<*, *> ?: return@mapNotNull null
                            val id = (m["id"] as? String).orEmpty()
                            val name = (m["name"] as? String).orEmpty()
                            if (id.isBlank()) null else RemoteFileInfo(
                                id = id,
                                name = name,
                                mimeType = (m["mimeType"] as? String).orEmpty(),
                                sizeBytes = (m["size"]?.toString()?.toLongOrNull()) ?: 0L
                            )
                        }
                    } finally {
                        conn.disconnect()
                    }
                }
            }
        }

    override suspend fun deleteFile(remoteFileId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (remoteFileId.isBlank()) return@runCatching
            executeWithAuthRetry { token ->
                val conn = openConnection("$DRIVE_API_BASE/files/${urlEncode(remoteFileId)}", "DELETE", token)
                try {
                    val code = conn.responseCode
                    if (code !in 200..299 && code != 404) {
                        throw HttpDriveException(code, readErrorBody(conn))
                    }
                } finally {
                    conn.disconnect()
                }
            }
        }
    }

    override suspend fun getStorageQuota(): Result<StorageQuotaInfo> = withContext(Dispatchers.IO) {
        runCatching {
            executeWithAuthRetry { token ->
                val conn = openConnection("$DRIVE_API_BASE/about?fields=storageQuota", "GET", token)
                try {
                    val code = conn.responseCode
                    if (code !in 200..299) throw HttpDriveException(code, readErrorBody(conn))
                    val body = conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
                    val root = MiniJsonParser(body).parseValue() as? Map<*, *>
                    val quota = root?.get("storageQuota") as? Map<*, *>
                    val limit = quota?.get("limit")?.toString()?.toLongOrNull() ?: Long.MAX_VALUE
                    val usage = quota?.get("usage")?.toString()?.toLongOrNull() ?: 0L
                    val available = if (limit == Long.MAX_VALUE) Long.MAX_VALUE else (limit - usage).coerceAtLeast(0L)
                    StorageQuotaInfo(totalBytes = limit, usedBytes = usage, availableBytes = available)
                } finally {
                    conn.disconnect()
                }
            }
        }
    }

    internal data class BackupSource(val folders: RemoteFolderIds, val manifest: BackupManifest)

    private suspend fun rootIds(): List<String> =
        (listOf(ROOT_FOLDER_NAME) + LEGACY_ROOT_FOLDER_NAMES)
            .flatMap { findMatchingFileIds(it, null, true) }.distinct()

    private suspend fun metadata(id: String): Map<*, *> = executeWithAuthRetry { token ->
        val conn = openConnection("$DRIVE_API_BASE/files/${urlEncode(id)}?fields=id,name,ownedByMe,trashed,isAppAuthorized,parents,mimeType", "GET", token)
        try {
            if (conn.responseCode != 200) throw HttpDriveException(conn.responseCode, readErrorBody(conn))
            requireNotNull(MiniJsonParser(conn.inputStream.bufferedReader().use { it.readText() }).parseValue() as? Map<*, *>)
        } finally { conn.disconnect() }
    }

    private suspend fun driveEmail(): String = executeWithAuthRetry { token ->
        val conn = openConnection("$DRIVE_API_BASE/about?fields=user(emailAddress)", "GET", token)
        try {
            if (conn.responseCode != 200) throw HttpDriveException(conn.responseCode, readErrorBody(conn))
            val body = MiniJsonParser(conn.inputStream.bufferedReader().use { it.readText() }).parseValue() as? Map<*, *>
            ((body?.get("user") as? Map<*, *>)?.get("emailAddress") as? String).orEmpty()
        } finally { conn.disconnect() }
    }

    private fun owned(meta: Map<*, *>) = meta["ownedByMe"] == true && meta["trashed"] == false

    /** Read-only discovery across all known roots; never rename or modify a source root. */
    internal suspend fun discoverSources(): List<BackupSource> {
        val sources = mutableListOf<BackupSource>()
        for (root in rootIds()) {
            if (!owned(metadata(root))) continue
            for (id in findMatchingFileIds(MANIFEST_FILE_NAME, root, false)) {
                if (!owned(metadata(id))) continue
                val folders = RemoteFolderIds(rootFolderId = root, manifestFileId = id)
                val manifest = requireNotNull(readManifest(folders).getOrThrow())
                sources += BackupSource(folders, manifest)
            }
        }
        return sources
    }

    internal suspend fun verifiedLegacySources(
        uid: String, email: String, googleVerified: Boolean, sources: List<BackupSource>? = null
    ): List<BackupSource> {
        if (!googleVerified || email.isBlank()) return emptyList()
        val actualEmail = driveEmail()
        check(LegacyBackupPolicy.sameAccount(email, actualEmail)) { "Google Drive account does not match Firebase account" }
        return (sources ?: discoverSources()).filter {
            LegacyBackupPolicy.canMigrate(uid, email, actualEmail, googleVerified, it.manifest)
        }
    }

    /** Explicit link recovery bypasses name-based discovery but never account/file ownership. */
    internal suspend fun linkedBackup(link: String, email: String, googleVerified: Boolean): Pair<BackupSource, BackupSnapshotEntry> {
        check(googleVerified && LegacyBackupPolicy.sameAccount(email, driveEmail())) {
            "Sign in with the Google account that owns this backup"
        }
        val id = DriveBackupLink.fileId(link)
        val meta = metadata(id)
        check(owned(meta)) { "The linked Drive file does not belong to this account" }
        val isFolder = meta["mimeType"] == FOLDER_MIME
        val isManifest = (meta["name"] as? String)?.endsWith(".json", ignoreCase = true) == true
        val archiveId = id.takeUnless { isFolder || isManifest }
        fun parents(m: Map<*, *>) = (m["parents"] as? List<*>)?.filterIsInstance<String>().orEmpty()
        var level = if (isFolder) listOf(id) else parents(meta)
        val visited = mutableSetOf<String>()
        repeat(6) {
            val next = mutableListOf<String>()
            val matches = mutableListOf<Pair<BackupSource, BackupSnapshotEntry>>()
            for (folder in level.distinct().filter { visited.add(it) }) {
                val folderMeta = metadata(folder)
                if (!owned(folderMeta) || folderMeta["mimeType"] != FOLDER_MIME) continue
                val ids = if (isManifest) listOf(id) else findMatchingFileIds(MANIFEST_FILE_NAME, folder, false)
                for (manifestId in ids) {
                    if (!owned(metadata(manifestId))) continue
                    val folders = RemoteFolderIds(rootFolderId = folder, manifestFileId = manifestId)
                    val manifest = requireNotNull(readManifest(folders).getOrThrow())
                    if (!LegacyBackupPolicy.sameAccount(email, manifest.userEmail) || manifest.firebaseUid.isBlank()) continue
                    val entry = DriveBackupLink.select(manifest, archiveId) ?: continue
                    LegacyBackupPolicy.validateSnapshot(manifest, entry)
                    matches += BackupSource(folders, manifest) to entry
                }
                next += parents(folderMeta)
            }
            if (matches.isNotEmpty()) {
                val first = matches.first()
                check(matches.all { LegacyBackupPolicy.matchesSelection(first.second, it.second) &&
                    LegacyBackupPolicy.equivalentSources(first.first.manifest, it.first.manifest, first.second.snapshotId) }) {
                    "More than one conflicting backup found; paste the exact manifest or ZIP link"
                }
                return first
            }
            if (isManifest || level.isEmpty() || isFolder) error("No usable backup manifest found at this link")
            level = next
        }
        error("No matching backup manifest found; paste the original manifest.json or backup folder link")
    }

    /** Validate source identity before fetching the archive; check each required asset before its download. */
    internal suspend fun verifyLegacyFiles(source: BackupSource, snapshot: BackupSnapshotEntry) {
        LegacyBackupPolicy.validateSnapshot(source.manifest, snapshot)
        verifyOwnedLegacyFile(source.folders.rootFolderId, "backup folder")
        verifyOwnedLegacyFile(source.folders.manifestFileId, "manifest")
        verifyOwnedLegacyFile(snapshot.archiveRemoteFileId, "backup archive")
    }

    internal suspend fun verifyOwnedLegacyFile(id: String, description: String) {
        check(id.isNotBlank()) { "Missing Drive ID for $description" }
        try {
            check(owned(metadata(id))) { "Drive ownership could not be verified for $description" }
        } catch (e: HttpDriveException) {
            if (e.statusCode == 404 || e.statusCode == 403)
                throw IOException("Drive cannot read $description (HTTP ${e.statusCode})", e)
            throw e
        }
    }

    internal suspend fun readRestoreFolders(source: RemoteFolderIds): RemoteFolderIds =
        source.copy(documentsFolderId = findMatchingFileIds("documents", source.rootFolderId, true)
            .firstOrNull { owned(metadata(it)) }.orEmpty())

    private suspend fun resolveBackupRoot(cachedId: String): String {
        val uid = requireNotNull(com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid)
        val sources = discoverSources()
        val current = sources.filter { entry -> entry.manifest.firebaseUid == uid &&
            sources.count { it.folders.rootFolderId == entry.folders.rootFolderId } == 1 }
            .sortedByDescending { it.manifest.updatedAtMillis }
        // A read-only OAuth grant cannot be used to update an old app's files.
        for (source in current) {
            if (metadata(source.folders.rootFolderId)["isAppAuthorized"] == true &&
                metadata(source.folders.manifestFileId)["isAppAuthorized"] == true) return source.folders.rootFolderId
        }
        // Only reuse an empty cached destination, never a root bearing a foreign manifest.
        if (cachedId.isNotBlank() && cachedId in rootIds() && sources.none { it.folders.rootFolderId == cachedId }) {
            val meta = metadata(cachedId)
            if (owned(meta) && meta["isAppAuthorized"] == true &&
                findMatchingFileIds(MANIFEST_FILE_NAME, cachedId, false).isEmpty()) return cachedId
        }
        return createFolder(ROOT_FOLDER_NAME, null)
    }

    private suspend fun ensureFolder(name: String, parentId: String?, cachedId: String): String {
        val candidates = findMatchingFileIds(name, parentId, true)
        if (cachedId.isNotBlank() && cachedId in candidates && owned(metadata(cachedId)) &&
            metadata(cachedId)["isAppAuthorized"] == true) return cachedId
        val existingId = candidates.firstOrNull { owned(metadata(it)) && metadata(it)["isAppAuthorized"] == true }
        if (!existingId.isNullOrBlank()) {
            return existingId
        }
        return createFolder(name = name, parentId = parentId)
    }

    private suspend fun verifyFileExists(fileId: String): Boolean = executeWithAuthRetry { token ->
        val conn = openConnection("$DRIVE_API_BASE/files/${urlEncode(fileId)}?fields=id,trashed", "GET", token)
        try {
            val code = conn.responseCode
            if (code == 404) return@executeWithAuthRetry false
            if (code != 200) throw HttpDriveException(code, readErrorBody(conn))
            val body = conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
            val parsed = requireNotNull(MiniJsonParser(body).parseValue() as? Map<*, *>)
            val id = requireNotNull(parsed["id"] as? String)
            parsed["trashed"] != true && id == fileId
        } finally { conn.disconnect() }
    }

    private suspend fun findFileByName(name: String, parentId: String?, isFolder: Boolean): String? =
        findMatchingFileIds(name, parentId, isFolder).firstOrNull()

    private suspend fun findMatchingFileIds(name: String, parentId: String?, isFolder: Boolean): List<String> {
        val parentClause = if (!parentId.isNullOrBlank()) {
            " and '${escapeQueryValue(parentId)}' in parents"
        } else {
            " and 'root' in parents"
        }
        val mimeClause = if (isFolder) {
            " and mimeType = '$FOLDER_MIME'"
        } else {
            " and mimeType != '$FOLDER_MIME'"
        }
        val q = "name = '${escapeQueryValue(name)}'$parentClause$mimeClause and trashed = false"
        val url = "$DRIVE_API_BASE/files?q=${urlEncode(q)}&fields=nextPageToken,files(id,name)&pageSize=100"

        val found = mutableListOf<String>()
        var page: String? = null
        do {
            val result = executeWithAuthRetry { token ->
                val conn = openConnection(url + (page?.let { "&pageToken=${urlEncode(it)}" } ?: ""), "GET", token)
                try {
                    if (conn.responseCode !in 200..299) throw HttpDriveException(conn.responseCode, readErrorBody(conn))
                    requireNotNull(MiniJsonParser(conn.inputStream.bufferedReader().use { it.readText() }).parseValue() as? Map<*, *>)
                } finally { conn.disconnect() }
            }
            val files = requireNotNull(result["files"] as? List<*>)
            found += files.mapNotNull { (it as? Map<*, *>)?.get("id") as? String }.filter { it.isNotBlank() }
            page = result["nextPageToken"] as? String
        } while (!page.isNullOrBlank())
        return found
    }

    private suspend fun createFolder(name: String, parentId: String?): String {
        val parentsPart = if (!parentId.isNullOrBlank()) {
            ",\"parents\":[\"${BackupJsonCodec.escapeJson(parentId)}\"]"
        } else {
            ""
        }
        val payload = "{\"name\":\"${BackupJsonCodec.escapeJson(name)}\",\"mimeType\":\"$FOLDER_MIME\"$parentsPart}"
        val payloadBytes = payload.toByteArray(Charsets.UTF_8)

        return executeWithAuthRetry { token ->
            val conn = openConnection("$DRIVE_API_BASE/files?fields=id", "POST", token)
            try {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                conn.setFixedLengthStreamingMode(payloadBytes.size)
                conn.outputStream.use { it.write(payloadBytes) }
                val code = conn.responseCode
                if (code !in 200..299) throw HttpDriveException(code, readErrorBody(conn))
                val body = conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
                val parsed = MiniJsonParser(body).parseValue() as? Map<*, *>
                val id = (parsed?.get("id") as? String).orEmpty()
                if (id.isBlank()) throw IOException("Google Drive did not return created folder ID.")
                Log.i(TAG, "Created Google Drive folder '$name' (id=${id.take(8)}...)")
                id
            } finally {
                conn.disconnect()
            }
        }
    }

    private suspend fun <T> executeWithAuthRetry(block: (accessToken: String) -> T): T {
        val initialToken = tokenProvider(false)
            ?: throw DriveAuthorizationRequiredException("Google Drive authorization required.")
        return try {
            block(initialToken)
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpDriveException) {
            if (e.statusCode == 401) {
                Log.w(TAG, "Google Drive returned HTTP 401; attempting one silent token refresh.")
                GoogleDriveAuthManager.clearCachedToken()
                val refreshed = tokenProvider(true)
                    ?: throw DriveAuthorizationRequiredException("Google Drive authorization expired; please reconnect.")
                block(refreshed)
            } else {
                throw e
            }
        }
    }

    private fun openConnection(url: String, method: String, accessToken: String): HttpURLConnection {
        val conn = (URL(url).openConnection() as HttpURLConnection)
        conn.requestMethod = method
        conn.connectTimeout = CONNECT_TIMEOUT_MS
        conn.readTimeout = READ_TIMEOUT_MS
        conn.useCaches = false
        conn.setRequestProperty("Authorization", "Bearer $accessToken")
        conn.setRequestProperty("Accept", "application/json")
        return conn
    }

    private fun readErrorBody(conn: HttpURLConnection): String = runCatching {
        val stream = conn.errorStream ?: return@runCatching ""
        val out = ByteArrayOutputStream()
        stream.use { it.copyTo(out) }
        out.toString("UTF-8").take(400)
    }.getOrDefault("")

    private fun urlEncode(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun escapeQueryValue(value: String): String =
        value.replace("\\", "\\\\").replace("'", "\\'")
}

class DriveAuthorizationRequiredException(message: String) : IOException(message)

class HttpDriveException(
    val statusCode: Int,
    val responseBody: String
) : IOException("Google Drive HTTP $statusCode: ${responseBody.take(180)}")
