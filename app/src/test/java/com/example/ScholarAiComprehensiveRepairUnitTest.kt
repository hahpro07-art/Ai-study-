package com.example

import com.example.core.AppLanguage
import com.example.core.PerformanceMonitor
import com.example.data.local.DocumentBlockEntity
import com.example.data.local.KnowledgeTopicEntity
import com.example.data.local.PdfChunkEntity
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.data.local.SemanticChunkEntity
import com.example.data.remote.StudyMode
import com.example.domain.intelligence.BlockExtractionStatus
import com.example.domain.intelligence.DeepTopicTeachingEngine
import com.example.domain.intelligence.DocumentBlockType
import com.example.domain.intelligence.DocumentStudyCoverageLedger
import com.example.domain.intelligence.DocumentStudyScope
import com.example.domain.intelligence.StudyBatchStatus
import com.example.domain.intelligence.StudyLedgerStatus
import com.example.domain.intelligence.WholeDocumentStudyEngine
import com.example.domain.pdf.ContinuousPdfStylusMapper
import com.example.domain.pdf.NormalizedStrokePoint
import com.example.domain.pdf.PageViewportRect
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-JVM verification suite for the ScholarAI Comprehensive Repair Brief:
 * - A: Deep Description strict single-topic scope + isolated optional Related Topics section
 * - B/C/D: Whole-PDF Summary, Detailed Study, and Normal Study full coverage & explicit scopes
 * - E: Large PDF multi-batch coverage ledger, failure recovery, and resumability without rework
 * - F/G: Continuous PDF cross-page stylus coordinate mapping, exact boundary interpolation, zoom/pan invariance
 * - H: Privacy-safe performance telemetry verification
 */
class ScholarAiComprehensiveRepairUnitTest {

    // =========================================================================
    // A. DEEP DESCRIPTION STRICT TOPIC SCOPE ENFORCEMENT
    // =========================================================================

    @Test
    fun deepDescription_strictTopicScope_excludesSiblingAndRelatedTopicsFromMainEvidence() {
        val docId = "pdf_bio_01"
        val topics = listOf(
            topicNode("t1", docId, 0, "Cellular Respiration Overview", "[1,2]", "[\"b_1_1\",\"b_2_1\"]", related = "[\"t3\"]"),
            topicNode("t2", docId, 1, "Glycolysis Pathway", "[3,4]", "[\"b_3_1\",\"b_4_1\"]", related = "[\"t3\"]"),
            topicNode(
                id = "t3",
                docId = docId,
                order = 2,
                title = "Citric Acid Cycle",
                pagesJson = "[5,6]",
                blocksJson = "[\"b_5_1\",\"b_6_1\"]",
                related = "[\"t2\",\"t4\"]",
                summary = "Mitochondrial matrix oxidation of acetyl-CoA generating NADH and FADH2."
            ),
            topicNode(
                id = "t3_sub",
                docId = docId,
                order = 3,
                title = "Regulation of Citric Acid Cycle",
                pagesJson = "[6]",
                blocksJson = "[\"b_6_2\"]",
                parentId = "t3",
                level = 1
            ),
            topicNode(
                id = "t4",
                docId = docId,
                order = 4,
                title = "Oxidative Phosphorylation",
                pagesJson = "[7,8]",
                blocksJson = "[\"b_7_1\",\"b_8_1\"]",
                summary = "Electron transport chain using NADH from Citric Acid Cycle to synthesize ATP."
            ),
            topicNode("t5", docId, 5, "Anaerobic Fermentation", "[9,10]", "[\"b_9_1\",\"b_10_1\"]")
        )

        // Deliberately include shared keywords ("Citric Acid Cycle", "ATP", "NADH") in OTHER topics' blocks!
        val blocks = listOf(
            block("b_1_1", docId, 1, 1, "Cellular Respiration Overview introduces Citric Acid Cycle and ATP yield."),
            block("b_2_1", docId, 2, 1, "Overview diagram linking Glycolysis to Citric Acid Cycle."),
            block("b_3_1", docId, 3, 1, "Glycolysis converts glucose to pyruvate before Citric Acid Cycle begins."),
            block("b_4_1", docId, 4, 1, "Pyruvate kinase regulates Glycolysis."),
            block("b_5_1", docId, 5, 1, "Citric Acid Cycle begins when citrate synthase condenses acetyl-CoA with oxaloacetate."),
            block("b_6_1", docId, 6, 1, "Isocitrate dehydrogenase catalyzes the rate-limiting step of the Citric Acid Cycle."),
            block("b_6_2", docId, 6, 2, "Calcium activates and NADH inhibits Citric Acid Cycle dehydrogenases."),
            block("b_7_1", docId, 7, 1, "Oxidative Phosphorylation oxidizes NADH produced in Citric Acid Cycle via Complex I."),
            block("b_8_1", docId, 8, 1, "ATP synthase uses the proton motive force."),
            block("b_9_1", docId, 9, 1, "Anaerobic Fermentation regenerates NAD+ when Citric Acid Cycle is halted."),
            block("b_10_1", docId, 10, 1, "Lactate dehydrogenase acts in muscle cells.")
        )

        val pkg = DeepTopicTeachingEngine.assembleFromMemory(
            topicQuery = "Citric Acid Cycle",
            topicId = "t3",
            allTopics = topics,
            allBlocks = blocks,
            allChunks = emptyList()
        )

        // 1. Main evidence MUST contain ONLY Topic 3 + its direct subtopic t3_sub (pages 5 & 6)
        val assembledBlockIds = pkg.orderedBlocks.map { it.blockId }.toSet()
        assertEquals(setOf("b_5_1", "b_6_1", "b_6_2"), assembledBlockIds)
        assertEquals(listOf(5, 6), pkg.sourcePages)
        assertEquals(setOf("t3", "t3_sub"), pkg.matchedTopics.map { it.topicId }.toSet())

        // 2. Zero leakage from Topics 1, 2, 4, or 5 despite shared keywords
        assertFalse(assembledBlockIds.contains("b_1_1"))
        assertFalse(assembledBlockIds.contains("b_3_1"))
        assertFalse(assembledBlockIds.contains("b_7_1"))
        assertFalse(assembledBlockIds.contains("b_9_1"))

        // 3. Explicit structured scope populated accurately
        val scope = pkg.scope
        assertNotNull(scope)
        assertEquals("t3", scope?.selectedTopicId)
        assertEquals(setOf(5, 6), scope?.allowedPageNumbers)

        // 4. Related topics (t2, t4) are isolated strictly into relatedTopicSuggestions & optional closing section
        val relatedIds = pkg.relatedTopicSuggestions.map { it.topicId }.toSet()
        assertEquals(setOf("t2", "t4"), relatedIds)
        val closing = DeepTopicTeachingEngine.formatOptionalRelatedTopicsSection(pkg.relatedTopicSuggestions, AppLanguage.AR)
        assertTrue(closing.startsWith("## ${DeepTopicTeachingEngine.RELATED_TOPICS_SECTION_TITLE}"))
        assertTrue(closing.contains("Glycolysis Pathway"))
        assertTrue(closing.contains("Oxidative Phosphorylation"))
        assertTrue(closing.contains("7–8"))

        // 5. Omitted completely when no related topics exist
        assertEquals("", DeepTopicTeachingEngine.formatOptionalRelatedTopicsSection(emptyList(), AppLanguage.EN))
    }

