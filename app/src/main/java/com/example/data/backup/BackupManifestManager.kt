package com.example.data.backup

data class IncrementalSyncPlan(
    val assetsToUpload: List<BackupFileAsset>,
    val unchangedAssets: List<BackupFileAsset>,
    val removedAssetIds: Set<String>
)

/**
 * Pure-Kotlin manifest & incremental backup planner.
 * - Compares local file assets by `(assetId, sha256, sizeBytes)` against the last verified manifest
 *   so unchanged PDFs/images are NOT re-uploaded after small conversation or note edits.
 * - Atomically rotates `latest` -> `previous` ONLY after a new archive upload & verification succeeds,
 *   retaining at least the latest 2 verified backups plus bounded history.
 */
object BackupManifestManager {
    private const val MAX_HISTORY_ENTRIES = 3

    fun computeIncrementalPlan(
        localAssets: List<BackupFileAsset>,
        previousManifest: BackupManifest?
    ): IncrementalSyncPlan {
        val remoteById = previousManifest?.assetIndex.orEmpty()
        val toUpload = mutableListOf<BackupFileAsset>()
        val unchanged = mutableListOf<BackupFileAsset>()
        val localIds = HashSet<String>(localAssets.size)

        for (local in localAssets) {
            localIds.add(local.assetId)
            val prev = remoteById[local.assetId]
            val matchesRemote = prev != null &&
                prev.remoteFileId.isNotBlank() &&
                prev.sha256.equals(local.sha256, ignoreCase = true) &&
                prev.sizeBytes == local.sizeBytes &&
                prev.category == local.category

            if (matchesRemote) {
                unchanged.add(local.copy(remoteFileId = prev.remoteFileId))
            } else {
                // Keep the old ID for change tracking. Upload changed content to a fresh ID.
                toUpload.add(local.copy(remoteFileId = prev?.remoteFileId.orEmpty()))
            }
        }

        val removed = remoteById.keys.filterNot { it in localIds }.toSet()
        return IncrementalSyncPlan(
            assetsToUpload = toUpload,
            unchangedAssets = unchanged,
            removedAssetIds = removed
        )
    }

    /**
     * Produces the next verified [BackupManifest] after a new snapshot has been uploaded and verified.
     * Promotes the previous `latestSnapshot` to `previousSnapshot` so at least 2 verified backups remain.
     */
    fun promoteNewSnapshot(
        existingManifest: BackupManifest?,
        firebaseUid: String,
        userEmail: String,
        newLatestSnapshot: BackupSnapshotEntry,
        finalAssetIndex: Map<String, BackupFileAsset>,
        nowMillis: Long = System.currentTimeMillis(),
        deletedSubjectIds: Set<String> = emptySet(),
        deletedPdfIds: Set<String> = emptySet()
    ): BackupManifest {
        val promotedLatest = newLatestSnapshot.copy(slot = "latest")
        val demotedPrevious = existingManifest?.latestSnapshot
            ?.takeIf { it.snapshotId != promotedLatest.snapshotId }
            ?.copy(slot = "previous")
            ?: existingManifest?.previousSnapshot

        val combinedHistory = LinkedHashMap<String, BackupSnapshotEntry>()
        combinedHistory[promotedLatest.snapshotId] = promotedLatest
        demotedPrevious?.let { combinedHistory[it.snapshotId] = it }
        existingManifest?.allAvailableSnapshots().orEmpty().forEach { entry ->
            if (!combinedHistory.containsKey(entry.snapshotId)) {
                combinedHistory[entry.snapshotId] = entry.copy(
                    slot = if (entry.snapshotId == demotedPrevious?.snapshotId) "previous" else "archive"
                )
            }
        }

        // Only keep assets that currently exist on the device (deleted assets are purged from manifest)
        val activeAssetIndex = LinkedHashMap<String, BackupFileAsset>()
        finalAssetIndex.forEach { (k, v) ->
            if (v.remoteFileId.isNotBlank()) {
                activeAssetIndex[k] = v
            }
        }

        val mergedDeletedSubjects = existingManifest?.deletedSubjectIds.orEmpty() + deletedSubjectIds
        val mergedDeletedPdfs = existingManifest?.deletedPdfIds.orEmpty() + deletedPdfIds

        val kept = combinedHistory.values.take(MAX_HISTORY_ENTRIES)
        return BackupManifest(
            manifestVersion = BackupManifest.CURRENT_MANIFEST_VERSION,
            backupFormatVersion = BackupManifest.CURRENT_BACKUP_FORMAT_VERSION,
            firebaseUid = firebaseUid,
            userEmail = userEmail,
            updatedAtMillis = nowMillis,
            latestSnapshot = promotedLatest,
            previousSnapshot = demotedPrevious,
            history = kept,
            historicalAssets = kept.drop(1).associate { old ->
                old.snapshotId to existingManifest?.assetsFor(old.snapshotId).orEmpty()
            },
            assetIndex = activeAssetIndex,
            deletedSubjectIds = mergedDeletedSubjects,
            deletedPdfIds = mergedDeletedPdfs
        )
    }
}
