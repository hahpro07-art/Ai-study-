package com.example

import android.content.Context
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.AppLanguage
import com.example.data.ai.StudyAiService
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfStorageManager
import com.example.data.local.StudyLocalDatabase
import com.example.data.local.UNFILED_SUBJECT_ID
import com.example.data.remote.StudySubject
import com.example.domain.pdf.DuplicateFileDetector
import com.example.domain.pdf.DuplicateResolutionChoice
import com.example.domain.pdf.NativePdfTextExtractor
import com.example.domain.pdf.PdfIngestionEngine
import com.example.domain.pdf.PdfPageRenderer
import com.example.domain.pdf.PreparedImportFile
import com.example.ui.components.materials.ImportDestinationAndConflictDialog
import com.example.ui.components.materials.PendingImportReviewState
import com.example.ui.components.materials.findDropTargetSubjectId
import com.example.ui.viewmodel.LibraryNavigationState
import com.example.ui.viewmodel.resolveLibraryNavigationState
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LibraryWorkflowAndDuplicateTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun buildNumberedCopyName_incrementsCleanlyWithoutChainingAndPreservesExtensions() {
        val existing = mutableListOf("Lecture.pdf", "Lecture (2).pdf", "Notes.v1.docx")

        assertEquals(
            "Lecture (3).pdf",
            DuplicateFileDetector.buildNumberedCopyName("Lecture.pdf", existing)
        )
        assertEquals(
            "Lecture (3).pdf",
            DuplicateFileDetector.buildNumberedCopyName("Lecture (2).pdf", existing)
        )
        assertEquals(
            "Notes.v1 (2).docx",
            DuplicateFileDetector.buildNumberedCopyName("Notes.v1.docx", existing)
        )
        assertEquals(
            "Syllabus (2)",
            DuplicateFileDetector.buildNumberedCopyName("Syllabus", listOf("syllabus"))
        )
    }

    @Test
    fun findMatchingExistingFile_prioritizesContentHashAndFallsBackToNameSize() {
        val existing = listOf(
            PdfFileEntity(
                id = "doc_1",
                subjectId = "sub_math",
                displayName = "Calculus_Ch1.pdf",
                localPath = "/tmp/1.pdf",
                pageCount = 10,
                fileSizeBytes = 2048L,
                sortOrder = 0,
                contentHash = "abc123def456"
            )
        )

        val byHash = DuplicateFileDetector.findMatchingExistingFile(
            rawName = "RenamedCopy.pdf",
            contentHash = "ABC123DEF456",
            sizeBytes = 2048L,
            allActiveFiles = existing
        )
        assertEquals("doc_1", byHash?.id)

        val byName = DuplicateFileDetector.findMatchingExistingFile(
            rawName = "calculus_ch1.pdf",
            contentHash = "",
            sizeBytes = 2048L,
            allActiveFiles = existing
        )
        assertEquals("doc_1", byName?.id)

        val unique = DuplicateFileDetector.findMatchingExistingFile(
            rawName = "Physics_Lab.pdf",
            contentHash = "999888777",
            sizeBytes = 1024L,
            allActiveFiles = existing
        )
        assertNull(unique)
    }

    @Test
    fun findDropTargetSubjectId_hitsSidebarAndDockZonesAndExcludesSourceSubject() {
        val zones = mapOf(
            "sidebar:sub_1" to Rect(0f, 100f, 240f, 150f),
            "sidebar:sub_2" to Rect(0f, 160f, 240f, 210f),
            "dock:$UNFILED_SUBJECT_ID" to Rect(300f, 20f, 440f, 70f),
            "dock:sub_2" to Rect(450f, 20f, 600f, 70f)
        )

        assertNull(
            findDropTargetSubjectId(
                pointerInRoot = Offset(120f, 125f),
                dropZones = zones,
                sourceSubjectId = "sub_1"
            )
        )
        assertEquals(
            "sub_2",
            findDropTargetSubjectId(
                pointerInRoot = Offset(120f, 185f),
                dropZones = zones,
                sourceSubjectId = "sub_1"
            )
        )
        assertEquals(
            UNFILED_SUBJECT_ID,
            findDropTargetSubjectId(
                pointerInRoot = Offset(360f, 45f),
                dropZones = zones,
                sourceSubjectId = "sub_2"
            )
        )
        assertNull(
            findDropTargetSubjectId(
                pointerInRoot = Offset(900f, 900f),
                dropZones = zones,
                sourceSubjectId = "sub_1"
            )
        )
    }

    @Test
    fun resolveLibraryNavigationState_preservesExactFolderUnfiledAllAndTrash() {
        val subjectIds = linkedSetOf("sub_1", "sub_2", "sub_3")

        val exactFolder = LibraryNavigationState(
            filterModeName = "FOLDER",
            selectedFolderId = "sub_2",
            hasExplicitSelection = true
        )
        assertEquals(exactFolder, resolveLibraryNavigationState(subjectIds, exactFolder))

        val unfiled = LibraryNavigationState(
            filterModeName = "UNFILED",
            selectedFolderId = null,
            hasExplicitSelection = true
        )
        assertEquals(unfiled, resolveLibraryNavigationState(subjectIds, unfiled))

        val trash = LibraryNavigationState(
            filterModeName = "TRASH",
            selectedFolderId = null,
            hasExplicitSelection = true
        )
        assertEquals(trash, resolveLibraryNavigationState(subjectIds, trash))

        val deletedFolderFallback = resolveLibraryNavigationState(
            subjectIds = subjectIds,
            current = LibraryNavigationState("FOLDER", "deleted_id", hasExplicitSelection = true)
        )
        assertEquals("sub_1", deletedFolderFallback.selectedFolderId)
    }

    @Test
    fun pdfIngestionEngine_supportsNumberedDuplicateCopyAndReplaceOverwrite() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, StudyLocalDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.studyLocalDao()
            val storage = PdfStorageManager(context)
            val renderer = PdfPageRenderer()
            val aiService = StudyAiService()
            val engine = PdfIngestionEngine(
                storageManager = storage,
                localDao = dao,
                pageRenderer = renderer,
                textExtractor = NativePdfTextExtractor(),
                aiService = aiService,
                docIntelligenceDao = db.documentIntelligenceDao()
            )

            val tempInput = File(context.cacheDir, "LectureNote.txt")
            tempInput.writeText("Kirchhoff current law says sum of currents entering a node equals sum leaving.")
            val inputUri = Uri.fromFile(tempInput)

            // 1. Initial import
            val firstSummary = engine.ingestPdfs(
                subjectId = "sub_circuits",
                uris = listOf(inputUri),
                isOnline = false,
                language = AppLanguage.EN,
                onProgress = {}
            )
            assertEquals(1, firstSummary.succeededCount)
            val initialFiles = dao.getPdfFiles("sub_circuits")
            assertEquals(1, initialFiles.size)
            val firstEntity = initialFiles.first()
            assertEquals("LectureNote.txt", firstEntity.displayName)

            // 2. Import again choosing "Keep numbered copy"
            val numberedName = DuplicateFileDetector.buildNumberedCopyName(
                firstEntity.displayName,
                initialFiles.map { it.displayName }
            )
            val copySummary = engine.ingestPdfs(
                subjectId = "sub_circuits",
                uris = listOf(inputUri),
                isOnline = false,
                language = AppLanguage.EN,
                allowDuplicateCopy = true,
                overrideDisplayNamesByUri = mapOf(inputUri.toString() to numberedName),
                onProgress = {}
            )
            assertEquals(1, copySummary.succeededCount)
            val afterCopy = dao.getPdfFiles("sub_circuits")
            assertEquals(2, afterCopy.size)
            assertTrue(afterCopy.any { it.displayName == "LectureNote (2).txt" })

            // 3. Overwrite original existing document in place
            tempInput.writeText("Updated version of Kirchhoff laws with phasor impedance analysis.")
            val overwriteSummary = engine.ingestPdfs(
                subjectId = "sub_circuits",
                uris = listOf(inputUri),
                isOnline = false,
                language = AppLanguage.EN,
                replaceFileId = firstEntity.id,
                allowDuplicateCopy = true,
                onProgress = {}
            )
            assertEquals(1, overwriteSummary.succeededCount)
            val afterOverwrite = dao.getPdfFiles("sub_circuits")
            assertEquals(2, afterOverwrite.size)
            assertNotNull(dao.getPdfFileById(firstEntity.id))
            tempInput.delete()
        } finally {
            db.close()
        }
    }

    @Test
    fun importDestinationAndConflictDialog_allowsSubjectSelectionAndOverwriteOrNumberedCopy() {
        val subjects = listOf(
            StudySubject(id = "sub_math", title = "Calculus"),
            StudySubject(id = "sub_phys", title = "Physics")
        )
        val existingDoc = PdfFileEntity(
            id = "doc_existing",
            subjectId = "sub_math",
            displayName = "Waves.pdf",
            localPath = "/tmp/waves.pdf",
            pageCount = 12,
            fileSizeBytes = 4096L,
            sortOrder = 0,
            contentHash = "hash_waves"
        )
        val prepared = listOf(
            PreparedImportFile(
                uri = Uri.parse("content://docs/waves.pdf"),
                displayName = "Waves.pdf",
                sizeBytes = 4096L,
                contentHash = "hash_waves",
                existingDuplicate = existingDoc,
                suggestedNumberedName = "Waves (2).pdf",
                choice = DuplicateResolutionChoice.KEEP_BOTH_NUMBERED
            )
        )
        var confirmedSubject: String? = null
        var confirmedItems: List<PreparedImportFile> = emptyList()

        composeTestRule.setContent {
            MaterialTheme {
                ImportDestinationAndConflictDialog(
                    reviewState = PendingImportReviewState(
                        preparedFiles = prepared,
                        initialSubjectId = "sub_math"
                    ),
                    subjects = subjects,
                    language = AppLanguage.EN,
                    onDismiss = {},
                    onConfirm = { targetSid, resolved ->
                        confirmedSubject = targetSid
                        confirmedItems = resolved
                    }
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("import_destination_conflict_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("import_target_subject_sub_phys")
            .performScrollTo()
            .performClick()
        composeTestRule.onNodeWithTag("duplicate_choice_overwrite_0")
            .performScrollTo()
            .performClick()
        composeTestRule.onNodeWithTag("import_review_confirm_button").performClick()
        composeTestRule.waitForIdle()

        assertEquals("sub_phys", confirmedSubject)
        assertEquals(1, confirmedItems.size)
        assertEquals(DuplicateResolutionChoice.OVERWRITE_EXISTING, confirmedItems.first().choice)
    }
}