    @Test
    fun deepDescription_sharedPageBoundary_stopsAtSiblingHeading() {
        val docId = "pdf_shared"
        val topics = listOf(
            topicNode("ta", docId, 0, "Photosynthesis Light Reactions", "[4]", "[]"),
            topicNode("tb", docId, 1, "Calvin Cycle Carbon Fixation", "[4,5]", "[]")
        )
        val blocks = listOf(
            block("p4_1", docId, 4, 1, "Photosynthesis Light Reactions", DocumentBlockType.HEADING),
            block("p4_2", docId, 4, 2, "Photosystem II splits water to release oxygen and electrons."),
            block("p4_3", docId, 4, 3, "Calvin Cycle Carbon Fixation", DocumentBlockType.HEADING),
            block("p4_4", docId, 4, 4, "RuBisCO fixes CO2 into 3-phosphoglycerate.")
        )

        val pkg = DeepTopicTeachingEngine.assembleFromMemory(
            topicQuery = "Photosynthesis Light Reactions",
            topicId = "ta",
            allTopics = topics,
            allBlocks = blocks,
            allChunks = emptyList()
        )

        val ids = pkg.orderedBlocks.map { it.blockId }.toSet()
        assertEquals(setOf("p4_1", "p4_2"), ids)
        assertFalse("Must stop before sibling topic heading on shared page", ids.contains("p4_3"))
        assertFalse("Must not include sibling topic content on shared page", ids.contains("p4_4"))
    }

    // =========================================================================
    // B, C, D & E. WHOLE-PDF SUMMARY / DETAILED / NORMAL + RESUMABLE LEDGER
    // =========================================================================

