package com.example

import com.example.core.AppLanguage
import com.example.data.backup.BackupProgress
import com.example.data.backup.BackupState
import com.example.data.backup.CloudBackupProviderType
import com.example.data.backup.CloudBackupUiState
import com.example.domain.assistant.AssistantSmartActionKind
import com.example.domain.assistant.CentralAssistantOrchestrator
import com.example.domain.assistant.CentralAssistantRequest
import com.example.domain.assistant.CentralAssistantSourceCitation
import com.example.domain.assistant.EvidenceSufficiencyAssessment
import com.example.domain.core.AnswerSourceProvenance
import com.example.domain.core.AssistantIntentKind
import com.example.domain.core.KnowledgeQueryScope
import com.example.domain.exam.BatchedInteractiveExamEngine
import com.example.domain.exam.InteractiveExamQuestion
import com.example.domain.exam.InteractiveExamSession
import com.example.ui.components.resolveBackupExecutiveStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FullIntegrationAndWiringTest {

    @Test
    fun centralAssistantParsesComparisonTableFromMarkdown() {
        val md = """
            Here is the comparison:
            | المعيار | الانقسام المتساوي | الانقسام المنصف |
            | --- | --- | --- |
            | عدد الخلايا الناتجة | 2 | 4 |
            | عدد الكروموسومات | متطابق | النصف |

            الخلاصة: يختلف الانقسامان في عدد الخلايا والغرض الحيوي.
        """.trimIndent()

        val table = CentralAssistantOrchestrator.parseComparisonTableFromMarkdown(md, "المقارنة")
        assertNotNull(table)
        assertEquals(3, table!!.headers.size)
        assertEquals(2, table.rows.size)
        assertEquals("4", table.rows[0][2])
        assertTrue(table.summary.contains("الخلاصة"))
        assertNull(CentralAssistantOrchestrator.parseComparisonTableFromMarkdown("No table here.", "Empty"))
    }

    @Test
    fun centralAssistantExtractsEquationsAndQaWithCitations() {
        val cite = CentralAssistantSourceCitation(
            subjectId = "s1",
            subjectTitle = "Physics",
            fileId = "f1",
            fileName = "mechanics.pdf",
            pageNumber = 14,
            sectionTitle = "Kinematics",
            versionFingerprint = "v1",
            snippet = "F = m * a"
        )
        val eqMd = "Newton's second law:\n$$\nF = m \\cdot a\n$$\nAnd work:\n$$\nW = F \\cdot d\n$$"
        val equations = CentralAssistantOrchestrator.parseEquationsFromMarkdown(eqMd, listOf(cite))
        assertEquals(2, equations.size)
        assertEquals(14, equations[0].sourcePage)
        assertEquals("mechanics.pdf", equations[0].sourceFileName)

        val qaMd = """
            س: ما هو قانون نيوتن الثاني؟
            ج: القوة تساوي الكتلة مضروبة في التسارع.
            س: ما وحدة القوة؟
            ج: النيوتن (N).
        """.trimIndent()
        val qaList = CentralAssistantOrchestrator.parseQaFromMarkdown(qaMd, listOf(cite))
        assertEquals(2, qaList.size)
        assertTrue(qaList[0].question.contains("نيوتن"))
        assertTrue(qaList[1].answer.contains("N"))
    }

    @Test
    fun centralAssistantBuildStructuredResponseDisclosesConflictAndExamCount() {
        val cite = CentralAssistantSourceCitation(
            subjectId = "s1",
            subjectTitle = "Biology",
            fileId = "f1",
            fileName = "bio.pdf",
            pageNumber = 7,
            sectionTitle = "Cells",
            versionFingerprint = "v1",
            snippet = "Always increases membrane permeability."
        )
        val req = CentralAssistantRequest(
            query = "قارن بين النقل النشط والسلبي",
            scope = KnowledgeQueryScope.SubjectOnly("s1"),
            subjectTitle = "Biology",
            language = AppLanguage.AR
        )
        val suf = EvidenceSufficiencyAssessment(
            isSufficient = true,
            strongHitCount = 2,
            averageScore = 1.6,
            hasMixedSubjects = false
        )
        val resp = CentralAssistantOrchestrator.buildStructuredResponse(
            id = "r1",
            request = req,
            intent = AssistantIntentKind.COMPARE,
            sufficiency = suf,
            citations = listOf(cite),
            generatedMarkdown = "هذا يتعارض مع الملف.\n| A | B |\n|---|---|\n| 1 | 2 |"
        )
        assertEquals(AnswerSourceProvenance.CONFLICT_DETECTED, resp.provenance)
        assertTrue(resp.conflictNote.isNotBlank())
        assertNotNull(resp.comparisonTable)
        assertTrue(resp.smartActions.contains(AssistantSmartActionKind.START_INTERACTIVE_EXAM))

        val examReq = req.copy(query = "أريد امتحان من 100 سؤال")
        val examResp = CentralAssistantOrchestrator.buildStructuredResponse(
            id = "r2",
            request = examReq,
            intent = AssistantIntentKind.EXAM,
            sufficiency = suf.copy(isSufficient = false, strongHitCount = 0, averageScore = 0.0),
            citations = emptyList(),
            generatedMarkdown = "سنبني لك الامتحان على دفعات."
        )
        assertEquals(AnswerSourceProvenance.GENERAL_MODEL_KNOWLEDGE, examResp.provenance)
        assertEquals(100, examResp.requestedExamQuestionCount)
    }

    @Test
    fun batchedExam100QuestionsSavesResumesDeduplicatesAndTracksWeakTopics() {
        val bp = BatchedInteractiveExamEngine.buildBlueprint(
            subjectId = "chem",
            scopeFileId = null,
            title = "Chemistry 100Q",
            requestedQuestions = 100,
            topicTitles = listOf("Acids", "Bases"),
            availableEvidenceChunkCount = 12,
            batchSize = 10
        )
        assertFalse(bp.coverageSufficient)
        assertTrue(bp.coverageWarningAr.isNotBlank())
        assertEquals(10, bp.totalBatches)

        var session = InteractiveExamSession(blueprint = bp)
        val batch1 = (1..10).map { i ->
            InteractiveExamQuestion(
                id = "q$i",
                index = i,
                topicTitle = if (i % 2 == 0) "Acids" else "Bases",
                questionText = "Question number $i about chemistry?",
                options = listOf("A", "B", "C", "D"),
                correctOptionIndices = setOf(0),
                explanation = "Option A is grounded.",
                sourceFileName = "chem.pdf",
                sourcePageNumber = i
            )
        }
        // Append batch1 + a duplicate to verify deduplication
        session = BatchedInteractiveExamEngine.appendBatch(
            session,
            batch1 + batch1.first().copy(id = "dup")
        )
        assertEquals(10, session.questions.size)
        assertEquals(11..20, BatchedInteractiveExamEngine.nextBatchRange(session))

        // Answer q1 correctly, q2 wrongly, flag q3
        session = BatchedInteractiveExamEngine.recordAnswer(session, 1, setOf(0))
        session = BatchedInteractiveExamEngine.recordAnswer(session, 2, setOf(1))
        session = BatchedInteractiveExamEngine.toggleFlag(session, 3)

        // Crash-safe save & reload round-trip
        val tempDir: File = Files.createTempDirectory("scholar_exam_test").toFile()
        try {
            val savedFile = BatchedInteractiveExamEngine.saveSessionToFile(tempDir, session)
            val restored = BatchedInteractiveExamEngine.loadSessionFromFile(savedFile)
            assertNotNull(restored)
            assertEquals(10, restored!!.questions.size)
            assertEquals(setOf(0), restored.selectedAnswersByIndex[1])
            assertTrue(3 in restored.flaggedIndices)

            val graded = BatchedInteractiveExamEngine.submitAndGrade(restored)
            assertTrue(graded.isSubmitted)
            assertEquals(1, graded.scoreCorrect)
            assertTrue((graded.weakTopicWrongCounts["Acids"] ?: 0) >= 1)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun backupExecutiveSummaryNeverMisreportsUpToDate() {
        val now = 1_700_000_000_000L

        // 1. Old timestamp alone with IDLE status -> Verification Needed (NOT Up to Date)
        val staleUnverified = resolveBackupExecutiveStatus(
            CloudBackupUiState(
                isSignedIn = true,
                googleDriveConnected = true,
                lastBackupAtMillis = now,
                lastBackupStatus = "IDLE"
            )
        )
        assertFalse(staleUnverified.isPositive)
        assertEquals("Verification Needed", staleUnverified.labelEn)

        // 2. Pending local changes after SUCCESS -> Pending Changes (NOT Up to Date)
        val pendingDirty = resolveBackupExecutiveStatus(
            CloudBackupUiState(
                isSignedIn = true,
                googleDriveConnected = true,
                lastBackupAtMillis = now,
                lastBackupStatus = "SUCCESS",
                hasPendingLocalChanges = true
            )
        )
        assertFalse(pendingDirty.isPositive)
        assertEquals("Pending Changes", pendingDirty.labelEn)

        // 3. Reauth expired -> Reconnect Required
        val needsReauth = resolveBackupExecutiveStatus(
            CloudBackupUiState(
                isSignedIn = true,
                googleDriveConnected = true,
                googleDriveNeedsReauth = true,
                lastBackupAtMillis = now,
                lastBackupStatus = "SUCCESS"
            )
        )
        assertFalse(needsReauth.isPositive)
        assertEquals("Reconnect Required", needsReauth.labelEn)

        // 4. Error present -> Failed
        val failed = resolveBackupExecutiveStatus(
            CloudBackupUiState(
                isSignedIn = true,
                googleDriveConnected = true,
                lastBackupAtMillis = now,
                lastBackupStatus = "ERROR",
                lastBackupError = "Network timeout"
            )
        )
        assertFalse(failed.isPositive)
        assertEquals("Last Backup Failed", failed.labelEn)

        // 5. Active sync -> Syncing
        val syncing = resolveBackupExecutiveStatus(
            CloudBackupUiState(
                isSignedIn = true,
                googleDriveConnected = true,
                progress = BackupProgress(state = BackupState.UPLOADING, fraction = 0.4f)
            )
        )
        assertFalse(syncing.isPositive)
        assertEquals("Syncing...", syncing.labelEn)

        // 6. Disconnected provider -> Disconnected
        val disconnected = resolveBackupExecutiveStatus(
            CloudBackupUiState(
                isSignedIn = true,
                primaryProvider = CloudBackupProviderType.GOOGLE_DRIVE,
                googleDriveConnected = false,
                lastBackupAtMillis = now,
                lastBackupStatus = "SUCCESS"
            )
        )
        assertFalse(disconnected.isPositive)
        assertEquals("Provider Disconnected", disconnected.labelEn)

        // 7. Signed out -> Not Signed In
        val signedOut = resolveBackupExecutiveStatus(CloudBackupUiState(isSignedIn = false))
        assertFalse(signedOut.isPositive)
        assertEquals("Not Signed In", signedOut.labelEn)

        // 8. Fully verified, clean, signed in, connected -> Up to Date!
        val healthy = resolveBackupExecutiveStatus(
            CloudBackupUiState(
                isSignedIn = true,
                googleDriveConnected = true,
                lastBackupAtMillis = now,
                lastBackupStatus = "SUCCESS",
                hasPendingLocalChanges = false
            )
        )
        assertTrue(healthy.isPositive)
        assertEquals("Up to Date", healthy.labelEn)
    }

    @Test
    fun allCoreModulesAreWiredIntoLiveProductionCallSites() {
        val root = File("src/main/java/com/example")
        val vmText = File(root, "ui/viewmodel/StudyAppViewModel.kt").readText()
        val tutorText = File(root, "ui/components/AiTutorPane.kt").readText()
        val pdfText = File(root, "ui/components/PdfViewerPane.kt").readText()
        val workspaceText = File(root, "ui/screens/SubjectWorkspaceScreen.kt").readText()
        val homeText = File(root, "ui/screens/HomeDashboardScreen.kt").readText()
        val toolsText = File(root, "ui/screens/StudyToolsScreen.kt").readText()
        val mainText = File(root, "MainActivity.kt").readText()

        assertTrue(vmText.contains("session.sendTutorQuestion("))
        assertTrue(File(root, "ui/viewmodel/TutorConversations.kt").readText().contains("CentralAssistantOrchestrator.buildStructuredResponse"))
        assertTrue(vmText.contains("session.startBatchedInteractiveExam("))
        assertTrue(File(root, "ui/viewmodel/InteractiveExams.kt").readText().contains("BatchedInteractiveExamEngine.buildBlueprint"))
        assertTrue(vmText.contains("fun compareSelectedPdfSnippet("))
        assertTrue(vmText.contains("fun runGlobalUnifiedSearch("))
        assertTrue(tutorText.contains("CentralAssistantDynamicOutputCard("))
        assertTrue(pdfText.contains("onCompareSelected = {"))
        assertTrue(workspaceText.contains("BatchedInteractiveExamDialog("))
        assertTrue(workspaceText.contains("onCompareSelectedSnippet = {"))
        assertTrue(homeText.contains("global_search_results_card"))
        assertTrue(toolsText.contains("tools_launch_batched_exam_button"))
        assertTrue(mainText.contains("ActiveSubjectWorkspaceHost("))
        assertTrue(File(root, "ui/app/StudyWorkspaceHosts.kt").readText().contains("viewModel.compareSelectedPdfSnippet("))
        assertTrue(mainText.contains("viewModel.runGlobalUnifiedSearch("))
        assertTrue(mainText.contains("viewModel.openBatchedExamSheet()"))
    }

    @Test
    fun restoredTutorHistoryHydratesStructuredCardsWithoutRoomSchemaChange() {
        val tableMsg = com.example.data.remote.TutorChatMessage(
            id = "m1",
            subjectId = "bio",
            senderRole = "TUTOR",
            content = "| المعيار | الخلية النباتية | الحيوانية |\n| --- | --- | --- |\n| الجدار الخلوي | موجود | غير موجود |\n\nالخلاصة: تتميز الخلية النباتية بالجدار الخلوي.",
            citations = listOf("bio.pdf|12")
        )
        val hydratedTable = com.example.ui.components.hydrateStructuredCardFromHistory(
            message = tableMsg,
            language = AppLanguage.AR,
            pdfFiles = emptyList()
        )
        assertNotNull(hydratedTable)
        assertNotNull(hydratedTable!!.comparisonTable)
        assertEquals(1, hydratedTable.citations.size)
        assertEquals(12, hydratedTable.citations.first().pageNumber)

        val eqMsg = com.example.data.remote.TutorChatMessage(
            id = "m2",
            subjectId = "phys",
            senderRole = "TUTOR",
            content = "القانون الأساسي للطاقة الحركية هو:\n$$\nKE = \\frac{1}{2} m v^2\n$$",
            citations = listOf("physics.pdf|4")
        )
        val hydratedEq = com.example.ui.components.hydrateStructuredCardFromHistory(
            message = eqMsg,
            language = AppLanguage.AR,
            pdfFiles = emptyList()
        )
        assertNotNull(hydratedEq)
        assertEquals(1, hydratedEq!!.equations.size)

        val plainMsg = com.example.data.remote.TutorChatMessage(
            id = "m3",
            subjectId = "phys",
            senderRole = "TUTOR",
            content = "مرحباً! كيف أستطيع مساعدتك في هذه الصفحة؟"
        )
        assertNull(
            com.example.ui.components.hydrateStructuredCardFromHistory(
                message = plainMsg,
                language = AppLanguage.AR,
                pdfFiles = emptyList()
            )
        )
    }

    @Test
    fun homeworkClipboardFormatterProducesCleanBilingualOutput() {
        val sample = com.example.data.ai.HomeworkSolutionData(
            detectedSubject = "Math",
            recognizedProblem = "Solve 2x + 4 = 10",
            conceptSummary = "Linear equation",
            keyFormula = "ax + b = c",
            steps = listOf(
                com.example.data.ai.HomeworkStep(1, "Subtract 4", "2x = 6", "Isolate x term"),
                com.example.data.ai.HomeworkStep(2, "Divide by 2", "x = 3", "Solve for x")
            ),
            finalAnswer = "x = 3"
        )
        val arText = com.example.ui.screens.formatHomeworkSolutionForClipboard(sample, isArabic = true)
        val enText = com.example.ui.screens.formatHomeworkSolutionForClipboard(sample, isArabic = false)
        assertTrue(arText.contains("خطوات الحل:") && arText.contains("x = 3"))
        assertTrue(enText.contains("Steps:") && enText.contains("Final Answer: x = 3"))
    }

    @Test
    fun paperFirstTransformationAndDesignMdAreCoherentlyWired() {
        val designMd = File("../DESIGN.md")
        assertTrue("DESIGN.md must exist at repo root", designMd.exists())
        val designText = designMd.readText()
        assertTrue(designText.contains("#F7F9FC") && designText.contains("#1A6FC4"))
        assertTrue(designText.contains("#0B1730") && designText.contains("#65D5F5"))
        assertTrue(designText.contains("8-point grid") && designText.contains("Surface hierarchy"))

        val root = File("src/main/java/com/example")
        val colorText = File(root, "ui/theme/Color.kt").readText()
        val materialsText = File(root, "ui/components/MaterialsLibraryScreen.kt").readText()
        val homeText = File(root, "ui/screens/HomeDashboardScreen.kt").readText()
        val solverText = File(root, "ui/screens/HomeworkSolverScreen.kt").readText()
        val toolsText = File(root, "ui/screens/StudyToolsScreen.kt").readText()
        val vmText = File(root, "ui/viewmodel/StudyAppViewModel.kt").readText()
        val mainText = File(root, "MainActivity.kt").readText()

        assertTrue(
            colorText.contains("0xFF0B1730") &&
                colorText.contains("0xFF2788E8") &&
                colorText.contains("0xFF65D5F5")
        )
        assertTrue(materialsText.contains("library_sort_bar"))
        assertTrue(materialsText.contains("allocationByteCount / 1024"))
        assertFalse(materialsText.contains("DocumentHealthStatusBadge("))
        assertFalse(materialsText.contains("LibraryDocHealthFilter.entries"))
        assertFalse(materialsText.contains("LibraryDocTypeFilter.entries"))
        assertTrue(materialsText.contains("LibraryDocSortOrder.entries"))
        assertTrue(homeText.contains("global_search_clear_button"))
        assertTrue(solverText.contains("solver_copy_solution_button"))
        assertTrue(toolsText.contains("savedBatchedExamsCount"))
        assertTrue(vmText.contains("session.runGlobalUnifiedSearch("))
        assertTrue(File(root, "ui/viewmodel/SubjectLibrary.kt").readText().contains("kotlinx.coroutines.delay(250L)"))
        assertTrue(vmText.contains("fun observeAllDocumentPipelineSnapshots("))
        assertTrue(mainText.contains("observeAllDocumentPipelineSnapshots()"))
        assertTrue(mainText.contains("savedBatchedExamsCount = workspace.savedBatchedExams.size"))
    }
}
