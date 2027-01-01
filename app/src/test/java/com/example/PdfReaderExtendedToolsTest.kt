package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.*
import com.example.domain.pdf.*
import com.example.ui.components.PdfLiveDrawingState
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PdfReaderExtendedToolsTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test fun rulerProjectionAndPdfMeasurementRespectZoomAndPageBounds() {
        val page = PageViewportRect(1, 0f, 0f, 1000f, 1000f)
        val seg = RulerSegment(200f, 300f, 800f, 300f)
        val snapped = seg.snap(NormalizedStrokePoint(.50f, .31f), page, 20f)!!
        assertEquals(.30f, snapped.y, .0001f)
        assertNull(seg.snap(NormalizedStrokePoint(.5f, .8f), page, 20f))
        assertEquals(15.24f, seg.documentCentimeters(page, 720, 720)!!, .01f)
        assertNull(seg.documentCentimeters(PageViewportRect(1, 0f, 0f, 300f, 1000f), 720, 720))
        for (angle in listOf(0f, 45f, 90f, 135f, 180f)) {
            val r = rulerSegment(430f, 750f, .93f, .03f, angle, .85f)
            assertTrue(r.ax in 0f..430.001f && r.bx in 0f..430.001f)
            assertTrue(r.ay in -.001f..750.001f && r.by in -.001f..750.001f)
        }
    }

    @Test fun penAndPageStyleRoundTripPreservesOldNotes() {
        val pen = PenToolSettings(PdfAnnotationTool.BRUSH_PEN, stabilization = .72f, pressureGain = 1.2f,
            nibAngle = 32f, inkFlow = .8f, nibContrast = .65f, predictInk = false)
        assertEquals(pen, PenToolSettings.fromJsonObject(pen.toJsonObject()))
        val layer = customInkLayer("s", "doc_test", "Equations")
        val stroke = PdfPageAnnotation(subjectId = "s", pdfFileId = "doc_test", pageNumber = 1,
            tool = PdfAnnotationTool.TECHNICAL_PEN, customLayerId = layer.id, pattern = InkPattern.DASH,
            dashGap = 4.5f, dashLength = 7f, points = listOf(NormalizedStrokePoint(.2f,.2f), NormalizedStrokePoint(.4f,.4f)))
        val restored = stroke.toEntity().toDomainModel()!!
        assertEquals(stroke, restored)
        val old = stroke.copy(isStickyNote = true, textOverlay = "ملاحظة", pattern = InkPattern.SOLID,
            points = listOf(stroke.points.first())).toEntity().toDomainModel()!!
        assertTrue(old.boundingBox.width > .1f)
        assertEquals("ملاحظة",old.textOverlay)
        val video = ReaderMediaAttachment.linkedVideo("s","doc_test",1,"Test","https://youtu.be/abcdefghijk")
        assertEquals(video,video.toEntity().toDomainModel())
        assertNull(ReaderMediaAttachment.resolve(context,video))
    }

    @Test fun metadataAndCustomLayerRoundTripInExistingRoomFormat() {
        val layer = customInkLayer("s", "doc_test", "Important")
        val bookmark = pageBookmark("s", "doc_test", 1)
        val asset = File(context.cacheDir, "283c124f-d93f-4908-b87f-fc47ec21f5ac.m4a")
        val media = ReaderMediaAttachment.annotation("s", "doc_test", 1, asset)
        for (marker in listOf(layer, bookmark, media)) {
            assertTrue(marker.isReaderMetadata)
            assertEquals(marker, marker.toEntity().toDomainModel())
        }
        val stroke = PdfPageAnnotation(subjectId = "s", pdfFileId = "doc_test", pageNumber = 1,
            points = listOf(NormalizedStrokePoint(.2f,.4f), NormalizedStrokePoint(.6f,.4f)), customLayerId = layer.id)
        val restored = stroke.toEntity().toDomainModel()!!
        assertEquals(layer.id, restored.customLayerId)
        assertEquals(stroke.points, restored.points)
        assertEquals(stroke.points, PdfAnnotationRepository.decodePointsFromJson(stroke.toEntity().pointsJson))
        assertEquals("", PdfAnnotationRepository.decodeCustomLayerId("[[0.1,0.2,1.0]]"))
        assertNull(ReaderMediaAttachment.resolve(context, media.copy(anchoredText = "../secret.m4a")))
        val state = PdfLiveDrawingState()
        val all = listOf(stroke, layer, bookmark, media)
        assertEquals(listOf(stroke), state.resolveEffectivePageAnnotations(1, all))
        state.setVisibleInkLayers(PdfInkLayer.entries.toSet(), setOf(layer.id))
        assertTrue(state.resolveEffectivePageAnnotations(1, all).isEmpty())
        state.setVisibleInkLayers(emptySet())
        assertEquals(listOf(stroke), state.resolveEffectivePageAnnotations(1, all))
    }

    @Test fun appendTransactionKeepsOldPagesInkAndMetadataAndRejectsStaleWriter() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, StudyLocalDatabase::class.java).allowMainThreadQueries().build()
        try {
            val dao = db.studyLocalDao()
            val original = PdfFileEntity("doc_test", "s", "Test.pdf", "/original.pdf", 1, 100, 0, contentHash = "old")
            dao.upsertPdfFile(original)
            dao.insertPages(listOf(PdfPageEntity(subjectId = "s", pdfFileId = original.id, fileName = original.displayName,
                pageNumber = 1, extractedText = "Do not lose existing source", pageHash = "page1")))
            val bookmark = pageBookmark("s", original.id, 1)
            val layer = customInkLayer("s", original.id, "my notes")
            val ink = PdfPageAnnotation(subjectId = "s", pdfFileId = original.id, pageNumber = 1, points = listOf(NormalizedStrokePoint(.2f,.2f)))
            dao.upsertAnnotations(listOf(bookmark, layer, ink).map { it.toEntity() })
            assertTrue(dao.commitAppendedPdf(original, "/revision.pdf", 150, "new"))
            assertEquals(2, dao.getPdfFileById(original.id)!!.pageCount)
            assertEquals("Do not lose existing source", dao.getPage(original.id, 1)!!.extractedText)
            assertNotNull(dao.getPage(original.id, 2))
            assertEquals(3, dao.getAnnotationsForPage(original.id, 1).size)
            assertFalse(dao.commitAppendedPdf(original, "/wrong.pdf", 200, "bad"))
            assertEquals("/revision.pdf", dao.getPdfFileById(original.id)!!.localPath)
            val repo = PdfAnnotationRepository(context, dao, PdfPageRenderer())
            repo.clearPageAnnotations(original.id, 1)
            assertEquals(setOf(bookmark.id, layer.id), dao.getAnnotationsForPage(original.id, 1).map { it.id }.toSet())
        } finally { db.close() }
    }

    @Test fun pageAndStrokeHistoryReplayInRevisionOrder() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, StudyLocalDatabase::class.java).allowMainThreadQueries().build()
        val first = File.createTempFile("before", ".pdf", context.cacheDir).apply { writeBytes(ByteArray(100)) }
        val second = File.createTempFile("after", ".pdf", context.cacheDir).apply { writeBytes(ByteArray(150)) }
        try {
            val dao = db.studyLocalDao()
            val repo = PdfAnnotationRepository(context, dao, PdfPageRenderer())
            val original = PdfFileEntity("history", "s", "Test.pdf", first.path, 1, 100, 0, contentHash = "old")
            dao.upsertPdfFile(original)
            dao.insertPages(listOf(PdfPageEntity(subjectId = "s", pdfFileId = original.id,
                fileName = original.displayName, pageNumber = 1, extractedText = "original")))
            val ink = PdfPageAnnotation(subjectId = "s", pdfFileId = original.id, pageNumber = 1,
                points = listOf(NormalizedStrokePoint(.2f, .2f)))
            repo.addAnnotation(ink)
            assertTrue(repo.insertPage(original, second.path, 150, "new", 1))
            repo.addAnnotation(ink.copy(id = "new_ink"))
            assertTrue(repo.undo(original.id))
            assertTrue(dao.getAnnotationsForPage(original.id, 1).isEmpty())
            assertTrue(repo.undo(original.id))
            assertEquals(first.path, dao.getPdfFileById(original.id)!!.localPath)
            assertEquals("original", dao.getPage(original.id, 1)!!.extractedText)
            assertEquals(ink.id, dao.getAnnotationsForPage(original.id, 1).single().id)
            assertTrue(repo.undo(original.id))
            repeat(3) { assertTrue(repo.redo(original.id)) }
            assertEquals("new_ink", dao.getAnnotationsForPage(original.id, 1).single().id)
            assertEquals(ink.id, dao.getAnnotationsForPage(original.id, 2).single().id)
        } finally { db.close(); first.delete(); second.delete() }
    }

    @Test fun insertBeforePageMovesExistingInkAndBookmarkButNotLayerDefinition() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, StudyLocalDatabase::class.java).allowMainThreadQueries().build()
        try {
            val dao = db.studyLocalDao()
            val original = PdfFileEntity("doc_insert", "s", "Test.pdf", "/original.pdf", 2, 100, 0, contentHash = "old")
            dao.upsertPdfFile(original)
            dao.insertPages((1..2).map { page -> PdfPageEntity(subjectId = "s", pdfFileId = original.id,
                fileName = original.displayName, pageNumber = page, extractedText = "page $page") })
            val ink = PdfPageAnnotation(subjectId = "s", pdfFileId = original.id, pageNumber = 2,
                points = listOf(NormalizedStrokePoint(.2f, .2f)))
            val bookmark = pageBookmark("s", original.id, 2)
            val layer = customInkLayer("s", original.id, "layer")
            dao.upsertAnnotations(listOf(ink, bookmark, layer).map { it.toEntity() })
            assertTrue(dao.commitAppendedPdf(original, "/new.pdf", 150, "new", 2))
            assertEquals("page 1", dao.getPage(original.id, 1)!!.extractedText)
            assertEquals("", dao.getPage(original.id, 2)!!.extractedText)
            assertEquals("page 2", dao.getPage(original.id, 3)!!.extractedText)
            assertEquals(setOf(ink.id, bookmark.id), dao.getAnnotationsForPage(original.id, 3).map { it.id }.toSet())
            assertEquals(layer.id, dao.getAnnotationsForPage(original.id, 1).single().id)
        } finally { db.close() }
    }

    @Test fun movingDeletingAndRestoringKeepsPageDataWithItsSheet() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, StudyLocalDatabase::class.java).allowMainThreadQueries().build()
        try {
            val dao = db.studyLocalDao()
            val source = PdfFileEntity("order", "s", "Book.pdf", "/source.pdf", 3, 100, 0,
                diagramPageNumbersCsv = "1", contentHash = "v1")
            dao.upsertPdfFile(source)
            dao.insertPages((1..3).map { PdfPageEntity(subjectId = "s", pdfFileId = source.id,
                fileName = source.displayName, pageNumber = it, extractedText = "p$it") })
            val mark = pageBookmark("s", source.id, 1)
            val layer = customInkLayer("s", source.id, "A")
            dao.upsertAnnotations(listOf(mark, layer).map { it.toEntity() })
            val moved = source.copy(localPath = "/moved.pdf", contentHash = "v2", diagramPageNumbersCsv = "3")
            val move = dao.changePageOrder(source, moved, 1, 3)
            assertEquals("p2", dao.getPage(source.id, 1)!!.extractedText)
            assertEquals("p1", dao.getPage(source.id, 3)!!.extractedText)
            assertEquals(mark.id, dao.getAnnotationsForPage(source.id, 3).single().id)
            assertEquals(layer.id, dao.getAnnotationsForPage(source.id, 1).single().id)
            val deleted = moved.copy(localPath = "/short.pdf", pageCount = 2, contentHash = "v3")
            val deletion = dao.changePageOrder(moved, deleted, 3, null)
            assertTrue(dao.getAnnotationsForPage(source.id, 3).isEmpty())
            assertTrue(dao.getPdfFileById(source.id)!!.diagramPages().isEmpty())
            dao.changePageOrder(moved, deleted, 3, null, deletion)
            dao.changePageOrder(source, moved, 1, 3, move)
            assertEquals("p1", dao.getPage(source.id, 1)!!.extractedText)
            assertEquals("p3", dao.getPage(source.id, 3)!!.extractedText)
            assertEquals(setOf(mark.id, layer.id), dao.getAnnotationsForPage(source.id, 1).map { it.id }.toSet())
            assertEquals(setOf(1), dao.getPdfFileById(source.id)!!.diagramPages())
        } finally { db.close() }
    }

    @Test fun realPdfAppendAndCopyExpansionPreserveOriginalFileAndPageOrder() = runBlocking {
        PDFBoxResourceLoader.init(context)
        val original = File.createTempFile("reader_source", ".pdf", context.cacheDir)
        val appended = File.createTempFile("reader_append", ".pdf", context.cacheDir)
        val expanded = File.createTempFile("reader_expand", ".pdf", context.cacheDir)
        try {
            PDDocument().use { d -> d.addPage(PDPage(PDRectangle(612f, 792f))); d.addPage(PDPage(PDRectangle(420f, 600f))); d.save(original) }
            val bytes = original.readBytes()
            PDDocument.load(original).use { d ->
                PDDocument().use { donor ->
                    donor.addPage(PDPage(PDRectangle(420f, 600f)))
                    assertEquals(3, PdfPageEditing.appendPreparedPage(d, donor, appended))
                }
            }
            PDDocument.load(appended).use { d ->
                assertEquals(3, d.numberOfPages)
                assertEquals(612f, d.getPage(0).cropBox.width, .01f)
                assertEquals(420f, d.getPage(1).cropBox.width, .01f)
            }
            PDDocument.load(original).use { d ->
                PDDocument().use { donor ->
                    donor.addPage(PDPage(PDRectangle(300f, 400f)))
                    assertEquals(3, PdfPageEditing.appendPreparedPage(d, donor, appended, 2))
                }
            }
            PDDocument.load(appended).use { d ->
                assertEquals(612f, d.getPage(0).cropBox.width, .01f)
                assertEquals(300f, d.getPage(1).cropBox.width, .01f)
                assertEquals(420f, d.getPage(2).cropBox.width, .01f)
            }
            PdfPageEditing.expandCopy(original, expanded, 2, .5f)
            PDDocument.load(expanded).use { d ->
                assertEquals(2, d.numberOfPages)
                assertEquals(612f, d.getPage(0).cropBox.width, .01f)
                assertEquals(630f, d.getPage(1).cropBox.width, .01f)
            }
            assertEquals(2, PdfPageEditing.reorder(original, appended, 2, 1, 2))
            PDDocument.load(appended).use { d ->
                assertEquals(420f, d.getPage(0).cropBox.width, .01f)
                assertEquals(612f, d.getPage(1).cropBox.width, .01f)
            }
            assertEquals(1, PdfPageEditing.reorder(appended, expanded, 2, 1, null))
            PDDocument.load(expanded).use { d -> assertEquals(612f, d.getPage(0).cropBox.width, .01f) }
            assertArrayEquals(bytes, original.readBytes())
        } finally { original.delete(); appended.delete(); expanded.delete() }
    }
}
