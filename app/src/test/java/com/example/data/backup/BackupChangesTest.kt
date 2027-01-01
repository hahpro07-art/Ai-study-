package com.example.data.backup

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class BackupChangesTest {
    @Test fun onChangeRequiresPendingChangesAndRejectsLegacyJobs() {
        val mode = BackupFrequency.ON_CHANGES
        assertEquals(600L, BackupScheduler.DEBOUNCE_DELAY_SECONDS)
        assertTrue(BackupScheduler.allows(mode, "change_debounced", true))
        assertFalse(BackupScheduler.allows(mode, "change_debounced", false))
        for (legacy in listOf("app_exit", "initial_connect", "periodic_on_changes")) {
            assertFalse(BackupScheduler.allows(mode, legacy, true))
        }
        assertFalse(BackupScheduler.allows(BackupFrequency.MANUAL_ONLY, "change_debounced", true))
        assertTrue(BackupScheduler.allows(BackupFrequency.DAILY, "periodic_daily", false))
        assertTrue(BackupScheduler.allows(BackupFrequency.WEEKLY, "periodic_weekly", false))
    }

    @Test fun postponementAndQueueArePerAccountAndSurviveRestart() {
        val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("backup_review", 0)
        val state = BackupChanges(prefs)
        state.defer("a", true)
        state.mark("a")
        val restarted = BackupChanges(prefs)
        assertTrue(restarted.deferred("a"))
        assertFalse(restarted.deferred("b"))
        assertNull(restarted.pendingSlot("b"))
        assertEquals(false, restarted.pendingSlot("a"))
        restarted.defer("a", false)
        assertFalse(state.deferred("a"))
    }

    @Test fun editsDuringUploadSurviveRestartAndDoNotLeakAcrossAccounts() {
        val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("backup_test", 0)
        val state = BackupChanges(prefs)
        assertFalse(state.pending("first"))
        assertFalse(state.mark("first"))
        val start = state.begin("first", rotate = true)
        assertTrue(state.mark("first"))
        assertTrue(state.finish("first", start))
        val restarted = BackupChanges(prefs)
        assertFalse(restarted.pending("second"))
        assertTrue(restarted.pending("first"))
        val retry = restarted.begin("first", rotate = false)
        assertTrue(restarted.pending("first"))
        assertFalse(restarted.finish("first", retry))
        assertFalse(state.pending("first"))
    }
}
