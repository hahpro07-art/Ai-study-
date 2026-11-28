package com.example

import com.example.data.local.DocumentBlockEntity
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.domain.intelligence.BatchTopicDraft
import com.example.domain.intelligence.DeepTopicTeachingEngine
import com.example.domain.intelligence.DocumentBlockType
import com.example.domain.intelligence.DocumentIntelligenceEngine
import com.example.domain.intelligence.DocumentStructureExtractor
import com.example.domain.intelligence.QueryWorkflowIntent
import com.example.domain.intelligence.WorkflowIntentClassifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class DocumentIntelligenceUnitTest {

    private fun samplePdfFile(id: String = "pdf_bio_180", pages: Int = 180) = PdfFileEntity(
        id = id,
        subjectId = "subj_bio",
        displayName = "Lehninger_Biochemistry_180p.pdf",
        localPath = "/tmp/Lehninger_Biochemistry_180p.pdf",
        pageCount = pages,
        fileSizeBytes = 12_500_000L,
        sortOrder = 0,
        status = "READY"
    )

    @Test
    fun extractionHandles180PageDocumentWithoutSilentTruncation() {
        val pdf = samplePdfFile(pages = 180)
        val pages = (1..180).map { p ->
            val content = when {
                p == 12 -> """
                    Chapter 1: Glycolysis Overview

                    Definition: Glycolysis is the metabolic pathway that converts glucose into pyruvate in the cytosol.

                    Glucose + 2 NAD+ + 2 ADP + 2 Pi -> 2 Pyruvate + 2 NADH + 2 H+ + 2 ATP + 2 H2O
                """.trimIndent()
                p == 24 -> """
                    Table 1.1: Regulatory Enzymes of Glycolysis
                    Enzyme | Reaction | Regulation
                    Hexokinase | Glucose -> G6P | Inhibited by G6P
                    PFK-1 | F6P -> F1,6BP | Activated by AMP, F2,6BP
                """.trimIndent()
                p == 67 -> """
                    Figure 4.2: Clinical Correlation of Glycolysis in Cancer (Warburg Effect)
                    Tumor cells exhibit elevated glycolysis rates even in aerobic conditions.
                """.trimIndent()
                p == 99 -> "" // Simulates a scanned page needing Vision OCR
                else -> """
                    Section ${(p / 10) + 1}.$p Academic Concept
                    This paragraph explains biochemical mechanism $p with exact experimental evidence and physiological context on page $p.
                """.trimIndent()
            }
            PdfPageEntity(
                pdfFileId = pdf.id,
                subjectId = pdf.subjectId,
                fileName = pdf.displayName,
                pageNumber = p,
                extractedText = content,
                hasDiagramOrImage = (p == 99),
                ocrProcessed = false
            )
        }

        val structure = DocumentStructureExtractor.extractStructureForDocument(pdf, pages)

        // Every single one of the 180 pages must be represented in blocks (including OCR-pending page 99)
        val coveredPages = structure.blocks.map { it.pageNumber }.toSet()
        assertEquals(180, coveredPages.size)
        assertTrue(structure.blocks.any { it.blockId.contains("_block_012_") && it.blockType == DocumentBlockType.DEFINITION })
        assertTrue(structure.blocks.any { it.blockId.contains("_block_012_") && it.blockType == DocumentBlockType.EQUATION })
        assertTrue(structure.blocks.any { it.blockId.contains("_block_024_") && it.blockType == DocumentBlockType.TABLE })
        assertTrue(structure.blocks.any { it.blockId.contains("_block_067_") && (it.blockType == DocumentBlockType.CAPTION || it.blockType == DocumentBlockType.FIGURE) })
        assertTrue(structure.blocks.any { it.pageNumber == 99 && it.blockType == DocumentBlockType.OCR_PENDING })

        // Chunks must be partitioned into multiple manageable batches for 180 pages
        assertTrue("Expected multiple semantic batches for 180-page doc", structure.totalBatches >= 3)
        assertTrue(structure.chunks.isNotEmpty())

        // Truthful coverage MUST NOT claim completion while page 99 needs OCR and blocks aren't indexed yet
        assertFalse(structure.initialCoverage.isTrulyComplete)
        assertEquals(1, structure.initialCoverage.ocrPendingPages)
        assertEquals(180, structure.initialCoverage.totalPages)
        assertTrue(structure.initialCoverage.incompleteReasonsJson.contains("99"))
    }

    @Test
    fun truthfulCoverageOnlyMarksCompleteWhenZeroGapsRemain() {
        val pdf = samplePdfFile(id = "pdf_short", pages = 3)
        val pages = (1..3).map { p ->
            PdfPageEntity(
                pdfFileId = pdf.id,
                subjectId = pdf.subjectId,
                fileName = pdf.displayName,
                pageNumber = p,
                extractedText = "Heading $p\nComplete extracted academic text for page $p describing cellular respiration.",
                hasDiagramOrImage = false,
                ocrProcessed = false
            )
        }
        val structure = DocumentStructureExtractor.extractStructureForDocument(pdf, pages)

        // Before AI indexing -> NOT complete
        assertFalse(structure.initialCoverage.isTrulyComplete)

        // After marking ALL processable blocks indexed -> truly complete!
        val allBlockIds = structure.blocks.map { it.blockId }.toSet()
        val finalCov = DocumentStructureExtractor.computeCoverage(
            pdfFile = pdf,
            pages = pages,
            blocks = structure.blocks,
            chunks = structure.chunks,
            indexedBlockIds = allBlockIds
        )
        assertTrue(finalCov.isTrulyComplete)
        assertEquals(100, finalCov.blockCoveragePercent)
        assertEquals(0, finalCov.unprocessedBlocks)
        assertEquals("[]", finalCov.incompleteReasonsJson)
    }

    @Test
    fun mergesSameTopicAcrossNonConsecutiveBatchesAndPages() {
        val batch0Drafts = listOf(
            BatchTopicDraft(
                title = "Glycolysis",
                parentTitle = "",
                level = 0,
                nodeType = "MAIN_TOPIC",
                summary = "Ten-step cytosolic oxidation of glucose to pyruvate.",
                pageNumbers = listOf(12, 18),
                blockIds = listOf("doc_block_012_001", "doc_block_018_002"),
                chunkIds = listOf("doc_chunk_0001"),
                definitions = listOf("Glycolysis converts 1 glucose into 2 pyruvate."),
                terminology = listOf("Hexokinase", "PFK-1"),
                mechanisms = listOf("Preparatory phase consumes 2 ATP."),
                equations = listOf("Glucose + 2 ATP -> 2 G3P"),
                tables = emptyList(),
                figures = emptyList(),
                examples = emptyList(),
                comparisons = emptyList(),
                clinicalApps = emptyList(),
                crossReferences = emptyList()
            )
        )
        val batch4Drafts = listOf(
            BatchTopicDraft(
                title = "Glycolysis",
                parentTitle = "",
                level = 0,
                nodeType = "MAIN_TOPIC",
                summary = "Allosteric regulation and clinical relevance in hypoxic tissues and cancer.",
                pageNumbers = listOf(35, 67),
                blockIds = listOf("doc_block_035_003", "doc_block_067_001"),
                chunkIds = listOf("doc_chunk_0018"),
                definitions = emptyList(),
                terminology = listOf("Warburg effect", "Pyruvate kinase"),
                mechanisms = listOf("Payoff phase produces 4 ATP and 2 NADH."),
                equations = listOf("Net yield: 2 ATP + 2 NADH + 2 Pyruvate"),
                tables = listOf("Table 1.1: Regulatory Enzymes"),
                figures = listOf("Figure 4.2: Warburg Effect"),
                examples = emptyList(),
                comparisons = listOf("Aerobic vs Anaerobic glycolysis"),
                clinicalApps = listOf("Pyruvate kinase deficiency causes hemolytic anemia."),
                crossReferences = listOf("Feeds pyruvate into Citric Acid Cycle")
            ),
            BatchTopicDraft(
                title = "Regulation by PFK-1",
                parentTitle = "Glycolysis",
                level = 1,
                nodeType = "SUBTOPIC",
                summary = "Primary committed step regulated by AMP, ATP, citrate, and F2,6BP.",
                pageNumbers = listOf(24, 35),
                blockIds = listOf("doc_block_024_002", "doc_block_035_003"),
                chunkIds = listOf("doc_chunk_0018"),
                definitions = emptyList(),
                terminology = listOf("Fructose-2,6-bisphosphate"),
                mechanisms = emptyList(),
                equations = emptyList(),
                tables = emptyList(),
                figures = emptyList(),
                examples = emptyList(),
                comparisons = emptyList(),
                clinicalApps = emptyList(),
                crossReferences = emptyList()
            )
        )

        val afterBatch0 = DocumentIntelligenceEngine.mergeDraftsIntoTopics(
            existing = emptyList(),
            drafts = batch0Drafts,
            mapId = "kmap_bio",
            subjectId = "subj_bio",
            documentId = "pdf_bio_180"
        )
        val afterBatch4 = DocumentIntelligenceEngine.mergeDraftsIntoTopics(
            existing = afterBatch0,
            drafts = batch4Drafts,
            mapId = "kmap_bio",
            subjectId = "subj_bio",
            documentId = "pdf_bio_180"
        )

        assertEquals(2, afterBatch4.size) // 1 merged Main Topic + 1 Subtopic
        val main = afterBatch4.first { it.level == 0 }
        val sub = afterBatch4.first { it.level == 1 }
        assertEquals(main.topicId, sub.parentTopicId)

        val mergedPages = DocumentStructureExtractor.parseJsonIntList(main.pageNumbersJson)
        assertEquals(listOf(12, 18, 24, 35, 67), mergedPages) // Includes child subtopic page 24 rollup
        val mergedBlocks = DocumentStructureExtractor.parseJsonStringList(main.blockIdsJson)
        assertEquals(5, mergedBlocks.size)
        val mergedApps = DocumentStructureExtractor.parseJsonStringList(main.clinicalAppsJson)
        assertTrue(mergedApps.any { it.contains("hemolytic anemia") })
    }

    @Test
    fun workflowIntentClassifierSeparatesPageRequestsFromTopicRequests() {
        val arPage = WorkflowIntentClassifier.classify("اشرح صفحة 7 بالكامل")
        assertTrue(arPage is QueryWorkflowIntent.PageRequest)
        assertEquals(7, (arPage as QueryWorkflowIntent.PageRequest).pageNumber)

        val enPage = WorkflowIntentClassifier.classify("Explain page 14 in detail")
        assertTrue(enPage is QueryWorkflowIntent.PageRequest)
        assertEquals(14, (enPage as QueryWorkflowIntent.PageRequest).pageNumber)

        val enTopic = WorkflowIntentClassifier.classify("Explain Glycolysis in extreme detail")
        assertTrue(enTopic is QueryWorkflowIntent.TopicRequest)
        assertEquals("Glycolysis", (enTopic as QueryWorkflowIntent.TopicRequest).topicQuery)
        assertTrue(enTopic.isDeepRequest)

        val arTopic = WorkflowIntentClassifier.classify("اشرح تحلل الجلوكوز بالتفصيل")
        assertTrue(arTopic is QueryWorkflowIntent.TopicRequest)
        assertEquals("تحلل الجلوكوز", (arTopic as QueryWorkflowIntent.TopicRequest).topicQuery)
        assertTrue(arTopic.isDeepRequest)
    }

    @Test
    fun topicKnowledgeAssemblyCollectsAllDistributedBlocksAcrossNonConsecutivePages() {
        val blocks = listOf(
            DocumentBlockEntity("doc_block_012_001", "doc1", "s1", "Bio.pdf", 12, 1, DocumentBlockType.DEFINITION, "sec_1", "Definition: Glycolysis converts glucose into pyruvate in the cytoplasm."),
            DocumentBlockEntity("doc_block_018_001", "doc1", "s1", "Bio.pdf", 18, 1, DocumentBlockType.EQUATION, "sec_2", "Glycolysis net equation: Glucose + 2 NAD+ + 2 ADP -> 2 Pyruvate + 2 ATP + 2 NADH"),
            DocumentBlockEntity("doc_block_024_001", "doc1", "s1", "Bio.pdf", 24, 1, DocumentBlockType.PARAGRAPH, "sec_3", "Regulation of glycolysis occurs at hexokinase, PFK-1, and pyruvate kinase."),
            DocumentBlockEntity("doc_block_024_002", "doc1", "s1", "Bio.pdf", 24, 2, DocumentBlockType.TABLE, "sec_3", "Enzyme | Inhibitor | Activator\nPFK-1 | ATP, Citrate | AMP, F2,6BP"),
            DocumentBlockEntity("doc_block_035_001", "doc1", "s1", "Bio.pdf", 35, 1, DocumentBlockType.PARAGRAPH, "sec_4", "Unlike glycolysis, gluconeogenesis bypasses the three irreversible steps."),
            DocumentBlockEntity("doc_block_050_001", "doc1", "s1", "Bio.pdf", 50, 1, DocumentBlockType.PARAGRAPH, "sec_5", "DNA replication proceeds bidirectionally from origins of replication."),
            DocumentBlockEntity("doc_block_067_001", "doc1", "s1", "Bio.pdf", 67, 1, DocumentBlockType.PARAGRAPH, "sec_6", "Clinical application: Cancer cells upregulate glycolysis (Warburg effect).")
        )

        val pkg = DeepTopicTeachingEngine.assembleFromMemory(
            topicQuery = "Glycolysis",
            topicId = null,
            allTopics = emptyList(),
            allBlocks = blocks,
            allChunks = emptyList()
        )

        // Must retrieve ALL pages mentioning Glycolysis + the adjacent Table on page 24, while excluding unrelated DNA replication on page 50
        assertEquals(listOf(12, 18, 24, 35, 67), pkg.sourcePages)
        assertTrue(pkg.orderedBlocks.any { it.blockId == "doc_block_024_002" && it.blockType == DocumentBlockType.TABLE })
        assertFalse(pkg.orderedBlocks.any { it.pageNumber == 50 })
        // Pedagogical ordering: Definition on page 12 must precede later sections
        assertEquals(DocumentBlockType.DEFINITION, pkg.orderedBlocks.first().blockType)
    }

    @Test
    fun partitionsLargeAssembledTopicsIntoMultipleTeachingSections() {
        val largeBlocks = (1..15).map { idx ->
            DocumentBlockEntity(
                blockId = "doc_block_${idx.toString().padStart(3, '0')}_001",
                documentId = "doc1",
                subjectId = "s1",
                fileName = "Bio.pdf",
                pageNumber = idx * 3,
                readingOrder = 1,
                blockType = DocumentBlockType.PARAGRAPH,
                sectionId = "sec_$idx",
                content = "Detailed academic explanation block $idx: " + "biochemical pathway mechanism ".repeat(80)
            )
        }
        val partitions = DeepTopicTeachingEngine.partitionBlocksForTeaching(largeBlocks, maxCharsPerSection = 7000)
        assertTrue("Expected multi-section partitioning for large topic", partitions.size >= 3)
        // Verify zero blocks were dropped across all partitions
        assertEquals(largeBlocks.size, partitions.sumOf { it.size })
    }
}