    @Test
    fun wholeDocumentStudy_summaryDetailedAndNormal_coverAllFiveTopicsInOrderWithoutSkipping() = runBlocking {
        val doc = PdfFileEntity(
            id = "doc_5topics",
            subjectId = "subj_1",
            displayName = "Physiology_Complete.pdf",
            localPath = "/tmp/phys.pdf",
            pageCount = 11,
            fileSizeBytes = 102_400L,
            sortOrder = 0
        )
        val pages = (1..10).map { p ->
            PdfPageEntity(
                id = p.toLong(),
                subjectId = doc.subjectId,
                pdfFileId = doc.id,
                fileName = doc.displayName,
                pageNumber = p,
                extractedText = "Detailed academic content on page $p covering mechanism $p and equation E=$p."
            )
        } + PdfPageEntity(
            id = 11L,
            subjectId = doc.subjectId,
            pdfFileId = doc.id,
            fileName = doc.displayName,
            pageNumber = 11,
            extractedText = "",
            hasDiagramOrImage = true,
            ocrProcessed = false
        )
        val chunks = (1..10).map { p ->
            val txt = "Chunk text for page $p discussing core scientific concepts of section ${(p + 1) / 2}."
            PdfChunkEntity(
                id = p.toLong(),
                subjectId = doc.subjectId,
                pdfFileId = doc.id,
                fileName = doc.displayName,
                pageNumber = p,
                chunkIndex = 0,
                text = txt,
                normalizedText = txt.lowercase()
            )
        }
        val topics = listOf(
            topicNode("t1", doc.id, 0, "Topic 1: Membrane Transport", "[1,2]", "[]"),
            topicNode("t2", doc.id, 1, "Topic 2: Action Potential", "[3,4]", "[]"),
            topicNode("t3", doc.id, 2, "Topic 3: Synaptic Transmission", "[5,6]", "[]"),
            topicNode("t4", doc.id, 3, "Topic 4: Skeletal Muscle", "[7,8]", "[]"),
            topicNode("t5", doc.id, 4, "Topic 5: Cardiac Cycle", "[9,10]", "[]")
        )

        val entireDocScope = DocumentStudyScope.EntireDocument(doc.id, doc.displayName)
        for (mode in listOf(StudyMode.SUMMARY, StudyMode.DETAILED, StudyMode.EXPLAIN)) {
            val plan = WholeDocumentStudyEngine.buildStudyPlan(
                subjectId = doc.subjectId,
                mode = mode,
                scope = entireDocScope,
                materialHash = "hash_v1",
                language = AppLanguage.EN,
                files = listOf(doc),
                pages = pages,
                chunks = chunks,
                knowledgeTopics = topics
            )

            assertEquals("All 5 topics must be planned for $mode", 5, plan.units.size)
            assertEquals(listOf(11), plan.failedOrOcrPendingPages)
            assertEquals(11, plan.totalPdfPages)
            assertEquals(10, plan.extractedPages)

            val persistedSnapshots = mutableListOf<DocumentStudyCoverageLedger>()
            val completed = WholeDocumentStudyEngine.executeOrResume(
                initialLedger = plan,
                mode = mode,
                language = AppLanguage.EN,
                onPersistLedger = { persistedSnapshots += it },
                onProgress = {},
                executeBatch = { unit, idx, _, _ ->
                    "## ${idx + 1}. ${unit.title}\nVerified explanation for ${unit.title} on pages ${unit.pageNumbers}."
                },
                synthesizeIntegratedReview = { _, _ ->
                    "## Final Integrated Document Review\nAll 5 topics connected sequentially."
                }
            )

            assertTrue("Ledger must be COMPLETED for $mode", completed.isFullyCompleted)
            assertEquals(StudyLedgerStatus.COMPLETED, completed.finalStatus)
            assertEquals(5, completed.completedUnitsCount)

            // Verify ALL 5 topics appear in exact document order + honest OCR coverage notice for page 11!
            val md = completed.mergedMarkdown
            val positions = (1..5).map { idx -> md.indexOf("Topic $idx:") }
            assertTrue("Every topic 1..5 must be present in $mode", positions.all { it >= 0 })
            assertEquals("Topics must preserve exact original document order", positions.sorted(), positions)
            assertTrue("Final integrated review must be present", md.contains("Final Integrated Document Review"))
            assertTrue("Unextracted OCR page 11 must be honestly disclosed", md.contains("11"))
        }

        // Verify explicit SingleTopic and SelectedTopics scopes do NOT leak other topics
        val singleTopicPlan = WholeDocumentStudyEngine.buildStudyPlan(
            subjectId = doc.subjectId,
            mode = StudyMode.EXPLAIN,
            scope = DocumentStudyScope.SingleTopic(doc.id, doc.displayName, "t3", "Topic 3: Synaptic Transmission"),
            materialHash = "hash_v1",
            language = AppLanguage.EN,
            files = listOf(doc),
            pages = pages,
            chunks = chunks,
            knowledgeTopics = topics
        )
        assertEquals(1, singleTopicPlan.units.size)
        assertEquals(listOf(5, 6), singleTopicPlan.units.first().pageNumbers)

        val multiTopicPlan = WholeDocumentStudyEngine.buildStudyPlan(
            subjectId = doc.subjectId,
            mode = StudyMode.DETAILED,
            scope = DocumentStudyScope.SelectedTopics(
                doc.id,
                doc.displayName,
                listOf("t2", "t5"),
                listOf("Topic 2: Action Potential", "Topic 5: Cardiac Cycle")
            ),
            materialHash = "hash_v1",
            language = AppLanguage.EN,
            files = listOf(doc),
            pages = pages,
            chunks = chunks,
            knowledgeTopics = topics
        )
        assertEquals(2, multiTopicPlan.units.size)
        assertEquals(listOf(3, 4), multiTopicPlan.units[0].pageNumbers)
        assertEquals(listOf(9, 10), multiTopicPlan.units[1].pageNumbers)
    }

