package com.example.data.backup

import java.net.URI

/** Accept only Google Drive IDs/links; the provider always uses its authenticated REST endpoint. */
internal object DriveBackupLink {
    private val idPattern = Regex("[A-Za-z0-9_-]{10,200}")
    fun fileId(input: String): String {
        val value = input.trim()
        if (idPattern.matches(value)) return value
        val uri = runCatching { URI(value) }.getOrNull()
        require(uri != null && uri.scheme.equals("https", true) &&
            uri.host.equals("drive.google.com", true) && uri.userInfo == null &&
            (uri.port == -1 || uri.port == 443)) { "Paste a Google Drive folder, manifest or ZIP link" }
        val parts = uri.path.orEmpty().split('/').filter(String::isNotBlank)
        val id = when {
            parts.firstOrNull() == "file" && parts.getOrNull(1) == "d" -> parts.getOrNull(2)
            parts.firstOrNull() == "drive" && "folders" in parts -> parts.getOrNull(parts.indexOf("folders") + 1)
            parts.firstOrNull() == "open" || parts.firstOrNull() == "uc" ->
                uri.rawQuery.orEmpty().split('&').filter { it.startsWith("id=") }.singleOrNull()?.substringAfter('=')
            else -> null
        }
        require(id != null && idPattern.matches(id)) { "Invalid Google Drive backup link" }
        return id
    }

    fun select(manifest: BackupManifest, archiveId: String?): BackupSnapshotEntry? =
        if (archiveId != null) manifest.allAvailableSnapshots().singleOrNull { it.archiveRemoteFileId == archiveId }
        else BackupInitializationPolicy.preferredSnapshot(manifest)?.takeIf(LegacyBackupPolicy::hasContent)
}
