package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PdfAnnotationRepository
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfReadingPositionEntity
import com.example.data.local.ReadingPositionRepository
import com.example.data.local.StudyLocalDatabase
import com.example.domain.pdf.NormalizedStrokePoint
import com.example.domain.pdf.PdfAnnotationTool
import com.example.domain.pdf.PdfPageAnnotation
import com.example.domain.pdf.PdfPageRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReadingPositionPersistenceRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: StudyLocalDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, StudyLocalDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun perDocumentReadingPositions_stayIsolatedAcrossMultiplePdfs() = runTest {
        val dao = db.studyLocalDao()
        dao.upsertPdfFile(pdfFile("doc_bio", "subj_1", "Biology.pdf", 40))
        dao.upsertPdfFile(pdfFile("doc_chem", "subj_1", "Chemistry.pdf", 40))
        dao.upsertPdfFile(pdfFile("doc_hist", "subj_1", "Histology.pdf", 40))

        val repo = ReadingPositionRepository(dao, ioDispatcher = Dispatchers.Unconfined)

        repo.savePositionNow(
            PdfReadingPositionEntity(
                documentId = "doc_bio",
                subjectId = "subj_1",
                pageNumber = 5,
                visiblePageNumber = 5,
                scrollOffsetPx = 240,
                scrollOffsetFraction = 0.38f,
                horizontalOffsetPx = 42,
                zoomScale = 1.65f,
                lastOpenedAtMillis = 1000L
            )
        )
        repo.savePositionNow(
            PdfReadingPositionEntity(
                documentId = "doc_chem",
                subjectId = "subj_1",
                pageNumber = 12,
                visiblePageNumber = 12,
                scrollOffsetPx = 90,
                scrollOffsetFraction = 0.14f,
                horizontalOffsetPx = 0,
                zoomScale = 1.0f,
                lastOpenedAtMillis = 2000L
            )
        )
        repo.scheduleDebouncedSave(
            PdfReadingPositionEntity(
                documentId = "doc_hist",
                subjectId = "subj_1",
                pageNumber = 8,
                visiblePageNumber = 8,
                scrollOffsetPx = 310,
                scrollOffsetFraction = 0.51f,
                horizontalOffsetPx = -15,
                zoomScale = 1.25f,
                lastOpenedAtMillis = 3000L
            ),
            debounceMs = 5_000L
        )
        // Switching away immediately flushes Histology pending write before saving another file
        repo.flushAllPending()

        // New repository instance simulates cold app restart reading straight from Room
        val coldRepo = ReadingPositionRepository(dao, ioDispatcher = Dispatchers.Unconfined)
        val bio = coldRepo.getPosition("doc_bio", "subj_1", maxPageCount = 40)
        val chem = coldRepo.getPosition("doc_chem", "subj_1", maxPageCount = 40)
        val hist = coldRepo.getPosition("doc_hist", "subj_1", maxPageCount = 40)

        assertEquals(5, bio.pageNumber)
        assertEquals(240, bio.scrollOffsetPx)
        assertEquals(1.65f, bio.zoomScale, 0.001f)

        assertEquals(12, chem.pageNumber)
        assertEquals(90, chem.scrollOffsetPx)
        assertEquals(1.0f, chem.zoomScale, 0.001f)

        assertEquals(8, hist.pageNumber)
        assertEquals(310, hist.scrollOffsetPx)
        assertEquals(1.25f, hist.zoomScale, 0.001f)
    }

    @Test
    fun migration14To15_preservesAnnotationsAndBackfillsPdfReadingPositions() {
        val dbFile = File.createTempFile("scholar_mig14_15_", ".db")
        try {
            val rawDb = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
            rawDb.execSQL(
                """
                CREATE TABLE `pdf_files` (
                    `id` TEXT NOT NULL PRIMARY KEY,
                    `subjectId` TEXT NOT NULL,
                    `displayName` TEXT NOT NULL,
                    `localPath` TEXT NOT NULL,
                    `pageCount` INTEGER NOT NULL,
                    `fileSizeBytes` INTEGER NOT NULL,
                    `sortOrder` INTEGER NOT NULL,
                    `lastReadPage` INTEGER NOT NULL DEFAULT 1,
                    `addedAtMillis` INTEGER NOT NULL DEFAULT 0,
                    `isTrashed` INTEGER NOT NULL DEFAULT 0
                )
                """.trimIndent()
            )
            rawDb.execSQL(
                """
                CREATE TABLE `pdf_annotations` (
                    `id` TEXT NOT NULL PRIMARY KEY,
                    `subjectId` TEXT NOT NULL,
                    `pdfFileId` TEXT NOT NULL,
                    `pageNumber` INTEGER NOT NULL,
                    `toolType` TEXT NOT NULL,
                    `colorArgb` INTEGER NOT NULL,
                    `strokeWidthNorm` REAL NOT NULL,
                    `opacity` REAL NOT NULL,
                    `pointsJson` TEXT NOT NULL,
                    `isUnderlineMarkup` INTEGER NOT NULL DEFAULT 0,
                    `textSnippet` TEXT NOT NULL DEFAULT '',
                    `createdAtMillis` INTEGER NOT NULL DEFAULT 0,
                    `updatedAtMillis` INTEGER NOT NULL DEFAULT 0
                )
                """.trimIndent()
            )
            rawDb.execSQL(
                "INSERT INTO `pdf_files` VALUES ('doc_a', 'subj_x', 'Biology.pdf', '/tmp/a.pdf', 20, 1024, 0, 7, 1700000000, 0)"
            )
            rawDb.execSQL(
                "INSERT INTO `pdf_annotations` VALUES ('ann_1', 'subj_x', 'doc_a', 7, 'HIGHLIGHTER', 4294951175, 0.02, 0.35, '[]', 0, 'legacy note', 100, 100)"
            )
            rawDb.close()

            val helper = FrameworkSQLiteOpenHelperFactory().create(
                SupportSQLiteOpenHelper.Configuration.builder(context)
                    .name(dbFile.absolutePath)
                    .callback(object : SupportSQLiteOpenHelper.Callback(15) {
                        override fun onCreate(db: SupportSQLiteDatabase) = Unit
                        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                    })
                    .build()
            )
            val writable = helper.writableDatabase
            StudyLocalDatabase.MIGRATION_14_15.migrate(writable)

            writable.query(
                "SELECT id, isStrikethroughMarkup, isStickyNote, noteTitle, anchoredText, textSnippet FROM pdf_annotations WHERE id = 'ann_1'"
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(0, cursor.getInt(1))
                assertEquals(0, cursor.getInt(2))
                assertEquals("", cursor.getString(3))
                assertEquals("", cursor.getString(4))
                assertEquals("legacy note", cursor.getString(5))
            }

            writable.query(
                "SELECT documentId, subjectId, pageNumber, zoomScale FROM pdf_reading_positions WHERE documentId = 'doc_a'"
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("subj_x", cursor.getString(1))
                assertEquals(7, cursor.getInt(2))
                assertEquals(1.0f, cursor.getFloat(3), 0.001f)
            }
            helper.close()
        } finally {
            dbFile.delete()
        }
    }

    @Test
    fun pdfAnnotations_stickyNotesStrikethroughAndUndoableUpdatesPersist() = runTest {
        val dao = db.studyLocalDao()
        dao.upsertPdfFile(pdfFile("doc_ann", "subj_1", "Notes.pdf", 10))
        val repo = PdfAnnotationRepository(context, dao, PdfPageRenderer())

        val sticky = PdfPageAnnotation(
            id = "ann_sticky_1",
            subjectId = "subj_1",
            pdfFileId = "doc_ann",
            pageNumber = 3,
            tool = PdfAnnotationTool.STANDARD_PEN,
            colorArgb = 0xFFFEF08AL,
            strokeWidthNormalized = 0.01f,
            opacity = 1.0f,
            pressureSensitive = false,
            points = listOf(NormalizedStrokePoint(0.25f, 0.42f)),
            isStickyNote = true,
            noteTitle = "Exam Trap",
            anchoredText = "Rate-limiting enzyme",
            textOverlay = "Remember allosteric inhibition by ATP"
        )
        val strike = PdfPageAnnotation(
            id = "ann_strike_1",
            subjectId = "subj_1",
            pdfFileId = "doc_ann",
            pageNumber = 3,
            tool = PdfAnnotationTool.STANDARD_PEN,
            colorArgb = 0xFFEF4444L,
            strokeWidthNormalized = 0.006f,
            opacity = 0.92f,
            pressureSensitive = false,
            points = listOf(NormalizedStrokePoint(0.1f, 0.2f), NormalizedStrokePoint(0.5f, 0.2f)),
            isStrikethroughMarkup = true,
            anchoredText = "Deprecated model"
        )

        repo.addAnnotation(sticky, recordUndo = true)
        repo.addAnnotation(strike, recordUndo = true)

        val editedSticky = sticky.copy(
            colorArgb = 0xFFBBF7D0L,
            textOverlay = "Updated exam note"
        )
        repo.updateAnnotation(editedSticky, recordUndo = true)

        val afterEdit = repo.getAnnotationsForPage("doc_ann", 3).first { it.id == "ann_sticky_1" }
        assertTrue(afterEdit.isStickyNote)
        assertEquals("Exam Trap", afterEdit.noteTitle)
        assertEquals("Rate-limiting enzyme", afterEdit.anchoredText)
        assertEquals("Updated exam note", afterEdit.textOverlay)
        assertEquals(0xFFBBF7D0L, afterEdit.colorArgb)

        // Single undo reverts sticky edit only (1 step, not 2 steps)
        assertTrue(repo.undo("doc_ann"))
        val afterUndo = repo.getAnnotationsForPage("doc_ann", 3)
        assertEquals(2, afterUndo.size)
        assertEquals("Remember allosteric inhibition by ATP", afterUndo.first { it.id == "ann_sticky_1" }.textOverlay)
        assertTrue(afterUndo.first { it.id == "ann_strike_1" }.isStrikethroughMarkup)

        assertTrue(repo.redo("doc_ann"))
        val afterRedo = repo.getAnnotationsForPage("doc_ann", 3).first { it.id == "ann_sticky_1" }
        assertEquals("Updated exam note", afterRedo.textOverlay)
    }

    private fun pdfFile(id: String, subjectId: String, name: String, pages: Int) = PdfFileEntity(
        id = id,
        subjectId = subjectId,
        displayName = name,
        localPath = "/tmp/$name",
        pageCount = pages,
        fileSizeBytes = 2048L,
        sortOrder = 0
    )
}
