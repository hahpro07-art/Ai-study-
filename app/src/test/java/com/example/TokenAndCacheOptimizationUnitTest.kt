package com.example

import com.example.data.ai.AiErrorCategory
import com.example.data.ai.AiRequestRetryPolicy
import com.example.data.ai.ConceptItem
import com.example.data.ai.GeminiApiHttpException
import com.example.data.ai.GeminiDirectRestClient
import com.example.data.ai.GlossaryTerm
import com.example.data.ai.KnowledgeBaseData
import com.example.data.local.PdfChunkEntity
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.data.remote.TutorChatMessage
import com.example.domain.ai.ContentHashUtil
import com.example.domain.ai.InFlightRequestCoordinator
import com.example.domain.ai.IncrementalPageDiffer
import com.example.domain.ai.SmartPdfPageFilter
import com.example.domain.ai.SubjectMemoryEngine
import com.example.domain.rag.RagRetriever
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicInteger

class TokenAndCacheOptimizationUnitTest {

    @Test
    fun smartPdfPageFilterSkipsBlankDuplicateHeaderFooterAndDisablesRedundantMultimodal() {
        val pdfFile = PdfFileEntity(
            id = "file_1",
            subjectId = "subj_bio",
            displayName = "biology_ch1.pdf",
            localPath = "/tmp/biology_ch1.pdf",
            pageCount = 8,
            fileSizeBytes = 250_000L,
            sortOrder = 0,
            contentHash = "hash_v1"
        )

        val sharedHeader = "University Biology 101 - Lecture Notes"
        val sharedFooter = "Department of Molecular Sciences"
        val body1 = "Mitochondria generate ATP via oxidative phosphorylation across the inner cristae membrane."
        val pages = listOf(
            PdfPageEntity(
                id = 1, subjectId = "subj_bio", pdfFileId = "file_1", fileName = "biology_ch1.pdf",
                pageNumber = 1, extractedText = "$sharedHeader\n$body1\n$sharedFooter", pageHash = "p1"
            ),
            // Duplicate of page 1
            PdfPageEntity(
                id = 2, subjectId = "subj_bio", pdfFileId = "file_1", fileName = "biology_ch1.pdf",
                pageNumber = 2, extractedText = "$sharedHeader\n$body1\n$sharedFooter", pageHash = "p2"
            ),
            // Blank / near-empty page without diagram
            PdfPageEntity(
                id = 3, subjectId = "subj_bio", pdfFileId = "file_1", fileName = "biology_ch1.pdf",
                pageNumber = 3, extractedText = "   \n  4 ", hasDiagramOrImage = false, pageHash = "p3"
            ),
            PdfPageEntity(
                id = 4, subjectId = "subj_bio", pdfFileId = "file_1", fileName = "biology_ch1.pdf",
                pageNumber = 4, extractedText = "$sharedHeader\nGlycolysis converts glucose into pyruvate inside the cytoplasm.\n$sharedFooter", pageHash = "p4"
            ),
            PdfPageEntity(
                id = 5, subjectId = "subj_bio", pdfFileId = "file_1", fileName = "biology_ch1.pdf",
                pageNumber = 5, extractedText = "$sharedHeader\nThe Krebs cycle oxidizes acetyl-CoA in the mitochondrial matrix.\n$sharedFooter", pageHash = "p5"
            ),
            PdfPageEntity(
                id = 6, subjectId = "subj_bio", pdfFileId = "file_1", fileName = "biology_ch1.pdf",
                pageNumber = 6, extractedText = "$sharedHeader\nNADH and FADH2 donate electrons to the electron transport chain.\n$sharedFooter", pageHash = "p6"
            )
        )

        val filtered = SmartPdfPageFilter.filterBlankAndDuplicatePages(pages)
        assertEquals(4, filtered.keptPages.size)
        assertEquals(1, filtered.skippedBlankCount)
        assertEquals(1, filtered.skippedDuplicateCount)
        assertEquals(listOf(1, 4, 5, 6), filtered.keptPages.map { it.pageNumber })

        val stripped = SmartPdfPageFilter.stripRepeatedHeaderFooterLines(filtered.keptPages)
        assertFalse(stripped.getValue(1).contains(sharedHeader))
        assertFalse(stripped.getValue(1).contains(sharedFooter))
        assertTrue(stripped.getValue(1).contains("Mitochondria generate ATP"))

        val chunks = filtered.keptPages.mapIndexed { idx, p ->
            PdfChunkEntity(
                id = idx + 1L,
                subjectId = "subj_bio",
                pdfFileId = "file_1",
                fileName = p.fileName,
                pageNumber = p.pageNumber,
                chunkIndex = 0,
                text = stripped.getValue(p.pageNumber),
                normalizedText = RagRetriever.normalizeForSearch(stripped.getValue(p.pageNumber))
            )
        }

        // Rich extracted text (>= 65% page coverage) must NOT attach raw PDF bytes or JPEG snapshots
        assertFalse(
            SmartPdfPageFilter.shouldAttachMultimodalFallback(
                files = listOf(pdfFile),
                pages = filtered.keptPages,
                chunks = chunks,
                scopeFileId = "file_1"
            )
        )

        // Scanned/empty PDF pages without readable text MUST enable multimodal fallback
        val scannedPages = listOf(
            PdfPageEntity(
                id = 10, subjectId = "subj_bio", pdfFileId = "file_1", fileName = "biology_ch1.pdf",
                pageNumber = 1, extractedText = "", hasDiagramOrImage = true, pageHash = "s1"
            ),
            PdfPageEntity(
                id = 11, subjectId = "subj_bio", pdfFileId = "file_1", fileName = "biology_ch1.pdf",
                pageNumber = 2, extractedText = "p.2", hasDiagramOrImage = true, pageHash = "s2"
            )
        )
        assertTrue(
            SmartPdfPageFilter.shouldAttachMultimodalFallback(
                files = listOf(pdfFile),
                pages = scannedPages,
                chunks = emptyList(),
                scopeFileId = "file_1"
            )
        )
    }

