package com.example

import com.example.core.AppLanguage
import com.example.domain.assistant.AssistantSmartActionKind
import com.example.domain.assistant.CentralAssistantOrchestrator
import com.example.domain.assistant.CentralAssistantRequest
import com.example.domain.core.AnswerSourceProvenance
import com.example.domain.core.AssistantIntentKind
import com.example.domain.core.KnowledgeQueryScope
import com.example.domain.exam.BatchedInteractiveExamEngine
import com.example.domain.exam.ExamQuestionDifficulty
import com.example.domain.exam.ExamQuestionSelectionType
import com.example.domain.exam.InteractiveExamQuestion
import com.example.domain.rag.QueryIntent
import com.example.domain.rag.QueryUnderstandingEngine
import com.example.domain.rag.UnifiedKnowledgeSearchItem
import com.example.domain.rag.UnifiedKnowledgeSearchResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase4To9IntegrationAcceptanceTest {

    @Test
    fun centralAssistant_classifiesBilingualIntentsAndExtractsExamCount() {
        assertEquals(AssistantIntentKind.COMPARE, CentralAssistantOrchestrator.classifyIntent("قارن بين الميتوز والمايوز"))
        assertEquals(AssistantIntentKind.COMPARE, CentralAssistantOrchestrator.classifyIntent("Compare mitosis vs meiosis"))
        assertEquals(AssistantIntentKind.EXAM, CentralAssistantOrchestrator.classifyIntent("اعمل لي امتحان من 100 سؤال"))
        assertEquals(100, CentralAssistantOrchestrator.extractRequestedExamQuestionCount("اعمل لي امتحان من 100 سؤال"))
        assertEquals(50, CentralAssistantOrchestrator.extractRequestedExamQuestionCount("Create a 50 questions mock exam"))
        assertEquals(AssistantIntentKind.SUMMARIZE, CentralAssistantOrchestrator.classifyIntent("لخص لي المحاضرة الثانية"))
        assertEquals(AssistantIntentKind.EQUATIONS, CentralAssistantOrchestrator.classifyIntent("استخرج أهم المعادلات مع تعريف الرموز"))
        assertEquals(AssistantIntentKind.QA, CentralAssistantOrchestrator.classifyIntent("أسئلة وأجوبة للمراجعة السريعة"))
        assertEquals(AssistantIntentKind.FILE_ANALYSIS, CentralAssistantOrchestrator.classifyIntent("حلل الملف وأخبرني بتغطيته"))
        assertEquals(AssistantIntentKind.EXPLAIN, CentralAssistantOrchestrator.classifyIntent("اشرح لي هذا الجزء", hasSelectedText = true))
    }

    @Test
    fun centralAssistant_enforcesStrictProvenanceAndConflictDisclosure() {
        val emptySearch = UnifiedKnowledgeSearchResult(
            query = "quantum gravity",
            scope = KnowledgeQueryScope.SubjectOnly("subj_bio"),
            items = emptyList(),
            distinctSubjectIds = emptySet(),
            distinctFileIds = emptySet(),
            analyzedQuery = QueryUnderstandingEngine.analyze("quantum gravity")
        )
        val insufficient = CentralAssistantOrchestrator.evaluateEvidenceSufficiency(emptySearch)
        assertFalse(insufficient.isSufficient)
        assertEquals(
            AnswerSourceProvenance.GENERAL_MODEL_KNOWLEDGE,
            CentralAssistantOrchestrator.resolveProvenance(insufficient, usedGeneralKnowledge = true, hasConflict = false)
        )

        val strongSearch = emptySearch.copy(
            items = listOf(
                UnifiedKnowledgeSearchItem(
                    subjectId = "subj_bio",
                    subjectTitle = "Biology",
                    fileId = "doc_1",
                    fileName = "Cells.pdf",
                    documentFormat = "PDF",
                    versionFingerprint = "hash_1",
                    pageNumber = 5,
                    chunkIndex = 0,
                    sectionTitle = "ATP",
                    snippet = "Cellular respiration always increases ATP output inside mitochondria.",
                    score = 2.4
                )
            ),
            distinctSubjectIds = setOf("subj_bio"),
            distinctFileIds = setOf("doc_1")
        )
        val sufficient = CentralAssistantOrchestrator.evaluateEvidenceSufficiency(strongSearch)
        assertTrue(sufficient.isSufficient)
        assertEquals(
            AnswerSourceProvenance.DOCUMENT_GROUNDED,
            CentralAssistantOrchestrator.resolveProvenance(sufficient, usedGeneralKnowledge = false, hasConflict = false)
        )
        assertEquals(
            AnswerSourceProvenance.MIXED_CONTENT,
            CentralAssistantOrchestrator.resolveProvenance(sufficient, usedGeneralKnowledge = true, hasConflict = false)
        )
        val conflict = CentralAssistantOrchestrator.detectPotentialConflict(
            documentSnippets = strongSearch.items.map { it.snippet },
            generatedAnswer = "This process actually decreases ATP yield, which contradicts the document."
        )
        assertTrue(conflict)
        assertEquals(
            AnswerSourceProvenance.CONFLICT_DETECTED,
            CentralAssistantOrchestrator.resolveProvenance(sufficient, usedGeneralKnowledge = true, hasConflict = conflict)
        )

        // Smart actions include Whiteboard / 3D / Autonomous Tutor / Source Jump for Explain intent
        val actions = CentralAssistantOrchestrator.suggestSmartActions(AssistantIntentKind.EXPLAIN, hasDocumentCitations = true)
        assertTrue(actions.contains(AssistantSmartActionKind.OPEN_SOURCE_PAGE))
        assertTrue(actions.contains(AssistantSmartActionKind.OPEN_WHITEBOARD))
        assertTrue(actions.contains(AssistantSmartActionKind.OPEN_3D_SCENE))
        assertTrue(actions.contains(AssistantSmartActionKind.OPEN_AUTONOMOUS_TUTOR))

        // Prompt includes citations & anti-hallucination rules
        val prompt = CentralAssistantOrchestrator.buildGroundedPrompt(
            request = CentralAssistantRequest(
                query = "Explain ATP synthesis",
                scope = KnowledgeQueryScope.SubjectOnly("subj_bio"),
                subjectTitle = "Biology",
                language = AppLanguage.EN
            ),
            intent = AssistantIntentKind.EXPLAIN,
            sufficiency = sufficient,
            searchResult = strongSearch
        )
        assertTrue(prompt.contains("Never fabricate page numbers"))
        assertTrue(prompt.contains("Cells.pdf (p.5)"))
    }

    @Test
    fun batchedExam100Questions_buildsTenBatchesAndFlagsCoverageShortage() {
        val bpSufficient = BatchedInteractiveExamEngine.buildBlueprint(
            subjectId = "subj_bio",
            scopeFileId = null,
            title = "Final Biology 100",
            requestedQuestions = 100,
            topicTitles = listOf("Cell", "Genetics", "Ecology", "Physiology"),
            availableEvidenceChunkCount = 80,
            batchSize = 10
        )
        assertEquals(100, bpSufficient.totalTargetQuestions)
        assertEquals(10, bpSufficient.totalBatches)
        assertEquals(30, bpSufficient.easyCount)
        assertEquals(50, bpSufficient.mediumCount)
        assertEquals(20, bpSufficient.hardCount)
        assertEquals(100, bpSufficient.topicAllocations.sumOf { it.targetCount })
        assertTrue(bpSufficient.coverageSufficient)

        val bpShortage = BatchedInteractiveExamEngine.buildBlueprint(
            subjectId = "subj_tiny",
            scopeFileId = "doc_tiny",
            title = "Tiny Doc 100",
            requestedQuestions = 100,
            topicTitles = listOf("Intro"),
            availableEvidenceChunkCount = 4,
            batchSize = 10
        )
        assertFalse(bpShortage.coverageSufficient)
        assertTrue(bpShortage.coverageWarning(isArabic = true).isNotBlank())
        assertTrue(bpShortage.coverageWarning(isArabic = false).isNotBlank())
    }

    @Test
    fun batchedExam_deduplicatesGradesWeakTopicsAndPersistsAcrossRestart() {
        val bp = BatchedInteractiveExamEngine.buildBlueprint(
            subjectId = "subj_bio",
            scopeFileId = "doc_1",
            title = "Midterm",
            requestedQuestions = 3,
            topicTitles = listOf("Cell", "DNA"),
            availableEvidenceChunkCount = 20,
            batchSize = 10
        )
        var session = com.example.domain.exam.InteractiveExamSession(blueprint = bp)
        assertEquals(1..3, BatchedInteractiveExamEngine.nextBatchRange(session))

        val incoming = listOf(
            InteractiveExamQuestion(
                id = "q1", index = 1, topicTitle = "Cell",
                questionText = "What produces ATP?",
                options = listOf("Mitochondria", "Ribosome", "Golgi"),
                correctOptionIndices = setOf(0),
                explanation = "Mitochondria generate ATP.",
                sourceFileName = "Cells.pdf", sourcePageNumber = 2,
                selectionType = ExamQuestionSelectionType.SINGLE_CHOICE,
                difficulty = ExamQuestionDifficulty.EASY
            ),
            // Duplicate question (different casing/punctuation) -> MUST be rejected
            InteractiveExamQuestion(
                id = "q1_dup", index = 2, topicTitle = "Cell",
                questionText = "what produces atp",
                options = listOf("Mitochondria", "Ribosome"),
                correctOptionIndices = setOf(0),
                explanation = "Dup"
            ),
            // Invalid question (correctOptionIndex out of range) -> MUST be rejected
            InteractiveExamQuestion(
                id = "q_bad", index = 3, topicTitle = "DNA",
                questionText = "Invalid question?",
                options = listOf("A", "B"),
                correctOptionIndices = setOf(5),
                explanation = "Bad"
            ),
            InteractiveExamQuestion(
                id = "q2", index = 4, topicTitle = "DNA",
                questionText = "Which bases pair with Adenine in DNA?",
                options = listOf("Thymine", "Cytosine", "Guanine"),
                correctOptionIndices = setOf(0),
                explanation = "A pairs with T.",
                sourceFileName = "DNA.pdf", sourcePageNumber = 8
            ),
            InteractiveExamQuestion(
                id = "q3", index = 5, topicTitle = "DNA",
                questionText = "Select purine bases",
                options = listOf("Adenine", "Guanine", "Cytosine"),
                correctOptionIndices = setOf(0, 1),
                explanation = "A and G are purines.",
                selectionType = ExamQuestionSelectionType.MULTI_CHOICE,
                difficulty = ExamQuestionDifficulty.HARD
            )
        )

        session = BatchedInteractiveExamEngine.appendBatch(session, incoming)
        assertEquals(3, session.questions.size)
        assertEquals(listOf(1, 2, 3), session.questions.map { it.index })
        assertTrue(session.isGenerationComplete)

        session = BatchedInteractiveExamEngine.recordAnswer(session, questionIndex = 1, selectedIndices = setOf(0)) // correct
        session = BatchedInteractiveExamEngine.recordAnswer(session, questionIndex = 2, selectedIndices = setOf(1)) // wrong (DNA)
        session = BatchedInteractiveExamEngine.recordAnswer(session, questionIndex = 3, selectedIndices = setOf(0, 1)) // correct
        session = BatchedInteractiveExamEngine.toggleFlag(session, questionIndex = 2)

        // Save and reload from JSON file simulating app close & reopen
        val tempDir: File = Files.createTempDirectory("scholar_exam_test").toFile()
        try {
            val savedFile = BatchedInteractiveExamEngine.saveSessionToFile(tempDir, session)
            val restored = BatchedInteractiveExamEngine.loadSessionFromFile(savedFile)
            assertNotNull(restored)
            assertEquals(3, restored!!.answeredCount)
            assertTrue(2 in restored.flaggedIndices)

            val graded = BatchedInteractiveExamEngine.submitAndGrade(restored)
            assertTrue(graded.isSubmitted)
            assertEquals(2, graded.scoreCorrect)
            assertEquals(mapOf("DNA" to 1), graded.weakTopicWrongCounts)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun allProvenanceBadgesHaveNonBlankBilingualCopy() {
        for (p in AnswerSourceProvenance.entries) {
            assertTrue(p.badge(isArabic = true).isNotBlank())
            assertTrue(p.badge(isArabic = false).isNotBlank())
            assertTrue(p.disclosure(isArabic = true).isNotBlank())
            assertTrue(p.disclosure(isArabic = false).isNotBlank())
        }
    }
}
