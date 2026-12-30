package com.example

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.LayoutDirection
import com.example.data.ai.CrossFileRelation
import com.example.data.ai.KnowledgeBaseData
import com.example.data.ai.KnowledgeUnit
import com.example.data.local.DocumentCoverageEntity
import com.example.data.local.KnowledgeTopicEntity
import com.example.data.local.PdfFileEntity
import com.example.domain.background.DocumentPipelineSnapshot
import com.example.domain.core.ProcessingLifecycleStatus
import com.example.domain.intelligence.CoverageFileStatus
import com.example.domain.intelligence.KnowledgeBaseViewModels
import com.example.domain.intelligence.KnowledgeNodeKind
import com.example.domain.intelligence.KnowledgeRelationProvenance
import com.example.ui.components.knowledge.KnowledgeCoverageSection
import com.example.ui.components.knowledge.KnowledgeRelatedSection
import com.example.ui.components.knowledge.KnowledgeSummaryTreeSection
import com.example.ui.theme.StudyCompanionTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase7KnowledgeBaseTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun makeFile(
        id: String,
        subjectId: String,
        name: String,
        pageCount: Int = 10
    ) = PdfFileEntity(
        id = id,
        subjectId = subjectId,
        displayName = name,
        localPath = "/tmp/$name",
        fileSizeBytes = 1024L,
        pageCount = pageCount,
        sortOrder = 0
    )

    private fun makeTopic(
        topicId: String,
        subjectId: String,
        documentId: String,
        title: String,
        summary: String = "Grounded summary for $title",
        level: Int = 0,
        parentTopicId: String = "",
        pagesJson: String = "[2]"
    ) = KnowledgeTopicEntity(
        topicId = topicId,
        mapId = "map_$documentId",
        subjectId = subjectId,
        documentId = documentId,
        title = title,
        normalizedTitle = title.lowercase(),
        summary = summary,
        level = level,
        parentTopicId = parentTopicId,
        pageNumbersJson = pagesJson,
        orderIndex = 0
    )

    @Test
    fun filterScopedFilesStrictlyIsolatesSubjectsAndDefaultsToSelectedFile() {
        val bio1 = makeFile("b1", "bio", "Cells.pdf")
        val bio2 = makeFile("b2", "bio", "Genetics.pdf")
        val chem1 = makeFile("c1", "chem", "Acids.pdf")
        val all = listOf(bio1, bio2, chem1)

        // Default single selected file in bio
        val single = KnowledgeBaseViewModels.filterScopedFiles("bio", all, scopeFileId = "b2", isExplicitAllFiles = false)
        assertEquals(listOf("b2"), single.map { it.id })

        // Explicit All files stays strictly inside bio (never leaks chem1)
        val allBio = KnowledgeBaseViewModels.filterScopedFiles("bio", all, scopeFileId = null, isExplicitAllFiles = true)
        assertEquals(listOf("b1", "b2"), allBio.map { it.id })
    }

    @Test
    fun relationGraphSeparatesExtractedFromAiInferredAndNeverFabricatesPages() {
        val bio1 = makeFile("b1", "bio", "Cells.pdf")
        val bio2 = makeFile("b2", "bio", "Transport.pdf")
        val chem1 = makeFile("c1", "chem", "Acids.pdf")

        val topics = listOf(
            makeTopic("t1", "bio", "b1", "Osmosis", pagesJson = "[3]"),
            makeTopic("t2", "bio", "b2", "Osmosis", pagesJson = "[]"),
            makeTopic("t3", "chem", "c1", "Osmosis", pagesJson = "[9]") // foreign subject must be ignored
        )
        val kb = KnowledgeBaseData(
            overview = "",
            units = emptyList(),
            concepts = emptyList(),
            crossFileRelations = listOf(
                CrossFileRelation(
                    title = "Membrane Energy Link",
                    explanation = "AI-inferred conceptual bridge",
                    sourceFiles = listOf("Cells.pdf", "Transport.pdf")
                )
            ),
            conflictsAndDuplicates = emptyList(),
            glossary = emptyList()
        )

        val graph = KnowledgeBaseViewModels.buildRelationGraph(
            subjectId = "bio",
            pdfFiles = listOf(bio1, bio2, chem1),
            topics = topics,
            knowledgeBase = kb,
            scopeFileId = null,
            isExplicitAllFiles = true
        )

        assertFalse(graph.isEmpty)
        assertTrue(graph.nodes.none { it.documentId == "c1" })

        val extractedNode = graph.nodes.first { it.label == "Osmosis" }
        assertEquals(KnowledgeRelationProvenance.EXTRACTED_MATCH, extractedNode.provenance)
        assertEquals(3, extractedNode.pageNumber)

        val aiNode = graph.nodes.first { it.label == "Membrane Energy Link" }
        assertEquals(KnowledgeRelationProvenance.AI_INFERRED, aiNode.provenance)
        assertNull(aiNode.pageNumber) // never fabricates a page number for AI-inferred links
    }

    @Test
    fun denseRelationGraphRecommendsListFallbackAndUiTogglesBetweenModes() {
        val f1 = makeFile("f1", "bio", "Ch1.pdf")
        val f2 = makeFile("f2", "bio", "Ch2.pdf")
        val topics = (1..16).flatMap { idx ->
            listOf(
                makeTopic("t1_$idx", "bio", "f1", "Concept $idx", pagesJson = "[$idx]"),
                makeTopic("t2_$idx", "bio", "f2", "Concept $idx", pagesJson = "[$idx]")
            )
        }
        val graph = KnowledgeBaseViewModels.buildRelationGraph(
            subjectId = "bio",
            pdfFiles = listOf(f1, f2),
            topics = topics,
            knowledgeBase = null,
            scopeFileId = null,
            isExplicitAllFiles = true
        )
        assertTrue(graph.isDenseFallbackRecommended)

        var askedTopic: String? = null
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                StudyCompanionTheme(darkTheme = false) {
                    KnowledgeRelatedSection(
                        isArabic = false,
                        graph = graph,
                        isBuilding = false,
                        hasMultipleFiles = true,
                        onAnalyzeRelations = {},
                        onOpenSource = { _, _ -> },
                        onAskSmartTeacher = { title, _ -> askedTopic = title }
                    )
                }
            }
        }

        // Dense graph starts in accessible list fallback
        val firstConcept = graph.nodes.first { it.kind == KnowledgeNodeKind.CONCEPT }
        composeTestRule.onNodeWithTag("kb_related_list_item_${firstConcept.id}").assertIsDisplayed()

        // Switch to graph mode and back to list mode
        composeTestRule.onNodeWithTag("kb_related_mode_graph").performClick()
        composeTestRule.onNodeWithTag("kb_related_graph_canvas").assertIsDisplayed()
        composeTestRule.onNodeWithTag("kb_related_mode_list").performClick()

        // Inspector triggers Ask Smart Teacher
        composeTestRule.onNodeWithTag("kb_related_section")
            .performScrollToNode(hasTestTag("kb_related_ask_teacher"))
        composeTestRule.onNodeWithTag("kb_related_ask_teacher").performClick()
        assertEquals(firstConcept.label, askedTopic)
    }

    @Test
    fun summaryConceptTreeDeduplicatesAndSupportsExpandAndSourceNavigation() {
        val bio1 = makeFile("b1", "bio", "Cells.pdf")
        val topics = listOf(
            makeTopic("r1", "bio", "b1", "Cell Division", level = 0, pagesJson = "[4]"),
            makeTopic("r1_dup", "bio", "b1", "cell division", level = 0, pagesJson = "[5]"),
            makeTopic("c1", "bio", "b1", "Mitosis Phases", level = 1, parentTopicId = "r1", pagesJson = "[6]")
        )
        val kb = KnowledgeBaseData(
            overview = "",
            units = listOf(
                KnowledgeUnit(
                    unitTitle = "Cell Division", // duplicate of extracted root
                    summary = "Duplicate AI summary",
                    topics = listOf("Cytokinesis"),
                    fileName = "Cells.pdf",
                    pageNumber = 4
                )
            ),
            concepts = emptyList(),
            crossFileRelations = emptyList(),
            conflictsAndDuplicates = emptyList(),
            glossary = emptyList()
        )
        val tree = KnowledgeBaseViewModels.buildSummaryConceptTree(
            subjectId = "bio",
            knowledgeBase = kb,
            topics = topics,
            pdfFiles = listOf(bio1),
            scopeFileId = "b1",
            isExplicitAllFiles = false
        )
        assertEquals(1, tree.size)
        assertEquals(1, tree.first().children.size)

        var jumpedFile: String? = null
        var jumpedPage: Int? = null
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                StudyCompanionTheme(darkTheme = false) {
                    KnowledgeSummaryTreeSection(
                        isArabic = false,
                        treeNodes = tree,
                        isBuilding = false,
                        hasFiles = true,
                        onBuildOrRebuild = {},
                        onOpenSource = { f, p ->
                            jumpedFile = f
                            jumpedPage = p
                        },
                        onAskSmartTeacher = { _, _ -> }
                    )
                }
            }
        }

        // Root is expanded initially -> child visible
        composeTestRule.onNodeWithTag("kb_summary_child_topic_c1").assertIsDisplayed()
        // Collapse root
        composeTestRule.onNodeWithText("Cell Division").performClick()
        // Expand again and click source page button on child
        composeTestRule.onNodeWithText("Cell Division").performClick()
        composeTestRule.onNodeWithText("Cells • p.4").performClick()
        assertEquals("Cells.pdf", jumpedFile)
        assertEquals(4, jumpedPage)
    }

    @Test
    fun coverageSummariesStayTruthfulAndTriggerResumeReprocessAndOcr() {
        val complete = makeFile("d1", "bio", "Done.pdf", pageCount = 8)
        val partial = makeFile("d2", "bio", "Scan.pdf", pageCount = 10)
        val queued = makeFile("d3", "bio", "Queue.pdf", pageCount = 6)
        val failed = makeFile("d4", "bio", "Broken.pdf", pageCount = 5)
        val unsupported = makeFile("d5", "bio", "Archive.zip", pageCount = 0)
        val notIndexed = makeFile("d6", "bio", "Fresh.pdf", pageCount = 4)

        val coverages = listOf(
            DocumentCoverageEntity(
                coverageId = "cov1",
                subjectId = "bio",
                documentId = "d1",
                documentName = "Done.pdf",
                totalPages = 8,
                extractedPages = 8,
                ocrPendingPages = 0,
                failedPages = 0,
                totalBlocks = 20,
                indexedBlocks = 20,
                isTrulyComplete = true
            ),
            DocumentCoverageEntity(
                coverageId = "cov2",
                subjectId = "bio",
                documentId = "d2",
                documentName = "Scan.pdf",
                totalPages = 10,
                extractedPages = 6,
                ocrPendingPages = 4,
                failedPages = 0,
                totalBlocks = 10,
                indexedBlocks = 6,
                isTrulyComplete = true // misleading flag must NOT mark as Completed while OCR pending!
            )
        )
        val snapshots = listOf(
            DocumentPipelineSnapshot(
                documentId = "d3",
                subjectId = "bio",
                documentName = "Queue.pdf",
                lifecycleStatus = ProcessingLifecycleStatus.INDEXING,
                totalPages = 6,
                extractedPages = 2,
                indexedPages = 2,
                ocrRequiredPages = 0,
                ocrCompletedPages = 0,
                needsReviewPages = 0,
                failedPages = 0,
                pendingPages = 4,
                isSearchableNow = true,
                canResume = false
            ),
            DocumentPipelineSnapshot(
                documentId = "d4",
                subjectId = "bio",
                documentName = "Broken.pdf",
                lifecycleStatus = ProcessingLifecycleStatus.FAILED_RESUMABLE,
                totalPages = 5,
                extractedPages = 1,
                indexedPages = 1,
                ocrRequiredPages = 0,
                ocrCompletedPages = 0,
                needsReviewPages = 0,
                failedPages = 4,
                pendingPages = 0,
                isSearchableNow = false,
                canResume = true,
                lastError = "java.io.IOException: internal stack trace"
            )
        )

        val summaries = KnowledgeBaseViewModels.buildCoverageSummaries(
            subjectId = "bio",
            pdfFiles = listOf(complete, partial, queued, failed, unsupported, notIndexed),
            coverages = coverages,
            pipelineSnapshots = snapshots,
            scopeFileId = null,
            isExplicitAllFiles = true
        ).associateBy { it.documentId }

        assertEquals(CoverageFileStatus.COMPLETED, summaries["d1"]?.status)
        assertEquals(CoverageFileStatus.PARTIAL, summaries["d2"]?.status)
        assertEquals(4, summaries["d2"]?.ocrPendingPages)
        assertEquals(CoverageFileStatus.QUEUED, summaries["d3"]?.status)
        assertEquals(CoverageFileStatus.FAILED, summaries["d4"]?.status)
        assertFalse(summaries["d4"]?.reason(false).orEmpty().contains("IOException"))
        assertEquals(CoverageFileStatus.UNSUPPORTED, summaries["d5"]?.status)
        assertEquals(CoverageFileStatus.NOT_INDEXED, summaries["d6"]?.status)

        var resumedId: String? = null
        var reprocessedId: String? = null
        var ocrTriggered = false
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                StudyCompanionTheme(darkTheme = false) {
                    KnowledgeCoverageSection(
                        isArabic = false,
                        summaries = summaries.values.toList(),
                        isRunningOcr = false,
                        onResumeIndexing = { resumedId = it },
                        onReprocessFile = { reprocessedId = it },
                        onRunRemainingOcr = { ocrTriggered = true }
                    )
                }
            }
        }

        composeTestRule.onNodeWithTag("kb_coverage_run_ocr").assertIsDisplayed().performClick()
        assertTrue(ocrTriggered)

        composeTestRule.onNodeWithTag("kb_coverage_section")
            .performScrollToNode(hasTestTag("kb_coverage_resume_d2"))
        composeTestRule.onNodeWithTag("kb_coverage_resume_d2").performClick()
        assertEquals("d2", resumedId)

        composeTestRule.onNodeWithTag("kb_coverage_section")
            .performScrollToNode(hasTestTag("kb_coverage_reprocess_d4"))
        composeTestRule.onNodeWithTag("kb_coverage_reprocess_d4").performClick()
        assertEquals("d4", reprocessedId)
    }

    @Test
    fun emptyStatesRenderCleanlyForRelatedSummaryAndCoverage() {
        val emptyGraph = KnowledgeBaseViewModels.buildRelationGraph(
            subjectId = "bio",
            pdfFiles = emptyList(),
            topics = emptyList(),
            knowledgeBase = null,
            scopeFileId = null,
            isExplicitAllFiles = false
        )
        assertTrue(emptyGraph.isEmpty)

        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                StudyCompanionTheme(darkTheme = false) {
                    KnowledgeRelatedSection(
                        isArabic = false,
                        graph = emptyGraph,
                        isBuilding = false,
                        hasMultipleFiles = false,
                        onAnalyzeRelations = {},
                        onOpenSource = { _, _ -> },
                        onAskSmartTeacher = { _, _ -> }
                    )
                }
            }
        }
        composeTestRule.onNodeWithTag("kb_related_empty_state").assertIsDisplayed()
    }

    @Test fun oneTapTopicsInArabic() = exerciseModes(com.example.core.AppLanguage.AR, LayoutDirection.Rtl)

    @Test fun oneTapTopicsInFrench() = exerciseModes(com.example.core.AppLanguage.FR, LayoutDirection.Ltr)

    private fun exerciseModes(language: com.example.core.AppLanguage, direction: LayoutDirection) {
        val events = mutableListOf<Triple<String, Boolean, Boolean>>()
        val file = makeFile("doc2", "bio", "Chapter-8.pdf")
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                StudyCompanionTheme(darkTheme = false) {
                    com.example.ui.components.InteractiveKnowledgeMapSection(
                        state = com.example.ui.viewmodel.DocumentIntelligenceUiState(),
                        language = language, hasFiles = true, pdfFiles = listOf(file),
                        selectedPdfFileId = file.id, currentPageNumber = 1,
                        onCreateTopics = { id, force, explain -> events.add(Triple(id, force, explain)) },
                        onBuildOrResumeMap = { _, _ -> error("Unexpected legacy action") },
                        onCancelIndexing = {}, onTeachTopic = { _, _, _, _ -> },
                        onExplainCurrentPage = { _, _ -> }, onOpenCachedExplanation = {},
                        onJumpToPage = { _, _ -> }
                    )
                }
            }
        }
        val create = composeTestRule.onNodeWithTag("build_full_knowledge_map_button")
        create.assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("topic_generation_mode").performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, events.size)
        create.performClick()
        composeTestRule.waitForIdle()
        assertEquals(listOf(Triple("doc2", false, false), Triple("doc2", false, true)), events)
    }

    @Test fun verifyLessonLanguagesAndPracticeOptions() {
        val locales = com.example.core.AppLanguage.entries.filterNot { it == com.example.core.AppLanguage.SYSTEM }
        assertEquals(30, locales.size)
        for (locale in locales) {
            val words = com.example.core.topicLanguageLabels(locale)
            assertTrue(words.page.isNotEmpty() && words.ideas.isNotEmpty())
            val buttons = com.example.ui.components.topicActionLabels(locale)
            assertTrue(buttons.sort != buttons.explain)
            val line = "KNOWRA_CHECK|2|Test?|${locale.yes}|${locale.no}|1|Evidence"
            assertTrue(locale.code, com.example.domain.intelligence.TopicPractice.parse(line) != null)
        }
    }
}
