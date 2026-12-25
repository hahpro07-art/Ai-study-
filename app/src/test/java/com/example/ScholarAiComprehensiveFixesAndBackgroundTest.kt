package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.compose.ui.input.pointer.PointerType
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkInfo
import com.example.core.AppLanguage
import com.example.data.ai.GeminiModelOption
import com.example.data.ai.StudyAiService
import com.example.data.local.BackgroundTaskEntity
import com.example.data.local.BackgroundTaskStatus
import com.example.data.local.BackgroundTaskType
import com.example.data.local.PageProcessingStage
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.data.local.StudyLocalDatabase
import com.example.domain.background.BackgroundRetryDecision
import com.example.domain.background.BackgroundTaskCoordinator
import com.example.domain.intelligence.DocumentIntelligenceEngine
import com.example.domain.pdf.NormalizedStrokePoint
import com.example.domain.pdf.PdfNavigationStateController
import com.example.domain.pdf.StylusPressureEraserController
import com.example.domain.pdf.StylusPressureEraserTransition
import com.example.ui.components.IncrementalParseState
import com.example.ui.components.PdfLiveDrawingState
import com.example.ui.components.PreparedEducationalBlocksCache
import com.example.ui.components.StylusInputPolicy
import com.example.ui.components.parsePreparedEducationalBlocksIncremental
import com.example.ui.components.parseRequestedPageNumbers
import com.example.ui.components.splitLongParagraphForVirtualization
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ScholarAiComprehensiveFixesAndBackgroundTest {

    private lateinit var context: Context
    private lateinit var db: StudyLocalDatabase
    private lateinit var dummyAiService: StudyAiService

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, StudyLocalDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dummyAiService = StudyAiService(isOnlineProvider = { false })
    }

    @After
    fun tearDown() {
        db.close()
    }

    // -------------------------------------------------------------------------
    // ISSUE 1: Long AI Answers, Paragraph Virtualization & Incremental Streaming
    // -------------------------------------------------------------------------

    @Test
    fun issue1_longParagraphVirtualizationAndIncrementalStreamingCache() {
        val longParagraph = buildString {
            repeat(60) { i ->
                append("هذه الجملة الأكاديمية رقم $i تشرح آلية تحلل الجلوكوز وتكوين ATP بدقة علمية كاملة. ")
            }
        }
        val chunks = splitLongParagraphForVirtualization(longParagraph, maxChunkChars = 650)
        assertTrue("Long paragraph must be split into multiple virtualized items", chunks.size >= 4)
        assertTrue("Each chunk must stay within safe layout bounds", chunks.all { it.length <= 760 })

        // Incremental streaming parse test with unclosed code fence safety
        val chunk1 = "# عنوان الدرس\n\nفقرة تمهيدية واضحة.\n\n```kotlin\nval x = 1"
        val state1 = parsePreparedEducationalBlocksIncremental(
            previous = IncrementalParseState(),
            newRawText = chunk1,
            language = AppLanguage.AR
        )
        assertTrue("Partial stream must parse immediately", state1.allBlocks.isNotEmpty())
        assertEquals("Unclosed code fence must remain uncommitted until closed", 0, state1.stablePrefixLength)

        val chunk2 = chunk1 + "\n```\n\nفقرة ختامية بعد إغلاق الكود."
        val state2 = parsePreparedEducationalBlocksIncremental(
            previous = state1,
            newRawText = chunk2,
            language = AppLanguage.AR
        )
        assertTrue("Completed blocks must grow on append", state2.allBlocks.size >= state1.allBlocks.size)

        // LRU cache hit returns exact cached list instance
        val cacheKey = PreparedEducationalBlocksCache.buildKey(
            rawText = chunk2,
            language = AppLanguage.AR,
            fileSignature = "doc1",
            enableCitations = true,
            fallbackAnchorsCount = 0
        )
        PreparedEducationalBlocksCache.put(cacheKey, state2.allBlocks)
        assertSame(state2.allBlocks, PreparedEducationalBlocksCache.get(cacheKey))
    }

    // -------------------------------------------------------------------------
    // ISSUE 2: Per-Page Ink Invalidation & Hover Micro-Delta Deduplication
    // -------------------------------------------------------------------------

    @Test
    fun issue2_perPageInkInvalidationAndHoverMicroDeltaDeduplication() {
        val liveState = PdfLiveDrawingState()
        val p2Before = liveState.pageDrawTick(2)
        val p3Before = liveState.pageDrawTick(3)
        val p4Before = liveState.pageDrawTick(4)

        liveState.invalidatePage(3)
        assertEquals("Adjacent page 2 must NOT redraw", p2Before, liveState.pageDrawTick(2))
        assertEquals("Target page 3 must increment tick", p3Before + 1, liveState.pageDrawTick(3))
        assertEquals("Adjacent page 4 must NOT redraw", p4Before, liveState.pageDrawTick(4))

        // Hover cursor update on page 3 invalidates page 3 once, then ignores sub-0.0025 micro-jitter
        liveState.updateStylusHover(3, NormalizedStrokePoint(0.5000f, 0.5000f), isEraser = false)
        val afterFirstHover = liveState.pageDrawTick(3)
        assertEquals("Hover on page 3 must NOT touch page 2", p2Before, liveState.pageDrawTick(2))

        liveState.updateStylusHover(3, NormalizedStrokePoint(0.5008f, 0.5006f), isEraser = false)
        assertEquals("Sub-threshold hover jitter must be deduplicated", afterFirstHover, liveState.pageDrawTick(3))

        liveState.updateStylusHover(3, NormalizedStrokePoint(0.5400f, 0.5400f), isEraser = false)
        assertEquals("Meaningful hover move must redraw target page", afterFirstHover + 1, liveState.pageDrawTick(3))
    }

    // -------------------------------------------------------------------------
    // ISSUE 3: Strict Stylus vs Finger Isolation & Palm Rejection
    // -------------------------------------------------------------------------

    @Test
    fun issue3_stylusIsolationPalmRejectionAndNoAutoEdgeScroll() {
        assertTrue(StylusInputPolicy.isStylusPointer(PointerType.Stylus))
        assertTrue(StylusInputPolicy.isStylusPointer(PointerType.Eraser))
        assertFalse(StylusInputPolicy.isStylusPointer(PointerType.Touch))

        // Stylus + Touch = resting palm alongside active pen (reject palm, never cancel stylus!)
        assertTrue(
            StylusInputPolicy.shouldTreatMultiPointerAsPalmWithStylus(
                listOf(PointerType.Stylus, PointerType.Touch)
            )
        )
        // Two Fingers = valid pinch-zoom
        assertFalse(
            StylusInputPolicy.shouldTreatMultiPointerAsPalmWithStylus(
                listOf(PointerType.Touch, PointerType.Touch)
            )
        )
        // Post-stylus palm cooldown window
        assertTrue(StylusInputPolicy.isWithinPostStylusPalmCooldown(nowMs = 1120L, lastStylusUpMs = 1000L))
        assertFalse(StylusInputPolicy.isWithinPostStylusPalmCooldown(nowMs = 1250L, lastStylusUpMs = 1000L))
        // Auto edge scrolling disabled while writing with stylus near page bottom/edges
        assertFalse(StylusInputPolicy.allowAutoEdgeScrollForStylus())
    }

    // -------------------------------------------------------------------------
    // ISSUE 4: Opt-in Pressure-Activated Eraser with Hysteresis & Telemetry Guard
    // -------------------------------------------------------------------------

    @Test
    fun issue4_pressureActivatedEraserRequiresOptInVariablePressureAndHysteresis() {
        val controller = StylusPressureEraserController()

        // 1. Disabled by default -> never activates
        assertEquals(
            StylusPressureEraserTransition.NONE,
            controller.onStylusPressureSample(0.95f, 100L, enabled = false, threshold = 0.84f, returnToPenOnRelax = true, hasReliableVariablePressure = true)
        )
        assertFalse(controller.isPressureEraserActive)

        // 2. Constant-pressure device (hasReliableVariablePressure = false) -> honestly refuses activation
        assertEquals(
            StylusPressureEraserTransition.NONE,
            controller.onStylusPressureSample(1.0f, 100L, enabled = true, threshold = 0.84f, returnToPenOnRelax = true, hasReliableVariablePressure = false)
        )
        assertEquals(
            StylusPressureEraserTransition.NONE,
            controller.onStylusPressureSample(1.0f, 160L, enabled = true, threshold = 0.84f, returnToPenOnRelax = true, hasReliableVariablePressure = false)
        )
        assertFalse(controller.isPressureEraserActive)

        // 3. Single spike below MIN_SUSTAINED_MS -> does NOT activate prematurely
        assertEquals(
            StylusPressureEraserTransition.NONE,
            controller.onStylusPressureSample(0.90f, 200L, enabled = true, threshold = 0.84f, returnToPenOnRelax = true, hasReliableVariablePressure = true)
        )
        assertFalse(controller.isPressureEraserActive)

        // 4. Sustained firm press >= threshold and >= 35ms -> enters eraser
        assertEquals(
            StylusPressureEraserTransition.ENTER_ERASER,
            controller.onStylusPressureSample(0.91f, 245L, enabled = true, threshold = 0.84f, returnToPenOnRelax = true, hasReliableVariablePressure = true)
        )
        assertTrue(controller.isPressureEraserActive)

        // 5. Hysteresis band (0.76f is below 0.84f but above 0.84f - 0.12f = 0.72f) -> stays erasing without flicker
        assertEquals(
            StylusPressureEraserTransition.NONE,
            controller.onStylusPressureSample(0.76f, 280L, enabled = true, threshold = 0.84f, returnToPenOnRelax = true, hasReliableVariablePressure = true)
        )
        assertTrue(controller.isPressureEraserActive)

        // 6. Pen lift -> returns cleanly to pen
        assertEquals(
            StylusPressureEraserTransition.EXIT_TO_PEN,
            controller.onStylusUp(returnToPenOnLift = true)
        )
        assertFalse(controller.isPressureEraserActive)
    }

    // -------------------------------------------------------------------------
    // ISSUE 5: Incremental Add to Knowledge Base (Non-Destructive, Idempotent, Atomic)
    // -------------------------------------------------------------------------

    @Test
    fun issue5_parsePageRangesAndIncrementalKnowledgeBaseAdditionPreservesExistingData() = runBlocking {
        // Page range parser tests
        assertEquals(listOf(36), parseRequestedPageNumbers("36", totalPages = 50))
        assertEquals(listOf(36, 37, 38), parseRequestedPageNumbers("36-38", totalPages = 50))
        assertEquals(listOf(12, 36, 37, 38), parseRequestedPageNumbers("12، 38-36, 999", totalPages = 50))
        assertEquals(listOf(5, 6), parseRequestedPageNumbers("5, 6, 5", totalPages = 50))

        // Build 6-page document; first index pages 1..5 via incremental add, then add missing page 6
        val docId = "doc_inc_kb"
        val subjectId = "subj_bio"
        val pdf = PdfFileEntity(
            id = docId,
            subjectId = subjectId,
            displayName = "Biochemistry_Notes.pdf",
            localPath = "/tmp/bio.pdf",
            pageCount = 6,
            fileSizeBytes = 100_000L,
            sortOrder = 0,
            status = "READY",
            contentHash = "sha256_bio_v1"
        )
        db.studyLocalDao().upsertPdfFile(pdf)
        val pages = (1..6).map { p ->
            PdfPageEntity(
                pdfFileId = docId,
                subjectId = subjectId,
                fileName = pdf.displayName,
                pageNumber = p,
                extractedText = "Biochemistry Chapter $p: Detailed explanation of cellular metabolism, enzymes, ATP synthesis, and molecular pathways on page $p. ".repeat(4),
                ocrProcessed = false,
                hasDiagramOrImage = false,
                pageHash = "hash_p$p"
            )
        }

        val aiCalls = AtomicInteger(0)
        val engine = DocumentIntelligenceEngine(
            dao = db.documentIntelligenceDao(),
            aiService = dummyAiService,
            batchAnalyzerOverride = { _, _, content, _, _ ->
                aiCalls.incrementAndGet()
                val pNum = Regex("""(?:P:|\[PAGE\s+|page\s+)(\d+)""", RegexOption.IGNORE_CASE)
                    .find(content)?.groupValues?.get(1)?.toIntOrNull() ?: 1
                val topicName = if (pNum == 6) "Citric Acid Cycle" else "Glycolysis Pathway"
                """
                {
                  "topics": [
                    {
                      "title": "$topicName",
                      "parentTitle": "",
                      "nodeType": "TOPIC",
                      "summary": "Core coverage from page $pNum",
                      "pageNumbers": [$pNum],
                      "keyConcepts": ["ATP", "NADH"],
                      "equations": [],
                      "definitions": []
                    }
                  ]
                }
                """.trimIndent()
            }
        )

        // Step A: Index pages 1..5
        val initialAdd = engine.addPagesIncrementallyToKnowledgeBase(
            pdfFile = pdf,
            pages = pages,
            requestedPageNumbers = listOf(1, 2, 3, 4, 5),
            language = AppLanguage.AR,
            userSelectedModel = GeminiModelOption.GEMINI_3_8_FLASH
        )
        assertEquals(listOf(1, 2, 3, 4, 5), initialAdd.newlyIndexedPages)
        assertTrue(initialAdd.skippedAlreadyIndexedPages.isEmpty())
        val callsAfterInitial = aiCalls.get()
        assertTrue(callsAfterInitial > 0)

        // Step B: Incrementally add ONLY missing page 6 — pages 1..5 MUST remain intact!
        val addPage6 = engine.addPagesIncrementallyToKnowledgeBase(
            pdfFile = pdf,
            pages = pages,
            requestedPageNumbers = listOf(6),
            language = AppLanguage.AR,
            userSelectedModel = GeminiModelOption.GEMINI_3_8_FLASH
        )
        assertEquals(listOf(6), addPage6.newlyIndexedPages)
        assertTrue(addPage6.failedPages.isEmpty())
        val allTopics = db.documentIntelligenceDao().getTopicsForSubject(subjectId)
        assertTrue("Existing topic from pages 1-5 must be preserved", allTopics.any { it.title.contains("Glycolysis") })
        assertTrue("New topic from page 6 must be added", allTopics.any { it.title.contains("Citric Acid") })
        val checkpoints = db.documentIntelligenceDao().getPageCheckpointsForDocument(docId)
        assertEquals(6, checkpoints.count { it.stage == PageProcessingStage.KNOWLEDGE_INDEXED })

        // Step C: Re-adding already-indexed page 6 is 100% idempotent with ZERO AI calls!
        val callsBeforeDuplicate = aiCalls.get()
        val duplicateAdd = engine.addPagesIncrementallyToKnowledgeBase(
            pdfFile = pdf,
            pages = pages,
            requestedPageNumbers = listOf(6),
            language = AppLanguage.AR,
            userSelectedModel = GeminiModelOption.GEMINI_3_8_FLASH
        )
        assertTrue(duplicateAdd.newlyIndexedPages.isEmpty())
        assertEquals(listOf(6), duplicateAdd.skippedAlreadyIndexedPages)
        assertEquals("Idempotent re-add must make 0 AI calls", callsBeforeDuplicate, aiCalls.get())
    }

    // -------------------------------------------------------------------------
    // ISSUE 6: Deterministic PDF Navigation State Controller (Zero Page Revert)
    // -------------------------------------------------------------------------

    @Test
    fun issue6_pdfNavigationRejectsStaleScrollDuringRapidJumpsResizeAndStylusWriting() {
        val nav = PdfNavigationStateController()
        val opened = nav.onDocumentOpened("doc_1", initialPage = 1, pageCount = 60, nowMs = 1000L)
        assertEquals(1, opened.authoritativePage)

        // Rapid jumps 1 -> 12 -> 37 -> 5
        val jump1 = nav.requestExplicitNavigation("doc_1", 12, pageCount = 60, nowMs = 1050L)
        val jump2 = nav.requestExplicitNavigation("doc_1", 37, pageCount = 60, nowMs = 1100L)
        val jump3 = nav.requestExplicitNavigation("doc_1", 5, pageCount = 60, nowMs = 1150L)
        assertTrue(jump3.sequenceToken > jump2.sequenceToken && jump2.sequenceToken > jump1.sequenceToken)
        assertEquals(5, nav.authoritativePage)

        // Stale passive scroll callbacks from intermediate pages MUST be rejected while pending!
        assertNull("Stale scroll to page 12 must be rejected", nav.onPassiveScrollCandidate("doc_1", 12, nowMs = 1200L))
        assertNull("Stale scroll to page 37 must be rejected", nav.onPassiveScrollCandidate("doc_1", 37, nowMs = 1220L))
        assertEquals(5, nav.authoritativePage)

        // Stale async sync check for superseded tokens MUST return false
        assertFalse(nav.isAsyncSyncStillValid("doc_1", 12, jump1.sequenceToken))
        assertTrue(nav.isAsyncSyncStillValid("doc_1", 5, jump3.sequenceToken))

        // Settle latest programmatic jump + cooldown passes -> passive scroll works again
        assertTrue(nav.confirmProgrammaticSettled(jump3.sequenceToken, nowMs = 1300L))
        val userScrolled = nav.onPassiveScrollCandidate("doc_1", 6, nowMs = 2000L)
        assertEquals(6, userScrolled)

        // Layout split-screen resize lock rejects accidental page jumps
        nav.setResizeInProgress(true, nowMs = 2100L)
        assertNull("Scroll during split resize must be rejected", nav.onPassiveScrollCandidate("doc_1", 9, nowMs = 2150L))
        assertEquals(6, nav.authoritativePage)
        nav.setResizeInProgress(false, nowMs = 2200L)

        // Stylus writing lock rejects accidental page jumps near edges
        nav.setStylusWritingActive(true, nowMs = 3000L)
        assertNull("Scroll during stylus writing must be rejected", nav.onPassiveScrollCandidate("doc_1", 7, nowMs = 3050L))
        assertEquals(6, nav.authoritativePage)
        nav.setStylusWritingActive(false, nowMs = 3100L)
    }

    // -------------------------------------------------------------------------
    // PROMPT 2: Room v12->v13 Non-Destructive Migration, Retry Policy, Force-Stop Reconciliation & DAO
    // -------------------------------------------------------------------------

    @Test
    fun prompt2_roomMigration12To13PreservesExistingDataAndCreatesBackgroundTasksTable() {
        val dbFile = File(context.cacheDir, "migration_12_13_test_${System.nanoTime()}.db")
        if (dbFile.exists()) dbFile.delete()

        val sqliteDb = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        try {
            // Seed representative v12 tables + user data BEFORE migration
            sqliteDb.execSQL(
                "CREATE TABLE IF NOT EXISTS local_subjects (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL)"
            )
            sqliteDb.execSQL(
                "INSERT INTO local_subjects (id, title) VALUES ('subj_existing', 'Neuroanatomy')"
            )

            // Execute exact MIGRATION_12_13_STATEMENTS
            StudyLocalDatabase.MIGRATION_12_13_STATEMENTS.forEach { sql ->
                sqliteDb.execSQL(sql)
            }

            // Verify existing v12 row survived untouched
            sqliteDb.rawQuery("SELECT title FROM local_subjects WHERE id = 'subj_existing'", null).use { cursor ->
                assertTrue("Pre-existing subject row must survive migration", cursor.moveToFirst())
                assertEquals("Neuroanatomy", cursor.getString(0))
            }

            // Verify background_tasks table is queryable and writable
            sqliteDb.execSQL(
                """
                INSERT INTO background_tasks (
                    taskId, uniqueWorkKey, taskType, ownerUserId, subjectId, documentId,
                    documentName, titleAr, titleEn, pageRangeCsv, payloadJson, status,
                    currentStage, progressFraction, completedItems, totalItems,
                    startedAtMillis, updatedAtMillis, errorMessage, retryCount, maxRetries,
                    canCancel, canRetry, canResume, resultReferenceId, partialOutputPreview,
                    isDismissedFromBanner
                ) VALUES (
                    't1', 'k1', 'KNOWLEDGE_MAP_INDEX', 'local_guest', 'subj_existing', 'doc1',
                    'Lecture1.pdf', 'خريطة', 'Map', '', '{}', 'QUEUED',
                    'Queued', 0.0, 0, 10, 1000, 1000, '', 0, 3, 1, 0, 0, '', '', 0
                )
                """.trimIndent()
            )
            sqliteDb.rawQuery("SELECT COUNT(*) FROM background_tasks", null).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1, cursor.getInt(0))
            }
        } finally {
            sqliteDb.close()
            dbFile.delete()
        }
    }

    @Test
    fun prompt2_retryPolicyClassifiesTransientVsFatalAndPreventsInfiniteLoops() {
        assertEquals(
            BackgroundRetryDecision.RETRY_BACKOFF,
            BackgroundTaskCoordinator.classifyErrorForRetry("SocketTimeoutException: timed out", retryCount = 0, maxRetries = 3)
        )
        assertEquals(
            BackgroundRetryDecision.RETRY_BACKOFF,
            BackgroundTaskCoordinator.classifyErrorForRetry("HTTP 503 Service Unavailable", retryCount = 2, maxRetries = 3)
        )
        assertEquals(
            "Must stop retrying once retryCount >= maxRetries",
            BackgroundRetryDecision.FAIL_TERMINAL,
            BackgroundTaskCoordinator.classifyErrorForRetry("SocketTimeoutException: timed out", retryCount = 3, maxRetries = 3)
        )
        assertEquals(
            "Invalid API key must fail immediately without retry loop",
            BackgroundRetryDecision.FAIL_TERMINAL,
            BackgroundTaskCoordinator.classifyErrorForRetry("401 Unauthorized: API_KEY_INVALID", retryCount = 0, maxRetries = 3)
        )
        assertEquals(
            "Quota exhaustion must fail immediately without retry loop",
            BackgroundRetryDecision.FAIL_TERMINAL,
            BackgroundTaskCoordinator.classifyErrorForRetry("RESOURCE_EXHAUSTED daily quota exceeded", retryCount = 0, maxRetries = 3)
        )
        assertEquals(
            "Missing local PDF file must fail immediately",
            BackgroundRetryDecision.FAIL_TERMINAL,
            BackgroundTaskCoordinator.classifyErrorForRetry("Source document file is missing on disk.", retryCount = 0, maxRetries = 3)
        )
    }

    @Test
    fun prompt2_forceStopReconciliationAndBackgroundTaskDaoAccountIsolation() = runBlocking {
        val now = 1_000_000L
        val aliveTask = BackgroundTaskEntity(
            taskId = "task_alive",
            uniqueWorkKey = "u1|KNOWLEDGE_MAP_INDEX|s1|d1|resume",
            taskType = BackgroundTaskType.KNOWLEDGE_MAP_INDEX,
            ownerUserId = "u1",
            status = BackgroundTaskStatus.RUNNING,
            updatedAtMillis = now - 60_000L
        )
        val forceStoppedTask = BackgroundTaskEntity(
            taskId = "task_killed",
            uniqueWorkKey = "u1|INCREMENTAL_KB_PAGES|s1|d1|36,37",
            taskType = BackgroundTaskType.INCREMENTAL_KB_PAGES,
            ownerUserId = "u1",
            status = BackgroundTaskStatus.RUNNING,
            updatedAtMillis = now - 60_000L
        )

        val updates = BackgroundTaskCoordinator.reconcileStaleTasks(
            activeDbTasks = listOf(aliveTask, forceStoppedTask),
            workStatesByUniqueKey = mapOf(
                aliveTask.uniqueWorkKey to WorkInfo.State.RUNNING,
                forceStoppedTask.uniqueWorkKey to null // Force Stop wipes WorkManager schedule
            ),
            nowMillis = now
        )
        assertEquals("Only the Force-Stopped task must be reconciled", 1, updates.size)
        val reconciled = updates.first()
        assertEquals("task_killed", reconciled.taskId)
        assertEquals(BackgroundTaskStatus.FAILED, reconciled.status)
        assertTrue("Reconciled Force-Stopped task must offer Resume", reconciled.canResume)
        assertTrue("Reconciled Force-Stopped task must offer Retry", reconciled.canRetry)
        assertFalse(reconciled.canCancel)

        // Verify BackgroundTaskDao deduplication, dismiss safety, and ownerUserId isolation
        val taskDao = db.backgroundTaskDao()
        val guestTask = BackgroundTaskEntity(
            taskId = "guest_t1",
            uniqueWorkKey = "local_guest|DOCUMENT_OCR|s1|d1|page_5",
            taskType = BackgroundTaskType.DOCUMENT_OCR,
            ownerUserId = "local_guest",
            status = BackgroundTaskStatus.RUNNING
        )
        val userTask = BackgroundTaskEntity(
            taskId = "google_t1",
            uniqueWorkKey = "google_uid_99|DOCUMENT_OCR|s1|d1|page_5",
            taskType = BackgroundTaskType.DOCUMENT_OCR,
            ownerUserId = "google_uid_99",
            status = BackgroundTaskStatus.RUNNING
        )
        taskDao.upsertTask(guestTask)
        taskDao.upsertTask(userTask)

        assertEquals(1, taskDao.getTasksForOwner("local_guest").size)
        assertEquals("guest_t1", taskDao.getActiveTaskByUniqueKey("local_guest", guestTask.uniqueWorkKey)?.taskId)
        assertNull("Account isolation must prevent cross-user lookup", taskDao.getActiveTaskByUniqueKey("google_uid_99", guestTask.uniqueWorkKey))

        // Dismissing from banner MUST NEVER cancel active status!
        taskDao.dismissTaskFromBanner("guest_t1")
        val afterDismiss = taskDao.getTaskById("guest_t1")
        assertEquals(BackgroundTaskStatus.RUNNING, afterDismiss?.status)
        assertEquals(true, afterDismiss?.isDismissedFromBanner)
    }
}