    @Test
    fun wholeDocumentStudy_resumesStrictlyFromFailedBatchWithoutRerunningCompletedBatches() = runBlocking {
        val doc = PdfFileEntity(
            id = "doc_large",
            subjectId = "subj_2",
            displayName = "Large_Textbook.pdf",
            localPath = "/tmp/large.pdf",
            pageCount = 6,
            fileSizeBytes = 250_000L,
            sortOrder = 0
        )
        val pages = (1..6).map { p ->
            PdfPageEntity(
                id = p.toLong(),
                subjectId = doc.subjectId,
                pdfFileId = doc.id,
                fileName = doc.displayName,
                pageNumber = p,
                extractedText = "Long chapter text on page $p ".repeat(20)
            )
        }
        val chunks = (1..6).map { p ->
            val txt = "Chunk $p content ".repeat(15)
            PdfChunkEntity(
                id = p.toLong(),
                subjectId = doc.subjectId,
                pdfFileId = doc.id,
                fileName = doc.displayName,
                pageNumber = p,
                chunkIndex = 0,
                text = txt,
                normalizedText = txt.lowercase()
            )
        }
        val topics = listOf(
            topicNode("ch1", doc.id, 0, "Chapter 1: Foundations", "[1,2]", "[]"),
            topicNode("ch2", doc.id, 1, "Chapter 2: Kinetics", "[3,4]", "[]"),
            topicNode("ch3", doc.id, 2, "Chapter 3: Thermodynamics", "[5,6]", "[]")
        )

        val plan = WholeDocumentStudyEngine.buildStudyPlan(
            subjectId = doc.subjectId,
            mode = StudyMode.DETAILED,
            scope = DocumentStudyScope.EntireDocument(doc.id, doc.displayName),
            materialHash = "hash_large",
            language = AppLanguage.EN,
            files = listOf(doc),
            pages = pages,
            chunks = chunks,
            knowledgeTopics = topics
        )
        assertEquals(3, plan.units.size)

        // First run: Batch 0 succeeds, Batch 1 throws network error!
        var savedJson = ""
        val firstRunExecutedUnitIndices = mutableListOf<Int>()
        val partialResult = WholeDocumentStudyEngine.executeOrResume(
            initialLedger = plan,
            mode = StudyMode.DETAILED,
            language = AppLanguage.EN,
            onPersistLedger = { savedJson = it.toJsonString() },
            onProgress = {},
            executeBatch = { unit, idx, _, _ ->
                firstRunExecutedUnitIndices += idx
                if (idx == 1) throw RuntimeException("HTTP 503 temporary overload")
                "## ${idx + 1}. ${unit.title}\nComplete batch output for ${unit.title}."
            }
        )

        assertFalse("Must NOT claim completion when batch 2 failed", partialResult.isFullyCompleted)
        assertEquals(StudyLedgerStatus.PARTIAL, partialResult.finalStatus)
        assertEquals(1, partialResult.completedUnitsCount)
        assertEquals(1, partialResult.failedUnitsCount)
        assertEquals(listOf(0, 1), firstRunExecutedUnitIndices)
        assertTrue(savedJson.isNotBlank())

        // Deserialize from persisted JSON & reconcile for resume
        val sourceLookup = plan.units.associate { it.unitId to it.sourceText }
        val reloaded = DocumentStudyCoverageLedger.fromJsonString(savedJson, sourceLookup)
        assertNotNull(reloaded)
        assertEquals(StudyBatchStatus.COMPLETED, reloaded!!.units[0].status)
        assertEquals(StudyBatchStatus.FAILED, reloaded.units[1].status)
        assertEquals(StudyBatchStatus.PENDING, reloaded.units[2].status)

        val resumePlan = WholeDocumentStudyEngine.reconcileForResume(
            freshPlan = plan,
            persistedLedger = reloaded,
            forceRefresh = false
        )

        // Second run (Resume): Batch 0 MUST be skipped; ONLY batches 1 and 2 execute!
        val resumeExecutedUnitIndices = mutableListOf<Int>()
        val finalResult = WholeDocumentStudyEngine.executeOrResume(
            initialLedger = resumePlan,
            mode = StudyMode.DETAILED,
            language = AppLanguage.EN,
            onPersistLedger = { savedJson = it.toJsonString() },
            onProgress = {},
            executeBatch = { unit, idx, _, _ ->
                resumeExecutedUnitIndices += idx
                "## ${idx + 1}. ${unit.title}\nResumed batch output for ${unit.title}."
            }
        )

        assertEquals("Completed batch 0 MUST NOT be re-executed on resume", listOf(1, 2), resumeExecutedUnitIndices)
        assertTrue("Final ledger must be COMPLETED after resume", finalResult.isFullyCompleted)
        assertEquals(StudyLedgerStatus.COMPLETED, finalResult.finalStatus)
        assertEquals(3, finalResult.completedUnitsCount)
        assertTrue(finalResult.mergedMarkdown.indexOf("Chapter 1") < finalResult.mergedMarkdown.indexOf("Chapter 2"))
        assertTrue(finalResult.mergedMarkdown.indexOf("Chapter 2") < finalResult.mergedMarkdown.indexOf("Chapter 3"))
    }

