package com.example.data.backup

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Optional secondary cloud backup provider targeting Microsoft OneDrive via Microsoft Graph API v1.0.
 *
 * Security isolation guarantees:
 * - Strictly optional storage destination; NEVER used for ScholarAI application login.
 * - NEVER accepts, stores, or transmits Google ID tokens or Google OAuth access tokens.
 * - Requires an explicit Microsoft OAuth2 / MSAL access token scoped to `Files.ReadWrite.AppFolder`
 *   or `Files.ReadWrite` obtained from an Azure App Registration.
 */
class OneDriveBackupProvider : CloudStorageProvider {

    companion object {
        private const val TAG = "KNOWRA_OneDrive"
        private const val GRAPH_DRIVE_ROOT = "https://graph.microsoft.com/v1.0/me/drive/special/approot"
        private const val GRAPH_DRIVE_ITEMS = "https://graph.microsoft.com/v1.0/me/drive/items"
        private const val GRAPH_DRIVE_META = "https://graph.microsoft.com/v1.0/me/drive"
        private const val ROOT_FOLDER_NAME = "KNOWRA Backup"
        private val LEGACY_ROOT_FOLDER_NAMES = listOf("ScholarAI Backup", "AI School Backup")
        private const val MANIFEST_FILE_NAME = "manifest.json"
        private const val SIMPLE_UPLOAD_LIMIT_BYTES = 4L * 1024L * 1024L
        private const val CHUNK_SIZE_BYTES = 320 * 1024 * 4 // 1.28 MiB (multiple of 320 KiB per Graph spec)
        private const val STREAM_BUFFER_BYTES = 32 * 1024

        @Volatile
        private var microsoftAccessToken: String? = null

        fun setMicrosoftAccessToken(token: String?) {
            microsoftAccessToken = token?.trim()?.takeIf { it.isNotBlank() }
        }

        fun hasActiveMicrosoftToken(): Boolean = !microsoftAccessToken.isNullOrBlank()
    }

    override val providerType: CloudBackupProviderType = CloudBackupProviderType.ONEDRIVE

    override suspend fun isAuthorized(): Boolean = hasActiveMicrosoftToken()

    override suspend fun disconnect() {
        microsoftAccessToken = null
        runCatching { Log.i(TAG, "Cleared in-memory Microsoft OneDrive session token.") }
    }

    private fun requireMicrosoftToken(): String =
        microsoftAccessToken?.takeIf { it.isNotBlank() }
            ?: throw IOException(
                "Microsoft OneDrive is not authorized yet. Connect via Microsoft OAuth (Azure App Registration required)."
            )

    override suspend fun ensureBackupFolderStructure(cachedIds: RemoteFolderIds): Result<RemoteFolderIds> =
        withContext(Dispatchers.IO) {
            runCatching {
                val token = requireMicrosoftToken()
                // Discover legacy roots before creating anything new. Reuse the existing item ID
                // so all previously uploaded backup content and manifest remain reachable.
                val rootChildren = listGraphFolders(parentItemId = null, token = token)
                val existingRoots = rootChildren.filter { (_, name) ->
                    name == ROOT_FOLDER_NAME || name in LEGACY_ROOT_FOLDER_NAMES
                }
                val selectedRoot = existingRoots.firstOrNull { (id, _) ->
                    graphChildExists(id, MANIFEST_FILE_NAME, token)
                } ?: existingRoots.firstOrNull()
                val rootId = if (selectedRoot != null) {
                    val (id, oldName) = selectedRoot
                    val newRootExists = existingRoots.any { it.second == ROOT_FOLDER_NAME && it.first != id }
                    if (oldName != ROOT_FOLDER_NAME && !newRootExists) {
                        renameGraphItem(id, ROOT_FOLDER_NAME, token)
                    }
                    id
                } else {
                    ensureGraphFolder(parentItemId = null, folderName = ROOT_FOLDER_NAME, token = token)
                }
                val backupsId = ensureGraphFolder(parentItemId = rootId, folderName = "backups", token = token)
                val latestId = ensureGraphFolder(parentItemId = backupsId, folderName = "latest", token = token)
                val previousId = ensureGraphFolder(parentItemId = backupsId, folderName = "previous", token = token)
                val documentsId = ensureGraphFolder(parentItemId = rootId, folderName = "documents", token = token)
                val attachmentsId = ensureGraphFolder(parentItemId = rootId, folderName = "attachments", token = token)
                val smartboardId = ensureGraphFolder(parentItemId = rootId, folderName = "smartboard", token = token)
                val exportsId = ensureGraphFolder(parentItemId = rootId, folderName = "exports", token = token)

                RemoteFolderIds(
                    rootFolderId = rootId,
                    backupsFolderId = backupsId,
                    latestFolderId = latestId,
                    previousFolderId = previousId,
                    documentsFolderId = documentsId,
                    attachmentsFolderId = attachmentsId,
                    smartboardFolderId = smartboardId,
                    exportsFolderId = exportsId,
                    manifestFileId = cachedIds.manifestFileId
                )
            }
        }

