package com.example.data.backup

import com.example.data.local.LocalConversationEntity
import com.example.data.local.LocalChatMessageEntity
import org.junit.Assert.*
import org.junit.Test

class LegacyBackupPolicyTest {
    private val sha = "a".repeat(64)
    private val full = BackupSnapshotEntry(
        snapshotId = "old", slot = "latest", createdAtMillis = 1, appVersion = "1.0.231",
        dbSchemaVersion = 15, backupFormatVersion = 1, archiveFileName = "archive.zip",
        archiveRemoteFileId = "archive-id", archiveSha256 = sha, archiveSizeBytes = 10,
        totalAssetSizeBytes = 12, subjectCount = 1, documentCount = 1, conversationCount = 0,
        messageCount = 0, assetCount = 1)
    private val asset = BackupFileAsset(assetId = "study_pdfs/doc.pdf", category = "documents",
        relativePath = "study_pdfs/doc.pdf", fileName = "doc.pdf", sha256 = sha,
        sizeBytes = 12, modifiedAtMillis = 1, remoteFileId = "asset-id")
    private val old = BackupManifest(firebaseUid = "old-uid", userEmail = "a@example.com",
        latestSnapshot = full, assetIndex = mapOf(asset.assetId to asset))

    @Test fun verifiedSameGoogleAccountMayMigrate() {
        assertTrue(LegacyBackupPolicy.canMigrate("new-uid", "A@example.com", "a@example.com", true, old))
        assertFalse(LegacyBackupPolicy.canMigrate("new-uid", "a@example.com", "b@example.com", true, old))
        assertFalse(LegacyBackupPolicy.canMigrate("new-uid", "a@example.com", "a@example.com", false, old))
        assertFalse(LegacyBackupPolicy.canMigrate("old-uid", "a@example.com", "a@example.com", true, old))
        assertFalse(LegacyBackupPolicy.canMigrate("new-uid", "a@example.com", "a@example.com", true, old.copy(userEmail = "")))
    }

    @Test fun emptyNewBackupDoesNotHideOldDataButDeletesAreRespected() {
        val empty = old.copy(firebaseUid = "new-uid", latestSnapshot = full.copy(
            subjectCount = 0, documentCount = 0, assetCount = 0, totalAssetSizeBytes = 0), assetIndex = emptyMap())
        assertTrue(LegacyBackupPolicy.mayAutoMigrate(null))
        assertTrue(LegacyBackupPolicy.mayAutoMigrate(empty))
        assertFalse(LegacyBackupPolicy.mayAutoMigrate(old))
        assertFalse(LegacyBackupPolicy.mayAutoMigrate(empty.copy(deletedPdfIds = setOf("deleted"))))
    }

    @Test fun schema15AndHashesRequired() {
        LegacyBackupPolicy.validateSnapshot(old, full)
        assertTrue(runCatching { LegacyBackupPolicy.validateSnapshot(old.copy(assetIndex = emptyMap()), full) }.isFailure)
        assertTrue(runCatching { LegacyBackupPolicy.validateSnapshot(old.copy(assetIndex = mapOf(asset.assetId to asset.copy(sha256 = ""))), full) }.isFailure)
        val future = full.copy(dbSchemaVersion = 16)
        assertTrue(runCatching { LegacyBackupPolicy.validateSnapshot(old.copy(latestSnapshot = future), future) }.isFailure)
        assertTrue(runCatching { LegacyBackupPolicy.validateSnapshot(old, full.copy(archiveRemoteFileId = "other")) }.isFailure)
    }

    @Test fun selectedArchiveMatchesDespiteUiLabelButNotDifferentFile() {
        assertTrue(LegacyBackupPolicy.matchesSelection(full, full.copy(slot = "legacy", label = "Old copy")))
        assertFalse(LegacyBackupPolicy.matchesSelection(full, full.copy(archiveRemoteFileId = "different")))
        assertFalse(LegacyBackupPolicy.matchesSelection(full, full.copy(archiveSha256 = "b".repeat(64))))
        assertFalse(LegacyBackupPolicy.matchesSelection(full, full.copy(archiveSizeBytes = 11)))
    }

    @Test fun copiedManifestsCanResolveSameArchiveButConflictingAssetsCannot() {
        assertTrue(LegacyBackupPolicy.equivalentSources(old, old.copy(updatedAtMillis = 999), full.snapshotId))
        assertFalse(LegacyBackupPolicy.equivalentSources(old, old.copy(assetIndex = emptyMap()), full.snapshotId))
        assertFalse(LegacyBackupPolicy.equivalentSources(old, old.copy(firebaseUid = "other"), full.snapshotId))
        assertFalse(LegacyBackupPolicy.equivalentSources(old, old.copy(deletedPdfIds = setOf("doc")), full.snapshotId))
    }

    @Test fun explicitArchiveLinkSelectsExactFileEvenWhenNewerBackupExists() {
        val newer = full.copy(snapshotId = "newer", archiveRemoteFileId = "new-archive", createdAtMillis = 10)
        val manifest = old.copy(latestSnapshot = newer, previousSnapshot = full.copy(slot = "previous"))
        assertEquals("newer", DriveBackupLink.select(manifest, null)?.snapshotId)
        assertEquals("old", DriveBackupLink.select(manifest, "archive-id")?.snapshotId)
        assertNull(DriveBackupLink.select(manifest, "unknown"))
    }

    @Test fun archiveOwnershipReboundWithoutChangingStudyIds() {
        val db = BackupDatabaseSnapshot(firebaseUid = "old-uid",
            conversations = listOf(LocalConversationEntity("c", "s", "old-uid", "title")),
            chatMessages = listOf(LocalChatMessageEntity("m", "s", "user", "text", userId = "old-uid", conversationId = "c")))
        val moved = LegacyBackupPolicy.rebind(db, "old-uid", "new-uid")
        assertEquals("new-uid", moved.firebaseUid)
        assertEquals("new-uid", moved.conversations.single().userId)
        assertEquals("new-uid", moved.chatMessages.single().userId)
        assertEquals("c", moved.chatMessages.single().conversationId)
        assertEquals("old-uid", db.firebaseUid)
        assertTrue(runCatching { LegacyBackupPolicy.rebind(db, "wrong", "new-uid") }.isFailure)
        assertTrue(runCatching { LegacyBackupPolicy.rebind(db.copy(conversations = listOf(db.conversations.single().copy(userId = "other"))), "old-uid", "new-uid") }.isFailure)
    }
}