    // =========================================================================
    // F & G. CONTINUOUS CROSS-PAGE STYLUS COORDINATE MAPPING & SPLITTING
    // =========================================================================

    @Test
    fun continuousStylusMapper_crossesFromPage8ToPage9ToPage10WithoutLiftingOrDuplicatingInk() {
        // 3 consecutive visible pages with a 2px subtle seam between pages
        val page8 = PageViewportRect(pageNumber = 8, leftPx = 40f, topPx = 0f, widthPx = 1000f, heightPx = 1400f)
        val page9 = PageViewportRect(pageNumber = 9, leftPx = 40f, topPx = 1402f, widthPx = 1000f, heightPx = 1400f)
        val page10 = PageViewportRect(pageNumber = 10, leftPx = 40f, topPx = 2804f, widthPx = 1000f, heightPx = 1400f)
        val visiblePages = listOf(page8, page9, page10)

        // Simulated continuous downward diagonal stroke from (x=240, y=1300) on p8 -> (x=440, y=1502) on p9 -> (x=640, y=2904) on p10
        val viewportSamples = listOf(
            Triple(240f, 1300f, 0.50f), // page 8
            Triple(290f, 1360f, 0.60f), // page 8 near bottom
            Triple(340f, 1401f, 0.65f), // exact seam midpoint between p8 (bottom=1400) and p9 (top=1402)
            Triple(390f, 1452f, 0.75f), // page 9 top
            Triple(490f, 2750f, 0.80f), // page 9 bottom
            Triple(590f, 2854f, 0.90f)  // page 10 top
        )

        val committedSegmentsByPage = linkedMapOf<Int, MutableList<NormalizedStrokePoint>>()
        var activePage: Int? = null
        var lastVx = 0f
        var lastVy = 0f
        var lastPt: NormalizedStrokePoint? = null

        viewportSamples.forEachIndexed { i, (vx, vy, pressure) ->
            val mapped = ContinuousPdfStylusMapper.mapViewportToPage(
                vx = vx,
                vy = vy,
                visiblePages = visiblePages,
                activePageHint = activePage,
                pressure = pressure,
                tilt = 0.25f
            )
            assertNotNull("Sample $i must map cleanly to a page", mapped)
            val m = mapped!!

            if (activePage == null) {
                activePage = m.pageNumber
                committedSegmentsByPage.getOrPut(m.pageNumber) { mutableListOf() }.add(m.point)
            } else if (m.pageNumber != activePage) {
                val fromRect = visiblePages.first { it.pageNumber == activePage }
                val toRect = visiblePages.first { it.pageNumber == m.pageNumber }
                val split = ContinuousPdfStylusMapper.computeBoundarySplit(
                    fromPage = fromRect,
                    toPage = toRect,
                    prevViewportX = lastVx,
                    prevViewportY = lastVy,
                    prevPoint = lastPt!!,
                    currViewportX = vx,
                    currViewportY = vy,
                    currPoint = m.point
                )
                committedSegmentsByPage.getOrPut(split.exitPageNumber) { mutableListOf() }.add(split.exitPoint)
                activePage = split.entryPageNumber
                committedSegmentsByPage.getOrPut(split.entryPageNumber) { mutableListOf() }.apply {
                    add(split.entryPoint)
                    add(m.point)
                }
            } else {
                committedSegmentsByPage.getOrPut(m.pageNumber) { mutableListOf() }.add(m.point)
            }
            lastVx = vx
            lastVy = vy
            lastPt = m.point
        }

        // Assert ALL 3 pages received their exact non-overlapping segments!
        assertEquals(setOf(8, 9, 10), committedSegmentsByPage.keys)

        val p8Seg = committedSegmentsByPage[8]!!
        val p9Seg = committedSegmentsByPage[9]!!
        val p10Seg = committedSegmentsByPage[10]!!

        // Page 8 ends cleanly at bottom edge y = 1.0f; Page 9 begins cleanly at top edge y = 0.0f
        assertEquals(1.0f, p8Seg.last().y, 1e-4f)
        assertEquals(0.0f, p9Seg.first().y, 1e-4f)
        // Page 9 ends cleanly at bottom edge y = 1.0f; Page 10 begins cleanly at top edge y = 0.0f
        assertEquals(1.0f, p9Seg.last().y, 1e-4f)
        assertEquals(0.0f, p10Seg.first().y, 1e-4f)

        // Horizontal alignment across the seam must be continuous (delta x < 0.02 normalized!)
        assertTrue(kotlin.math.abs(p8Seg.last().x - p9Seg.first().x) < 0.02f)
        assertTrue(kotlin.math.abs(p9Seg.last().x - p10Seg.first().x) < 0.02f)

        // Every normalized coordinate on every page must be strictly inside [0f, 1f]
        (p8Seg + p9Seg + p10Seg).forEach { pt ->
            assertTrue(pt.x in 0f..1f)
            assertTrue(pt.y in 0f..1f)
            assertTrue(pt.pressure in 0.45f..0.95f)
        }
    }