    override suspend fun readManifest(folderIds: RemoteFolderIds): Result<BackupManifest?> =
        withContext(Dispatchers.IO) {
            runCatching {
                val token = requireMicrosoftToken()
                val url = "$GRAPH_DRIVE_ITEMS/${urlEncode(folderIds.rootFolderId)}:/$MANIFEST_FILE_NAME:/content"
                val conn = openGraphConnection(url, "GET", token)
                try {
                    val code = conn.responseCode
                    if (code == 404) return@runCatching null
                    if (code !in 200..299) throw IOException("OneDrive HTTP $code reading manifest")
                    val json = conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
                    BackupJsonCodec.decodeManifest(json)
                } finally {
                    conn.disconnect()
                }
            }
        }

    override suspend fun writeManifest(folderIds: RemoteFolderIds, manifest: BackupManifest): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val token = requireMicrosoftToken()
                val bytes = BackupJsonCodec.encodeManifest(manifest).toByteArray(Charsets.UTF_8)
                val url = "$GRAPH_DRIVE_ITEMS/${urlEncode(folderIds.rootFolderId)}:/$MANIFEST_FILE_NAME:/content"
                val conn = openGraphConnection(url, "PUT", token)
                try {
                    conn.doOutput = true
                    conn.setRequestProperty("Content-Type", "application/json")
                    conn.setFixedLengthStreamingMode(bytes.size)
                    conn.outputStream.use { it.write(bytes) }
                    val code = conn.responseCode
                    if (code !in 200..299) throw IOException("OneDrive HTTP $code writing manifest")
                    val body = conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
                    val parsed = MiniJsonParser(body).parseValue() as? Map<*, *>
                    (parsed?.get("id") as? String).orEmpty()
                } finally {
                    conn.disconnect()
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
            val token = requireMicrosoftToken()
            val totalBytes = sourceFile.length()
            if (totalBytes <= SIMPLE_UPLOAD_LIMIT_BYTES) {
                val url = "$GRAPH_DRIVE_ITEMS/${urlEncode(parentFolderId)}:/${urlEncode(fileName)}:/content"
                val conn = openGraphConnection(url, "PUT", token)
                try {
                    conn.doOutput = true
                    conn.setRequestProperty("Content-Type", mimeType)
                    conn.setFixedLengthStreamingMode(totalBytes)
                    val buf = ByteArray(STREAM_BUFFER_BYTES)
                    var sent = 0L
                    BufferedInputStream(FileInputStream(sourceFile), STREAM_BUFFER_BYTES).use { bis ->
                        conn.outputStream.use { os ->
                            while (true) {
                                val read = bis.read(buf)
                                if (read <= 0) break
                                os.write(buf, 0, read)
                                sent += read
                                onProgress(sent, totalBytes)
                            }
                            os.flush()
                        }
                    }
                    val code = conn.responseCode
                    if (code !in 200..299) throw IOException("OneDrive simple upload HTTP $code")
                    val body = conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
                    val parsed = MiniJsonParser(body).parseValue() as? Map<*, *>
                    (parsed?.get("id") as? String).orEmpty()
                } finally {
                    conn.disconnect()
                }
            } else {
                // Microsoft Graph resumable upload session for files > 4 MiB
                val sessionUrl = createGraphUploadSession(parentFolderId, fileName, token)
                uploadGraphChunks(sessionUrl, sourceFile, totalBytes, onProgress)
            }
        }
    }

    private fun createGraphUploadSession(parentFolderId: String, fileName: String, token: String): String {
        val url = "$GRAPH_DRIVE_ITEMS/${urlEncode(parentFolderId)}:/${urlEncode(fileName)}:/createUploadSession"
        val bodyBytes = "{\"item\":{\"@microsoft.graph.conflictBehavior\":\"replace\"}}".toByteArray(Charsets.UTF_8)
        val conn = openGraphConnection(url, "POST", token)
        try {
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setFixedLengthStreamingMode(bodyBytes.size)
            conn.outputStream.use { it.write(bodyBytes) }
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("OneDrive createUploadSession HTTP $code")
            val body = conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
            val parsed = MiniJsonParser(body).parseValue() as? Map<*, *>
            return (parsed?.get("uploadUrl") as? String)?.takeIf { it.isNotBlank() }
                ?: throw IOException("OneDrive uploadUrl missing")
        } finally {
            conn.disconnect()
        }
    }

    private fun uploadGraphChunks(
        uploadUrl: String,
        sourceFile: File,
        totalBytes: Long,
        onProgress: (Long, Long) -> Unit
    ): String {
        val buf = ByteArray(CHUNK_SIZE_BYTES)
        var offset = 0L
        var itemId = ""
        BufferedInputStream(FileInputStream(sourceFile), STREAM_BUFFER_BYTES).use { bis ->
            while (offset < totalBytes) {
                var filled = 0
                while (filled < buf.size && offset + filled < totalBytes) {
                    val read = bis.read(buf, filled, buf.size - filled)
                    if (read <= 0) break
                    filled += read
                }
                if (filled <= 0) break
                val conn = (URL(uploadUrl).openConnection() as HttpURLConnection)
                try {
                    conn.requestMethod = "PUT"
                    conn.connectTimeout = 20_000
                    conn.readTimeout = 45_000
                    conn.doOutput = true
                    val endByte = offset + filled - 1
                    conn.setRequestProperty("Content-Range", "bytes $offset-$endByte/$totalBytes")
                    conn.setFixedLengthStreamingMode(filled)
                    conn.outputStream.use { it.write(buf, 0, filled) }
                    val code = conn.responseCode
                    if (code in 200..201) {
                        val body = conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
                        val parsed = MiniJsonParser(body).parseValue() as? Map<*, *>
                        itemId = (parsed?.get("id") as? String).orEmpty()
                    } else if (code != 202) {
                        throw IOException("OneDrive chunk upload failed with HTTP $code")
                    }
                } finally {
                    conn.disconnect()
                }
                offset += filled
                onProgress(offset, totalBytes)
            }
        }
        return itemId
    }

    override suspend fun downloadFileStreaming(
        remoteFileId: String,
        destinationFile: File,
        onProgress: (Long, Long) -> Unit
    ): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val token = requireMicrosoftToken()
            destinationFile.parentFile?.mkdirs()
            val conn = openGraphConnection("$GRAPH_DRIVE_ITEMS/${urlEncode(remoteFileId)}/content", "GET", token)
            try {
                val code = conn.responseCode
                if (code !in 200..299) throw IOException("OneDrive download HTTP $code")
                val total = conn.contentLengthLong
                var written = 0L
                val buf = ByteArray(STREAM_BUFFER_BYTES)
                BufferedInputStream(conn.inputStream, STREAM_BUFFER_BYTES).use { bis ->
                    BufferedOutputStream(FileOutputStream(destinationFile), STREAM_BUFFER_BYTES).use { bos ->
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
    }

    override suspend fun listFilesInFolder(folderId: String): Result<List<RemoteFileInfo>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val token = requireMicrosoftToken()
                val conn = openGraphConnection("$GRAPH_DRIVE_ITEMS/${urlEncode(folderId)}/children", "GET", token)
                try {
                    val code = conn.responseCode
                    if (code !in 200..299) throw IOException("OneDrive list HTTP $code")
                    val body = conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
                    val root = MiniJsonParser(body).parseValue() as? Map<*, *> ?: return@runCatching emptyList()
                    val values = root["value"] as? List<*> ?: return@runCatching emptyList()
                    values.mapNotNull { item ->
                        val m = item as? Map<*, *> ?: return@mapNotNull null
                        val id = (m["id"] as? String).orEmpty()
                        if (id.isBlank()) null else RemoteFileInfo(
                            id = id,
                            name = (m["name"] as? String).orEmpty(),
                            sizeBytes = (m["size"] as? Number)?.toLong() ?: 0L
                        )
                    }
                } finally {
                    conn.disconnect()
                }
            }
        }

    override suspend fun deleteFile(remoteFileId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val token = requireMicrosoftToken()
            val conn = openGraphConnection("$GRAPH_DRIVE_ITEMS/${urlEncode(remoteFileId)}", "DELETE", token)
            try {
                val code = conn.responseCode
                if (code !in 200..299 && code != 404) throw IOException("OneDrive delete HTTP $code")
            } finally {
                conn.disconnect()
            }
        }
    }

    override suspend fun getStorageQuota(): Result<StorageQuotaInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val token = requireMicrosoftToken()
            val conn = openGraphConnection(GRAPH_DRIVE_META, "GET", token)
            try {
                val code = conn.responseCode
                if (code !in 200..299) throw IOException("OneDrive quota HTTP $code")
                val body = conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
                val root = MiniJsonParser(body).parseValue() as? Map<*, *>
                val quota = root?.get("quota") as? Map<*, *>
                val total = (quota?.get("total") as? Number)?.toLong() ?: Long.MAX_VALUE
                val used = (quota?.get("used") as? Number)?.toLong() ?: 0L
                val remaining = (quota?.get("remaining") as? Number)?.toLong() ?: (total - used).coerceAtLeast(0L)
                StorageQuotaInfo(totalBytes = total, usedBytes = used, availableBytes = remaining)
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun listGraphFolders(parentItemId: String?, token: String): List<Pair<String, String>> {
        val url = if (parentItemId.isNullOrBlank()) "$GRAPH_DRIVE_ROOT/children" else "$GRAPH_DRIVE_ITEMS/${urlEncode(parentItemId)}/children"
        val conn = openGraphConnection(url, "GET", token)
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("OneDrive folder lookup HTTP $code")
            val root = MiniJsonParser(conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }).parseValue() as? Map<*, *> ?: return emptyList()
            val values = root["value"] as? List<*> ?: return emptyList()
            return values.mapNotNull { item ->
                val map = item as? Map<*, *> ?: return@mapNotNull null
                val id = (map["id"] as? String).orEmpty()
                val name = (map["name"] as? String).orEmpty()
                if (id.isBlank() || map["folder"] !is Map<*, *>) null else id to name
            }
        } finally { conn.disconnect() }
    }

    private fun graphChildExists(parentId: String, childName: String, token: String): Boolean {
        val url = "$GRAPH_DRIVE_ITEMS/${urlEncode(parentId)}:/${urlEncode(childName)}"
        val conn = openGraphConnection(url, "GET", token)
        try {
            return when (val code = conn.responseCode) {
                in 200..299 -> true
                404 -> false
                else -> throw IOException("OneDrive child lookup HTTP $code")
            }
        } finally { conn.disconnect() }
    }

    private fun renameGraphItem(itemId: String, newName: String, token: String) {
        val payload = "{\"name\":\"${BackupJsonCodec.escapeJson(newName)}\"}".toByteArray(Charsets.UTF_8)
        val conn = openGraphConnection("$GRAPH_DRIVE_ITEMS/${urlEncode(itemId)}", "PATCH", token)
        try {
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setFixedLengthStreamingMode(payload.size)
            conn.outputStream.use { it.write(payload) }
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("OneDrive folder rename HTTP $code")
        } finally { conn.disconnect() }
    }
    private fun ensureGraphFolder(parentItemId: String?, folderName: String, token: String): String {
        // Existing folders are reused by ID; never ask Graph to replace a live folder.
        listGraphFolders(parentItemId, token).firstOrNull { it.second == folderName }?.let { return it.first }

        val url = if (parentItemId.isNullOrBlank()) {
            "$GRAPH_DRIVE_ROOT/children"
        } else {
            "$GRAPH_DRIVE_ITEMS/${urlEncode(parentItemId)}/children"
        }
        val payload = "{\"name\":\"" + BackupJsonCodec.escapeJson(folderName) + "\",\"folder\":{},\"@microsoft.graph.conflictBehavior\":\"fail\"}"
        val bytes = payload.toByteArray(Charsets.UTF_8)
        val conn = openGraphConnection(url, "POST", token)
        try {
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setFixedLengthStreamingMode(bytes.size)
            conn.outputStream.use { it.write(bytes) }
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("OneDrive folder creation HTTP $code")
            val body = conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
            val parsed = MiniJsonParser(body).parseValue() as? Map<*, *>
            return (parsed?.get("id") as? String)?.takeIf { it.isNotBlank() }
                ?: throw IOException("OneDrive folder ID missing")
        } finally {
            conn.disconnect()
        }
    }

    private fun openGraphConnection(url: String, method: String, token: String): HttpURLConnection {
        val conn = (URL(url).openConnection() as HttpURLConnection)
        conn.requestMethod = method
        conn.connectTimeout = 20_000
        conn.readTimeout = 45_000
        conn.useCaches = false
        conn.setRequestProperty("Authorization", "Bearer $token")
        conn.setRequestProperty("Accept", "application/json")
        return conn
    }

    private fun urlEncode(value: String): String = URLEncoder.encode(value, "UTF-8")
}