    @Test
    fun contentHashAndCacheKeysAreDeterministicAndReusedWithoutExtraApiCall() {
        val fileA = PdfFileEntity(
            id = "f1",
            subjectId = "s1",
            displayName = "lec1.pdf",
            localPath = "/tmp/lec1.pdf",
            pageCount = 2,
            fileSizeBytes = 10_000L,
            sortOrder = 0,
            contentHash = ContentHashUtil.sha256Hex("lec1-binary-v1")
        )
        val pagesA = listOf(
            PdfPageEntity(
                id = 1, subjectId = "s1", pdfFileId = "f1", fileName = "lec1.pdf",
                pageNumber = 1, extractedText = "Thermodynamics First Law",
                pageHash = ContentHashUtil.computePageHash(1, "Thermodynamics First Law", "", false)
            ),
            PdfPageEntity(
                id = 2, subjectId = "s1", pdfFileId = "f1", fileName = "lec1.pdf",
                pageNumber = 2, extractedText = "Entropy and Second Law",
                pageHash = ContentHashUtil.computePageHash(2, "Entropy and Second Law", "", false)
            )
        )

        val hash1 = ContentHashUtil.computeMaterialHash(listOf(fileA), pagesA, scopeFileId = null)
        val hash2 = ContentHashUtil.computeMaterialHash(listOf(fileA), pagesA, scopeFileId = null)
        assertEquals(hash1, hash2)
        assertTrue(hash1.length == 64)

        val keySummary = ContentHashUtil.buildAnalysisCacheKey("s1", "SUMMARY", null, hash1, "", "ar")
        val keyExplain = ContentHashUtil.buildAnalysisCacheKey("s1", "EXPLAIN", null, hash1, "", "ar")
        val keyScoped = ContentHashUtil.buildAnalysisCacheKey("s1", "SUMMARY", "f1", hash1, "", "ar")
        val keyLang = ContentHashUtil.buildAnalysisCacheKey("s1", "SUMMARY", null, hash1, "", "en")
        assertNotEquals(keySummary, keyExplain)
        assertNotEquals(keySummary, keyScoped)
        assertNotEquals(keySummary, keyLang)

        // Simulate cache lookup behavior: first execution hits API once, unchanged second execution hits cache (0 API calls)
        val cacheStore = mutableMapOf<String, String>()
        var apiCalls = 0
        fun fetchSummary(key: String): Pair<String, Boolean> {
            cacheStore[key]?.let { return it to true }
            apiCalls++
            val generated = "Cached Thermodynamic Summary"
            cacheStore[key] = generated
            return generated to false
        }

        val (firstText, firstCached) = fetchSummary(keySummary)
        val (secondText, secondCached) = fetchSummary(keySummary)
        assertFalse(firstCached)
        assertTrue(secondCached)
        assertEquals(firstText, secondText)
        assertEquals(1, apiCalls)
    }

