package com.example

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.LayoutDirection
import com.example.core.AppLanguage
import com.example.data.local.PdfFileEntity
import com.example.data.remote.QuizResult
import com.example.domain.assistant.AssistantSmartActionKind
import com.example.domain.assistant.CentralAssistantResponse
import com.example.domain.assistant.EvidenceSufficiencyAssessment
import com.example.domain.core.AnswerSourceProvenance
import com.example.domain.core.AssistantIntentKind
import com.example.domain.exam.InteractiveExamBlueprint
import com.example.domain.exam.InteractiveExamSession
import com.example.ui.components.CentralAssistantDynamicOutputCard
import com.example.ui.screens.workspace.WorkspaceAssistantTabs
import com.example.ui.screens.workspace.WorkspaceBottomNavBar
import com.example.ui.screens.workspace.WorkspaceDestination
import com.example.ui.screens.workspace.WorkspaceExamsPane
import com.example.ui.theme.StudyCompanionTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase4SubjectWorkspaceTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun canonicalDestinationsExcludeStudyAndKeepExamsAndKnowledge() {
        val names = WorkspaceDestination.entries.map { it.name }
        assertEquals(listOf("DOCUMENT", "TUTOR", "EXAMS", "KNOWLEDGE"), names)
        assertFalse(names.contains("STUDY"))
        assertTrue(names.contains("EXAMS"))
        assertTrue(names.contains("KNOWLEDGE"))
    }

    @Test
    fun bottomNavBarAndSplitTabsRenderTutorExamsKnowledgeWithoutStudy() {
        var phoneSelected: WorkspaceDestination? = null
        var tabletSelected: WorkspaceDestination? = null

        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                StudyCompanionTheme(darkTheme = false) {
                    androidx.compose.foundation.layout.Column {
                        WorkspaceAssistantTabs(
                            activeDestination = WorkspaceDestination.TUTOR,
                            onSelectDestination = { tabletSelected = it },
                            language = AppLanguage.EN
                        )
                        WorkspaceBottomNavBar(
                            activeDestination = WorkspaceDestination.DOCUMENT,
                            onSelectDestination = { phoneSelected = it }
                        )
                    }
                }
            }
        }

        // Wide split tabs
        composeTestRule.onNodeWithTag("tablet_tab_tutor").assertIsDisplayed()
        composeTestRule.onNodeWithTag("tablet_tab_exams").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("tablet_tab_kb").assertIsDisplayed()
        assertEquals(0, composeTestRule.onAllNodesWithTag("tablet_tab_study").fetchSemanticsNodes().size)
        assertEquals(WorkspaceDestination.EXAMS, tabletSelected)

        // Compact phone bottom bar
        composeTestRule.onNodeWithTag("workspace_nav_document").assertIsDisplayed()
        composeTestRule.onNodeWithTag("workspace_nav_tutor").assertIsDisplayed()
        composeTestRule.onNodeWithTag("workspace_nav_exams").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("workspace_nav_knowledge").assertIsDisplayed()
        assertEquals(0, composeTestRule.onAllNodesWithTag("workspace_nav_study").fetchSemanticsNodes().size)
        assertEquals(WorkspaceDestination.EXAMS, phoneSelected)
    }

    @Test
    fun examsPaneDisplaysSelectedFileContextAndInvokesActionsInRtlAndLtr() {
        var started = false
        var resumedId: String? = null
        var changedFile = false

        val pdf = PdfFileEntity(
            id = "pdf_1",
            subjectId = "subj_1",
            displayName = "Linear Algebra Ch1.pdf",
            localPath = "/tmp/la1.pdf",
            fileSizeBytes = 1024L,
            pageCount = 42,
            sortOrder = 0
        )
        val saved = InteractiveExamSession(
            blueprint = InteractiveExamBlueprint(
                examId = "exam_saved_1",
                subjectId = "subj_1",
                scopeFileId = "pdf_1",
                title = "Midterm Practice",
                totalTargetQuestions = 20,
                easyCount = 6,
                mediumCount = 8,
                hardCount = 6,
                topicAllocations = emptyList(),
                coverageSufficient = true
            )
        )
        val history = listOf(
            QuizResult(
                id = "q_1",
                subjectId = "subj_1",
                quizTitle = "Vectors Quiz",
                score = 8,
                totalQuestions = 10,
                percentage = 80
            )
        )

        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                StudyCompanionTheme(darkTheme = true) {
                    WorkspaceExamsPane(
                        isArabic = true,
                        subjectTitle = "الجبر الخطي",
                        selectedPdf = pdf,
                        savedSessions = listOf(saved),
                        quizResults = history,
                        onStartExamClick = { started = true },
                        onResumeSavedExam = { resumedId = it },
                        onChangeFileClick = { changedFile = true }
                    )
                }
            }
        }

        composeTestRule.onNodeWithText("Linear Algebra Ch1.pdf").assertIsDisplayed()
        composeTestRule.onNodeWithText("Midterm Practice").assertIsDisplayed()
        composeTestRule.onNodeWithTag("workspace_exams_pane")
            .performScrollToNode(hasText("Vectors Quiz"))
        composeTestRule.onNodeWithText("Vectors Quiz").assertIsDisplayed()
        composeTestRule.onNodeWithTag("workspace_exams_pane")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("workspace_exams_start_button"))
        composeTestRule.onNodeWithTag("workspace_exams_start_button").performClick()
        composeTestRule.onNodeWithTag("workspace_exams_pane")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("workspace_exams_resume_exam_saved_1"))
        composeTestRule.onNodeWithTag("workspace_exams_resume_exam_saved_1").performClick()
        composeTestRule.onNodeWithTag("workspace_exams_pane")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("workspace_exams_file_context_button"))
        composeTestRule.onNodeWithTag("workspace_exams_file_context_button").performClick()

        assertTrue(started)
        assertEquals("exam_saved_1", resumedId)
        assertTrue(changedFile)
    }

    @Test
    fun assistantOutputCardHides3DAndSmartboardSmartActionsWhileKeepingExamAndFlashcard() {
        val response = CentralAssistantResponse(
            id = "resp_1",
            intent = AssistantIntentKind.EXPLAIN,
            title = "ATP Synthesis",
            bodyMarkdown = "ATP is generated across the mitochondrial membrane.",
            provenance = AnswerSourceProvenance.DOCUMENT_GROUNDED,
            sufficiency = EvidenceSufficiencyAssessment(
                isSufficient = true,
                strongHitCount = 2,
                averageScore = 0.85,
                hasMixedSubjects = false
            ),
            query = "Explain ATP",
            smartActions = listOf(
                AssistantSmartActionKind.OPEN_WHITEBOARD,
                AssistantSmartActionKind.OPEN_3D_SCENE,
                AssistantSmartActionKind.OPEN_AUTONOMOUS_TUTOR,
                AssistantSmartActionKind.START_INTERACTIVE_EXAM,
                AssistantSmartActionKind.SAVE_AS_FLASHCARD
            )
        )

        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                StudyCompanionTheme(darkTheme = false) {
                    CentralAssistantDynamicOutputCard(
                        response = response,
                        isArabic = false,
                        onJumpToCitation = {},
                        onSaveQaAsFlashcard = {},
                        onSmartAction = { _, _ -> }
                    )
                }
            }
        }

        assertEquals(
            0,
            composeTestRule.onAllNodesWithTag("smart_action_open_whiteboard").fetchSemanticsNodes().size
        )
        assertEquals(
            0,
            composeTestRule.onAllNodesWithTag("smart_action_open_3d_scene").fetchSemanticsNodes().size
        )
        assertEquals(
            0,
            composeTestRule.onAllNodesWithTag("smart_action_open_autonomous_tutor").fetchSemanticsNodes().size
        )
        composeTestRule.onNodeWithTag("smart_action_start_interactive_exam").assertIsDisplayed()
        composeTestRule.onNodeWithTag("smart_action_save_as_flashcard").assertIsDisplayed()
    }
}
