package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.ChunkEmbeddingEntity
import com.example.data.local.DocumentAiMemoryEntity
import com.example.data.local.DocumentBlockEntity
import com.example.data.local.DocumentCoverageEntity
import com.example.data.local.DocumentProcessingJobEntity
import com.example.data.local.KnowledgeMapEntity
import com.example.data.local.KnowledgeTopicEntity
import com.example.data.local.OcrResultCacheEntity
import com.example.data.local.PageProcessingCheckpointEntity
import com.example.data.local.PdfChunkEntity
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.data.local.PdfReadingPositionEntity
import com.example.data.local.SemanticChunkEntity
import com.example.data.local.StudyLocalDatabase
import com.example.data.local.TeachingDuplicateInfoEntity
import com.example.data.local.TeachingLearningProgressEntity
import com.example.data.local.TeachingSectionProgressEntity
import com.example.data.local.TopicExplanationEntity
import com.example.data.local.TopicExplanationVersionEntity
import com.example.domain.core.KnowledgeQueryScope
import com.example.domain.intelligence.DocumentKnowledgeLifecycleManager
import com.example.domain.intelligence.DocumentVersionTransition
import com.example.domain.rag.KnowledgeContentFilter
import com.example.domain.rag.KnowledgeSearchFilter
import com.example.domain.rag.RagRetriever
import com.example.domain.rag.UnifiedKnowledgeSearchEngine
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase2KnowledgeIsolationAndLifecycleTest {

    private lateinit var db: StudyLocalDatabase
    private lateinit var lifecycle: DocumentKnowledgeLifecycleManager

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, StudyLocalDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        lifecycle = DocumentKnowledgeLifecycleManager(
            localDao = db.studyLocalDao(),
            workspaceDao = db.workspaceLocalDao(),
            intelligenceDao = db.documentIntelligenceDao()
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun subjectOnlySearch_strictlyIsolatesSubjectAndExcludesTrashedFiles() = runBlocking {
        val localDao = db.studyLocalDao()
        val bioFile = fileEntity(id = "doc_bio", subjectId = "subj_bio", name = "Biology.pdf", hash = "hash_bio")
        val trashedBio = fileEntity(
            id = "doc_bio_trash",
            subjectId = "subj_bio",
            name = "OldBiology.pdf",
            hash = "hash_bio_old",
            isTrashed = true
        )
        val physFile = fileEntity(id = "doc_phys", subjectId = "subj_phys", name = "Physics.pdf", hash = "hash_phys")

        localDao.upsertPdfFile(bioFile)
        localDao.upsertPdfFile(trashedBio)
        localDao.upsertPdfFile(physFile)

        localDao.insertChunks(
            listOf(
                chunk("subj_bio", "doc_bio", "Biology.pdf", 2, 0, "Energy equilibrium in cellular respiration ATP synthesis."),
                chunk("subj_bio", "doc_bio_trash", "OldBiology.pdf", 1, 0, "Energy equilibrium obsolete trashed lecture notes."),
                chunk("subj_phys", "doc_phys", "Physics.pdf", 4, 0, "Energy equilibrium in thermodynamic gas systems ΔU = Q - W.")
            )
        )

        val result = UnifiedKnowledgeSearchEngine.search(
            query = "energy equilibrium",
            filter = KnowledgeSearchFilter(scope = KnowledgeQueryScope.SubjectOnly("subj_bio"), minScore = 0.05),
            allActiveChunks = localDao.getAllActiveChunksForGlobalSearch(),
            activeFilesById = localDao.getAllActivePdfFilesSnapshot().associateBy { it.id },
            subjectTitlesById = mapOf("subj_bio" to "Biology", "subj_phys" to "Physics")
        )

        assertFalse(result.isEmpty)
        assertTrue(result.items.all { it.subjectId == "subj_bio" })
        assertTrue(result.items.none { it.fileId == "doc_bio_trash" })
        assertTrue(result.items.none { it.subjectId == "subj_phys" })
        assertFalse(result.hasMixedSubjects)
        assertEquals("Biology", result.items.first().subjectTitle)
        assertEquals("hash_bio", result.items.first().versionFingerprint)
    }

    @Test
    fun globalSearch_returnsMixedSubjectsWithFullProvenanceAndSection() = runBlocking {
        val localDao = db.studyLocalDao()
        val docIntelDao = db.documentIntelligenceDao()

        localDao.upsertPdfFile(fileEntity("doc_bio", "subj_bio", "Cells.pdf", "v_bio_1", format = "PDF"))
        localDao.upsertPdfFile(fileEntity("doc_phys", "subj_phys", "Thermo.pptx", "v_phys_2", format = "PPTX"))
        localDao.insertChunks(
            listOf(
                chunk("subj_bio", "doc_bio", "Cells.pdf", 3, 0, "Membrane transport equilibrium gradient across lipid bilayer."),
                chunk("subj_phys", "doc_phys", "Thermo.pptx", 7, 0, "Thermal equilibrium law between bodies ΔT = 0.")
            )
        )
        docIntelDao.upsertSemanticChunks(
            listOf(
                SemanticChunkEntity(
                    chunkId = "sc_bio_3",
                    documentId = "doc_bio",
                    subjectId = "subj_bio",
                    fileName = "Cells.pdf",
                    chunkOrder = 0,
                    sectionId = "sec_mem",
                    sectionTitle = "Membrane Transport",
                    pageNumbersCsv = "3",
                    blockIdsJson = "[]",
                    content = "Membrane transport equilibrium",
                    normalizedText = "membrane transport equilibrium"
                ),
                SemanticChunkEntity(
                    chunkId = "sc_phys_7",
                    documentId = "doc_phys",
                    subjectId = "subj_phys",
                    fileName = "Thermo.pptx",
                    chunkOrder = 0,
                    sectionId = "sec_law0",
                    sectionTitle = "Zeroth Law",
                    pageNumbersCsv = "7",
                    blockIdsJson = "[]",
                    content = "Thermal equilibrium ΔT = 0",
                    normalizedText = "thermal equilibrium",
                    hasEquation = true
                )
            )
        )

        val result = UnifiedKnowledgeSearchEngine.search(
            query = "equilibrium",
            filter = KnowledgeSearchFilter(scope = KnowledgeQueryScope.AllSubjectsGlobal, minScore = 0.05),
            allActiveChunks = localDao.getAllActiveChunksForGlobalSearch(),
            activeFilesById = localDao.getAllActivePdfFilesSnapshot().associateBy { it.id },
            subjectTitlesById = mapOf("subj_bio" to "Biology", "subj_phys" to "Physics"),
            semanticChunks = docIntelDao.getAllActiveSemanticChunksForGlobalSearch()
        )

        assertTrue(result.hasMixedSubjects)
        assertEquals(setOf("subj_bio", "subj_phys"), result.distinctSubjectIds)
        val physHit = result.items.first { it.subjectId == "subj_phys" }
        assertEquals("Physics", physHit.subjectTitle)
        assertEquals("Thermo.pptx", physHit.fileName)
        assertEquals("PPTX", physHit.documentFormat)
        assertEquals("v_phys_2", physHit.versionFingerprint)
        assertEquals(7, physHit.pageNumber)
        assertEquals("Zeroth Law", physHit.sectionTitle)
        assertTrue(physHit.citationLabel.contains("Physics"))
        assertTrue(physHit.citationLabel.contains("Thermo.pptx"))
        assertTrue(physHit.citationLabel.contains("p.7"))
    }

    @Test
    fun multiFacetFilters_filterByEquationTableAndSection() = runBlocking {
        val localDao = db.studyLocalDao()
        val docIntelDao = db.documentIntelligenceDao()

        localDao.upsertPdfFile(fileEntity("doc_mix", "subj_chem", "Chemistry.pdf", "v_chem_1"))
        localDao.insertChunks(
            listOf(
                chunk("subj_chem", "doc_mix", "Chemistry.pdf", 1, 0, "Reaction rate overview narrative text without symbols."),
                chunk("subj_chem", "doc_mix", "Chemistry.pdf", 2, 0, "Reaction rate equation k = A * exp(-Ea / RT) Arrhenius form."),
                chunk("subj_chem", "doc_mix", "Chemistry.pdf", 3, 0, "Reaction rate table | Temp | k | Unit | values recorded.")
            )
        )
        docIntelDao.upsertSemanticChunks(
            listOf(
                SemanticChunkEntity(
                    chunkId = "sc_2",
                    documentId = "doc_mix",
                    subjectId = "subj_chem",
                    fileName = "Chemistry.pdf",
                    chunkOrder = 1,
                    sectionId = "sec_arrhenius",
                    sectionTitle = "Arrhenius Kinetics",
                    pageNumbersCsv = "2",
                    blockIdsJson = "[]",
                    content = "k = A * exp(-Ea / RT)",
                    normalizedText = "arrhenius kinetics",
                    hasEquation = true
                ),
                SemanticChunkEntity(
                    chunkId = "sc_3",
                    documentId = "doc_mix",
                    subjectId = "subj_chem",
                    fileName = "Chemistry.pdf",
                    chunkOrder = 2,
                    sectionId = "sec_data",
                    sectionTitle = "Experimental Table",
                    pageNumbersCsv = "3",
                    blockIdsJson = "[]",
                    content = "Temp | k | Unit",
                    normalizedText = "experimental table",
                    hasTable = true
                )
            )
        )

        val allChunks = localDao.getAllActiveChunksForGlobalSearch()
        val files = localDao.getAllActivePdfFilesSnapshot().associateBy { it.id }
        val sem = docIntelDao.getAllActiveSemanticChunksForGlobalSearch()

        val eqResult = UnifiedKnowledgeSearchEngine.search(
            query = "reaction rate",
            filter = KnowledgeSearchFilter(
                scope = KnowledgeQueryScope.SubjectOnly("subj_chem"),
                contentFilter = KnowledgeContentFilter.EQUATION,
                minScore = 0.05
            ),
            allActiveChunks = allChunks,
            activeFilesById = files,
            subjectTitlesById = mapOf("subj_chem" to "Chemistry"),
            semanticChunks = sem
        )
        assertEquals(listOf(2), eqResult.items.map { it.pageNumber })

        val tableResult = UnifiedKnowledgeSearchEngine.search(
            query = "reaction rate",
            filter = KnowledgeSearchFilter(
                scope = KnowledgeQueryScope.SubjectOnly("subj_chem"),
                contentFilter = KnowledgeContentFilter.TABLE,
                minScore = 0.05
            ),
            allActiveChunks = allChunks,
            activeFilesById = files,
            subjectTitlesById = mapOf("subj_chem" to "Chemistry"),
            semanticChunks = sem
        )
        assertEquals(listOf(3), tableResult.items.map { it.pageNumber })

        val sectionResult = UnifiedKnowledgeSearchEngine.search(
            query = "reaction rate",
            filter = KnowledgeSearchFilter(
                scope = KnowledgeQueryScope.SubjectOnly("subj_chem"),
                sectionOrTopicQuery = "Arrhenius",
                minScore = 0.05
            ),
            allActiveChunks = allChunks,
            activeFilesById = files,
            subjectTitlesById = mapOf("subj_chem" to "Chemistry"),
            semanticChunks = sem
        )
        assertEquals(listOf(2), sectionResult.items.map { it.pageNumber })
    }

    @Test
    fun permanentlyPurgeDocument_leavesZeroOrphansAndPreservesSharedOcrAndOtherSubject() = runBlocking {
        seedFullDocumentTree(docId = "doc_del", subjectId = "subj_a", hash = "hash_unique", expId = "exp_del")
        seedFullDocumentTree(docId = "doc_shared_a", subjectId = "subj_a", hash = "hash_shared", expId = "exp_shared_a")
        seedFullDocumentTree(docId = "doc_keep", subjectId = "subj_b", hash = "hash_shared", expId = "exp_keep")

        // Delete doc_del (unique OCR hash -> OCR cache MUST be purged)
        val report1 = lifecycle.permanentlyPurgeDocument(
            documentId = "doc_del",
            subjectId = "subj_a",
            contentHash = "hash_unique"
        )
        assertTrue(report1.deletedFileRow)
        assertTrue(report1.purgedOcrCacheForFingerprint)
        assertDocumentFullyPurged("doc_del", "exp_del")
        assertNull(db.documentIntelligenceDao().getOcrCacheByKey("ocr_hash_unique"))

        // Delete doc_shared_a (shared OCR hash with doc_keep -> OCR cache MUST be preserved)
        val report2 = lifecycle.permanentlyPurgeDocument(
            documentId = "doc_shared_a",
            subjectId = "subj_a",
            contentHash = "hash_shared"
        )
        assertTrue(report2.deletedFileRow)
        assertFalse(report2.purgedOcrCacheForFingerprint)
        assertDocumentFullyPurged("doc_shared_a", "exp_shared_a")
        assertNotNull(db.documentIntelligenceDao().getOcrCacheByKey("ocr_hash_shared"))

        // Verify doc_keep in subj_b is completely untouched
        assertNotNull(db.studyLocalDao().getPdfFileById("doc_keep"))
        assertNotNull(db.studyLocalDao().getPdfReadingPosition("doc_keep"))
        assertNotNull(db.documentIntelligenceDao().getKnowledgeMapForDocument("doc_keep"))
        assertEquals(1, db.documentIntelligenceDao().getTopicExplanationsForDocument("doc_keep").size)
        assertEquals(1, db.workspaceLocalDao().getChunkEmbeddingsForDocument("doc_keep", "test-model").size)
        assertNotNull(db.workspaceLocalDao().getDocumentAiMemory("doc_keep"))
    }

    @Test
    fun purgeStaleDerivedKnowledgeAfterReplacement_respectsFingerprintChange() = runBlocking {
        seedFullDocumentTree(docId = "doc_ver", subjectId = "subj_v", hash = "hash_v1", expId = "exp_ver")

        // Unchanged fingerprint -> must NOT purge
        val skipped = lifecycle.purgeStaleDerivedKnowledgeAfterReplacement(
            DocumentVersionTransition(
                documentId = "doc_ver",
                subjectId = "subj_v",
                previousFingerprint = "hash_v1",
                newFingerprint = "hash_v1",
                previousFileName = "Lecture.pdf",
                newFileName = "Lecture.pdf"
            )
        )
        assertFalse(skipped)
        assertNotNull(db.documentIntelligenceDao().getKnowledgeMapForDocument("doc_ver"))
        assertNotNull(db.documentIntelligenceDao().getOcrCacheByKey("ocr_hash_v1"))

        // Simulate ingestion updating the active PdfFileEntity row to hash_v2
        db.studyLocalDao().upsertPdfFile(fileEntity("doc_ver", "subj_v", "Lecture_v2.pdf", "hash_v2"))

        val purged = lifecycle.purgeStaleDerivedKnowledgeAfterReplacement(
            DocumentVersionTransition(
                documentId = "doc_ver",
                subjectId = "subj_v",
                previousFingerprint = "hash_v1",
                newFingerprint = "hash_v2",
                previousFileName = "Lecture.pdf",
                newFileName = "Lecture_v2.pdf"
            )
        )
        assertTrue(purged)

        // Derived knowledge + old unshared OCR cache purged; file row & reading position preserved
        assertNotNull(db.studyLocalDao().getPdfFileById("doc_ver"))
        assertNotNull(db.studyLocalDao().getPdfReadingPosition("doc_ver"))
        assertNull(db.documentIntelligenceDao().getKnowledgeMapForDocument("doc_ver"))
        assertEquals(0, db.documentIntelligenceDao().getTopicsForDocument("doc_ver").size)
        assertEquals(0, db.documentIntelligenceDao().getTopicExplanationsForDocument("doc_ver").size)
        assertEquals(0, db.workspaceLocalDao().getChunkEmbeddingsForDocument("doc_ver", "test-model").size)
        assertNull(db.workspaceLocalDao().getDocumentAiMemory("doc_ver"))
        assertNull(db.documentIntelligenceDao().getOcrCacheByKey("ocr_hash_v1"))
    }

    @Test
    fun purgeSubjectDerivedKnowledge_clearsAllSubjectRowsWithoutAffectingOtherSubjects() = runBlocking {
        seedFullDocumentTree(docId = "doc_s1", subjectId = "subj_1", hash = "hash_s1", expId = "exp_s1")
        seedFullDocumentTree(docId = "doc_s2", subjectId = "subj_2", hash = "hash_s2", expId = "exp_s2")

        db.studyLocalDao().deletePdfFilesBySubject("subj_1")
        lifecycle.purgeSubjectDerivedKnowledge("subj_1")
        lifecycle.purgeUnreferencedOcrCache(listOf("hash_s1"))

        assertEquals(0, db.workspaceLocalDao().getChunkEmbeddingsForDocument("doc_s1", "test-model").size)
        assertNull(db.workspaceLocalDao().getDocumentAiMemory("doc_s1"))
        assertEquals(0, db.documentIntelligenceDao().getKnowledgeMapsForSubject("subj_1").size)
        assertEquals(0, db.documentIntelligenceDao().getTopicsForSubject("subj_1").size)
        assertNull(db.documentIntelligenceDao().getOcrCacheByKey("ocr_hash_s1"))

        // subj_2 untouched
        assertNotNull(db.studyLocalDao().getPdfFileById("doc_s2"))
        assertEquals(1, db.workspaceLocalDao().getChunkEmbeddingsForDocument("doc_s2", "test-model").size)
        assertNotNull(db.workspaceLocalDao().getDocumentAiMemory("doc_s2"))
        assertNotNull(db.documentIntelligenceDao().getOcrCacheByKey("ocr_hash_s2"))
    }

    @Test
    fun deletingSavedLessonPreservesIndexSummaryAndOtherFiles() = runBlocking {
        seedFullDocumentTree("doc", "subj", "hash", "lesson")
        seedFullDocumentTree("other", "subj", "hash_other", "other_lesson")
        val dao = db.documentIntelligenceDao()
        val lesson = requireNotNull(dao.getTopicExplanationById("lesson"))
        val summary = lesson.copy(explanationId = "summary", workflowType = "DOCUMENT_SUMMARY")
        dao.upsertTopicExplanation(summary)
        assertTrue(runCatching { dao.deleteSavedTopic(summary) }.isFailure)
        assertTrue(runCatching { dao.deleteSavedTopic(lesson.copy(versionNumber = 9)) }.isFailure)
        assertEquals(1, dao.getVersionCountForExplanation("lesson"))
        dao.deleteSavedTopic(lesson)
        assertNull(dao.getTopicExplanationById("lesson"))
        assertEquals(0, dao.getVersionCountForExplanation("lesson"))
        assertNull(dao.getLearningProgressForExplanation("lesson"))
        assertTrue(dao.getSectionProgressForExplanation("lesson").isEmpty())
        assertNotNull(dao.getTopicById("topic_doc"))
        assertNotNull(dao.getTopicExplanationById("other_lesson"))
        assertEquals(summary, dao.getTopicExplanationById("summary"))
        assertNotNull(db.studyLocalDao().getPdfFileById("doc"))
    }

    @Test
    fun deletingIndexedTopicPromotesChildrenAndPreservesTheirLessons() = runBlocking {
        seedFullDocumentTree("doc", "subj", "hash", "lesson")
        val dao = db.documentIntelligenceDao()
        val topic = requireNotNull(dao.getTopicById("topic_doc"))
        val child = topic.copy(topicId = "child", parentTopicId = topic.topicId, level = 1)
        val nested = child.copy(topicId = "nested", parentTopicId = "child", level = 2)
        dao.upsertTopics(listOf(child, nested))
        val lesson = requireNotNull(dao.getTopicExplanationById("lesson"))
        val childLesson = lesson.copy(explanationId = "childLesson", topicId = child.topicId)
        dao.upsertTopicExplanation(childLesson)
        val request = com.example.data.local.TopicRemoval(topic, lesson)
        dao.applyTopicRemoval(request, listOf(lesson), request.promoted(dao.getTopicsForMap(topic.mapId)))
        assertNull(dao.getTopicById(topic.topicId))
        assertNull(dao.getTopicExplanationById("lesson"))
        assertEquals("", dao.getTopicById("child")?.parentTopicId)
        assertEquals(0, dao.getTopicById("child")?.level)
        assertEquals(1, dao.getTopicById("nested")?.level)
        assertEquals(childLesson, dao.getTopicExplanationById("childLesson"))
    }

    @Test
    fun groupingKeepsChildLessonsAndRejectsForeignNodes() = runBlocking {
        seedFullDocumentTree("doc", "subj", "hash", "lesson")
        val dao = db.documentIntelligenceDao()
        val map = requireNotNull(dao.getKnowledgeMapForDocument("doc"))
        val first = requireNotNull(dao.getTopicById("topic_doc"))
        val second = first.copy(topicId = "second", title = "Other", normalizedTitle = "other", orderIndex = 2)
        dao.upsertTopics(listOf(second))
        val before = dao.getTopicsForMap(map.mapId)
        val request = com.example.data.local.TopicGrouping("Joint lesson", listOf(first, second))
        check(runCatching { request.grouped(map, before + second.copy(documentId = "foreign")) }.isFailure)
        val after = request.grouped(map, before)
        dao.applyTopicGrouping(map, before, map.copy(totalTopics = after.size), after)
        val parent = dao.getTopicsForMap(map.mapId).single { it.level == 0 }
        assertEquals("Joint lesson", parent.title)
        assertEquals(parent.topicId, dao.getTopicById(first.topicId)?.parentTopicId)
        assertEquals(parent.topicId, dao.getTopicById(second.topicId)?.parentTopicId)
        assertEquals(first.topicId, dao.getTopicExplanationById("lesson")?.topicId)
    }

    private suspend fun seedFullDocumentTree(docId: String, subjectId: String, hash: String, expId: String) {
        val localDao = db.studyLocalDao()
        val workspaceDao = db.workspaceLocalDao()
        val intelDao = db.documentIntelligenceDao()

        localDao.upsertPdfFile(fileEntity(docId, subjectId, "$docId.pdf", hash))
        localDao.insertPages(
            listOf(PdfPageEntity(subjectId = subjectId, pdfFileId = docId, fileName = "$docId.pdf", pageNumber = 1, extractedText = "Sample text"))
        )
        localDao.insertChunks(listOf(chunk(subjectId, docId, "$docId.pdf", 1, 0, "Sample chunk text")))
        localDao.upsertPdfReadingPosition(PdfReadingPositionEntity(documentId = docId, subjectId = subjectId, pageNumber = 1))

        workspaceDao.upsertChunkEmbeddings(
            listOf(
                ChunkEmbeddingEntity(
                    chunkKey = "emb_$docId",
                    chunkId = "c_$docId",
                    documentId = docId,
                    subjectId = subjectId,
                    contentHash = hash,
                    embeddingModel = "test-model",
                    dimensions = 2,
                    vectorJson = "[0.1,0.2]"
                )
            )
        )
        workspaceDao.upsertDocumentAiMemory(DocumentAiMemoryEntity(pdfFileId = docId, subjectId = subjectId, documentInstructions = "Focus"))

        intelDao.upsertBlocks(
            listOf(
                DocumentBlockEntity(
                    blockId = "${docId}_b1",
                    documentId = docId,
                    subjectId = subjectId,
                    fileName = "$docId.pdf",
                    pageNumber = 1,
                    readingOrder = 0,
                    blockType = "PARAGRAPH",
                    sectionId = "sec_1",
                    content = "Block content"
                )
            )
        )
        intelDao.upsertSemanticChunks(
            listOf(
                SemanticChunkEntity(
                    chunkId = "sc_$docId",
                    documentId = docId,
                    subjectId = subjectId,
                    fileName = "$docId.pdf",
                    chunkOrder = 0,
                    sectionId = "sec_1",
                    sectionTitle = "Intro",
                    pageNumbersCsv = "1",
                    blockIdsJson = "[\"${docId}_b1\"]",
                    content = "Semantic text",
                    normalizedText = "semantic text"
                )
            )
        )
        intelDao.upsertKnowledgeMap(
            KnowledgeMapEntity(
                mapId = "map_$docId",
                subjectId = subjectId,
                documentId = docId,
                documentName = "$docId.pdf",
                materialHash = hash
            )
        )
        intelDao.upsertTopics(
            listOf(
                KnowledgeTopicEntity(
                    topicId = "topic_$docId",
                    mapId = "map_$docId",
                    subjectId = subjectId,
                    documentId = docId,
                    title = "Topic $docId",
                    normalizedTitle = "topic"
                )
            )
        )
        intelDao.upsertCoverage(
            DocumentCoverageEntity(
                coverageId = "cov_$docId",
                subjectId = subjectId,
                documentId = docId,
                documentName = "$docId.pdf"
            )
        )
        intelDao.saveExplanationWithVersionAtomically(
            explanation = TopicExplanationEntity(
                explanationId = expId,
                subjectId = subjectId,
                documentId = docId,
                workflowType = "TOPIC",
                topicId = "topic_$docId",
                materialHash = hash,
                title = "Explanation",
                fullMarkdown = "# Content"
            ),
            version = TopicExplanationVersionEntity(
                versionId = "${expId}::v1",
                explanationId = expId,
                subjectId = subjectId,
                documentId = docId,
                topicId = "topic_$docId",
                topicTitle = "Explanation",
                fullMarkdown = "# Content"
            )
        )
        intelDao.upsertPageCheckpoint(
            PageProcessingCheckpointEntity(
                checkpointId = "${docId}::p1",
                documentId = docId,
                subjectId = subjectId,
                pageNumber = 1
            )
        )
        intelDao.upsertProcessingJob(
            DocumentProcessingJobEntity(
                documentId = docId,
                subjectId = subjectId,
                documentName = "$docId.pdf",
                documentFingerprint = hash
            )
        )
        intelDao.upsertOcrCache(
            OcrResultCacheEntity(
                cacheKey = "ocr_$hash",
                documentFingerprint = hash,
                pageNumber = 1,
                imageFingerprint = "img_$hash",
                ocrModel = "gemini",
                ocrConfigKey = "default",
                extractedText = "OCR text"
            )
        )
        intelDao.upsertLearningProgress(
            TeachingLearningProgressEntity(
                progressKey = "lp_$docId",
                explanationId = expId,
                subjectId = subjectId,
                documentId = docId,
                topicId = "topic_$docId"
            )
        )
        intelDao.upsertSectionProgress(
            TeachingSectionProgressEntity(
                id = "sp_$docId",
                explanationId = expId,
                subjectId = subjectId,
                topicId = "topic_$docId",
                sectionId = "sec_1"
            )
        )
        intelDao.upsertDuplicateFindings(
            listOf(
                TeachingDuplicateInfoEntity(
                    id = "dup_$docId",
                    explanationId = expId,
                    subjectId = subjectId,
                    contentHash = "h",
                    currentSectionId = "sec_2",
                    currentBlockId = "b2",
                    originalSectionId = "sec_1",
                    originalSectionTitle = "Intro",
                    duplicateType = "EXACT_DUPLICATE",
                    confidence = 0.9f
                )
            )
        )
    }

    private suspend fun assertDocumentFullyPurged(docId: String, expId: String) {
        val localDao = db.studyLocalDao()
        val workspaceDao = db.workspaceLocalDao()
        val intelDao = db.documentIntelligenceDao()

        assertNull(localDao.getPdfFileById(docId))
        assertEquals(0, localDao.getChunksForFile(docId).size)
        assertNull(localDao.getPdfReadingPosition(docId))
        assertEquals(0, workspaceDao.getChunkEmbeddingsForDocument(docId, "test-model").size)
        assertNull(workspaceDao.getDocumentAiMemory(docId))
        assertEquals(0, intelDao.getBlocksForDocument(docId).size)
        assertEquals(0, intelDao.getSemanticChunksForDocument(docId).size)
        assertNull(intelDao.getKnowledgeMapForDocument(docId))
        assertEquals(0, intelDao.getTopicsForDocument(docId).size)
        assertNull(intelDao.getCoverageForDocument(docId))
        assertEquals(0, intelDao.getTopicExplanationsForDocument(docId).size)
        assertEquals(0, intelDao.getVersionsForExplanation(expId).size)
        assertEquals(0, intelDao.getPageCheckpointsForDocument(docId).size)
        assertNull(intelDao.getProcessingJob(docId))
        assertNull(intelDao.getLearningProgressForExplanation(expId))
        assertEquals(0, intelDao.getSectionProgressForExplanation(expId).size)
        assertEquals(0, intelDao.getCachedDuplicateFindings(expId, "h").size)
    }

    private fun fileEntity(
        id: String,
        subjectId: String,
        name: String,
        hash: String,
        format: String = "PDF",
        isTrashed: Boolean = false
    ) = PdfFileEntity(
        id = id,
        subjectId = subjectId,
        displayName = name,
        localPath = "/tmp/$id.pdf",
        pageCount = 10,
        fileSizeBytes = 1024L,
        sortOrder = 0,
        docFormat = format,
        contentHash = hash,
        isTrashed = isTrashed
    )

    private fun chunk(
        subjectId: String,
        docId: String,
        fileName: String,
        page: Int,
        index: Int,
        text: String
    ) = PdfChunkEntity(
        subjectId = subjectId,
        pdfFileId = docId,
        fileName = fileName,
        pageNumber = page,
        chunkIndex = index,
        text = text,
        normalizedText = RagRetriever.normalizeForSearch(text)
    )
}
