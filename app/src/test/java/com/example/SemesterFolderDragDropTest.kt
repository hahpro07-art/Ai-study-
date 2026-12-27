package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.core.stringsFor
import com.example.data.remote.StudySubject
import com.example.domain.core.SemesterFolder
import com.example.ui.components.materials.DragDropFloatingSubjectGhostCard
import com.example.ui.components.materials.LibraryFilterMode
import com.example.ui.components.materials.MaterialsDragDropState
import com.example.ui.components.materials.MaterialsFolderSidebar
import com.example.ui.components.materials.findDropTargetFolderId
import com.example.ui.theme.StudyCompanionTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w800dp-h1000dp")
class SemesterFolderDragDropTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun assignSubjectHandlesAssignReassignUnassignAndUnknownTarget() {
        val f1 = SemesterFolder(id = "f1", name = "First Year - First Sem", subjectIds = setOf("s1"))
        val f2 = SemesterFolder(id = "f2", name = "First Year - Second Sem", subjectIds = emptySet())
        val initial = listOf(f1, f2)

        // Assign unassigned subject s2 into f1
        val assigned = SemesterFolder.assignSubject(initial, "s2", "f1")
        assertEquals(setOf("s1", "s2"), assigned.first { it.id == "f1" }.subjectIds)
        assertTrue(assigned.first { it.id == "f2" }.subjectIds.isEmpty())

        // Reassign s1 from f1 to f2 without duplicating
        val moved = SemesterFolder.assignSubject(assigned, "s1", "f2")
        assertEquals(setOf("s2"), moved.first { it.id == "f1" }.subjectIds)
        assertEquals(setOf("s1"), moved.first { it.id == "f2" }.subjectIds)
        assertEquals("f2", SemesterFolder.findParentFolderId(moved, "s1"))

        // Remove s1 back to root using ROOT_DROP_TARGET_ID
        val removed = SemesterFolder.assignSubject(moved, "s1", SemesterFolder.ROOT_DROP_TARGET_ID)
        assertTrue(removed.none { "s1" in it.subjectIds })
        assertNull(SemesterFolder.findParentFolderId(removed, "s1"))

        // Remove s2 using null target
        val removedNull = SemesterFolder.assignSubject(removed, "s2", null)
        assertTrue(removedNull.all { it.subjectIds.isEmpty() })

        // Unknown target leaves list untouched
        val unchanged = SemesterFolder.assignSubject(initial, "s1", "non_existent")
        assertEquals(initial, unchanged)

