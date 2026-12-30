package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.LayoutDirection
import com.example.core.AppLanguage
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.data.remote.StudyFlashcard
import com.example.domain.assistant.CentralAssistantOrchestrator
import com.example.domain.assistant.CentralAssistantSourceCitation
import com.example.domain.assistant.EvidenceSufficiencyAssessment
import com.example.domain.assistant.SmartTeacherAction
import com.example.domain.assistant.SmartTeacherEngine
import com.example.domain.assistant.StructuredQaItem
import com.example.domain.core.AnswerSourceProvenance
import com.example.domain.core.AssistantIntentKind
import com.example.domain.study.RecallQuality
import com.example.ui.components.SourceProvenanceBanner
import com.example.ui.components.tutor.InteractivePracticeMcqCard
import com.example.ui.components.tutor.SmartTeacherFlashcardReviewDialog
import com.example.ui.screens.workspace.WorkspaceDestination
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase5SmartTeacherTest {
    @Test
    fun tutorUsesTextUnlessTheRequestedPageNeedsVisualEvidence() {
        val page = PdfPageEntity(subjectId = "s", pdfFileId = "doc", fileName = "book.pdf",
            pageNumber = 12, extractedText = "النقل السلبي عبر غشاء الخلية", ocrProcessed = true)
        assertFalse(SmartTeacherEngine.needsPageSnapshot(page, true))
        assertTrue(SmartTeacherEngine.needsPageSnapshot(page.copy(hasDiagramOrImage = true), true))
        assertTrue(SmartTeacherEngine.needsPageSnapshot(page.copy(extractedText = ""), true))
        assertTrue(SmartTeacherEngine.needsPageSnapshot(page, false))
        assertTrue(SmartTeacherEngine.needsPageSnapshot(null, false))
    }


    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land")
    fun quotedQuestionRtl() = checkQuestion(LayoutDirection.Rtl, "اشرح", "عرض المقتطف")

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land")
    fun quotedQuestionLtr() = checkQuestion(LayoutDirection.Ltr, "Explain", "Show excerpt")

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land")
    fun pageActionShowsOnlyTheRequestEvenInOlderConversations() {
        val old = "اشرح محتوى الصفحة 12 من ملف Lesson.pdf بالتفصيل الأكاديمي المنهجي.\n\n> \"Excerpt\""
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                com.example.ui.components.TutorQuestion(old, true)
            }
        }
        composeTestRule.onNodeWithText("اشرح صفحة 12").assertIsDisplayed()
        composeTestRule.onNodeWithTag("question_details").assertDoesNotExist()
        composeTestRule.onNodeWithText("Lesson.pdf", substring = true).assertDoesNotExist()
        assertEquals("Explain page 12", SmartTeacherEngine.buildActionPrompt(
            SmartTeacherAction.EXPLAIN_PAGE, AppLanguage.EN, "Lesson.pdf", 12, false
        ))
        assertTrue(SmartTeacherEngine.pageActionLabel("اشرح صفحة 12 مع مثال") == null)
    }

    private fun checkQuestion(direction: LayoutDirection, prompt: String, action: String) {
        val full = prompt + "\n\n> \"PDF excerpt\""
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                com.example.ui.components.TutorQuestion(full, direction == LayoutDirection.Rtl)
            }
        }
        composeTestRule.onNodeWithText(prompt).assertIsDisplayed()
        composeTestRule.onNodeWithText(full).assertDoesNotExist()
        composeTestRule.onNodeWithText(action).performClick()
        composeTestRule.onNodeWithText(full).assertIsDisplayed()
        composeTestRule.onNodeWithTag("question_details").performClick()
        composeTestRule.onNodeWithText(prompt).assertIsDisplayed()
    }

    @Test
    fun scopeResolutionDefaultsToCurrentFileAndRequiresExplicitAllFiles() {
        val subjectFiles = setOf("file_1", "file_2")

        // Defaults to currently open reader file (file_2) when All Files is NOT explicit
        assertEquals(
            "file_2",
            SmartTeacherEngine.resolveEffectiveScopeFileId(
                scopeFileId = null,
                selectedPdfFileId = "file_2",
                isExplicitAllFilesScope = false,
                subjectFileIds = subjectFiles
            )
        )

        // Explicit scope file inside subject wins
        assertEquals(
            "file_1",
            SmartTeacherEngine.resolveEffectiveScopeFileId(
                scopeFileId = "file_1",
                selectedPdfFileId = "file_2",
                isExplicitAllFilesScope = false,
                subjectFileIds = subjectFiles
            )
        )

        // Returns null (All files in this subject) ONLY when explicitly enabled
        assertNull(
            SmartTeacherEngine.resolveEffectiveScopeFileId(
                scopeFileId = null,
                selectedPdfFileId = "file_2",
                isExplicitAllFilesScope = true,
                subjectFileIds = subjectFiles
            )
        )
    }

    @Test
    fun scopeResolutionEnforcesStrictSubjectIsolation() {
        val mathFiles = setOf("math_ch1", "math_ch2")

        // Foreign file ID from another subject is strictly rejected
        assertEquals(
            "math_ch2",
            SmartTeacherEngine.resolveEffectiveScopeFileId(
                scopeFileId = "biology_cell",
                selectedPdfFileId = "math_ch2",
                isExplicitAllFilesScope = false,
                subjectFileIds = mathFiles
            )
        )

        // If both scope and selected belong to another subject, never leak them
        assertNull(
            SmartTeacherEngine.resolveEffectiveScopeFileId(
                scopeFileId = "biology_cell",
                selectedPdfFileId = "history_ww2",
                isExplicitAllFilesScope = false,
                subjectFileIds = mathFiles
            )
        )
    }

    @Test
    fun indexCoverageHonestlyReportsEmptyAndPartialAndScannedDocuments() {
        val file = PdfFileEntity(
            id = "f1",
            subjectId = "subj_bio",
            displayName = "Genetics.pdf",
            localPath = "/tmp/genetics.pdf",
            fileSizeBytes = 2048L,
            pageCount = 4,
            sortOrder = 0
        )
        val foreignFile = PdfFileEntity(
            id = "f_other",
            subjectId = "subj_chem",
            displayName = "Organic.pdf",
            localPath = "/tmp/organic.pdf",
            fileSizeBytes = 1024L,
            pageCount = 2,
            sortOrder = 0
        )

        // Empty / unindexed file
        val emptyCoverage = SmartTeacherEngine.assessDocumentIndexCoverage(
            files = listOf(file, foreignFile),
            pages = listOf(
                PdfPageEntity(
                    subjectId = "subj_chem",
                    pdfFileId = "f_other",
                    fileName = "Organic.pdf",
                    pageNumber = 1,
                    extractedText = "Should never count toward biology!"
                )
            ),
            effectiveScopeFileId = "f1",
            subjectId = "subj_bio"
        )
        assertTrue(emptyCoverage.isEmpty)
        assertFalse(emptyCoverage.isPartial)
        assertEquals(0, emptyCoverage.indexedPages)
        assertTrue(emptyCoverage.notice(isArabic = false).contains("Genetics.pdf"))
        assertTrue(emptyCoverage.notice(isArabic = true).contains("Genetics.pdf"))

        // Partial file (2 of 4 pages indexed, 1 scanned/low-text diagram)
        val partialCoverage = SmartTeacherEngine.assessDocumentIndexCoverage(
            files = listOf(file),
            pages = listOf(
                PdfPageEntity(
                    subjectId = "subj_bio",
                    pdfFileId = "f1",
                    fileName = "Genetics.pdf",
                    pageNumber = 1,
                    extractedText = "DNA replication is semiconservative."
                ),
                PdfPageEntity(
                    subjectId = "subj_bio",
                    pdfFileId = "f1",
                    fileName = "Genetics.pdf",
                    pageNumber = 2,
                    extractedText = "fig",
                    hasDiagramOrImage = true,
                    ocrProcessed = false
                )
            ),
            effectiveScopeFileId = "f1",
            subjectId = "subj_bio"
        )
        assertFalse(partialCoverage.isEmpty)
        assertTrue(partialCoverage.isPartial)
        assertEquals(2, partialCoverage.indexedPages)
        assertEquals(2, partialCoverage.missingOrScannedPages)
        assertTrue(partialCoverage.notice(isArabic = false).contains("2 of 4"))
        assertTrue(partialCoverage.notice(isArabic = true).contains("2 من 4"))
    }

    @Test
    fun provenanceResolutionAndBannerClearlyLabelGeneralKnowledgeAndConflicts() {
        val sufficient = EvidenceSufficiencyAssessment(
            isSufficient = true,
            strongHitCount = 2,
            averageScore = 0.88,
            hasMixedSubjects = false
        )
        val insufficient = EvidenceSufficiencyAssessment(
            isSufficient = false,
            strongHitCount = 0,
            averageScore = 0.12,
            hasMixedSubjects = false
        )

        assertEquals(
            AnswerSourceProvenance.DOCUMENT_GROUNDED,
            CentralAssistantOrchestrator.resolveProvenance(sufficient, usedGeneralKnowledge = false)
        )
        assertEquals(
            AnswerSourceProvenance.GENERAL_MODEL_KNOWLEDGE,
            CentralAssistantOrchestrator.resolveProvenance(insufficient, usedGeneralKnowledge = true)
        )
        assertEquals(
            AnswerSourceProvenance.MIXED_CONTENT,
            CentralAssistantOrchestrator.resolveProvenance(sufficient, usedGeneralKnowledge = true)
        )
        assertEquals(
            AnswerSourceProvenance.CONFLICT_DETECTED,
            CentralAssistantOrchestrator.resolveProvenance(sufficient, usedGeneralKnowledge = false, hasConflict = true)
        )

        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                StudyCompanionTheme(darkTheme = false) {
                    Column {
                        SourceProvenanceBanner(
                            provenance = AnswerSourceProvenance.DOCUMENT_GROUNDED,
                            isArabic = false
                        )
                        SourceProvenanceBanner(
                            provenance = AnswerSourceProvenance.GENERAL_MODEL_KNOWLEDGE,
                            isArabic = false
                        )
                        SourceProvenanceBanner(
                            provenance = AnswerSourceProvenance.MIXED_CONTENT,
                            isArabic = false
                        )
                        SourceProvenanceBanner(
                            provenance = AnswerSourceProvenance.CONFLICT_DETECTED,
                            isArabic = false,
                            conflictNote = "Source says increases while draft says decreases."
                        )
                    }
                }
            }
        }

        composeTestRule.onNodeWithTag("provenance_banner_document_grounded").assertIsDisplayed()
        composeTestRule.onNodeWithTag("provenance_banner_general_model_knowledge").assertIsDisplayed()
        composeTestRule.onNodeWithTag("provenance_banner_mixed_content").assertIsDisplayed()
        composeTestRule.onNodeWithTag("provenance_banner_conflict_detected").assertIsDisplayed()
        composeTestRule.onNodeWithText("Source says increases while draft says decreases.").assertIsDisplayed()
    }

    @Test
    fun mcqParserSupportsEnglishAndArabicAndInteractiveCardGivesFeedback() {
        val enMarkdown = """
            Q1: Which organelle generates ATP?
            A) Ribosome
            B) Mitochondrion
            C) Golgi apparatus
            D) Lysosome
            Answer: B
            Explanation: Cellular respiration in mitochondria produces most ATP.
        """.trimIndent()
        val citation = CentralAssistantSourceCitation(
            subjectId = "subj_bio",
            subjectTitle = "Biology",
            fileId = "f1",
            fileName = "CellBio.pdf",
            pageNumber = 12,
            sectionTitle = "Cellular Respiration",
            versionFingerprint = "v1",
            snippet = "Mitochondria produce ATP"
        )
        val enParsed = SmartTeacherEngine.parseInteractiveMcqFromMarkdown(enMarkdown, listOf(citation))
        assertEquals(1, enParsed.size)
        assertEquals(1, enParsed[0].correctOptionIndex)
        assertEquals(12, enParsed[0].sourcePage)
        assertEquals("CellBio.pdf", enParsed[0].sourceFileName)

        val arMarkdown = """
            س1: ما العضية المسؤولة عن إنتاج ATP؟
            أ) الريبوسوم
            ب) الميتوكوندريا
            ج) جهاز جولجي
            د) الليسوسوم
            الإجابة: ب
            التفسير: التنفس الخلوي داخل الميتوكوندريا ينتج معظم جزيئات ATP.
        """.trimIndent()
        val arParsed = SmartTeacherEngine.parseInteractiveMcqFromMarkdown(arMarkdown)
        assertEquals(1, arParsed.size)
        assertEquals(1, arParsed[0].correctOptionIndex)
        assertTrue(arParsed[0].explanation.contains("الميتوكوندريا"))

        var savedCard: StructuredQaItem? = null
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                StudyCompanionTheme(darkTheme = false) {
                    InteractivePracticeMcqCard(
                        question = enParsed.first(),
                        questionNumber = 1,
                        isArabic = false,
                        onSaveAsFlashcard = { savedCard = it }
                    )
                }
            }
        }

        // Check button disabled before selecting an option
        composeTestRule.onNodeWithTag("mcq_1_check_button").assertIsNotEnabled()
        // Select wrong answer (A = index 0) and check feedback
        composeTestRule.onNodeWithTag("mcq_1_option_0").performClick()
        composeTestRule.onNodeWithTag("mcq_1_check_button").assertIsEnabled().performClick()
        composeTestRule.onNodeWithTag("mcq_1_feedback_banner").assertIsDisplayed()
        composeTestRule.onNodeWithText("Incorrect — the correct answer is (B).").assertIsDisplayed()
        composeTestRule.onNodeWithText("Cellular respiration in mitochondria produces most ATP.").assertIsDisplayed()

        // Save question as flashcard preserving real source attribution
        composeTestRule.onNodeWithTag("mcq_1_save_flashcard_button").performClick()
        assertNotNull(savedCard)
        assertEquals(12, savedCard?.sourcePage)
        assertEquals("CellBio.pdf", savedCard?.sourceFileName)
    }

    @Test
    fun flashcardSourceLabelAndSm2ReviewDialogWorkWithoutFabricatingPages() {
        assertEquals(
            "Notes.pdf (p.7)",
            SmartTeacherEngine.formatFlashcardSourceLabel("Notes.pdf", 7, "Other.pdf", false)
        )
        assertEquals(
            "Active.pdf",
            SmartTeacherEngine.formatFlashcardSourceLabel(null, null, "Active.pdf", false)
        )
        assertEquals(
            "All Files",
            SmartTeacherEngine.formatFlashcardSourceLabel(null, null, "Active.pdf", true)
        )
        assertEquals(
            "",
            SmartTeacherEngine.formatFlashcardSourceLabel(null, null, null, false)
        )

        var ratedCardId: String? = null
        var ratedQuality: RecallQuality? = null
        val deck = listOf(
            StudyFlashcard(
                id = "fc_1",
                userId = "u1",
                subjectId = "subj_bio",
                front = "What is osmosis?",
                back = "Diffusion of water across a semipermeable membrane.",
                citation = "CellBio.pdf (p.14)",
                mastered = false,
                reviewCount = 0
            )
        )

        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                StudyCompanionTheme(darkTheme = true) {
                    SmartTeacherFlashcardReviewDialog(
                        flashcards = deck,
                        isArabic = false,
                        onRateCard = { id, q ->
                            ratedCardId = id
                            ratedQuality = q
                        },
                        onDismiss = {}
                    )
                }
            }
        }

        composeTestRule.onNodeWithText("What is osmosis?").assertIsDisplayed()
        composeTestRule.onNodeWithTag("flashcard_review_surface").performClick()
        composeTestRule.onNodeWithText("Diffusion of water across a semipermeable membrane.").assertIsDisplayed()
        composeTestRule.onNodeWithTag("flashcard_rate_good").performClick()

        assertEquals("fc_1", ratedCardId)
        assertEquals(RecallQuality.GOOD, ratedQuality)
    }

    @Test
    fun contextualFollowUpsAdaptToIntentAndNeverExposeHiddenFeatures() {
        val explainFollowUps = SmartTeacherEngine.buildContextualFollowUps(
            language = AppLanguage.EN,
            lastIntent = AssistantIntentKind.EXPLAIN,
            activeFileName = "Physics Ch3.pdf",
            currentPageNumber = 5,
            isPartialCoverage = false,
            dueFlashcardsCount = 0,
            weakTopicsCount = 2
        )
        assertTrue(explainFollowUps.any { it.id == "fu_deeper" })
        assertTrue(explainFollowUps.any { it.id == "fu_quiz_prev" })
        assertTrue(explainFollowUps.any { it.id == "fu_weak" })

        val partialFollowUps = SmartTeacherEngine.buildContextualFollowUps(
            language = AppLanguage.AR,
            lastIntent = AssistantIntentKind.COMPARE,
            activeFileName = "Chem.pdf",
            currentPageNumber = 2,
            isPartialCoverage = true,
            dueFlashcardsCount = 1,
            weakTopicsCount = 0
        )
        assertTrue(partialFollowUps.any { it.id == "fu_mcq_compare" })
        assertTrue(partialFollowUps.any { it.id == "fu_indexed_summary" })

        val actionLabels = SmartTeacherAction.entries.flatMap { listOf(it.labelEn.lowercase(), it.labelAr) }
        assertTrue(actionLabels.none { it.contains("3d") || it.contains("smartboard") || it.contains("سبورة") })
        assertEquals(listOf("DOCUMENT", "TUTOR", "EXAMS", "KNOWLEDGE"), WorkspaceDestination.entries.map { it.name })
    }
    @Test
    fun arabicTopicCheckHidesReasonUntilSubmissionAndSupportsRetry() {
        val question = requireNotNull(com.example.domain.intelligence.TopicPractice.parse(
            "KNOWRA_CHECK|4|المربع له أربعة أضلاع.|صح|خطأ|1|للمربع أربعة أضلاع متساوية."
        ))
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                StudyCompanionTheme(darkTheme = false) {
                    InteractivePracticeMcqCard(question, 1, true, onSaveAsFlashcard = null)
                }
            }
        }
        composeTestRule.onNodeWithText(question.explanation).assertDoesNotExist()
        composeTestRule.onNodeWithTag("mcq_1_save_flashcard_button").assertDoesNotExist()
        composeTestRule.onNodeWithTag("mcq_1_option_0").performClick()
        composeTestRule.onNodeWithTag("mcq_1_check_button").performClick()
        composeTestRule.onNodeWithText(question.explanation).assertIsDisplayed()
        composeTestRule.onNodeWithText("حاول مجدداً").performClick()
        composeTestRule.onNodeWithTag("mcq_1_check_button").assertIsNotEnabled()
    }

}