    @Test
    fun continuousStylusMapper_zoomedAndPannedCoordinatesAndUpwardCrossingStayExact() {
        // Simulated 2.0x zoomed & horizontally panned (-220px) page rects
        val p8 = PageViewportRect(pageNumber = 8, leftPx = -220f, topPx = -100f, widthPx = 2000f, heightPx = 2800f)
        val p9 = PageViewportRect(pageNumber = 9, leftPx = -220f, topPx = 2701f, widthPx = 2000f, heightPx = 2800f)

        // Exact center of page 9 in zoomed viewport coordinates: vx = -220 + 1000 = 780, vy = 2701 + 1400 = 4101
        val mappedCenter = ContinuousPdfStylusMapper.mapViewportToPage(
            vx = 780f,
            vy = 4101f,
            visiblePages = listOf(p8, p9),
            activePageHint = 9,
            pressure = 0.85f
        )
        assertNotNull(mappedCenter)
        assertEquals(9, mappedCenter!!.pageNumber)
        assertEquals(0.5f, mappedCenter.point.x, 1e-4f)
        assertEquals(0.5f, mappedCenter.point.y, 1e-4f)

        // Upward stroke crossing from page 9 top into page 8 bottom
        val upwardSplit = ContinuousPdfStylusMapper.computeBoundarySplit(
            fromPage = p9,
            toPage = p8,
            prevViewportX = 780f,
            prevViewportY = 2741f,
            prevPoint = p9.toNormalizedPoint(780f, 2741f, 0.7f),
            currViewportX = 780f,
            currViewportY = 2660f,
            currPoint = p8.toNormalizedPoint(780f, 2660f, 0.9f)
        )
        assertEquals(9, upwardSplit.exitPageNumber)
        assertEquals(0.0f, upwardSplit.exitPoint.y, 1e-4f)
        assertEquals(8, upwardSplit.entryPageNumber)
        assertEquals(1.0f, upwardSplit.entryPoint.y, 1e-4f)
        assertEquals(0.5f, upwardSplit.exitPoint.x, 1e-4f)
        assertEquals(0.5f, upwardSplit.entryPoint.x, 1e-4f)

        // Auto-edge-scroll checks
        assertTrue(ContinuousPdfStylusMapper.computeAutoEdgeScrollDeltaPx(980f, 1000f, 60f) > 0f)
        assertTrue(ContinuousPdfStylusMapper.computeAutoEdgeScrollDeltaPx(20f, 1000f, 60f) < 0f)
        assertEquals(0f, ContinuousPdfStylusMapper.computeAutoEdgeScrollDeltaPx(500f, 1000f, 60f), 1e-5f)
    }

    // =========================================================================
    // H. PRIVACY-SAFE PERFORMANCE TELEMETRY
    // =========================================================================