        // Aggregate doc count
        assertEquals(14, SemesterFolder.totalDocCount(assigned.first { it.id == "f1" }, mapOf("s1" to 10, "s2" to 4, "s3" to 99)))
    }

    @Test
    fun findDropTargetFolderIdSkipsSourceFolderAndSupportsRootAndHitSlop() {
        val zones = mapOf(
            "folder:f1" to Rect(0f, 100f, 240f, 150f),
            "folder:f2" to Rect(0f, 160f, 240f, 210f),
            "folder:${SemesterFolder.ROOT_DROP_TARGET_ID}" to Rect(0f, 230f, 240f, 270f)
        )

        // Hovering own source folder f1 returns null
        assertNull(findDropTargetFolderId(Offset(100f, 125f), zones, sourceFolderId = "f1"))

        // Hovering f2 while dragging from f1 hits f2
        assertEquals("f2", findDropTargetFolderId(Offset(120f, 185f), zones, sourceFolderId = "f1"))

        // Within hit slop of f2 (y = 214 <= 210 + 14 and closer to f2 than __ROOT__) hits f2
        assertEquals("f2", findDropTargetFolderId(Offset(120f, 214f), zones, sourceFolderId = "f1"))

        // Hovering root header while dragging from f1 hits __ROOT__
        assertEquals(
            SemesterFolder.ROOT_DROP_TARGET_ID,
            findDropTargetFolderId(Offset(120f, 250f), zones, sourceFolderId = "f1")
        )

        // Hovering root header while already unassigned returns null
        assertNull(findDropTargetFolderId(Offset(120f, 250f), zones, sourceFolderId = null))

        // Far outside returns null
        assertNull(findDropTargetFolderId(Offset(500f, 500f), zones, sourceFolderId = "f1"))
    }

    @Test
    fun dragDropStateHandlesSubjectDragLifecycle() {
        val subject = StudySubject(id = "sub_histo", title = "Histology lab", colorIndex = 2)
        val state = MaterialsDragDropState()
        state.registerFolderDropZone("folder:f1", Rect(0f, 100f, 240f, 160f))
        state.registerFolderDropZone("folder:${SemesterFolder.ROOT_DROP_TARGET_ID}", Rect(0f, 200f, 240f, 240f))

        // Drag unassigned subject onto f1
        state.startSubjectDrag(subject, sourceFolderId = null, initialPointerInRoot = Offset(80f, 260f))
        assertTrue(state.isDraggingAny)
        state.updateDragPosition(Offset(80f, 130f))
        assertEquals("f1", state.hoveredFolderTargetId)
        val dropResult = state.endSubjectDrag()
        assertEquals(subject to "f1", dropResult)
        assertNull(state.draggingSubject)

        // Drag nested subject onto root drop zone -> returns null targetId
        state.startSubjectDrag(subject, sourceFolderId = "f1", initialPointerInRoot = Offset(80f, 130f))
        state.updateDragPosition(Offset(80f, 220f))
        assertEquals(SemesterFolder.ROOT_DROP_TARGET_ID, state.hoveredFolderTargetId)
        val rootResult = state.endSubjectDrag()
        assertEquals(subject to null, rootResult)

        // Cancel clears state
        state.startSubjectDrag(subject, sourceFolderId = "f1", initialPointerInRoot = Offset(80f, 130f))
        state.cancelSubjectDrag()
        assertNull(state.draggingSubject)
        assertNull(state.hoveredFolderTargetId)
    }

    @Test
    fun sidebarCreateMenuOffersFolderAndSubjectAndParentFolderTogglesNestedSubject() {
        val f1 = SemesterFolder(id = "f1", name = "first year - first sem", subjectIds = setOf("s1"))
        val fEmpty = SemesterFolder(id = "f2", name = "summer sem", subjectIds = emptySet())
        val s1 = StudySubject(id = "s1", title = "Histology lab", colorIndex = 1)
        val sRoot = StudySubject(id = "s2", title = "Anatomy", colorIndex = 0)

        var createFolderCalls = 0
        var createSubjectCalls = 0
        var expandedIds by mutableStateOf(setOf("f2"))

        composeTestRule.mainClock.autoAdvance = false
        try {
            composeTestRule.setContent {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    StudyCompanionTheme(darkTheme = false) {
                        Box(modifier = Modifier.size(width = 320.dp, height = 800.dp)) {
                            MaterialsFolderSidebar(
                                strings = stringsFor(AppLanguage.AR),
                                language = AppLanguage.AR,
                                subjects = listOf(s1, sRoot),
                                allActiveCount = 16,
                                unfiledCount = 0,
                                trashedCount = 0,
                                docsPerSubject = mapOf("s1" to 4, "s2" to 12),
                                filterMode = LibraryFilterMode.FOLDER,
                                selectedFolderId = "s2",
                                onSelectUnfiled = {},
                                onSelectAll = {},
                                onSelectTrash = {},
                                onSelectFolder = {},
                                onCreateFolder = { createSubjectCalls++ },
                                onOpenSubjectWorkspace = {},
                                onEditFolder = {},
                                onRequestDeleteFolder = {},
                                semesterFolders = listOf(f1, fEmpty),
                                expandedFolderIds = expandedIds,
                                onToggleFolderExpanded = { fid ->
                                    expandedIds = if (fid in expandedIds) expandedIds - fid else expandedIds + fid
                                },
                                onCreateSemesterFolder = { createFolderCalls++ }
                            )
                        }
                    }
                }
            }
            composeTestRule.mainClock.advanceTimeBy(500L)

            // Parent folder visible without aggregate count; nested subject hidden while collapsed
            composeTestRule.onNodeWithTag("sidebar_semester_folder_f1").assertIsDisplayed()
            composeTestRule.onNodeWithTag("sidebar_folder_s1").assertDoesNotExist()
            composeTestRule.onNodeWithText("4").assertDoesNotExist()
            // Empty expanded folder displays drop hint
            composeTestRule.onNodeWithText("اسحب أي مادة وأفلتها هنا").assertIsDisplayed()
            // Root unassigned subject is always visible
            composeTestRule.onNodeWithTag("sidebar_folder_s2").assertIsDisplayed()

            // Tapping parent folder expands it to reveal nested subject (and subject keeps its count "4")
            composeTestRule.onNodeWithTag("sidebar_semester_folder_f1").performClick()
            composeTestRule.mainClock.advanceTimeBy(500L)
            composeTestRule.onNodeWithTag("sidebar_folder_s1").assertIsDisplayed()
            composeTestRule.onNodeWithText("4").assertIsDisplayed()

            // Collapse again, then re-expand to ensure toggle never gets stuck collapsed
            composeTestRule.onNodeWithTag("sidebar_semester_folder_f1").performClick()
            composeTestRule.mainClock.advanceTimeBy(500L)
            composeTestRule.onNodeWithTag("sidebar_folder_s1").assertDoesNotExist()

            composeTestRule.onNodeWithTag("sidebar_semester_folder_f1").performClick()
            composeTestRule.mainClock.advanceTimeBy(500L)
            composeTestRule.onNodeWithTag("sidebar_folder_s1").assertIsDisplayed()

            // '+' menu exposes both Folder and Subject creation options
            composeTestRule.onNodeWithTag("sidebar_create_folder").performClick()
            composeTestRule.mainClock.advanceTimeBy(500L)
            composeTestRule.onNodeWithTag("sidebar_create_semester_folder_option").assertIsDisplayed().performClick()
            composeTestRule.mainClock.advanceTimeBy(500L)
            assertEquals(1, createFolderCalls)

            composeTestRule.onNodeWithTag("sidebar_create_folder").performClick()
            composeTestRule.mainClock.advanceTimeBy(500L)
            composeTestRule.onNodeWithTag("sidebar_create_subject_option").assertIsDisplayed().performClick()
            composeTestRule.mainClock.advanceTimeBy(500L)
            assertEquals(1, createSubjectCalls)
        } finally {
            composeTestRule.mainClock.autoAdvance = true
        }
    }

    @Test
    fun subjectGhostCardMovesRightWhenDraggedRightInArabicRtl() {
        val subject = StudySubject(id = "sub_1", title = "Histology lab", colorIndex = 3)
        val folder = SemesterFolder(id = "f1", name = "first year - first sem", subjectIds = emptySet())
        val dragState = MaterialsDragDropState()
        dragState.rootOriginInRoot = Offset.Zero
        dragState.registerFolderDropZone("folder:f1", Rect(0f, 100f, 300f, 180f))
        dragState.startSubjectDrag(subject, sourceFolderId = null, initialPointerInRoot = Offset(120f, 300f))

        composeTestRule.mainClock.autoAdvance = false
        try {
            composeTestRule.setContent {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    StudyCompanionTheme(darkTheme = false) {
                        Box(modifier = Modifier.size(width = 600.dp, height = 800.dp)) {
                            DragDropFloatingSubjectGhostCard(
                                dragState = dragState,
                                foldersById = mapOf(folder.id to folder),
                                language = AppLanguage.AR
                            )
                        }
                    }
                }
            }
            composeTestRule.mainClock.advanceTimeByFrame()
            composeTestRule.mainClock.advanceTimeBy(16L)
            composeTestRule.mainClock.advanceTimeByFrame()

            val beforeLeft = composeTestRule.onNodeWithTag("drag_drop_subject_ghost_card")
                .getUnclippedBoundsInRoot().left

            composeTestRule.runOnIdle {
                dragState.updateDragBy(Offset(140f, -150f))
                androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            }
            composeTestRule.mainClock.advanceTimeByFrame()
            composeTestRule.waitForIdle()
            composeTestRule.mainClock.advanceTimeBy(16L)
            composeTestRule.mainClock.advanceTimeByFrame()
            composeTestRule.waitForIdle()

            val afterLeft = composeTestRule.onNodeWithTag("drag_drop_subject_ghost_card")
                .getUnclippedBoundsInRoot().left

            assertTrue(
                "In RTL, dragging subject right (+X) must move ghost card RIGHT (after=$afterLeft > before=$beforeLeft)",
                afterLeft > beforeLeft
            )
            composeTestRule.onNodeWithText("إفلات في: first year - first sem").assertIsDisplayed()
        } finally {
            composeTestRule.mainClock.autoAdvance = true
        }
    }
}
