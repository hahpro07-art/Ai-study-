package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.LayoutDirection
import com.example.core.AppLanguage
import com.example.ui.screens.workspace.FloatingStudyWindow
import com.example.ui.screens.workspace.StudyWindowGeometry
import com.example.ui.screens.workspace.StudyDockEdge
import com.example.ui.screens.workspace.studyElapsedMillis
import com.example.ui.screens.workspace.WorkspaceDestination
import com.example.ui.theme.StudyCompanionTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1280dp-h800dp-land")
class FloatingStudyWindowTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun geometryStaysWithinViewportAndPinAllocatesIndependentReaderSpace() {
        val floating = StudyWindowGeometry.fit(1280f, 800f, .44f, .82f, 1f, 1f, false, false)
        assertEquals(1272f, floating.x + floating.width, .01f)
        assertEquals(792f, floating.y + floating.height, .01f)
        val left = StudyWindowGeometry.resized(floating, -2000f, 2000f, true, 1280f, 800f)
        assertEquals(8f, left.x, .01f)
        assertEquals(1272f, left.x + left.width, .01f)
        val small = StudyWindowGeometry.fit(320f, 230f, .44f, .82f, 1f, 1f, false, false)
        assertTrue(small.x + small.width <= 312f)
        assertTrue(small.y + small.height <= 222f)
        val bubble = StudyWindowGeometry.fit(320f, 230f, .44f, .82f, 1f, .5f, true, true)
        assertEquals(52f, bubble.width, .01f)
        assertEquals(312f, bubble.x + bubble.width, .01f)
        for (edge in StudyDockEdge.entries) {
            val dock = StudyWindowGeometry.dock(1280f, 800f, edge, .44f)
            val a = dock.assistant
            val r = dock.reader
            assertTrue(a.x + a.width <= r.x || r.x + r.width <= a.x ||
                a.y + a.height <= r.y || r.y + r.height <= a.y)
            assertEquals(1280f * 800f, a.width * a.height + r.width * r.height +
                dock.divider.width * dock.divider.height, .5f)
            assertTrue(r.width > 0f && r.height > 0f)
        }
        for (edge in StudyDockEdge.entries) {
            val compact = StudyWindowGeometry.dock(400f, 720f, edge, .85f)
            assertTrue(compact.reader.width > 0f && compact.reader.height > 0f)
        }
        val squareNearRight = com.example.ui.screens.workspace.StudyWindowBounds(840f, 180f, 400f, 400f)
        assertEquals(StudyDockEdge.RIGHT, StudyWindowGeometry.closestEdge(squareNearRight, 1280f, 800f))
        assertEquals(StudyDockEdge.BOTTOM, StudyWindowGeometry.closestEdge(
            com.example.ui.screens.workspace.StudyWindowBounds(16f, 500f, 320f, 250f), 360f, 760f))
    }

    @Test fun elapsedStudyTimerUsesMonotonicTime() {
        assertEquals(5000L, studyElapsedMillis(2000L, 1000L, 4000L))
        assertEquals(2000L, studyElapsedMillis(2000L, -1L, 4000L))
        assertEquals(2000L, studyElapsedMillis(2000L, 4000L, 1000L))
    }

    @Test fun rtlWindowRestoresDraft() = exercise(LayoutDirection.Rtl, AppLanguage.AR)
    @Test fun ltrWindowRestoresDraft() = exercise(LayoutDirection.Ltr, AppLanguage.EN)

    private fun exercise(direction: LayoutDirection, language: AppLanguage) {
        compose.setContent {
            StudyCompanionTheme {
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    var open by remember { mutableStateOf(true) }
                    var tab by remember { mutableStateOf(WorkspaceDestination.TUTOR) }
                    Box(Modifier.fillMaxSize()) {
                        FloatingStudyWindow(language, open, { open = it }, tab, { tab = it },
                            readerContent = { Box(it.testTag("reader")) }) { active, modifier ->
                            var draft by rememberSaveable { mutableStateOf("") }
                            OutlinedTextField(draft, { draft = it }, modifier = modifier.testTag("draft_${active.name}"))
                        }
                    }
                }
            }
        }
        compose.onNodeWithTag("draft_TUTOR").performTextInput("Draft")
        compose.onNodeWithTag("tablet_tab_exams").performClick()
        compose.onNodeWithTag("draft_EXAMS").assertIsDisplayed()
        compose.onNodeWithTag("tablet_tab_kb").performClick()
        compose.onNodeWithTag("draft_KNOWLEDGE").assertIsDisplayed()
        compose.onNodeWithTag("tablet_tab_tutor").performClick()
        compose.onNodeWithTag("study_window_pin").performClick()
        compose.onNodeWithTag("study_window_split_divider").assertIsDisplayed()
        compose.onNodeWithTag("reader").assertIsDisplayed()
        compose.onNodeWithTag("study_window_expand").performClick()
        compose.onNodeWithTag("study_window_expand").performClick()
        compose.onNodeWithTag("study_window_minimize").performClick()
        compose.onNodeWithTag("reader").assertExists()
        compose.onNodeWithTag("floating_study_window").assertDoesNotExist()
        compose.onNodeWithTag("study_window_split_divider").assertDoesNotExist()
        compose.onNodeWithTag("study_window_restore").performClick()
        compose.onNodeWithTag("draft_TUTOR").assertTextContains("Draft")
    }
}