    @Test
    fun performanceMonitor_tracksCacheHitRateRenderAvgAndSanitizesCategories() {
        PerformanceMonitor.reset()
        PerformanceMonitor.recordPdfCacheHit()
        PerformanceMonitor.recordPdfCacheHit()
        PerformanceMonitor.recordPdfCacheHit()
        PerformanceMonitor.recordPdfCacheMiss()
        PerformanceMonitor.recordPdfRenderMs(24L)
        PerformanceMonitor.recordPdfRenderMs(36L)
        PerformanceMonitor.recordStylusSampleBatch(sampleCount = 8, durationMicros = 420L)
        PerformanceMonitor.recordStylusCrossPageTransition()

        val snap = PerformanceMonitor.snapshot()
        assertEquals(75, snap.pdfCacheHitRatePercent)
        assertEquals(2L, snap.pdfRenderCount)
        assertEquals(30.0, snap.pdfRenderAvgMs, 0.01)
        assertEquals(36L, snap.pdfRenderMaxMs)
        assertEquals(8L, snap.stylusSamplesProcessed)
        assertEquals(1L, snap.stylusCrossPageTransitions)
    }

    // =========================================================================
    // I. DEEP STUDY ZERO-SKIPPAGE, STRICT PAGE ORDER & IN-PLACE PAGE RECOVERY
    // =========================================================================

    @Test
    fun wholeDocumentStudy_nonContiguousTopicAndMissingPage_neverJumpsOrDelaysPages() = runBlocking {
        val doc = PdfFileEntity(
            id = "doc_order",
            subjectId = "subj_order",
            displayName = "Neuro_Lecture.pdf",
            localPath = "/tmp/neuro.pdf",
            pageCount = 6,
            fileSizeBytes = 64_000L,
            sortOrder = 0
        )
        val pages = (1..6).map { p ->
            PdfPageEntity(
                id = p.toLong(),
                subjectId = doc.subjectId,
                pdfFileId = doc.id,
                fileName = doc.displayName,
                pageNumber = p,
                extractedText = "Unique physiological concept number $p explaining ion channels and membrane potential step $p."
            )
        }
        val chunks = (1..6).map { p ->
            val txt = "Unique physiological concept number $p explaining ion channels and membrane potential step $p."
            PdfChunkEntity(
                id = p.toLong(),
                subjectId = doc.subjectId,
                pdfFileId = doc.id,
                fileName = doc.displayName,
                pageNumber = p,
                chunkIndex = 0,
                text = txt,
                normalizedText = txt.lowercase()
            )
        }
        // Topic 1 has a non-contiguous cross-reference jump to page 6, and page 5 is unclaimed by any topic!
        val topics = listOf(
            topicNode("t1", doc.id, 0, "Resting Potential", "[1,2,6]", "[]"),
            topicNode("t2", doc.id, 1, "Action Potential", "[3,4]", "[]")
        )

        val plan = WholeDocumentStudyEngine.buildStudyPlan(
            subjectId = doc.subjectId,
            mode = StudyMode.DETAILED,
            scope = DocumentStudyScope.EntireDocument(doc.id, doc.displayName),
            materialHash = "hash_order",
            language = AppLanguage.AR,
            files = listOf(doc),
            pages = pages,
            chunks = chunks,
            knowledgeTopics = topics
        )

        // All 6 pages must appear in strictly ascending order with ZERO duplicates and ZERO early jump of page 6
        val flattenedPages = plan.units.flatMap { it.pageNumbers }
        assertEquals(listOf(1, 2, 3, 4, 5, 6), flattenedPages)
        assertTrue(
            "Detailed study batches must respect tight page cap (<= 3 pages/batch)",
            plan.units.all { it.pageNumbers.size <= WholeDocumentStudyEngine.defaultMaxPagesPerBatch(StudyMode.DETAILED) }
        )
    }