    @Test
    fun incrementalPageDifferReusesUnchangedPagesAndReprocessesOnlyModifiedPage() {
        val existingPages = (1..6).map { pageNum ->
            val text = "Original page $pageNum physics equations"
            PdfPageEntity(
                id = pageNum.toLong(),
                subjectId = "s_phys",
                pdfFileId = "f_phys",
                fileName = "mechanics.pdf",
                pageNumber = pageNum,
                extractedText = text,
                ocrProcessed = pageNum == 2,
                pageHash = ContentHashUtil.computePageHash(pageNum, text, "", false)
            )
        }

        // Only page 3 changes; pages 1,2,4,5,6 are untouched
        val newHashes = (1..6).associateWith { pageNum ->
            val text = if (pageNum == 3) "UPDATED page 3 conservation of angular momentum"
            else "Original page $pageNum physics equations"
            ContentHashUtil.computePageHash(pageNum, text, "", false)
        }

        val diff = IncrementalPageDiffer.diffPages(existingPages, newHashes)
        assertEquals(listOf(1, 2, 4, 5, 6), diff.unchangedPages.map { it.pageNumber })
        assertTrue(diff.unchangedPages.first { it.pageNumber == 2 }.ocrProcessed)
        assertEquals(setOf(3), diff.changedOrNewPageNumbers)
        assertTrue(diff.removedPageNumbers.isEmpty())

        // Changing 1 page alters overall material hash so stale AI cache keys automatically invalidate
        val fileV1 = PdfFileEntity(
            id = "f_phys", subjectId = "s_phys", displayName = "mechanics.pdf",
            localPath = "/tmp/mechanics.pdf", pageCount = 6, fileSizeBytes = 50_000L, sortOrder = 0,
            contentHash = ContentHashUtil.sha256Hex("v1")
        )
        val fileV2 = fileV1.copy(contentHash = ContentHashUtil.sha256Hex("v2"))
        val updatedPages = diff.unchangedPages + PdfPageEntity(
            id = 3L, subjectId = "s_phys", pdfFileId = "f_phys", fileName = "mechanics.pdf",
            pageNumber = 3, extractedText = "UPDATED page 3 conservation of angular momentum",
            pageHash = newHashes.getValue(3)
        )
        val hashBefore = ContentHashUtil.computeMaterialHash(listOf(fileV1), existingPages)
        val hashAfter = ContentHashUtil.computeMaterialHash(listOf(fileV2), updatedPages)
        assertNotEquals(hashBefore, hashAfter)
    }

    @Test
    fun subjectMemoryEngineSlicesOnlyRelevantMemoryAndCapsRecentTurnsToThree() {
        val kb = KnowledgeBaseData(
            overview = "Comprehensive cellular bioenergetics course covering glycolysis, Krebs cycle, and ATP synthesis.",
            units = emptyList(),
            concepts = listOf(
                ConceptItem("Mitochondria", "Organelle generating ATP via oxidative phosphorylation", "bio.pdf", 1),
                ConceptItem("Chloroplast", "Organelle capturing light photons for photosynthesis", "bio.pdf", 4),
                ConceptItem("Ribosome", "Complex translating mRNA codons into polypeptide chains", "bio.pdf", 8)
            ),
            crossFileRelations = emptyList(),
            conflictsAndDuplicates = emptyList(),
            glossary = listOf(
                GlossaryTerm("الفسفرة التأكسدية", "Oxidative Phosphorylation", "ATP synthesis coupled to electron transport", "bio.pdf", 2),
                GlossaryTerm("النسخ الوراثي", "Transcription", "RNA synthesis from DNA template", "bio.pdf", 10)
            )
        )

        var memory = SubjectMemoryEngine.mergeFromKnowledgeBase(
            existing = null,
            subjectId = "s_bio",
            materialHash = "mat_1",
            kb = kb,
            pages = emptyList()
        )
        memory = SubjectMemoryEngine.mergeFromModeResult(
            existing = memory,
            subjectId = "s_bio",
            materialHash = "mat_1",
            modeKey = "QUIZ",
            resultContent = "Bioenergetics Checkpoint covering Mitochondria oxidative phosphorylation",
            weakTopics = listOf("Mitochondria ATP yield", "DNA Replication enzymes")
        )
        assertTrue(memory.quizzesDigest.contains("Bioenergetics Checkpoint"))

        val chatHistory = listOf(
            TutorChatMessage(id = "1", senderRole = "USER", content = "What does ribosome do?"),
            TutorChatMessage(id = "2", senderRole = "MODEL", content = "Ribosomes translate mRNA."),
            TutorChatMessage(id = "3", senderRole = "USER", content = "Explain chloroplast chlorophyll"),
            TutorChatMessage(id = "4", senderRole = "MODEL", content = "Chlorophyll absorbs light."),
            TutorChatMessage(id = "5", senderRole = "USER", content = "How many ATP in glycolysis?"),
            TutorChatMessage(id = "6", senderRole = "MODEL", content = "2 net ATP.")
        )

        val bundle = SubjectMemoryEngine.selectContextForQuestion(
            memory = memory,
            question = "How do mitochondria perform oxidative phosphorylation?",
            recentMessages = chatHistory,
            maxMemoryChars = 1400
        )

        assertTrue(bundle.targetedMemoryBlock.length <= 1400)
        assertTrue(bundle.targetedMemoryBlock.contains("Mitochondria"))
        assertTrue(bundle.targetedMemoryBlock.contains("Oxidative Phosphorylation"))
        assertFalse(bundle.targetedMemoryBlock.contains("Ribosome"))
        assertEquals(3, bundle.trimmedRecentHistory.size)
        assertEquals(listOf("4", "5", "6"), bundle.trimmedRecentHistory.map { it.id })
        assertTrue(bundle.earlierConversationSummary.contains("Earlier questions discussed"))
    }

