package com.example.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.example.core.AppLanguage
import com.example.data.backup.BackupSnapshotEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackupHistoryUiTest {
    @get:Rule val rule = createComposeRule()

    private val latest = BackupSnapshotEntry(
        "new", "latest", 100L, "1", 15, 1, "file", "remote", "hash",
        1L, 1L, 1, 1, 1, 1, 1, label = "Latest copy"
    )
    private var reviewed: String? = null
    private var edited: String? = null

    private fun show(entries: List<BackupSnapshotEntry>) {
        rule.setContent {
            MaterialTheme {
                BackupHistoryDialog(
                    onReview = { reviewed = it.snapshotId }, busyElsewhere = false,
                    onEditSnapshot = { id, _, done -> edited = id; done(true) },
                    language = AppLanguage.EN, snapshots = entries, isLoading = false,
                    onRefresh = {}, onDismiss = {}
                )
            }
        }
    }

    @Test @Config(sdk = [36], qualifiers = "ldrtl-w1024dp-h768dp")
    fun legacyRestoreConfirmationInvokesSelectedArchiveInArabic() {
        val selected = latest.copy(snapshotId = "legacy-id", slot = "legacy", label = "نسخة قديمة")
        rule.setContent {
            MaterialTheme {
                RestoreBackupDialog(AppLanguage.AR, listOf(selected), false, {}, { snap, _ ->
                    reviewed = snap.archiveRemoteFileId
                }, {})
            }
        }
        rule.onNodeWithTag("confirm_restore_snapshot_button").performClick()
        rule.runOnIdle { assertEquals(selected.archiveRemoteFileId, reviewed) }
    }

    @Test @Config(sdk = [36], qualifiers = "ldltr-w1024dp-h768dp")
    fun legacyRestoreConfirmationInvokesSelectedArchiveInEnglish() {
        val selected = latest.copy(snapshotId = "legacy-id", slot = "legacy")
        rule.setContent {
            MaterialTheme {
                RestoreBackupDialog(AppLanguage.EN, listOf(selected), false, {}, { snap, _ ->
                    reviewed = snap.archiveRemoteFileId
                }, {})
            }
        }
        rule.onNodeWithTag("confirm_restore_snapshot_button").performClick()
        rule.runOnIdle { assertEquals(selected.archiveRemoteFileId, reviewed) }
    }

    @Test @Config(sdk = [36], qualifiers = "ldrtl-w1024dp-h768dp")
    fun arabicDriveLinkIsSubmitted() = submitLink(AppLanguage.AR)

    @Test @Config(sdk = [36], qualifiers = "ldltr-w1024dp-h768dp")
    fun englishDriveLinkIsSubmitted() = submitLink(AppLanguage.EN)

    private fun submitLink(language: AppLanguage) {
        val link = "https://drive.google.com/file/d/exampleBackupID/view"
        rule.setContent {
            MaterialTheme { RestoreDriveLinkDialog(language, {}, { reviewed = it }) }
        }
        rule.onNodeWithTag("restore_drive_link_input").performTextInput(link)
        rule.onNodeWithTag("restore_drive_link_confirm").performClick()
        rule.runOnIdle { assertEquals(link, reviewed) }
    }

    @Test fun newestHasNoDeleteAction() {
        show(listOf(latest))
        rule.onNodeWithText("Delete").assertDoesNotExist()
        rule.onNodeWithText("Rename").assertExists()
    }

    @Test fun searchSelectsExactSnapshotForReviewWithoutEditingIt() {
        val older = (1..4).map { latest.copy(snapshotId = "v$it", slot = "archive", label = "Exam $it") }
        show(listOf(latest) + older)
        rule.onNodeWithTag("backup_search").performTextInput("exam 3")
        rule.onNodeWithTag("backup_restore_new").assertDoesNotExist()
        rule.onNodeWithTag("backup_restore_v3").performScrollTo().performClick()
        rule.runOnIdle {
            assertEquals("v3", reviewed)
            assertNull(edited)
        }
    }

    @Test fun cancellingDeletionKeepsArchive() {
        show(listOf(latest.copy(snapshotId = "old", slot = "archive")))
        rule.onNodeWithText("Delete").performScrollTo().performClick()
        rule.onNodeWithText("Cancel").performClick()
        rule.runOnIdle { assertNull(edited) }
    }
}
