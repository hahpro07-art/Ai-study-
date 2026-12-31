package com.example.data.backup

/** Pure migration rules. Drive metadata ownership is checked separately by the provider. */
internal object LegacyBackupPolicy {
    fun sameAccount(a: String, b: String) = a.isNotBlank() && b.isNotBlank() &&
        a.trim().equals(b.trim(), ignoreCase = true)

    fun canMigrate(uid: String, firebaseEmail: String, driveEmail: String, googleVerified: Boolean, manifest: BackupManifest) =
        googleVerified && uid.isNotBlank() && manifest.firebaseUid.isNotBlank() && manifest.firebaseUid != uid &&
            sameAccount(firebaseEmail, driveEmail) && sameAccount(firebaseEmail, manifest.userEmail)

    fun hasContent(s: BackupSnapshotEntry?) = s != null &&
        (s.subjectCount > 0 || s.documentCount > 0 || s.assetCount > 0 || s.conversationCount > 0 || s.messageCount > 0)

    fun mayAutoMigrate(current: BackupManifest?) =
        !hasContent(current?.let(BackupInitializationPolicy::preferredSnapshot)) &&
            current?.deletedSubjectIds.orEmpty().isEmpty() && current?.deletedPdfIds.orEmpty().isEmpty()

    // UI labels/slots may change; only immutable archive identity selects a download.
    fun matchesSelection(saved: BackupSnapshotEntry, selected: BackupSnapshotEntry): Boolean =
        saved.snapshotId == selected.snapshotId && saved.archiveRemoteFileId == selected.archiveRemoteFileId &&
            saved.archiveSha256.equals(selected.archiveSha256, ignoreCase = true) &&
            saved.archiveSizeBytes == selected.archiveSizeBytes

    /** Identical copied manifests must not make an owned snapshot unrestorable. Reject conflicting indexes. */
    fun equivalentSources(first: BackupManifest, other: BackupManifest, snapshotId: String): Boolean =
        first.firebaseUid == other.firebaseUid && sameAccount(first.userEmail, other.userEmail) &&
            first.assetsFor(snapshotId) == other.assetsFor(snapshotId) &&
            first.deletedSubjectIds == other.deletedSubjectIds && first.deletedPdfIds == other.deletedPdfIds

    private val sha = Regex("[a-fA-F0-9]{64}")

    fun validateSnapshot(manifest: BackupManifest, snapshot: BackupSnapshotEntry) {
        require(snapshot in manifest.allAvailableSnapshots())
        BackupVerifier.validateManifestCompatibility(manifest).getOrThrow()
        BackupVerifier.validateSnapshotSchema(snapshot).getOrThrow()
        require(snapshot.dbSchemaVersion in 1..BackupManifest.CURRENT_DB_SCHEMA_VERSION)
        require(snapshot.archiveRemoteFileId.isNotBlank() && snapshot.archiveSha256.matches(sha) && snapshot.archiveSizeBytes > 0)
        if (manifest.latestSnapshot?.snapshotId != snapshot.snapshotId)
            require(manifest.historicalAssets.containsKey(snapshot.snapshotId)) { "Historical asset index is missing" }
        val assets = manifest.assetsFor(snapshot.snapshotId)
        require(assets.size == snapshot.assetCount) { "Backup asset index count does not match the snapshot" }
        require(assets.values.sumOf { it.sizeBytes } == snapshot.totalAssetSizeBytes) { "Backup asset size does not match the snapshot" }
        require(assets.all { (id, asset) ->
            id == asset.assetId && asset.remoteFileId.isNotBlank() && asset.sha256.matches(sha) &&
                asset.sizeBytes > 0 && id == asset.relativePath &&
                BackupVerifier.isSafeRelativePath(asset.relativePath) &&
                asset.relativePath.replace('\\', '/').split('/').none { it.isBlank() || it == "." }
        }) { "Backup asset index contains an invalid path, size or SHA-256" }
    }

    fun rebind(snapshot: BackupDatabaseSnapshot, sourceUid: String, targetUid: String): BackupDatabaseSnapshot {
        require(sourceUid.isNotBlank() && targetUid.isNotBlank() && snapshot.firebaseUid == sourceUid)
        fun owner(id: String): String {
            require(id.isBlank() || id == sourceUid || id == "local_guest") { "Unexpected account in legacy archive" }
            return targetUid
        }
        return snapshot.copy(firebaseUid = targetUid,
            conversations = snapshot.conversations.map { it.copy(userId = owner(it.userId)) },
            chatMessages = snapshot.chatMessages.map { it.copy(userId = owner(it.userId)) })
    }
}
