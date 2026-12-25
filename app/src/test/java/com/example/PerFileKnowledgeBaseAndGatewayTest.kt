package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.core.AppLanguage
import com.example.data.ai.AiProvider
import com.example.data.ai.AiRetryPolicy
import com.example.data.ai.GeminiModelOption
import com.example.data.ai.ProviderApiKeys
import com.example.data.ai.gateway.GatewayExecutionMode
import com.example.data.ai.gateway.GatewayGenerationRequest
import com.example.data.ai.gateway.ScholarAiGateway
import com.example.data.ai.gateway.ScholarAiGatewayConfig
import com.example.data.backup.BackupDatabaseSnapshot
import com.example.data.backup.BackupSerializer
import com.example.data.local.KnowledgeMapEntity
import com.example.data.local.KnowledgeTopicEntity
import com.example.data.local.PdfChunkEntity
import com.example.data.local.StudyLocalDatabase
import com.example.data.local.TopicExplanationEntity
import com.example.data.local.TopicExplanationVersionEntity
import com.example.domain.ai.AiResponseQualityEvaluator
import com.example.domain.ai.BenchmarkVerificationStatus
import com.example.domain.ai.NoOpOnDeviceModelAdapter
import com.example.domain.ai.OpenSourceModelRegistry
import com.example.domain.ai.ScholarAiPersonaConfig
import com.example.domain.intelligence.DeepTopicTeachingEngine
import com.example.domain.rag.RagRetriever
import com.example.ui.viewmodel.DocumentIntelligenceUiState
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.net.InetSocketAddress

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PerFileKnowledgeBaseAndGatewayTest {

    @Rule
    @JvmField
    val globalTimeout: Timeout = Timeout.seconds(30)

    private lateinit var context: Context
    private lateinit var db: StudyLocalDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, StudyLocalDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        AiRetryPolicy.backoffScaleForTesting = 0.0
    }

    @After
    fun tearDown() {
        AiRetryPolicy.backoffScaleForTesting = 1.0
        db.close()
    }

    @Test
    fun perFileKnowledgeBase_strictlyIsolatesIdenticalTopicTitlesAcrossDifferentFiles() = runBlocking {
        val dao = db.documentIntelligenceDao()
        val subjectId = "subj_science"
        val bioDocId = "doc_biology"
        val physDocId = "doc_physics"
        val sharedTitle = "الطاقة والتحولات"

        // Create two independent Knowledge Maps in the same subject
        val bioMap = KnowledgeMapEntity(
            mapId = "map_bio",
            documentId = bioDocId,
            subjectId = subjectId,
            documentName = "Biology.pdf",
            materialHash = "hash_bio_1",
            status = "COMPLETED",
            totalTopics = 1,
            overview = "ملف الأحياء: الطاقة الخلوية و ATP"
        )
        val physMap = KnowledgeMapEntity(
            mapId = "map_phys",
            documentId = physDocId,
            subjectId = subjectId,
            documentName = "Physics.pdf",
            materialHash = "hash_phys_1",
            status = "COMPLETED",
            totalTopics = 1,
            overview = "ملف الفيزياء: الطاقة الحركية والكامنة"
        )
        dao.upsertKnowledgeMap(bioMap)
        dao.upsertKnowledgeMap(physMap)

        val bioTopic = KnowledgeTopicEntity(
            topicId = "topic_bio_energy",
            mapId = "map_bio",
            documentId = bioDocId,
            subjectId = subjectId,
            title = sharedTitle,
            normalizedTitle = "الطاقه والتحولات",
            summary = "إنتاج ATP في الميتوكوندريا",
            pageNumbersJson = "[1,2]"
        )
        val physTopic = KnowledgeTopicEntity(
            topicId = "topic_phys_energy",
            mapId = "map_phys",
            documentId = physDocId,
            subjectId = subjectId,
            title = sharedTitle,
            normalizedTitle = "الطاقه والتحولات",
            summary = "قانون حفظ الطاقة الميكانيكية",
            pageNumbersJson = "[3,4]"
        )
        dao.upsertTopics(listOf(bioTopic, physTopic))

        // Verify distinct stable explanation IDs even with identical topic title
        val bioExpId = DeepTopicTeachingEngine.buildStableTopicExplanationId(
            documentId = bioDocId,
            topicId = bioTopic.topicId,
            topicQuery = sharedTitle,
            languageCode = "ar",
            includeExternalKnowledge = false
        )
        val physExpId = DeepTopicTeachingEngine.buildStableTopicExplanationId(
            documentId = physDocId,
            topicId = physTopic.topicId,
            topicQuery = sharedTitle,
            languageCode = "ar",
            includeExternalKnowledge = false
        )
        assertNotEquals("Different files MUST NEVER share an explanation ID", bioExpId, physExpId)

        // Explain ONLY the Biology topic
        val bioExplanation = TopicExplanationEntity(
            explanationId = bioExpId,
            subjectId = subjectId,
            documentId = bioDocId,
            workflowType = "TOPIC",
            topicId = bioTopic.topicId,
            topicQuery = sharedTitle,
            materialHash = "hash_bio_1",
            languageCode = "ar",
            title = sharedTitle,
            fullMarkdown = "## الطاقة في الأحياء\nتنتج الميتوكوندريا جزيئات ATP [Biology.pdf - ص 1].",
            modelUsed = "gemini-3.8-flash",
            providerUsed = "GEMINI",
            versionNumber = 1,
            totalVersions = 1,
            createdAtMillis = 1_700_000_000_000L,
            updatedAtMillis = 1_700_000_000_000L
        )
        val bioV1 = TopicExplanationVersionEntity(
            versionId = "${bioExpId}::v1",
            explanationId = bioExpId,
            subjectId = subjectId,
            documentId = bioDocId,
            topicId = bioTopic.topicId,
            topicTitle = sharedTitle,
            workflowType = "TOPIC",
            versionNumber = 1,
            fullMarkdown = bioExplanation.fullMarkdown,
            modelUsed = "gemini-3.8-flash",
            providerUsed = "GEMINI",
            createdAtMillis = 1_700_000_000_000L
        )
        dao.saveExplanationWithVersionAtomically(bioExplanation, bioV1)

        val subjectExplanations = dao.observeTopicExplanationsForSubject(subjectId).first()
        val uiState = DocumentIntelligenceUiState(
            knowledgeMaps = listOf(bioMap, physMap),
            knowledgeTopics = listOf(bioTopic, physTopic),
            cachedExplanations = subjectExplanations
        )

        // Biology file shows Explained (تم شرحه)
        assertNotNull(uiState.savedExplanationForTopic(bioDocId, bioTopic.topicId, sharedTitle))
        assertEquals(1, uiState.explanationsForDocument(bioDocId).size)
        assertEquals(listOf("topic_bio_energy"), uiState.topicsForDocument(bioDocId).map { it.topicId })

        // Physics file MUST remain completely unexplained and NEVER receive Biology's explanation
        assertNull(
            "Biology explanation MUST NOT appear in Physics file even with identical topic title",
            uiState.savedExplanationForTopic(physDocId, physTopic.topicId, sharedTitle)
        )
        assertTrue(uiState.explanationsForDocument(physDocId).isEmpty())
        assertEquals(listOf("topic_phys_energy"), uiState.topicsForDocument(physDocId).map { it.topicId })

        // Unindexed third file MUST get null map and empty topics (zero fallback leakage!)
        assertNull(uiState.knowledgeMapForDocument("doc_chemistry_unindexed"))
        assertTrue(uiState.topicsForDocument("doc_chemistry_unindexed").isEmpty())
        assertTrue(uiState.explanationsForDocument("doc_chemistry_unindexed").isEmpty())
    }

    @Test
    fun reexplain_createsNonDestructiveVersionHistoryAndAllowsViewingAnyVersion() = runBlocking {
        val dao = db.documentIntelligenceDao()
        val subjectId = "subj_bio"
        val docId = "doc_cells"
        val topicId = "topic_mitosis"
        val expId = DeepTopicTeachingEngine.buildStableTopicExplanationId(
            documentId = docId,
            topicId = topicId,
            topicQuery = "الانقسام المتساوي",
            languageCode = "ar",
            includeExternalKnowledge = false
        )

        // Save Version 1
        val v1Exp = TopicExplanationEntity(
            explanationId = expId,
            subjectId = subjectId,
            documentId = docId,
            workflowType = "TOPIC",
            topicId = topicId,
            topicQuery = "الانقسام المتساوي",
            materialHash = "hash_cells_1",
            title = "الانقسام المتساوي",
            fullMarkdown = "## النسخة 1\nشرح أولي للانقسام المتساوي [Cells.pdf - ص 2].",
            modelUsed = "gemini-3.8-flash",
            providerUsed = "GEMINI",
            versionNumber = 1,
            totalVersions = 1,
            createdAtMillis = 1000L,
            updatedAtMillis = 1000L
        )
        dao.saveExplanationWithVersionAtomically(
            v1Exp,
            TopicExplanationVersionEntity(
                versionId = "${expId}::v1",
                explanationId = expId,
                subjectId = subjectId,
                documentId = docId,
                topicId = topicId,
                topicTitle = "الانقسام المتساوي",
                versionNumber = 1,
                fullMarkdown = v1Exp.fullMarkdown,
                modelUsed = "gemini-3.8-flash",
                providerUsed = "GEMINI",
                createdAtMillis = 1000L
            )
        )

        // Re-explain -> Version 2 (with reason)
        val v2Exp = v1Exp.copy(
            fullMarkdown = "## النسخة 2\nشرح أعمق مع خطوات الطور التمهيدي والاستوائي [Cells.pdf - ص 2].",
            modelUsed = "llama-3.3-70b-versatile",
            providerUsed = "GROQ",
            versionNumber = 2,
            totalVersions = 2,
            regenerationReason = "الشرح السابق مختصر — أريد تفصيلاً أعمق",
            updatedAtMillis = 2000L
        )
        dao.saveExplanationWithVersionAtomically(
            v2Exp,
            TopicExplanationVersionEntity(
                versionId = "${expId}::v2",
                explanationId = expId,
                subjectId = subjectId,
                documentId = docId,
                topicId = topicId,
                topicTitle = "الانقسام المتساوي",
                versionNumber = 2,
                fullMarkdown = v2Exp.fullMarkdown,
                modelUsed = "llama-3.3-70b-versatile",
                providerUsed = "GROQ",
                regenerationReason = v2Exp.regenerationReason,
                createdAtMillis = 2000L
            )
        )

        // Re-explain -> Version 3
        val v3Exp = v2Exp.copy(
            fullMarkdown = "## النسخة 3\nشرح شامل بالأمثلة والفرق بين الانقسام المتساوي والمنصف [Cells.pdf - ص 3].",
            modelUsed = "gemini-3.6-flash",
            providerUsed = "GEMINI",
            versionNumber = 3,
            totalVersions = 3,
            regenerationReason = "أمثلة عملية وتطبيقات أكثر",
            updatedAtMillis = 3000L
        )
        dao.saveExplanationWithVersionAtomically(
            v3Exp,
            TopicExplanationVersionEntity(
                versionId = "${expId}::v3",
                explanationId = expId,
                subjectId = subjectId,
                documentId = docId,
                topicId = topicId,
                topicTitle = "الانقسام المتساوي",
                versionNumber = 3,
                fullMarkdown = v3Exp.fullMarkdown,
                modelUsed = "gemini-3.6-flash",
                providerUsed = "GEMINI",
                regenerationReason = v3Exp.regenerationReason,
                createdAtMillis = 3000L
            )
        )

        val storedVersions = dao.getVersionsForExplanation(expId)
        assertEquals("All 3 versions MUST be preserved non-destructively", 3, storedVersions.size)
        assertEquals(listOf(3, 2, 1), storedVersions.map { it.versionNumber })

        val latest = dao.getTopicExplanationById(expId)!!
        assertEquals(3, latest.versionNumber)
        assertEquals(3, latest.totalVersions)

        // Switching to v1 in UI state renders v1 content & provider without modifying DB
        val uiStateViewingV1 = DocumentIntelligenceUiState(
            activeExplanation = latest,
            activeExplanationVersions = storedVersions,
            selectedVersionNumber = 1
        )
        val displayedV1 = uiStateViewingV1.displayedActiveExplanation()!!
        assertEquals(1, displayedV1.versionNumber)
        assertTrue(displayedV1.fullMarkdown.contains("النسخة 1"))
        assertEquals("GEMINI", displayedV1.providerUsed)

        // Switching to v2 renders GROQ v2 with regenerationReason
        val displayedV2 = uiStateViewingV1.copy(selectedVersionNumber = 2).displayedActiveExplanation()!!
        assertEquals(2, displayedV2.versionNumber)
        assertEquals("GROQ", displayedV2.providerUsed)
        assertTrue(displayedV2.regenerationReason.contains("مختصر"))

        // Returning to latest (null selection) renders v3
        val displayedLatest = uiStateViewingV1.copy(selectedVersionNumber = null).displayedActiveExplanation()!!
        assertEquals(3, displayedLatest.versionNumber)
        assertTrue(displayedLatest.fullMarkdown.contains("النسخة 3"))
    }

    @Test
    fun migration13To14_preservesAllExistingExplanationsAndBackfillsVersion1() {
        val dbFile = File(context.cacheDir, "test_migration_13_14_${System.nanoTime()}.db")
        if (dbFile.exists()) dbFile.delete()
        try {
            // Create a genuine SQLite v13 `topic_explanations` schema with pre-existing row
            val rawDb = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
            rawDb.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `topic_explanations` (
                    `explanationId` TEXT NOT NULL,
                    `subjectId` TEXT NOT NULL,
                    `documentId` TEXT NOT NULL,
                    `workflowType` TEXT NOT NULL,
                    `topicId` TEXT NOT NULL,
                    `topicQuery` TEXT NOT NULL,
                    `pageNumber` INTEGER NOT NULL,
                    `materialHash` TEXT NOT NULL,
                    `languageCode` TEXT NOT NULL,
                    `title` TEXT NOT NULL,
                    `fullMarkdown` TEXT NOT NULL,
                    `sectionsJson` TEXT NOT NULL,
                    `sourcePageNumbersJson` TEXT NOT NULL,
                    `retrievedBlockIdsJson` TEXT NOT NULL,
                    `coveredBlockIdsJson` TEXT NOT NULL,
                    `uncoveredReasonsJson` TEXT NOT NULL,
                    `coveragePercent` INTEGER NOT NULL,
                    `modelUsed` TEXT NOT NULL,
                    `updatedAtMillis` INTEGER NOT NULL,
                    PRIMARY KEY(`explanationId`)
                )
                """.trimIndent()
            )
            rawDb.execSQL(
                """
                INSERT INTO `topic_explanations` VALUES (
                    'legacy_exp_1', 'subj_1', 'doc_1', 'TOPIC', 'topic_1', 'ATP Synthesis', 0,
                    'hash_legacy_1', 'ar', 'ATP Synthesis', '## Legacy Deep Explanation Content',
                    '[]', '[1,2]', '["b1"]', '["b1"]', '[]', 100, 'gemini-3.8-flash', 1700000123456
                )
                """.trimIndent()
            )
            rawDb.close()

            // Run real MIGRATION_13_14 via SupportSQLiteOpenHelper
            val helper = FrameworkSQLiteOpenHelperFactory().create(
                androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
                    .name(dbFile.absolutePath)
                    .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(14) {
                        override fun onCreate(db: SupportSQLiteDatabase) = Unit
                        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                    })
                    .build()
            )
            val writable = helper.writableDatabase
            StudyLocalDatabase.MIGRATION_13_14.migrate(writable)

            // Verify zero data loss & new columns backfilled
            writable.query(
                "SELECT explanationId, fullMarkdown, versionNumber, totalVersions, providerUsed, createdAtMillis FROM topic_explanations WHERE explanationId = 'legacy_exp_1'"
            ).use { cursor ->
                assertTrue("Legacy row MUST survive migration", cursor.moveToFirst())
                assertEquals("## Legacy Deep Explanation Content", cursor.getString(1))
                assertEquals(1, cursor.getInt(2))
                assertEquals(1, cursor.getInt(3))
                assertEquals("GEMINI", cursor.getString(4))
                assertEquals(1700000123456L, cursor.getLong(5))
            }

            // Verify automatic v1 snapshot backfill in topic_explanation_versions
            writable.query(
                "SELECT versionId, versionNumber, fullMarkdown, documentId, topicId FROM topic_explanation_versions WHERE explanationId = 'legacy_exp_1'"
            ).use { cursor ->
                assertTrue("Version 1 MUST be backfilled automatically", cursor.moveToFirst())
                assertEquals("legacy_exp_1::v1", cursor.getString(0))
                assertEquals(1, cursor.getInt(1))
                assertEquals("## Legacy Deep Explanation Content", cursor.getString(2))
                assertEquals("doc_1", cursor.getString(3))
                assertEquals("topic_1", cursor.getString(4))
            }
            helper.close()
        } finally {
            dbFile.delete()
        }
    }

    @Test
    fun backupSerializer_roundTripsExplanationVersionsAndNewFields() {
        val exp = TopicExplanationEntity(
            explanationId = "exp_bio_1",
            subjectId = "subj_1",
            documentId = "doc_bio",
            workflowType = "TOPIC",
            topicId = "topic_dna",
            topicQuery = "DNA Replication",
            materialHash = "hash_dna_1",
            title = "DNA Replication",
            fullMarkdown = "Version 2 explanation",
            providerUsed = "GROQ",
            modelUsed = "llama-3.3-70b-versatile",
            versionNumber = 2,
            totalVersions = 2,
            createdAtMillis = 1000L,
            updatedAtMillis = 2000L,
            regenerationReason = "More examples"
        )
        val ver = TopicExplanationVersionEntity(
            versionId = "exp_bio_1::v1",
            explanationId = "exp_bio_1",
            subjectId = "subj_1",
            documentId = "doc_bio",
            topicId = "topic_dna",
            topicTitle = "DNA Replication",
            versionNumber = 1,
            fullMarkdown = "Version 1 explanation",
            providerUsed = "GEMINI",
            modelUsed = "gemini-3.8-flash",
            createdAtMillis = 1000L
        )
        val snapshot = BackupDatabaseSnapshot(
            topicExplanations = listOf(exp),
            topicExplanationVersions = listOf(ver)
        )
        val outFile = File(context.cacheDir, "test_backup_v14_${System.nanoTime()}.json")
        try {
            BackupSerializer.writeDatabaseSnapshotToFile(snapshot, outFile)
            val restored = BackupSerializer.readDatabaseSnapshotFromFile(outFile)

            assertEquals(1, restored.topicExplanations.size)
            val rExp = restored.topicExplanations.first()
            assertEquals(2, rExp.versionNumber)
            assertEquals(2, rExp.totalVersions)
            assertEquals("GROQ", rExp.providerUsed)
            assertEquals("More examples", rExp.regenerationReason)

            assertEquals(1, restored.topicExplanationVersions.size)
            val rVer = restored.topicExplanationVersions.first()
            assertEquals("exp_bio_1::v1", rVer.versionId)
            assertEquals("Version 1 explanation", rVer.fullMarkdown)
            assertEquals("GEMINI", rVer.providerUsed)
        } finally {
            outFile.delete()
        }
    }

    @Test
    fun ragRetriever_strictlyScopesChunksToSingleFileAndFormatsCitations() {
        val bioChunk = PdfChunkEntity(
            id = 1L,
            subjectId = "subj_1",
            pdfFileId = "doc_bio",
            fileName = "Biology.pdf",
            pageNumber = 4,
            chunkIndex = 0,
            text = "Mitochondria generate ATP cellular energy through oxidative phosphorylation.",
            normalizedText = RagRetriever.normalizeForSearch("Mitochondria generate ATP cellular energy through oxidative phosphorylation.")
        )
        val physChunk = PdfChunkEntity(
            id = 2L,
            subjectId = "subj_1",
            pdfFileId = "doc_phys",
            fileName = "Physics.pdf",
            pageNumber = 9,
            chunkIndex = 0,
            text = "Kinetic energy equals half mass times velocity squared in mechanics.",
            normalizedText = RagRetriever.normalizeForSearch("Kinetic energy equals half mass times velocity squared in mechanics.")
        )

        val physOnly = RagRetriever.retrieveRelevantChunks(
            allChunks = listOf(bioChunk, physChunk),
            query = "energy",
            scopeFileId = "doc_phys",
            topK = 5
        )
        assertEquals(1, physOnly.size)
        assertEquals("doc_phys", physOnly.first().pdfFileId)

        val promptContext = RagRetriever.formatGroundedContextWithCitations(
            chunks = physOnly,
            includeExternalContext = true,
            isArabic = true
        )
        assertTrue(promptContext.contains("Physics.pdf"))
        assertFalse(promptContext.contains("Biology.pdf"))
        assertTrue(promptContext.contains("[معلومة إضافية من خارج المصدر]"))
    }

    @Test
    fun scholarAiGateway_enforcesGeminiOnlyAndSupportsHybridRemoteUnaryAndSseStream() = runBlocking {
        // 1. Verify Gemini is the only provider in the resolved execution plan
        val gatewayDirect = ScholarAiGateway()
        val reqGemini = GatewayGenerationRequest(
            selectedModel = GeminiModelOption.GEMINI_3_8_FLASH,
            providerKeys = ProviderApiKeys(
                geminiKey = "AIzaTestKey1234567890"
            ),
            prompt = "اشرح الانقسام الخلوي"
        )
        val planStrict = gatewayDirect.resolveExecutionPlan(reqGemini)
        assertEquals(listOf(AiProvider.GEMINI), planStrict.map { it.first })
        assertEquals(listOf(GeminiModelOption.GEMINI_3_8_FLASH.modelId), planStrict.map { it.second })

        // 2. Verify Hybrid Remote Gateway (Unary + SSE Streaming + Bearer Auth + Provider Headers)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        var capturedAuthHeader = ""
        var capturedProviderHeader = ""
        server.createContext("/v1/generate") { ex ->
            capturedAuthHeader = ex.requestHeaders.getFirst("Authorization") ?: ""
            capturedProviderHeader = ex.requestHeaders.getFirst("X-ScholarAI-Provider") ?: ""
            val resp = """{"text":"شرح منظم عبر البوابة الهجينة [Biology.pdf - ص 1].","provider":"GEMINI","model":"gemini-3.8-flash","wasFallback":false,"usage":{"promptTokens":12,"outputTokens":24,"totalTokens":36}}"""
            val bytes = resp.toByteArray(Charsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.createContext("/v1/stream") { ex ->
            val sse = "data: {\"delta\":\"مرحباً\",\"provider\":\"GEMINI\",\"model\":\"gemini-3.8-flash\"}\n\n" +
                "data: {\"delta\":\" \"}\n\n" +
                "data: {\"delta\":\"بكم في ScholarAI.\",\"finishReason\":\"STOP\"}\n\n" +
                "data: [DONE]\n\n"
            val bytes = sse.toByteArray(Charsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "text/event-stream")
            ex.responseHeaders.add("X-ScholarAI-Provider-Used", "GEMINI")
            ex.responseHeaders.add("X-ScholarAI-Model-Used", "gemini-3.8-flash")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}"
            val remoteGateway = ScholarAiGateway {
                ScholarAiGatewayConfig(
                    remoteEndpointUrl = baseUrl,
                    remoteAuthTokenProvider = { "firebase_id_token_sample" },
                    preferRemoteWhenConfigured = true
                )
            }

            val unary = remoteGateway.generate(reqGemini)
            assertEquals("Bearer firebase_id_token_sample", capturedAuthHeader)
            assertEquals("GEMINI", capturedProviderHeader)
            assertEquals(GatewayExecutionMode.REMOTE_HYBRID_GATEWAY, unary.executionMode)
            assertEquals(AiProvider.GEMINI, unary.providerUsed)
            assertFalse(unary.wasFallback)
            assertEquals(36, unary.usage.totalTokens)

            var streamMetaModel = ""
            val chunks = remoteGateway.stream(reqGemini) { completion ->
                streamMetaModel = completion.modelUsed
            }.toList()
            assertEquals("مرحباً بكم في ScholarAI.", chunks.joinToString(""))
            assertEquals("gemini-3.8-flash", streamMetaModel)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun remoteStreamingPreservesPartialTextAndRejectsFalseCompletion() = runBlocking {
        val request = GatewayGenerationRequest(
            selectedModel = GeminiModelOption.GEMINI_3_8_FLASH,
            prompt = "Explain"
        )
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val frames = listOf(
            """{"delta":"partial"}""",
            """{"delta":"partial","finishReason":"MAX_TOKENS"}""" + "\n\ndata: [DONE]",
            """{"delta":"partial"}""" + "\n\ndata: " + """{"error":"interrupted"}"""
        )
        val nextFrame = java.util.concurrent.atomic.AtomicInteger()
        server.createContext("/v1/stream") { exchange ->
            val bytes = "data: ${frames[nextFrame.getAndIncrement()]}\n\n".toByteArray()
            exchange.responseHeaders.add("Content-Type", "text/event-stream")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val gateway = ScholarAiGateway {
                ScholarAiGatewayConfig(remoteEndpointUrl = "http://127.0.0.1:${server.address.port}")
            }
            repeat(frames.size) {
                var completed = false
                val failure = runCatching { gateway.stream(request) { completed = true }.toList() }.exceptionOrNull()
                assertFalse(completed)
                assertTrue(failure is com.example.data.ai.AiStreamingInterruptedException)
                assertEquals("partial", (failure as com.example.data.ai.AiStreamingInterruptedException).partialText)
            }
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun scholarAiPersonaQualityEvaluatorAndOpenSourceRegistryWorkHonestyFirst() {
        val systemPrompt = ScholarAiPersonaConfig.buildEducationalSystemPrompt(
            language = AppLanguage.AR,
            documentTitle = "Biology_Ch1.pdf",
            includeExternalContext = true
        )
        assertTrue(systemPrompt.contains("Biology_Ch1.pdf"))
        assertTrue(systemPrompt.contains(ScholarAiPersonaConfig.EXTERNAL_CONTEXT_TAG_AR))

        val highQualitySample = """
            ## لماذا تحتاج الخلية إلى ATP؟
            تعتمد الخلية على جزيء ATP لأن التفاعلات الكيميائية الحيوية تحتاج طاقة فورية ومنضبطة [Biology_Ch1.pdf - ص 1].
            الآلية تعمل خطوة بخطوة عبر الفسفرة التأكسدية، وبالتالي يؤدي تحلل الرابطة الفوسفاتية إلى إطلاق الطاقة [Biology_Ch1.pdf - ص 2].
            ## مثال تطبيقي
            في العضلات، يتم استهلاك ATP أثناء الانقباض [Biology_Ch1.pdf - ص 3].
            [معلومة إضافية من خارج المصدر]
            يمكن تشبيه ATP بالبطارية القابلة لإعادة الشحن داخل الخلية.
        """.trimIndent()
        val report = AiResponseQualityEvaluator.evaluate(
            responseText = highQualitySample,
            expectedDocumentPages = setOf(1, 2, 3),
            expectsExternalContextSeparation = true
        )
        assertTrue("High-quality grounded explanation should meet standard (score=${report.overallScore})", report.meetsAcademicStandard)
        assertEquals(3, report.citationCount)
        assertTrue(report.hasConceptualDepthSignals)
        assertTrue(report.separatesExternalContextCleanly)

        // All open-source candidates honestly start as UNBENCHMARKED (no fabricated claims!)
        assertTrue(OpenSourceModelRegistry.candidates.all { it.verificationStatus == BenchmarkVerificationStatus.UNBENCHMARKED })
        val measured = OpenSourceModelRegistry.scoreMeasuredOutputs(
            candidateId = "gemini-3.8-flash",
            outputs = listOf(highQualitySample),
            latenciesMs = listOf(850L),
            expectedPages = setOf(1, 2, 3)
        )
        assertTrue(measured.qualityScore >= 70)
        assertEquals(100, measured.citationAccuracyScore)
        assertFalse(NoOpOnDeviceModelAdapter.isModelDownloadedAndReady())
    }
}