    @Test
    fun wholeDocumentStudy_skippedPageInsideBatch_isDetectedAndSplicedInExactPageOrder() = runBlocking {
        val doc = PdfFileEntity(
            id = "doc_repair",
            subjectId = "subj_repair",
            displayName = "Renal_Physiology.pdf",
            localPath = "/tmp/renal.pdf",
            pageCount = 3,
            fileSizeBytes = 32_000L,
            sortOrder = 0
        )
        val pages = listOf(
            PdfPageEntity(1, doc.subjectId, doc.id, doc.displayName, 1, "Glomerular filtration pressure forces plasma across Bowman capsule capillaries."),
            PdfPageEntity(2, doc.subjectId, doc.id, doc.displayName, 2, "Countercurrent multiplier in Loop of Henle establishes medullary osmotic gradient."),
            PdfPageEntity(3, doc.subjectId, doc.id, doc.displayName, 3, "Antidiuretic hormone inserts aquaporin channels into collecting duct cells.")
        )
        val chunks = pages.map { p ->
            PdfChunkEntity(p.id, doc.subjectId, doc.id, doc.displayName, p.pageNumber, 0, p.extractedText, p.extractedText.lowercase())
        }
        val topics = listOf(
            topicNode("t1", doc.id, 0, "Nephron Function", "[1,2,3]", "[]")
        )

        val plan = WholeDocumentStudyEngine.buildStudyPlan(
            subjectId = doc.subjectId,
            mode = StudyMode.DETAILED,
            scope = DocumentStudyScope.EntireDocument(doc.id, doc.displayName),
            materialHash = "hash_repair",
            language = AppLanguage.AR,
            files = listOf(doc),
            pages = pages,
            chunks = chunks,
            knowledgeTopics = topics
        )
        assertEquals(1, plan.units.size)

        val repairedPageRequests = mutableListOf<List<Int>>()
        val completed = WholeDocumentStudyEngine.executeOrResume(
            initialLedger = plan,
            mode = StudyMode.DETAILED,
            language = AppLanguage.AR,
            onPersistLedger = {},
            onProgress = {},
            executeBatch = { _, _, _, _ ->
                // Simulate an LLM that explains Page 1 and Page 3 but silently skips Page 2!
                """
                ## 1. Nephron Function (ص 1–3)

                ### 📄 صفحة 1 — الترشيح الكبيبي
                ضغط الترشيح يدفع البلازما عبر الشعيرات الكبيبية.

                ---

                ### 📄 صفحة 3 — هرمون ADH
                يقوم الهرمون المضاد لإدرار البول بإدخال قنوات الأكوابورين.
                """.trimIndent()
            },
            repairMissingPages = { _, missingPages, _, _ ->
                repairedPageRequests += missingPages
                """
                ### 📄 صفحة 2 — آلية المضاعف المعاكس في التواء هنلي
                تنشئ هذه الآلية تدرجاً أسموزياً في لب الكلية لتمكين تركيز البول.
                """.trimIndent()
            }
        )

        assertEquals(listOf(listOf(2)), repairedPageRequests)
        val md = completed.mergedMarkdown
        val pos1 = md.indexOf("صفحة 1")
        val pos2 = md.indexOf("صفحة 2")
        val pos3 = md.indexOf("صفحة 3")
        assertTrue("All 3 pages must be present in final output", pos1 >= 0 && pos2 >= 0 && pos3 >= 0)
        assertTrue("Recovered page 2 MUST be spliced between page 1 and page 3, not appended late at the end", pos1 < pos2 && pos2 < pos3)
    }

    @Test
    fun deepTopicTeaching_assembleFromMemory_preservesStrictPageOrderAcrossEquationsAndParagraphs() {
        val docId = "pdf_seq"
        val topics = listOf(
            topicNode("t1", docId, 0, "Nernst Equilibrium", "[1,2,3]", "[\"b1\",\"b2\",\"b3\"]")
        )
        val blocks = listOf(
            block("b1", docId, 1, 1, "Page 1 introduces ion gradients.", DocumentBlockType.PARAGRAPH),
            block("b2", docId, 2, 1, "E = (RT/zF) ln([ion]_out/[ion]_in)", DocumentBlockType.EQUATION),
            block("b3", docId, 3, 1, "Page 3 discusses Goldman equation.", DocumentBlockType.PARAGRAPH)
        )

        val pkg = DeepTopicTeachingEngine.assembleFromMemory(
            topicQuery = "Nernst Equilibrium",
            topicId = "t1",
            allTopics = topics,
            allBlocks = blocks,
            allChunks = emptyList()
        )

        assertEquals(
            "Page 2 equation must stay at page 2 — never delayed after page 3 paragraph",
            listOf(1, 2, 3),
            pkg.orderedBlocks.map { it.pageNumber }
        )
    }

    // =========================================================================
    // HELPERS
    // =========================================================================

    private fun topicNode(
        id: String,
        docId: String,
        order: Int,
        title: String,
        pagesJson: String,
        blocksJson: String,
        related: String = "[]",
        parentId: String = "",
        level: Int = 0,
        summary: String = ""
    ) = KnowledgeTopicEntity(
        topicId = id,
        mapId = "map_$docId",
        subjectId = "subj_test",
        documentId = docId,
        parentTopicId = parentId,
        level = level,
        orderIndex = order,
        title = title,
        normalizedTitle = title.lowercase().replace(Regex("[^a-z0-9\\s]"), " ").replace(Regex("\\s+"), " ").trim(),
        summary = summary,
        pageNumbersJson = pagesJson,
        blockIdsJson = blocksJson,
        relatedTopicIdsJson = related
    )

    private fun block(
        id: String,
        docId: String,
        page: Int,
        order: Int,
        content: String,
        type: String = DocumentBlockType.PARAGRAPH
    ) = DocumentBlockEntity(
        blockId = id,
        documentId = docId,
        subjectId = "subj_test",
        fileName = "Test.pdf",
        pageNumber = page,
        readingOrder = order,
        blockType = type,
        sectionId = "sec_$page",
        content = content,
        extractionStatus = BlockExtractionStatus.COMPLETED
    )
}
