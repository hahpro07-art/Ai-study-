package com.example.domain.intelligence

import com.example.core.AppLanguage
import com.example.data.local.DocumentBlockEntity
import com.example.data.local.KnowledgeMapEntity
import com.example.data.local.KnowledgeTopicEntity
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.data.local.TopicExplanationEntity
import com.example.ui.viewmodel.DocumentIntelligenceUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentSummaryEngineTest {

    @Test
    fun documentSummaryIsStrictlyIsolatedFromExtractedTopicsAndPerTopicExplanations() {
        val docId = "pdf_bio_1"
        val otherDocId = "pdf_chem_2"
        val map = KnowledgeMapEntity(
            mapId = "map_1",
            subjectId = "sub_1",
            documentId = docId,
            documentName = "Bio.pdf",
            materialHash = "h1",
            overview = "Cellular respiration overview",
            updatedAtMillis = 100L
        )
        val topic = KnowledgeTopicEntity(
            topicId = "topic_glycolysis",
            mapId = "map_1",
            subjectId = "sub_1",
            documentId = docId,
            title = "Glycolysis",
            normalizedTitle = "glycolysis",
            orderIndex = 0,
            pageNumbersJson = "[1,2]"
        )
        val docSummary = TopicExplanationEntity(
            explanationId = DocumentSummaryEngine.summaryExplanationId(docId),
            subjectId = "sub_1",
            documentId = docId,
            workflowType = DocumentSummaryEngine.WORKFLOW_DOCUMENT_SUMMARY,
            topicId = DocumentSummaryEngine.summaryTopicId(docId),
            topicQuery = "ملخص الملف",
            materialHash = "h1",
            title = "ملخص الملف",
            fullMarkdown = "## الصورة الشاملة\nأهم المفاهيم [bio.pdf - صفحة 1]",
            modelUsed = "gemini-2.5-flash",
            updatedAtMillis = 200L
        )
        val topicExplanation = TopicExplanationEntity(
            explanationId = "exp_glycolysis",
            subjectId = "sub_1",
            documentId = docId,
            workflowType = "TOPIC",
            topicId = "topic_glycolysis",
            topicQuery = "Glycolysis",
            materialHash = "h1",
            title = "Glycolysis",
            fullMarkdown = "Deep explanation of Glycolysis",
            modelUsed = "gemini-2.5-flash",
            updatedAtMillis = 250L
        )

        val state = DocumentIntelligenceUiState(
            knowledgeMaps = listOf(map),
            knowledgeTopics = listOf(topic),
            cachedExplanations = listOf(docSummary, topicExplanation)
        )

        // Extracted topics list must never include the Document Summary
        val extractedTopics = state.topicsForDocument(docId)
        assertEquals(1, extractedTopics.size)
        assertEquals("topic_glycolysis", extractedTopics.first().topicId)

        // Document summary lookup resolves ONLY this document's summary
        assertEquals(docSummary.explanationId, state.documentSummaryForDocument(docId)?.explanationId)
        assertNull(state.documentSummaryForDocument(otherDocId))

        // Per-topic saved explanation lookup must stay completely independent of DOCUMENT_SUMMARY
        assertEquals(topicExplanation.explanationId, state.savedExplanationForTopic(docId, "topic_glycolysis", "Glycolysis")?.explanationId)
        assertNull(state.savedExplanationForTopic(docId, DocumentSummaryEngine.summaryTopicId(docId), "ملخص الملف"))
    }

    @Test
    fun buildBigPictureSummaryContextBoundsLengthAndRejectsNonSummaryWorkflows() {
        val regularTopicExp = TopicExplanationEntity(
            explanationId = "exp_1",
            subjectId = "s1",
            documentId = "d1",
            workflowType = "TOPIC",
            topicId = "t1",
            materialHash = "h1",
            title = "Topic 1",
            fullMarkdown = "Some topic explanation",
            modelUsed = "gemini"
        )
        assertEquals("", DocumentSummaryEngine.buildBigPictureSummaryContext(regularTopicExp))

        val longSummary = TopicExplanationEntity(
            explanationId = DocumentSummaryEngine.summaryExplanationId("d1"),
            subjectId = "s1",
            documentId = "d1",
            workflowType = DocumentSummaryEngine.WORKFLOW_DOCUMENT_SUMMARY,
            topicId = DocumentSummaryEngine.summaryTopicId("d1"),
            materialHash = "h1",
            title = "ملخص الملف",
            fullMarkdown = (1..200).joinToString("\n") { "Section $it: Core mechanism and formula [file.pdf - صفحة $it]" },
            modelUsed = "gemini"
        )
        val context = DocumentSummaryEngine.buildBigPictureSummaryContext(longSummary, maxChars = 600)
        assertTrue(context.contains("DOCUMENT BIG-PICTURE SUMMARY"))
        assertTrue(context.contains("READ-ONLY CONTEXT"))
        assertTrue(context.length < 1_100)
    }

    @Test
    fun pageEntryBuildingAndWindowPartitioningCoversAllPagesInAscendingOrder() {
        val pages = (1..25).map { p ->
            PdfPageEntity(
                id = p.toLong(),
                pdfFileId = "doc_1",
                subjectId = "sub_1",
                fileName = "Doc.pdf",
                pageNumber = p,
                extractedText = "Page $p core scientific explanation covering law #$p and definition #$p in detail."
            )
        }
        val blocks = listOf(
            DocumentBlockEntity(
                blockId = "b_3_0",
                subjectId = "sub_1",
                documentId = "doc_1",
                fileName = "Doc.pdf",
                pageNumber = 3,
                sectionId = "sec_1",
                readingOrder = 0,
                blockType = DocumentBlockType.EQUATION,
                content = "E = mc^2 is the central mass-energy relation explained across the chapter with complete derivation.",
                extractionStatus = BlockExtractionStatus.COMPLETED
            )
        )

        val entries = DocumentSummaryEngine.buildPerPageTextEntries(pages, blocks)
        assertEquals(25, entries.size)
        assertEquals((1..25).toList(), entries.map { it.pageNumber })
        assertTrue(entries[2].text.contains("E = mc^2"))

        val windows = DocumentSummaryEngine.partitionPageEntries(
            entries = entries,
            maxCharsPerWindow = 5_000,
            maxPagesPerWindow = 10
        )
        assertEquals(3, windows.size)
        assertEquals(25, windows.sumOf { it.size })
    }

    @Test
    fun summaryHashChangesWhenTopicsOrLanguageChange() {
        val file = PdfFileEntity(
            id = "doc_9",
            subjectId = "sub_1",
            displayName = "Physics.pdf",
            localPath = "/tmp/physics.pdf",
            pageCount = 5,
            fileSizeBytes = 1024L,
            sortOrder = 0,
            contentHash = "abc123"
        )
        val pages = listOf(
            PdfPageEntity(id = 1L, pdfFileId = "doc_9", subjectId = "sub_1", fileName = "Physics.pdf", pageNumber = 1, extractedText = "Newton's second law F = ma")
        )
        val topic1 = KnowledgeTopicEntity(
            topicId = "t1",
            mapId = "m1",
            subjectId = "sub_1",
            documentId = "doc_9",
            title = "Newton's Laws",
            normalizedTitle = "newton s laws",
            summary = "Force equals mass times acceleration",
            pageNumbersJson = "[1]"
        )

        val hashAr = DocumentSummaryEngine.computeDocumentSummaryHash(file, pages, listOf(topic1), AppLanguage.AR)
        val hashEn = DocumentSummaryEngine.computeDocumentSummaryHash(file, pages, listOf(topic1), AppLanguage.EN)
        val hashUpdated = DocumentSummaryEngine.computeDocumentSummaryHash(
            file,
            pages,
            listOf(topic1.copy(pageNumbersJson = "[1,2]")),
            AppLanguage.AR
        )
        assertNotNull(hashAr)
        assertNotEquals(hashAr, hashEn)
        assertNotEquals(hashAr, hashUpdated)
    }
}
