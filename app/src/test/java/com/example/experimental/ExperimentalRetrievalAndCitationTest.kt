package com.example.experimental

import com.example.experimental.core.ExperimentalResponseValidator
import com.example.experimental.documents.ExperimentalCitationManager
import com.example.experimental.documents.ExperimentalEmbeddingManager
import com.example.experimental.documents.ExperimentalPDFExtractor
import com.example.experimental.documents.ExperimentalRetrievalEngine
import com.example.experimental.documents.ExperimentalSemanticChunker
import com.example.experimental.memory.ExperimentalMemory
import com.example.experimental.providers.ExperimentalAIResponse
import com.example.experimental.providers.ExperimentalChatMessage
import com.example.experimental.providers.ExperimentalSourcePassage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ExperimentalRetrievalAndCitationTest {

    @Test
    fun pdfExtractorPreservesPageNumbersDetectsHeadingsTablesAndHandlesScannedOcrHook() {
        val rawPages = linkedMapOf(
            1 to """
                Chapter 1: The Membrane Potential
                There is a difference in charge on each side of the plasma-
                membrane due to permeability properties and Na+/K+ pumps.
                
                | Ion | Intracellular | Extracellular |
                | :--- | :---: | :---: |
                | Na+ | 15 mM | 145 mM |
                | K+ | 150 mM | 4 mM |
            """.trimIndent(),
            2 to "   " // Sparse scanned page requiring OCR
        )

        val parsedWithoutOcr = ExperimentalPDFExtractor.extractFromRawPages(
            documentId = "doc_mp",
            documentName = "Membrane_Potential.pdf",
            rawPages = rawPages
        )
        assertEquals(2, parsedWithoutOcr.totalPages)
        val p1 = parsedWithoutOcr.pages[0]
        assertEquals(1, p1.pageNumber)
        assertFalse(p1.needsOcr)
        assertTrue(p1.detectedHeadings.any { it.contains("Membrane Potential") })
        // Soft-hyphenated line break "plasma-\nmembrane" reconstructed cleanly into "plasmamembrane"
        assertTrue(p1.reconstructedParagraphs.any { it.contains("plasmamembrane") })
        assertEquals(1, p1.extractedTables.size)
        assertEquals(3, p1.extractedTables.first().rows.size)

        // Page 2 is flagged as needsOcr when no OCR callback is provided
        assertTrue(parsedWithoutOcr.pages[1].needsOcr)

        // When OCR callback is provided, page 2 is populated and needsOcr becomes false
        val parsedWithOcr = ExperimentalPDFExtractor.extractFromRawPages(
            documentId = "doc_mp",
            documentName = "Membrane_Potential.pdf",
            rawPages = rawPages,
            ocrCallback = { _, pageNum ->
                if (pageNum == 2) "Section 1.2: Fixed Anions inside the cytoplasm attract K+ cations." else null
            }
        )
        assertFalse(parsedWithOcr.pages[1].needsOcr)
        assertTrue(parsedWithOcr.pages[1].rawText.contains("Fixed Anions"))
    }

    @Test
    fun semanticChunkerAndHybridRetrieverRankTargetPagesAndPreservePageNumbers() {
        val rawPages = linkedMapOf(
            1 to "Chapter 1: Resting Potential\nThe resting membrane potential of a neuron is -70 mV with negative intracellular charge.",
            2 to "Section 1.2: Na+/K+ ATPase Pump\nThe sodium-potassium pump hydrolyzes ATP to pump 3 Na+ out and 2 K+ into the cell.",
            3 to "Section 1.3: Fixed Anions\nIntracellular proteins and organic phosphates are fixed anions that cannot cross the plasma membrane."
        )
        val parsed = ExperimentalPDFExtractor.extractFromRawPages(
            documentId = "doc_phys",
            documentName = "NeuroPhysiology.pdf",
            rawPages = rawPages
        )
        val chunks = ExperimentalSemanticChunker.chunkDocument(parsed, targetChunkChars = 300, overlapChars = 50)
        assertTrue(chunks.size >= 3)
        // Verify page numbers are strictly preserved
        assertEquals(setOf(1, 2, 3), chunks.map { it.pageNumber }.toSet())

        val retriever = ExperimentalRetrievalEngine(ExperimentalEmbeddingManager())
        val pumpResults = retriever.retrieveTopK(
            query = "How many Na+ and K+ ions does the Na+/K+ ATPase pump move using ATP?",
            chunks = chunks,
            topK = 2
        )
        assertTrue(pumpResults.isNotEmpty())
        assertEquals(2, pumpResults.first().pageNumber)

        val anionResults = retriever.retrieveTopK(
            query = "Why are fixed anions unable to leave the cytoplasm across the plasma membrane?",
            chunks = chunks,
            topK = 2
        )
        assertTrue(anionResults.isNotEmpty())
        assertEquals(3, anionResults.first().pageNumber)
    }

    @Test
    fun citationManagerAndValidatorAcceptVerifiedPagesAndRejectFabricatedPageNumbers() {
        val retrievedPassages = listOf(
            ExperimentalSourcePassage(
                documentId = "doc_phys",
                documentName = "NeuroPhysiology.pdf",
                pageNumber = 2,
                chunkId = "doc_phys_p2_c1",
                sectionHeading = "Na+/K+ Pump",
                text = "The sodium-potassium pump uses ATP to move 3 Na+ ions out and 2 K+ ions into the cell."
            )
        )

        // Model output includes one REAL citation (page 2) and one FABRICATED citation (page 99) + raw LaTeX
        val rawModelText = """
            The pump hydrolyzes ATP \rightarrow ADP to transport 3 Na^+ out and 2 K^+ in [NeuroPhysiology.pdf - صفحة 2 | "move 3 Na+ ions out and 2 K+ ions into the cell"].
            Furthermore, a mythical channel opens on [NeuroPhysiology.pdf - صفحة 99 | "fabricated quote on page 99"].
        """.trimIndent()

        val validated = ExperimentalResponseValidator.validateAndEnrich(
            rawResponse = ExperimentalAIResponse(
                providerId = "ollama",
                modelId = "qwen2.5:7b-instruct-q4_K_M",
                text = rawModelText
            ),
            sourcePassages = retrievedPassages
        )

        // 1. Verified citation on page 2 is preserved
        assertEquals(1, validated.citations.size)
        assertEquals(2, validated.citations.first().pageNumber)
        assertTrue(validated.citations.first().verifiedInSource)

        // 2. Fabricated citation to page 99 is stripped from student-facing text and flagged in warnings
        assertFalse(validated.text.contains("صفحة 99"))
        assertTrue(validated.validationWarnings.any { it.contains("page 99") })

        // 3. Raw LaTeX (\rightarrow, Na^+, K^+) is normalized to clean Unicode (→, Na⁺, K⁺)
        assertTrue(validated.text.contains("→"))
        assertTrue(validated.text.contains("Na⁺"))
        assertTrue(validated.text.contains("K⁺"))
        assertFalse(validated.text.contains("\\rightarrow"))
    }

    @Test
    fun experimentalMemoryEnforcesStrictUserIsolationDocumentIsolationAndExplicitPurge() {
        val tempRoot: File = Files.createTempDirectory("exp_ai_test_storage").toFile()
        try {
            val memory = ExperimentalMemory(storageRootDir = tempRoot, namespaceProvider = { "test_ns" })
            val parsedA = ExperimentalPDFExtractor.extractFromRawPages(
                documentId = "doc_A",
                documentName = "UserA_Biochem.pdf",
                rawPages = mapOf(1 to "Glycolysis converts glucose into pyruvate yielding net 2 ATP.")
            )
            val chunksA = ExperimentalSemanticChunker.chunkDocument(parsedA)

            memory.saveDocumentChunks(userId = "user_A", documentId = "doc_A", chunks = chunksA)
            memory.appendConversationTurn(
                userId = "user_A",
                sessionId = "doc_A",
                userMessage = ExperimentalChatMessage("user", "What is the net ATP of glycolysis?"),
                assistantMessage = ExperimentalChatMessage("assistant", "Net 2 ATP.")
            )

            // User A can read their own chunks and conversation
            assertEquals(1, memory.getDocumentChunks("user_A", "doc_A").size)
            assertEquals(2, memory.getConversationHistory("user_A", "doc_A").size)

            // User B MUST NEVER see User A's documents or conversations
            assertTrue(memory.getDocumentChunks("user_B", "doc_A").isEmpty())
            assertTrue(memory.getAllUserChunks("user_B").isEmpty())
            assertTrue(memory.getConversationHistory("user_B", "doc_A").isEmpty())

            // Explicit deletion of User A's experimental data leaves zero records behind
            memory.clearUserExperimentalData("user_A")
            assertTrue(memory.getDocumentChunks("user_A", "doc_A").isEmpty())
            assertTrue(memory.getConversationHistory("user_A", "doc_A").isEmpty())
        } finally {
            tempRoot.deleteRecursively()
        }
    }
}
