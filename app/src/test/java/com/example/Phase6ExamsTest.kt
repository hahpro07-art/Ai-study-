package com.example

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.unit.LayoutDirection
import com.example.data.local.PdfFileEntity
import com.example.domain.exam.BatchedInteractiveExamEngine
import com.example.domain.exam.ExamDifficultyPreset
import com.example.domain.exam.ExamGenerationStatus
import com.example.domain.exam.ExamQuestionDifficulty
import com.example.domain.exam.ExamSourceValidationResult
import com.example.domain.exam.InteractiveExamQuestion
import com.example.domain.exam.InteractiveExamSession
import com.example.ui.components.BatchedInteractiveExamDialog
import com.example.ui.components.BatchedInteractiveExamScreen
import com.example.ui.components.ExamCreationRequest
import com.example.ui.screens.workspace.WorkspaceExamsPane
import com.example.ui.theme.StudyCompanionTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.io.path.createTempDirectory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase6ExamsTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun makeQuestion(
        index: Int,
        text: String = "Question $index about linear algebra?",
        topic: String = "Vectors",
        type: String = "MCQ",
        correctIdx: Int = 1,
        sourceFile: String = "Vectors.pdf",
        sourcePage: Int? = index
    ) = InteractiveExamQuestion(
        id = "q_$index",
        index = index,
        topicTitle = topic,
        questionText = text,
        options = if (type == "TRUE_FALSE") listOf("True", "False") else listOf("Opt A", "Opt B", "Opt C", "Opt D"),
        correctOptionIndices = setOf(if (type == "TRUE_FALSE") 0 else correctIdx),
        explanation = "Explanation for question $index.",
        sourceFileName = sourceFile,
        sourcePageNumber = sourcePage,
        difficulty = ExamQuestionDifficulty.MEDIUM,
        questionType = type
    )

    private fun makeFile(id: String, subjectId: String, name: String) = PdfFileEntity(
        id = id,
        subjectId = subjectId,
        displayName = name,
        localPath = "/tmp/$id.pdf",
        fileSizeBytes = 4096L,
        pageCount = 25,
        sortOrder = 0
    )

    @Test
    fun smallAndLargeExamGenerationUses20QuestionBatchesAndPreventsDuplicates() {
        val smallBp = BatchedInteractiveExamEngine.buildBlueprint(
            subjectId = "math",
            scopeFileId = "f1",
            title = "Small Quiz",
            requestedQuestions = 5,
            topicTitles = listOf("Matrices"),
            availableEvidenceChunkCount = 12,
            sourceScopeLabel = "Ch1.pdf",
            isExplicitAllFilesScope = false,
            allowedQuestionTypes = listOf("MCQ"),
            difficultyPreset = ExamDifficultyPreset.EASY
        )
        assertEquals(20, smallBp.batchSize)
        assertEquals(1, smallBp.totalBatches)
        assertEquals(5, smallBp.easyCount)
        assertEquals(0, smallBp.hardCount)

        val largeBp = BatchedInteractiveExamEngine.buildBlueprint(
            subjectId = "math",
            scopeFileId = null,
            title = "Final Prep",
            requestedQuestions = 50,
            topicTitles = listOf("Vectors", "Eigenvalues"),
            availableEvidenceChunkCount = 60,
            sourceScopeLabel = "All files (3)",
            isExplicitAllFilesScope = true,
            difficultyPreset = ExamDifficultyPreset.MIXED
        )
        assertEquals(3, largeBp.totalBatches)
        var session = InteractiveExamSession(blueprint = largeBp)
        assertEquals(1..20, BatchedInteractiveExamEngine.nextBatchRange(session))

        // Batch 1: 20 unique + 2 duplicates (normalized case/punctuation) -> only 20 kept
        val batch1 = (1..20).map { makeQuestion(it) } + listOf(
            makeQuestion(99, text = "  question 1 about linear algebra! "),
            makeQuestion(100, text = "QUESTION 5 ABOUT LINEAR ALGEBRA")
        )
        session = BatchedInteractiveExamEngine.appendBatch(session, batch1)
        assertEquals(20, session.questions.size)
        assertEquals(21..40, BatchedInteractiveExamEngine.nextBatchRange(session))

        // Simulated interruption & retry returning overlapping questions 18..20 plus new 21..30
        val retryBatch = (18..30).map { makeQuestion(it) }
        session = BatchedInteractiveExamEngine.appendBatch(session, retryBatch)
        assertEquals(30, session.questions.size)
        assertEquals(31..50, BatchedInteractiveExamEngine.nextBatchRange(session))

        // Final batch completing target count exactly
        val finalBatch = (31..55).map { makeQuestion(it) }
        session = BatchedInteractiveExamEngine.appendBatch(session, finalBatch)
        assertEquals(50, session.questions.size)
        assertNull(BatchedInteractiveExamEngine.nextBatchRange(session))
        assertEquals(ExamGenerationStatus.COMPLETED, session.blueprint.parsedGenerationStatus)
    }

    @Test
    fun atomicPersistenceAnswersDeleteAndSourceIsolationWorkStrictly() {
        val tempDir = createTempDirectory("phase6_exam_test").toFile()
        try {
            val mathBp = BatchedInteractiveExamEngine.buildBlueprint(
                subjectId = "math",
                scopeFileId = "math_f1",
                title = "Math Exam",
                requestedQuestions = 10,
                topicTitles = listOf("Calculus"),
                availableEvidenceChunkCount = 15,
                sourceScopeLabel = "Calc.pdf",
                examLanguage = com.example.core.ExamLanguage.AR,
                isExplicitAllFilesScope = false
            )
            val bioBp = BatchedInteractiveExamEngine.buildBlueprint(
                subjectId = "bio",
                scopeFileId = "bio_f1",
                title = "Bio Exam",
                requestedQuestions = 10,
                topicTitles = listOf("Cells"),
                availableEvidenceChunkCount = 15,
                sourceScopeLabel = "Cells.pdf",
                isExplicitAllFilesScope = false
            )
            var mathSession = InteractiveExamSession(
                blueprint = mathBp,
                questions = (1..5).map { makeQuestion(it) }
            )
            mathSession = BatchedInteractiveExamEngine.recordAnswer(mathSession, 1, setOf(1))
            mathSession = BatchedInteractiveExamEngine.recordAnswer(mathSession, 2, setOf(0))
            val bioSession = InteractiveExamSession(blueprint = bioBp)

            // Save atomically & reload
            val mathFile = BatchedInteractiveExamEngine.saveSessionToFile(tempDir, mathSession)
            val reloaded = BatchedInteractiveExamEngine.loadSessionFromFile(mathFile)
            assertNotNull(reloaded)
            assertEquals("math", reloaded!!.blueprint.subjectId)
            assertEquals(setOf(1), reloaded.selectedAnswersByIndex[1])
            assertEquals(setOf(0), reloaded.selectedAnswersByIndex[2])
            assertEquals(2, reloaded.answeredCount)

            // Strict subject isolation for history lists
            val all = listOf(reloaded, bioSession)
            val mathOnly = BatchedInteractiveExamEngine.filterSessionsForSubject(all, "math")
            assertEquals(1, mathOnly.size)
            assertEquals("math", mathOnly.first().blueprint.subjectId)

            // Cross-subject file validation rejects foreign file
            val mathFiles = listOf(makeFile("math_f1", "math", "Calc.pdf"))
            val cross = BatchedInteractiveExamEngine.validateSourceScope(
                subjectId = "math",
                scopeFileId = "bio_f1",
                isExplicitAllFiles = false,
                subjectFiles = mathFiles,
                allKnownFileSubjectMap = mapOf("bio_f1" to "bio")
            )
            assertTrue(cross is ExamSourceValidationResult.CrossSubjectMismatch)

            // Missing file handling + regenerate guard
            assertTrue(BatchedInteractiveExamEngine.canRegenerate(reloaded, mathFiles, hasIndexedChunksForScope = true))
            assertFalse(BatchedInteractiveExamEngine.canRegenerate(reloaded, emptyList(), hasIndexedChunksForScope = true))
            assertNull(BatchedInteractiveExamEngine.buildRegenerateBlueprint(reloaded, emptyList(), 10, listOf("Calculus")))

            // Regenerate preserves original subject, file scope, question count, and types
            val regen = BatchedInteractiveExamEngine.buildRegenerateBlueprint(
                previous = reloaded,
                subjectFiles = mathFiles,
                availableEvidenceChunkCount = 15,
                topicTitles = listOf("Calculus")
            )
            assertNotNull(regen)
            assertEquals("math", regen!!.subjectId)
            assertEquals("math_f1", regen.scopeFileId)
            assertEquals(10, regen.totalTargetQuestions)
            assertEquals(com.example.core.ExamLanguage.AR, reloaded.blueprint.examLanguage)
            assertEquals(com.example.core.ExamLanguage.AR, regen.examLanguage)
            assertFalse(regen.isExplicitAllFilesScope)

            // Safe delete
            assertTrue(BatchedInteractiveExamEngine.deleteSessionFromFile(tempDir, reloaded.blueprint.examId))
            assertFalse(mathFile.exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun sourceSanitizationNeverFabricatesUnverifiedCitations() {
        val supplied = listOf("Chapter1.pdf" to 3, "Chapter1.pdf" to 4)
        assertEquals("Chapter1.pdf" to 3, BatchedInteractiveExamEngine.sanitizeQuestionSource("Chapter1.pdf", 3, supplied))
        // File exists in supplied chunks, but page 99 was NOT supplied -> drop unverified page!
        assertEquals("Chapter1.pdf" to null, BatchedInteractiveExamEngine.sanitizeQuestionSource("Chapter1.pdf", 99, supplied))
        // Unknown file -> drop both!
        assertEquals("" to null, BatchedInteractiveExamEngine.sanitizeQuestionSource("RandomFile.pdf", 1, supplied))
    }

    @Test
    fun examRunnerDisplaysFiveQuestionsPerPageWithGroupNavigationAndReview() {
        val bp = BatchedInteractiveExamEngine.buildBlueprint(
            subjectId = "physics",
            scopeFileId = "p1",
            title = "Mechanics Exam",
            requestedQuestions = 7,
            topicTitles = listOf("Kinematics"),
            availableEvidenceChunkCount = 20,
            sourceScopeLabel = "Kinematics.pdf",
            isExplicitAllFilesScope = false
        )
        val questions = (1..7).map { i ->
            makeQuestion(i, type = if (i == 2) "TRUE_FALSE" else "MCQ")
        }
        var currentSession = InteractiveExamSession(blueprint = bp, questions = questions)
        currentSession = BatchedInteractiveExamEngine.recordAnswer(currentSession, 1, setOf(1))
        var navigatedIndex = -1

        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                StudyCompanionTheme(darkTheme = false) {
                    BatchedInteractiveExamScreen(
                        session = currentSession,
                        isArabic = false,
                        onSelectAnswer = { _, _ -> },
                        onToggleFlag = {},
                        onNavigateToIndex = { navigatedIndex = it },
                        onSubmitExam = {},
                        onJumpToSource = { _, _ -> },
                        onClose = {}
                    )
                }
            }
        }

        // First page shows questions 1..5 together (NOT question 6)
        composeTestRule.onNodeWithText("Page 1 of 2 (Questions 1–5)").assertIsDisplayed()
        composeTestRule.onNodeWithTag("exam_question_card_1").assertExists()
        composeTestRule.onNodeWithTag("exam_question_card_5").assertExists()
        assertEquals(0, composeTestRule.onAllNodesWithTag("exam_question_card_6").fetchSemanticsNodes().size)

        // Navigate to next group -> index 5 (Page 2: Q6..Q7)
        composeTestRule.onNodeWithTag("batched_exam_screen")
            .performScrollToNode(hasTestTag("exam_next_page_button"))
        composeTestRule.onNodeWithTag("exam_next_page_button").performClick()
        assertEquals(5, navigatedIndex)
    }

    @Test
    fun examsPaneAndCreationDialogRespectSourceScopeDeleteConfirmAndRegenerateVisibility() {
        val file1 = makeFile("f1", "chem", "Acids.pdf")
        val file2 = makeFile("f2", "chem", "Bases.pdf")
        val availableSession = InteractiveExamSession(
            blueprint = BatchedInteractiveExamEngine.buildBlueprint(
                subjectId = "chem",
                scopeFileId = "f1",
                title = "Acids Quiz",
                requestedQuestions = 10,
                topicTitles = listOf("pH"),
                availableEvidenceChunkCount = 20,
                sourceScopeLabel = "Acids.pdf",
                isExplicitAllFilesScope = false
            )
        )
        val missingSourceSession = InteractiveExamSession(
            blueprint = BatchedInteractiveExamEngine.buildBlueprint(
                subjectId = "chem",
                scopeFileId = "deleted_file",
                title = "Old Missing File Exam",
                requestedQuestions = 10,
                topicTitles = listOf("Salts"),
                availableEvidenceChunkCount = 20,
                sourceScopeLabel = "Deleted.pdf",
                isExplicitAllFilesScope = false
            )
        )
        var deletedId: String? = null
        var regenId: String? = null

        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                StudyCompanionTheme(darkTheme = false) {
                    WorkspaceExamsPane(
                        isArabic = false,
                        subjectTitle = "Chemistry",
                        selectedPdf = file1,
                        savedSessions = listOf(availableSession, missingSourceSession),
                        quizResults = emptyList(),
                        onStartExamClick = {},
                        onResumeSavedExam = {},
                        onChangeFileClick = {},
                        onDeleteSavedExam = { deletedId = it },
                        onRegenerateSavedExam = { regenId = it },
                        canRegenerateExam = { s ->
                            BatchedInteractiveExamEngine.canRegenerate(s, listOf(file1, file2), hasIndexedChunksForScope = true)
                        }
                    )
                }
            }
        }

        // Regenerate IS visible for valid source and HIDDEN for missing source
        composeTestRule.onNodeWithTag("workspace_exams_pane")
            .performScrollToNode(hasTestTag("workspace_exam_card_${availableSession.blueprint.examId}"))
        composeTestRule.onNodeWithTag("workspace_exams_regen_${availableSession.blueprint.examId}")
            .assertExists()
            .performClick()
        assertEquals(availableSession.blueprint.examId, regenId)
        assertEquals(
            0,
            composeTestRule.onAllNodesWithTag("workspace_exams_regen_${missingSourceSession.blueprint.examId}")
                .fetchSemanticsNodes().size
        )

        // Delete requires confirmation dialog
        composeTestRule.onNodeWithTag("workspace_exams_delete_${availableSession.blueprint.examId}")
            .performScrollTo()
            .performClick()
        composeTestRule.onNodeWithTag("workspace_exams_delete_confirm").assertIsDisplayed().performClick()
        assertEquals(availableSession.blueprint.examId, deletedId)
    }

    @Test
    fun creationDialogDefaultsToSelectedFileAndAllowsExplicitAllFilesSelection() {
        val file1 = makeFile("f1", "chem", "Acids.pdf")
        val file2 = makeFile("f2", "chem", "Bases.pdf")
        var submittedReq: ExamCreationRequest? = null

        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                StudyCompanionTheme(darkTheme = false) {
                    BatchedInteractiveExamDialog(
                        isArabic = false,
                        subjectTitle = "Chemistry",
                        activeSession = null,
                        savedSessions = emptyList(),
                        isGeneratingBatch = false,
                        batchError = null,
                        onStartExam = { _, _ -> },
                        onGenerateNextBatch = {},
                        onSelectAnswer = { _, _ -> },
                        onToggleFlag = {},
                        onNavigateToIndex = {},
                        onSubmitExam = {},
                        onRetestWeakTopics = {},
                        onResumeSavedExam = {},
                        onJumpToSource = { _, _ -> },
                        onClose = {},
                        subjectFiles = listOf(file1, file2),
                        defaultSelectedFileId = "f2",
                        onConfigureAndStartExam = { submittedReq = it }
                    )
                }
            }
        }

        composeTestRule.onNodeWithTag("exam_pre_generation_summary").assertExists()
        composeTestRule.onNodeWithTag("exam_language_button").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("exam_language_search").performTextInput("العربية")
        composeTestRule.onNodeWithTag("exam_language_en").assertDoesNotExist()
        composeTestRule.onNodeWithTag("exam_language_ar").performClick()
        // Explicitly select All Files & 40 questions
        composeTestRule.onNodeWithTag("exam_source_all_files").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("batched_exam_count_40").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("batched_exam_start_button").performScrollTo().performClick()

        val req = requireNotNull(submittedReq)
        assertTrue(req.isExplicitAllFiles)
        assertNull(req.scopeFileId)
        assertEquals(40, req.requestedCount)
        assertEquals(com.example.core.ExamLanguage.AR, req.examLanguage)
    }

    @Test @Config(qualifiers = "w1280dp-h800dp-land")
    fun generationProgressShowsActualCountInEnglish() = checkGenerationProgress(false)

    @Test @Config(qualifiers = "w1280dp-h800dp-land")
    fun generationProgressShowsActualCountInArabic() = checkGenerationProgress(true)

    private fun checkGenerationProgress(ar: Boolean) {
        val blueprint = BatchedInteractiveExamEngine.buildBlueprint(
            subjectId = "physics", scopeFileId = "f1", title = "Test",
            requestedQuestions = 50, topicTitles = listOf("Vectors"),
            availableEvidenceChunkCount = 5
        ).copy(generationStatus = ExamGenerationStatus.GENERATING.storageKey)
        val session = InteractiveExamSession(blueprint = blueprint, questions = (1..40).map { makeQuestion(it) })
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides if (ar) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                StudyCompanionTheme(darkTheme = false) {
                    BatchedInteractiveExamDialog(
                        isArabic = ar, subjectTitle = "Physics", activeSession = session,
                        savedSessions = listOf(session), isGeneratingBatch = true, batchError = null,
                        onStartExam = { _, _ -> }, onGenerateNextBatch = {},
                        onSelectAnswer = { _, _ -> }, onToggleFlag = {}, onNavigateToIndex = {},
                        onSubmitExam = {}, onRetestWeakTopics = {}, onResumeSavedExam = {},
                        onJumpToSource = { _, _ -> }, onClose = {},
                        uiLanguage = if (ar) com.example.core.AppLanguage.AR else com.example.core.AppLanguage.EN
                    )
                }
            }
        }
        composeTestRule.onNodeWithTag("exam_generation_progress").assertIsDisplayed()
        composeTestRule.onNodeWithTag("exam_coverage_advisory").assertIsDisplayed()
        composeTestRule.onNodeWithText("40 / 50").assertIsDisplayed()
        composeTestRule.onNodeWithTag("exam_question_card_1").assertDoesNotExist()
    }

    @Test @Config(qualifiers = "w1280dp-h800dp-land")
    fun arabicActionsFilterAndDispatchOnce() = checkActions(LayoutDirection.Rtl, "إعدادات", "إعد")

    @Test @Config(qualifiers = "w1280dp-h800dp-land")
    fun englishActionsFilterAndDispatchOnce() = checkActions(LayoutDirection.Ltr, "Settings", "SET")

    private fun checkActions(direction: LayoutDirection, title: String, term: String) {
        var calls = 0
        var closed = false
        composeTestRule.setContent {
            StudyCompanionTheme {
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    com.example.ui.components.LibraryCommands("Knowra",
                        listOf<Pair<String, () -> Unit>>(title to { calls += 1 }, "PDF" to { error("wrong action") }),
                        direction == LayoutDirection.Rtl) { closed = true }
                }
            }
        }
        composeTestRule.onNodeWithTag("library_command_search").performTextInput(term)
        composeTestRule.onNodeWithText("PDF").assertDoesNotExist()
        composeTestRule.onNodeWithText(title).assertIsDisplayed().performClick()
        composeTestRule.runOnIdle {
            assertTrue(closed)
            assertEquals(1, calls)
        }
    }
}