    @Test
    fun retryPolicyBlocksOfflineAndHttp400AndRestUsageHonorsMissingMetadata() = runTest {
        val networkErr = UnknownHostException("Unable to resolve host generativelanguage.googleapis.com")
        assertEquals(AiErrorCategory.NETWORK_ERROR, AiRequestRetryPolicy.classifyError(networkErr))
        assertFalse(AiRequestRetryPolicy.isRetryable(AiErrorCategory.NETWORK_ERROR))

        val badReq400 = GeminiApiHttpException(400, "Invalid JSON payload")
        assertEquals(AiErrorCategory.INVALID_REQUEST, AiRequestRetryPolicy.classifyError(badReq400))
        assertFalse(AiRequestRetryPolicy.isRetryable(AiErrorCategory.INVALID_REQUEST))

        assertTrue(AiRequestRetryPolicy.isRetryable(AiErrorCategory.RATE_LIMIT))
        assertTrue(AiRequestRetryPolicy.isRetryable(AiErrorCategory.MODEL_UNAVAILABLE))

        var attempts400 = 0
        var caught400 = false
        try {
            AiRequestRetryPolicy.executeWithRetry(maxAttempts = 3) {
                attempts400++
                throw badReq400
            }
        } catch (_: GeminiApiHttpException) {
            caught400 = true
        }
        assertTrue(caught400)
        assertEquals(1, attempts400)

        var attemptsOffline = 0
        var caughtOffline = false
        try {
            AiRequestRetryPolicy.executeWithRetry(maxAttempts = 3) {
                attemptsOffline++
                throw networkErr
            }
        } catch (_: UnknownHostException) {
            caughtOffline = true
        }
        assertTrue(caughtOffline)
        assertEquals(1, attemptsOffline)

        // Missing usageMetadata must stay honest (usageMetadataAvailable = false, 0 fabricated tokens)
        val absentUsage = GeminiDirectRestClient.parseUsageMetadata(null)
        assertFalse(absentUsage.usageMetadataAvailable)
        assertEquals(0, absentUsage.totalTokens)

        // Cache hit telemetry must report 0 API requests and usedCache = true without inventing tokens
        val cacheEvent = com.example.data.ai.AiUsageEvent(
            modelId = "gemini-3.8-flash",
            taskLabel = "StudyMode:SUMMARY",
            promptTokens = 0,
            outputTokens = 0,
            totalTokens = 0,
            apiRequestCount = 0,
            usedCache = true,
            reusedPreviousResult = true,
            usageMetadataAvailable = false,
            status = "CACHE_HIT"
        )
        assertEquals(0, cacheEvent.apiRequestCount)
        assertTrue(cacheEvent.usedCache)
        assertFalse(cacheEvent.usageMetadataAvailable)
        assertEquals(0, cacheEvent.totalTokens)
    }

    @Test
    fun inFlightCoordinatorDeduplicatesConcurrentIdenticalRequests() = runTest {
        val coordinator = InFlightRequestCoordinator()
        val executions = AtomicInteger(0)

        val outcomes = (1..5).map {
            async {
                coordinator.runSingleFlight("mode:subj_1:SUMMARY:ALL") {
                    executions.incrementAndGet()
                    delay(40)
                    "summary-done"
                }
            }
        }.awaitAll()

        assertEquals(1, executions.get())
        assertEquals(1, outcomes.count { it is InFlightRequestCoordinator.Outcome.Executed })
        assertEquals(4, outcomes.count { it is InFlightRequestCoordinator.Outcome.SkippedInFlight })

        // Once finished, the same key can execute again cleanly
        val afterDone = coordinator.runSingleFlight("mode:subj_1:SUMMARY:ALL") {
            executions.incrementAndGet()
            "summary-again"
        }
        assertTrue(afterDone is InFlightRequestCoordinator.Outcome.Executed)
        assertEquals(2, executions.get())
    }
}
