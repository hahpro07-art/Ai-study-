package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.view.MotionEvent
import androidx.compose.ui.input.pointer.PointerType
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.KnowledgeBasePositionEntity
import com.example.data.local.PdfReadingPositionEntity
import com.example.data.local.ReadingPositionRepository
import com.example.data.local.ReadingPositionRestoreGuard
import com.example.data.local.ReadingPositionValidator
import com.example.data.local.StudyLocalDatabase
import com.example.data.local.TopicReadingPositionEntity
import com.example.domain.pdf.PdfInputSourcePolicy
import com.example.domain.pdf.PdfPageTextLayer
import com.example.domain.pdf.PdfPointerKind
import com.example.domain.pdf.PdfTextLine
import com.example.domain.pdf.PdfTextNormalizedRect
import com.example.domain.pdf.PdfTextSelectionEngine
import com.example.domain.pdf.PdfTextWord
import com.example.domain.pdf.PdfInteractionMode
import com.example.domain.pdf.TextSelectionGranularity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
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

/**
 * Comprehensive verification suite covering all 11 required scenarios for:
 * 1. Independent Offline-First Reading Position Persistence (PDF Reader, Knowledge Base, Per-Topic)
 * 2. Strict Finger vs Stylus (M-Pencil) Input Separation & Finger-Only PDF Text Selection Engine
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ReadingPositionAndInputSeparationTest {

    private fun buildInMemoryDb(): StudyLocalDatabase {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return Room.inMemoryDatabaseBuilder(context, StudyLocalDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    private fun buildSampleBilingualPageLayer(
        docId: String = "doc_bio",
        pageNumber: Int = 5
    ): PdfPageTextLayer {
        val words = listOf(
            // Paragraph 0, Line 0 (Sentence 1)
            PdfTextWord(0, 0, 0, "Mitochondria", PdfTextNormalizedRect(0.08f, 0.10f, 0.28f, 0.14f), false),
            PdfTextWord(1, 0, 0, "generate", PdfTextNormalizedRect(0.30f, 0.10f, 0.46f, 0.14f), false),
            PdfTextWord(2, 0, 0, "ATP", PdfTextNormalizedRect(0.48f, 0.10f, 0.56f, 0.14f), false),
            PdfTextWord(3, 0, 0, "energy.", PdfTextNormalizedRect(0.58f, 0.10f, 0.72f, 0.14f), false),
            // Paragraph 0, Line 1 (Sentence 2)
            PdfTextWord(4, 1, 0, "They", PdfTextNormalizedRect(0.08f, 0.16f, 0.18f, 0.20f), false),
            PdfTextWord(5, 1, 0, "possess", PdfTextNormalizedRect(0.20f, 0.16f, 0.34f, 0.20f), false),
            PdfTextWord(6, 1, 0, "double", PdfTextNormalizedRect(0.36f, 0.16f, 0.49f, 0.20f), false),
            PdfTextWord(7, 1, 0, "membranes.", PdfTextNormalizedRect(0.51f, 0.16f, 0.72f, 0.20f), false),
            // Paragraph 1, Line 2 (Arabic RTL sentence)
            PdfTextWord(8, 2, 1, "الخلية", PdfTextNormalizedRect(0.70f, 0.30f, 0.90f, 0.35f), true),
            PdfTextWord(9, 2, 1, "تنتج", PdfTextNormalizedRect(0.52f, 0.30f, 0.68f, 0.35f), true),
            PdfTextWord(10, 2, 1, "الطاقة.", PdfTextNormalizedRect(0.30f, 0.30f, 0.50f, 0.35f), true)
        )
        val lines = listOf(
            PdfTextLine(0, 0, 0, 3, PdfTextNormalizedRect(0.08f, 0.10f, 0.72f, 0.14f), false),
            PdfTextLine(1, 0, 4, 7, PdfTextNormalizedRect(0.08f, 0.16f, 0.72f, 0.20f), false),
            PdfTextLine(2, 1, 8, 10, PdfTextNormalizedRect(0.30f, 0.30f, 0.90f, 0.35f), true)
        )
        return PdfPageTextLayer(docId, pageNumber, words, lines, isApproximateFallback = false)
    }

    // 1. Open PDF -> move to page 5 -> exit -> reopen -> restores page 5
    @Test
    fun scenario1_pdfSavesPage5AndRestoresOnReopen() = runBlocking {
        val db = buildInMemoryDb()
        try {
            val repo = ReadingPositionRepository(db.readingPositionDao(), db.studyLocalDao(), Dispatchers.Unconfined)
            repo.savePdfPositionImmediately(
                PdfReadingPositionEntity(
                    documentId = "bio_pdf",
                    subjectId = "subj_med",
                    pageNumber = 5,
                    visiblePageNumber = 5,
                    scrollOffsetPx = 310,
                    scrollOffsetFraction = 0.28f,
                    zoomScale = 1.65f,
                    panOffsetX = -42f,
                    panOffsetY = 0f,
                    lastReadAtMillis = 1_700_000_005_000L
                ),
                currentPageCount = 30
            )

            // Reopen file with fresh read from Room
            val restored = repo.getPdfPosition("bio_pdf", currentPageCount = 30)
            assertNotNull(restored)
            assertEquals(5, restored!!.pageNumber)
            assertEquals(5, restored.visiblePageNumber)
            assertEquals(310, restored.scrollOffsetPx)
            assertEquals(0.28f, restored.scrollOffsetFraction, 0.001f)
            assertEquals(1.65f, restored.zoomScale, 0.001f)
            assertEquals(-42f, restored.panOffsetX, 0.01f)
        } finally {
            db.close()
        }
    }

    // 2. Open two (and three) different PDFs -> each maintains its own independent position
    @Test
    fun scenario2_multiplePdfsPersistIndependentPositionsWithoutMixing() = runBlocking {
        val db = buildInMemoryDb()
        try {
            val repo = ReadingPositionRepository(db.readingPositionDao(), db.studyLocalDao(), Dispatchers.Unconfined)
            // Biology.pdf -> page 5, Chemistry.pdf -> page 12, Histology.pdf -> page 8
            repo.scheduleSavePdfPosition(
                PdfReadingPositionEntity("doc_biology", "subj_1", pageNumber = 5, visiblePageNumber = 5, zoomScale = 1.3f),
                currentPageCount = 20,
                debounceMs = 5_000L
            )
            repo.scheduleSavePdfPosition(
                PdfReadingPositionEntity("doc_chemistry", "subj_1", pageNumber = 12, visiblePageNumber = 12, zoomScale = 2.0f),
                currentPageCount = 40,
                debounceMs = 5_000L
            )
            repo.scheduleSavePdfPosition(
                PdfReadingPositionEntity("doc_histology", "subj_1", pageNumber = 8, visiblePageNumber = 8, zoomScale = 1.5f),
                currentPageCount = 25,
                debounceMs = 5_000L
            )
            // Fast flush simulating rapid File A -> File B -> File C switch & app pause
            repo.flushAllPending()

            val bio = repo.getPdfPosition("doc_biology", currentPageCount = 20)!!
            val chem = repo.getPdfPosition("doc_chemistry", currentPageCount = 40)!!
            val hist = repo.getPdfPosition("doc_histology", currentPageCount = 25)!!

            assertEquals(5, bio.pageNumber)
            assertEquals(1.3f, bio.zoomScale, 0.001f)
            assertEquals(12, chem.pageNumber)
            assertEquals(2.0f, chem.zoomScale, 0.001f)
            assertEquals(8, hist.pageNumber)
            assertEquals(1.5f, hist.zoomScale, 0.001f)
        } finally {
            db.close()
        }
    }

    // 3. Full app close & reopen (file-backed Room DB closed & reopened from SQLite on disk)
    @Test
    fun scenario3_pdfPositionSurvivesFullAppRestartOffline() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = File(context.cacheDir, "reading_pos_restart_test_${System.nanoTime()}.db")
        try {
            // Session 1: save & flush on pause/stop, then destroy Room instance (app process killed)
            val db1 = Room.databaseBuilder(context, StudyLocalDatabase::class.java, dbFile.absolutePath)
                .allowMainThreadQueries()
                .build()
            val repo1 = ReadingPositionRepository(db1.readingPositionDao(), db1.studyLocalDao(), Dispatchers.Unconfined)
            repo1.scheduleSavePdfPosition(
                PdfReadingPositionEntity(
                    documentId = "doc_anatomy",
                    subjectId = "subj_anatomy",
                    pageNumber = 17,
                    visiblePageNumber = 17,
                    scrollOffsetPx = 540,
                    scrollOffsetFraction = 0.44f,
                    zoomScale = 2.15f,
                    panOffsetX = 95f
                ),
                currentPageCount = 60,
                debounceMs = 10_000L
            )
            // Simulates Activity.onPause / onStop flush before process termination
            repo1.flushAllPending()
            db1.close()

            // Session 2: brand new Room DB instance & repository after cold restart
            val db2 = Room.databaseBuilder(context, StudyLocalDatabase::class.java, dbFile.absolutePath)
                .allowMainThreadQueries()
                .build()
            try {
                val repo2 = ReadingPositionRepository(db2.readingPositionDao(), db2.studyLocalDao(), Dispatchers.Unconfined)
                val restored = repo2.getPdfPosition("doc_anatomy", currentPageCount = 60)
                assertNotNull("Reading position MUST survive full app restart", restored)
                assertEquals(17, restored!!.pageNumber)
                assertEquals(540, restored.scrollOffsetPx)
                assertEquals(0.44f, restored.scrollOffsetFraction, 0.001f)
                assertEquals(2.15f, restored.zoomScale, 0.001f)
                assertEquals(95f, restored.panOffsetX, 0.01f)
            } finally {
                db2.close()
            }
        } finally {
            dbFile.delete()
            File(dbFile.absolutePath + "-wal").delete()
            File(dbFile.absolutePath + "-shm").delete()
        }
    }

    // Schema v14 -> v15 Migration Verification (zero data loss + automatic backfill from pdf_files.lastReadPage)
    @Test
    fun migration14To15CreatesReadingPositionTablesAndBackfillsPdfPages() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = File(context.cacheDir, "migration_14_15_test_${System.nanoTime()}.db")
        try {
            val rawDb = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
            rawDb.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `pdf_files` (
                    `id` TEXT NOT NULL PRIMARY KEY,
                    `subjectId` TEXT NOT NULL,
                    `displayName` TEXT NOT NULL,
                    `localPath` TEXT NOT NULL,
                    `pageCount` INTEGER NOT NULL,
                    `lastReadPage` INTEGER NOT NULL,
                    `addedAtMillis` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            rawDb.execSQL(
                """
                INSERT INTO `pdf_files` VALUES
                ('pdf_bio', 'subj_1', 'Biology.pdf', '/tmp/bio.pdf', 30, 5, 1700000100000),
                ('pdf_chem', 'subj_1', 'Chemistry.pdf', '/tmp/chem.pdf', 40, 12, 1700000200000)
                """.trimIndent()
            )
            rawDb.close()

            val helper = FrameworkSQLiteOpenHelperFactory().create(
                androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
                    .name(dbFile.absolutePath)
                    .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(15) {
                        override fun onCreate(db: SupportSQLiteDatabase) = Unit
                        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                    })
                    .build()
            )
            val writable = helper.writableDatabase
            StudyLocalDatabase.MIGRATION_14_15.migrate(writable)

            writable.query("SELECT documentId, subjectId, pageNumber, zoomScale FROM pdf_reading_positions ORDER BY documentId").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("pdf_bio", c.getString(0))
                assertEquals("subj_1", c.getString(1))
                assertEquals(5, c.getInt(2))
                assertEquals(1.0f, c.getFloat(3), 0.001f)

                assertTrue(c.moveToNext())
                assertEquals("pdf_chem", c.getString(0))
                assertEquals(12, c.getInt(2))
            }

            // Confirm kb_reading_positions and topic_reading_positions tables exist & accept writes
            writable.execSQL(
                "INSERT INTO kb_reading_positions VALUES ('kb::subj_1::pdf_bio', 'subj_1', 'pdf_bio', 'MAP', 2, 7, 120, 't1', 'e1', 1.0, 1700000300000)"
            )
            writable.execSQL(
                "INSERT INTO topic_reading_positions VALUES ('topic::pdf_bio::t1', 'subj_1', 'pdf_bio', 't1', 'e1', 9, 84, 0.62, 'sec_3', 'ATP Cycle', 3, 1.0, 1700000400000)"
            )
            writable.query("SELECT listPageNumber, firstVisibleItemIndex, lastOpenedTopicId FROM kb_reading_positions WHERE scopeKey = 'kb::subj_1::pdf_bio'").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(2, c.getInt(0))
                assertEquals(7, c.getInt(1))
                assertEquals("t1", c.getString(2))
            }
            writable.query("SELECT firstVisibleItemIndex, sectionId, scrollProgressFraction FROM topic_reading_positions WHERE topicKey = 'topic::pdf_bio::t1'").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(9, c.getInt(0))
                assertEquals("sec_3", c.getString(1))
                assertEquals(0.62f, c.getFloat(2), 0.001f)
            }
            helper.close()
        } finally {
            dbFile.delete()
        }
    }

    // 4. Restore Knowledge Base page & list scroll position after exit
    @Test
    fun scenario4_knowledgeBaseListPageAndScrollRestoredIndependently() = runBlocking {
        val db = buildInMemoryDb()
        try {
            val repo = ReadingPositionRepository(db.readingPositionDao(), db.studyLocalDao(), Dispatchers.Unconfined)
            val bioScope = KnowledgeBasePositionEntity.buildScopeKey("subj_1", "doc_bio")
            val chemScope = KnowledgeBasePositionEntity.buildScopeKey("subj_1", "doc_chem")

            repo.saveKbPositionImmediately(
                KnowledgeBasePositionEntity(
                    scopeKey = bioScope,
                    subjectId = "subj_1",
                    documentId = "doc_bio",
                    subTabKey = "MAP",
                    listPageNumber = ReadingPositionValidator.computeKbLogicalPage(11),
                    firstVisibleItemIndex = 11,
                    firstVisibleItemScrollOffset = 215,
                    lastOpenedTopicId = "topic_mitosis",
                    lastOpenedExplanationId = "exp_mitosis"
                )
            )
            repo.saveKbPositionImmediately(
                KnowledgeBasePositionEntity(
                    scopeKey = chemScope,
                    subjectId = "subj_1",
                    documentId = "doc_chem",
                    subTabKey = "COVERAGE",
                    listPageNumber = 1,
                    firstVisibleItemIndex = 3,
                    firstVisibleItemScrollOffset = 48,
                    lastOpenedTopicId = "topic_bonding",
                    lastOpenedExplanationId = "exp_bonding"
                )
            )

            val restoredBio = repo.getKbPosition("subj_1", "doc_bio")!!
            val restoredChem = repo.getKbPosition("subj_1", "doc_chem")!!

            assertEquals("MAP", restoredBio.subTabKey)
            assertEquals(3, restoredBio.listPageNumber) // 11 / 5 + 1 = 3
            assertEquals(11, restoredBio.firstVisibleItemIndex)
            assertEquals(215, restoredBio.firstVisibleItemScrollOffset)
            assertEquals("topic_mitosis", restoredBio.lastOpenedTopicId)
            assertEquals("exp_mitosis", restoredBio.lastOpenedExplanationId)

            assertEquals("COVERAGE", restoredChem.subTabKey)
            assertEquals(3, restoredChem.firstVisibleItemIndex)
            assertEquals("topic_bonding", restoredChem.lastOpenedTopicId)
        } finally {
            db.close()
        }
    }

    // 5 & 6. Restore per-Topic reading position AND keep multiple topics strictly independent
    @Test
    fun scenario5And6_multipleTopicsPersistAndRestoreIndependentReadingPositions() = runBlocking {
        val db = buildInMemoryDb()
        try {
            val repo = ReadingPositionRepository(db.readingPositionDao(), db.studyLocalDao(), Dispatchers.Unconfined)
            val keyA = TopicReadingPositionEntity.buildTopicKey("doc_bio", "topic_a", "exp_a")
            val keyB = TopicReadingPositionEntity.buildTopicKey("doc_bio", "topic_b", "exp_b")

            repo.saveTopicPositionImmediately(
                TopicReadingPositionEntity(
                    topicKey = keyA,
                    subjectId = "subj_1",
                    documentId = "doc_bio",
                    topicId = "topic_a",
                    explanationId = "exp_a",
                    firstVisibleItemIndex = 14,
                    firstVisibleItemScrollOffset = 180,
                    scrollProgressFraction = 0.72f,
                    sectionId = "sec_mechanism",
                    sectionTitle = "Oxidative Phosphorylation",
                    sectionIndex = 4
                )
            )
            repo.saveTopicPositionImmediately(
                TopicReadingPositionEntity(
                    topicKey = keyB,
                    subjectId = "subj_1",
                    documentId = "doc_bio",
                    topicId = "topic_b",
                    explanationId = "exp_b",
                    firstVisibleItemIndex = 5,
                    firstVisibleItemScrollOffset = 64,
                    scrollProgressFraction = 0.25f,
                    sectionId = "sec_intro",
                    sectionTitle = "Cell Membrane Structure",
                    sectionIndex = 1
                )
            )

            // Re-open Topic A and Topic B independently
            val restoredA = repo.getTopicPosition("doc_bio", "topic_a", "exp_a")!!
            val restoredB = repo.getTopicPosition("doc_bio", "topic_b", "exp_b")!!

            assertEquals(14, restoredA.firstVisibleItemIndex)
            assertEquals(180, restoredA.firstVisibleItemScrollOffset)
            assertEquals(0.72f, restoredA.scrollProgressFraction, 0.001f)
            assertEquals("sec_mechanism", restoredA.sectionId)
            assertEquals(4, restoredA.sectionIndex)

            assertEquals(5, restoredB.firstVisibleItemIndex)
            assertEquals(64, restoredB.firstVisibleItemScrollOffset)
            assertEquals(0.25f, restoredB.scrollProgressFraction, 0.001f)
            assertEquals("sec_intro", restoredB.sectionId)
            assertEquals(1, restoredB.sectionIndex)
        } finally {
            db.close()
        }
    }

    // 7. Finger long-press text selection: word, sentence, paragraph, handle drag, Arabic & English copy, search
    @Test
    fun scenario7_fingerTextSelectionSupportsWordSentenceParagraphHandlesCopyAndSearch() {
        // Verify Finger is authorized to trigger text selection & drag handles
        val fingerKind = PdfInputSourcePolicy.fromMotionEventToolType(MotionEvent.TOOL_TYPE_FINGER)
        assertEquals(PdfPointerKind.FINGER, fingerKind)
        assertTrue(PdfInputSourcePolicy.canTriggerTextSelection(fingerKind, PdfInteractionMode.READ))
        assertTrue(PdfInputSourcePolicy.canTriggerTextSelection(fingerKind, PdfInteractionMode.PEN))
        assertTrue(PdfInputSourcePolicy.canDragSelectionHandle(fingerKind))

        val layer = buildSampleBilingualPageLayer()

        // Long press on word "ATP" (center ~ 0.52, 0.12)
        val wordSel = PdfTextSelectionEngine.selectAtPoint(layer, normX = 0.52f, normY = 0.12f)
        assertNotNull(wordSel)
        assertEquals("ATP", wordSel!!.selectedText)
        assertEquals(TextSelectionGranularity.WORD, wordSel.granularity)
        assertEquals(1, wordSel.lineRects.size)

        // Expand to Sentence -> "Mitochondria generate ATP energy."
        val sentenceSel = PdfTextSelectionEngine.expandToSentence(layer, wordSel)
        assertEquals("Mitochondria generate ATP energy.", sentenceSel.selectedText)
        assertEquals(TextSelectionGranularity.SENTENCE, sentenceSel.granularity)

        // Expand to Paragraph -> includes Line 0 + Line 1 (two merged lineRects)
        val paraSel = PdfTextSelectionEngine.expandToParagraph(layer, sentenceSel)
        assertEquals(
            "Mitochondria generate ATP energy.\nThey possess double membranes.",
            paraSel.selectedText
        )
        assertEquals(TextSelectionGranularity.PARAGRAPH, paraSel.granularity)
        assertEquals(2, paraSel.lineRects.size)

        // Drag End Handle forward from "ATP" to "possess" (center ~ 0.27, 0.18)
        val dragged = PdfTextSelectionEngine.updateSelectionHandle(
            layer = layer,
            current = wordSel,
            isStartHandle = false,
            normX = 0.27f,
            normY = 0.18f
        )
        assertEquals(2, dragged.startWordIndex)
        assertEquals(5, dragged.endWordIndex)
        assertEquals("ATP energy.\nThey possess", dragged.selectedText)

        // Arabic RTL long-press & sentence expansion preserves natural Arabic reading order
        val arabicWord = PdfTextSelectionEngine.selectAtPoint(layer, normX = 0.60f, normY = 0.32f)
        assertNotNull(arabicWord)
        assertEquals("تنتج", arabicWord!!.selectedText)
        assertTrue(arabicWord.isRtl)
        val arabicSentence = PdfTextSelectionEngine.expandToSentence(layer, arabicWord)
        assertEquals("الخلية تنتج الطاقة.", arabicSentence.selectedText)

        // In-document search finds pages & snippets
        val matches = PdfTextSelectionEngine.searchInDocumentPages(
            query = "mitochondria",
            pages = listOf(
                1 to "Introduction to cell biology.",
                5 to "Mitochondria generate ATP energy inside eukaryotic cells.",
                9 to "Summary: mitochondria and chloroplasts."
            )
        )
        assertEquals(2, matches.size)
        assertEquals(5, matches[0].pageNumber)
        assertEquals(9, matches[1].pageNumber)
    }

    // 8. Stylus / M-Pencil attempting to trigger text selection or drag handles -> STRICTLY REJECTED
    @Test
    fun scenario8_stylusAndEraserStrictlyBlockedFromTextSelectionAndHandles() {
        val stylusFromMotion = PdfInputSourcePolicy.fromMotionEventToolType(MotionEvent.TOOL_TYPE_STYLUS)
        val eraserFromMotion = PdfInputSourcePolicy.fromMotionEventToolType(MotionEvent.TOOL_TYPE_ERASER)
        val stylusFromCompose = PdfInputSourcePolicy.fromComposePointerType(PointerType.Stylus)
        val eraserFromCompose = PdfInputSourcePolicy.fromComposePointerType(PointerType.Eraser)

        listOf(stylusFromMotion, eraserFromMotion, stylusFromCompose, eraserFromCompose).forEach { kind ->
            assertFalse("Stylus/Eraser MUST NEVER trigger text selection in READ mode", PdfInputSourcePolicy.canTriggerTextSelection(kind, PdfInteractionMode.READ))
            assertFalse("Stylus/Eraser MUST NEVER trigger text selection in PEN mode", PdfInputSourcePolicy.canTriggerTextSelection(kind, PdfInteractionMode.PEN))
            assertFalse("Stylus/Eraser MUST NEVER drag text selection handles", PdfInputSourcePolicy.canDragSelectionHandle(kind))
            assertTrue("Stylus contact MUST dismiss any active text selection", PdfInputSourcePolicy.shouldDismissTextSelectionOnPointerDown(kind))
        }
    }

    // 9 & 10. Stylus handwriting works without text selection interference; Finger NEVER draws in Pen mode; Alternating Finger & Stylus cleanly
    @Test
    fun scenario9And10_stylusHandwritingSeparatedFromFingerAndAlternatesCleanly() {
        val stylus = PdfPointerKind.STYLUS
        val eraser = PdfPointerKind.ERASER
        val finger = PdfPointerKind.FINGER

        // Stylus & Eraser ALWAYS draw/erase in both PEN and READ modes (instant stylus ink)
        assertTrue(PdfInputSourcePolicy.canDrawHandwriting(stylus, PdfInteractionMode.PEN))
        assertTrue(PdfInputSourcePolicy.canDrawHandwriting(stylus, PdfInteractionMode.READ))
        assertTrue(PdfInputSourcePolicy.canDrawHandwriting(eraser, PdfInteractionMode.PEN))
        assertTrue(PdfInputSourcePolicy.canDrawHandwriting(eraser, PdfInteractionMode.READ))

        // CRITICAL USER RULE: Finger MUST NEVER draw handwriting when PEN mode is active!
        assertFalse("Finger MUST NEVER draw handwriting in PEN mode", PdfInputSourcePolicy.canDrawHandwriting(finger, PdfInteractionMode.PEN))
        assertFalse("Finger MUST NEVER draw handwriting in READ mode", PdfInputSourcePolicy.canDrawHandwriting(finger, PdfInteractionMode.READ))

        // Alternating sequence:
        // Step A: Finger scrolls in PEN mode -> allowed
        assertTrue(PdfInputSourcePolicy.shouldAllowFingerScroll(finger, PdfInteractionMode.PEN, isDraggingSelectionHandle = false))
        // Step B: Finger long-presses & drags selection handle -> scroll pauses cleanly while dragging handle
        assertTrue(PdfInputSourcePolicy.canTriggerTextSelection(finger, PdfInteractionMode.PEN))
        assertFalse(PdfInputSourcePolicy.shouldAllowFingerScroll(finger, PdfInteractionMode.PEN, isDraggingSelectionHandle = true))
        // Step C: M-Pencil touches screen -> immediately dismisses selection, writes ink, never scrolls, never selects text
        assertTrue(PdfInputSourcePolicy.shouldDismissTextSelectionOnPointerDown(stylus))
        assertTrue(PdfInputSourcePolicy.canDrawHandwriting(stylus, PdfInteractionMode.PEN))
        assertFalse(PdfInputSourcePolicy.shouldAllowFingerScroll(stylus, PdfInteractionMode.PEN, isDraggingSelectionHandle = false))
        assertFalse(PdfInputSourcePolicy.canTriggerTextSelection(stylus, PdfInteractionMode.PEN))
        // Step D: M-Pencil lifts, Finger resumes scrolling smoothly
        assertTrue(PdfInputSourcePolicy.shouldAllowFingerScroll(finger, PdfInteractionMode.PEN, isDraggingSelectionHandle = false))
    }

    // 11. Zoom + Scroll restoration + Page Count Shrinkage Clamping + Restore Race Guard
    @Test
    fun scenario11_zoomScrollRestorationClampingAndRestoreGuardPreventRaceConditions() {
        // 1. Page count shrinkage clamps safely to nearest valid page & resets stale offset
        val overflowed = PdfReadingPositionEntity(
            documentId = "doc_edited",
            subjectId = "subj_1",
            pageNumber = 25,
            visiblePageNumber = 25,
            scrollOffsetPx = 620,
            scrollOffsetFraction = 0.55f,
            zoomScale = 5.5f, // out of bounds -> clamped to MAX_ZOOM (4.0f)
            panOffsetX = -120f
        )
        val clamped = ReadingPositionValidator.clampPdfPosition(overflowed, currentPageCount = 12)
        assertEquals(12, clamped.pageNumber)
        assertEquals(12, clamped.visiblePageNumber)
        assertEquals(0, clamped.scrollOffsetPx)
        assertEquals(0f, clamped.scrollOffsetFraction, 0.0001f)
        assertEquals(ReadingPositionValidator.MAX_ZOOM, clamped.zoomScale, 0.0001f)

        // 2. Valid zoom & scroll fraction resolves exact pixel offset for zoomed page height
        val zoomedPos = PdfReadingPositionEntity(
            documentId = "doc_zoom",
            subjectId = "subj_1",
            pageNumber = 6,
            visiblePageNumber = 6,
            scrollOffsetPx = 400,
            scrollOffsetFraction = 0.35f,
            zoomScale = 2.0f,
            panOffsetX = 80f
        )
        val resolvedPx = ReadingPositionValidator.resolveVerticalScrollOffsetPx(
            saved = zoomedPos,
            zoomedPageHeightPx = 2000f
        )
        assertEquals(700, resolvedPx) // 0.35 * 2000px = 700px

        // 3. ReadingPositionRestoreGuard blocks premature default-page saves & stale fast-switch restores
        val guard = ReadingPositionRestoreGuard()
        val genA = guard.beginRestore("file_A")
        assertTrue(guard.isRestoring("file_A"))
        assertFalse("Must NOT save default page 1 while restore is still running", guard.canPersistUpdate("file_A", nowMs = 1000L))

        // Fast switch to File B before File A finishes restoring!
        val genB = guard.beginRestore("file_B")
        assertFalse("Stale File A restore generation MUST be rejected", guard.isGenerationCurrent("file_A", genA))
        assertFalse("Stale File A completion MUST fail", guard.markRestoreCompleted("file_A", genA, nowMs = 1100L))
        assertTrue(guard.isGenerationCurrent("file_B", genB))

        // Complete File B restore -> still blocked briefly during settle window, then enabled!
        assertTrue(guard.markRestoreCompleted("file_B", genB, nowMs = 1200L))
        assertFalse("Post-restore echo blocked during settle window", guard.canPersistUpdate("file_B", nowMs = 1250L))
        assertTrue("User scroll allowed after settle window", guard.canPersistUpdate("file_B", nowMs = 1400L))
        assertFalse("Wrong document key still rejected", guard.canPersistUpdate("file_A", nowMs = 1400L))

        // Verify fallback plain-text layer works when a scanned PDF has OCR text only
        val ocrLayer = PdfTextSelectionEngine.buildFallbackLayerFromPlainText(
            documentId = "doc_scanned",
            pageNumber = 2,
            plainText = "Histology studies microscopic tissue.\nالنسيج الطلائي يغطي الأسطح."
        )
        assertFalse(ocrLayer.isEmpty)
        assertEquals(2, ocrLayer.lines.size)
        assertNull(PdfTextSelectionEngine.hitTestWord(ocrLayer, normX = 0.99f, normY = 0.99f, maxDistance = 0.01f))
    }
}
