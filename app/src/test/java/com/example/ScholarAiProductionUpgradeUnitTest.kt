package com.example

import com.example.core.AiFallbackPolicy
import com.example.core.AppLanguage
import com.example.core.SecureLocalKeyCipher
import com.example.core.StudyErrorCategory
import com.example.core.StudyErrorFormatter
import com.example.data.ai.GeminiDirectRestClient
import com.example.data.ai.GeminiModelOption
import com.example.data.ai.ModelAvailabilityState
import com.example.data.local.LocalChatMessageEntity
import com.example.data.local.LocalConversationEntity
import com.example.data.local.toDomain
import com.example.data.local.PdfChunkEntity
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.data.remote.TutorChatMessage
import com.example.domain.ai.AiTaskProfile
import com.example.domain.ai.ContentHashUtil
import com.example.domain.ai.GeminiThinkingConfigResolver
import com.example.domain.intelligence.DocumentBlockType
import com.example.domain.intelligence.DocumentStructureExtractor
import com.example.domain.pdf.NativePdfTextExtractor
import com.example.domain.rag.EvidenceSufficiency
import com.example.domain.rag.PdfSourceAnchor
import com.example.domain.rag.QueryIntent
import com.example.domain.rag.QueryUnderstandingEngine
import com.example.domain.rag.RagRetriever
import com.example.domain.rag.SemanticEmbeddingEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import javax.crypto.KeyGenerator

/**
 * Comprehensive pure-JVM unit tests validating all production architecture upgrades:
 * - Gemini model catalog (3.8 Flash, 3.6 Flash, 3.5 Flash compatibility, 3.5 Flash-Lite, Gen 4)
 * - Transparent Gemini 3.5 -> 3.6 routing metadata & fallback cascade
 * - HTTP error classification (400/401/403/404/429/503/timeout/network)
 * - SecureLocalKeyCipher AES-256-GCM encryption & legacy plaintext migration
 * - QueryUnderstandingEngine intent classification, follow-ups, bilingual expansion
 * - Hybrid RAG (BM25 + RRF semantic fusion + lexical fallback + deduplication + sufficiency)
 * - Strict verified citation filtering & document isolation
 * - PDF scientific symbol preservation & conservative table reconstruction
 * - Hardened multi-dimensional analysis cache key isolation
 * - Conversation entity mapping
 */
class ScholarAiProductionUpgradeUnitTest {

    @Before
    fun resetFallbackCooldowns() {
        AiFallbackPolicy.clearExhaustedModels()
    }

    // -------------------------------------------------------------------------
    // 1. GEMINI MODEL CATALOG, 3.5 -> 3.6 ROUTING & FALLBACK POLICY
    // -------------------------------------------------------------------------

    @Test
    fun geminiModelCatalog_containsRequiredFlashModelsAndCompatibilityMetadata() {
        val ids = GeminiModelOption.entries.map { it.modelId }
        assertTrue(ids.contains("gemini-3.8-flash"))
        assertTrue(ids.contains("gemini-3.6-flash"))
        assertTrue(ids.contains("gemini-3.5-flash"))
        assertTrue(ids.contains("gemini-3.5-flash-lite"))

        val m35 = GeminiModelOption.fromModelId("gemini-3.5-flash")
        assertEquals(GeminiModelOption.GEMINI_3_5_FLASH, m35)
        assertEquals("gemini-3.6-flash", m35.compatibilityRoutedTo)

        val m36 = GeminiModelOption.fromModelId("gemini-3.6-flash")
        assertEquals(GeminiModelOption.GEMINI_3_6_FLASH, m36)
        assertEquals(null, m36.compatibilityRoutedTo)

        // Free Gen 4 Hydrogen preserved and marked for live validation; paid Blaze Gemini models removed
        assertTrue(GeminiModelOption.GEMINI_4_HYDROGEN.requiresLiveValidation)
        assertTrue(ids.none { it == "gemini-4-carbon" || it == "gemini-4-argon" || it == "gemini-4-neon" })
        // Gemini-only catalog (external third-party providers removed in favor of Firebase AI Logic)
        assertTrue(GeminiModelOption.entries.all { it.provider == com.example.data.ai.AiProvider.GEMINI })
        assertTrue(ids.none { it == "gpt-4o" || it == "deepseek-chat" || it == "claude-sonnet-4-20250514" })
    }

    @Test
    fun gemini35To36Routing_isReportedTransparentlyWithoutHidingActualModelVersion() {
        // Case A: User requested gemini-3.5-flash, API response returned modelVersion = gemini-3.6-flash
        val routed = AiFallbackPolicy.resolveExecutionMetadata(
            requestedModelId = "gemini-3.5-flash",
            attemptedModelId = "gemini-3.5-flash",
            reportedModelVersion = "gemini-3.6-flash"
        )
        assertEquals("gemini-3.5-flash", routed.requestedModelId)
        assertEquals("gemini-3.6-flash", routed.actualModelId)
        assertTrue(routed.wasRouted)
        assertFalse(routed.wasFallback)
        assertTrue(routed.routingNote.contains("gemini-3.5-flash"))
        assertTrue(routed.routingNote.contains("gemini-3.6-flash"))

        // Case B: User requested gemini-3.8-flash, quota fallback executed gemini-3.6-flash
        val fallback = AiFallbackPolicy.resolveExecutionMetadata(
            requestedModelId = "gemini-3.8-flash",
            attemptedModelId = "gemini-3.6-flash",
            reportedModelVersion = "gemini-3.6-flash"
        )
        assertEquals("gemini-3.8-flash", fallback.requestedModelId)
        assertEquals("gemini-3.6-flash", fallback.actualModelId)
        assertTrue(fallback.wasFallback)
        assertFalse(fallback.wasRouted)
    }

    @Test
    fun fallbackCascade_prioritizesPreferredAndSeparates404From429Quota() {
        val now = 1_000_000L
        val chain = AiFallbackPolicy.buildCandidateModelIds(GeminiModelOption.GEMINI_3_6_FLASH, nowMs = now)
        assertEquals("gemini-3.6-flash", chain.first())
        assertTrue(chain.contains("gemini-3.8-flash"))
        assertTrue(chain.contains("gemini-3.5-flash"))
        assertTrue(chain.contains("gemini-3.5-flash-lite"))

        // Mark 3.8 as 404 unavailable, 3.6 as 429 quota exhausted
        AiFallbackPolicy.markModelExhausted("gemini-3.8-flash", errorMessage = "HTTP 404 not found", isUnavailable404 = true, nowMs = now)
        AiFallbackPolicy.markModelExhausted("gemini-3.6-flash", errorMessage = "HTTP 429 retry-after: 60", isUnavailable404 = false, nowMs = now)

        val statuses = AiFallbackPolicy.getQuotaStatusMap(
            nowMs = now + 1000L,
            liveDiscoveredModels = setOf("gemini-3.5-flash-lite")
        )
        assertEquals(ModelAvailabilityState.UNAVAILABLE_404, statuses["gemini-3.8-flash"]?.availabilityState)
        assertEquals(ModelAvailabilityState.QUOTA_EXHAUSTED, statuses["gemini-3.6-flash"]?.availabilityState)
        assertEquals(ModelAvailabilityState.COMPATIBILITY_ROUTED, statuses["gemini-3.5-flash"]?.availabilityState)
        assertEquals(ModelAvailabilityState.LIVE_VERIFIED, statuses["gemini-3.5-flash-lite"]?.availabilityState)
    }

    @Test
    fun errorClassifier_distinguishes400_401_404_429_503_TimeoutAndNetwork() {
        assertEquals(
            StudyErrorCategory.INVALID_REQUEST,
            StudyErrorFormatter.classifyError(RuntimeException("HTTP 400: Request contains an invalid argument"), hasCustomApiKey = true)
        )
        assertEquals(
            StudyErrorCategory.INVALID_CUSTOM_API_KEY,
            StudyErrorFormatter.classifyError(RuntimeException("HTTP 401: API_KEY_INVALID"), hasCustomApiKey = true)
        )
        assertEquals(
            StudyErrorCategory.MODEL_UNAVAILABLE,
            StudyErrorFormatter.classifyError(RuntimeException("HTTP 404: models/gemini-4-pro is not found"), hasCustomApiKey = true)
        )
        assertEquals(
            StudyErrorCategory.QUOTA_LIMIT,
            StudyErrorFormatter.classifyError(RuntimeException("HTTP 429: RESOURCE_EXHAUSTED"), hasCustomApiKey = true)
        )
        assertEquals(
            StudyErrorCategory.SERVER_OVERLOAD,
            StudyErrorFormatter.classifyError(RuntimeException("HTTP 503: Service Unavailable"), hasCustomApiKey = true)
        )
        assertEquals(
            StudyErrorCategory.TIMEOUT,
            StudyErrorFormatter.classifyError(java.net.SocketTimeoutException("Read timed out"), hasCustomApiKey = true)
        )
        assertEquals(
            StudyErrorCategory.NETWORK,
            StudyErrorFormatter.classifyError(java.net.UnknownHostException("Unable to resolve host"), hasCustomApiKey = true)
        )
    }

    @Test
    fun restClient_parsesLiveEmbeddingModelsAndModelVersionAccurately() {
        val modelsJson = """
            {
              "models": [
                {"name": "models/gemini-3.6-flash", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/text-embedding-004", "supportedGenerationMethods": ["embedContent"]},
                {"name": "models/gemini-embedding-001", "supportedGenerationMethods": ["embedContent"]}
              ]
            }
        """.trimIndent()
        val embedModels = GeminiDirectRestClient.parseEmbeddingModelList(modelsJson)
        assertEquals(listOf("text-embedding-004", "gemini-embedding-001"), embedModels)

        val responseJson = """{"candidates":[],"modelVersion":"gemini-3.6-flash"}"""
        assertEquals("gemini-3.6-flash", GeminiDirectRestClient.extractModelVersionFromRawJson(responseJson))
    }

    @Test
    fun ocrAndRestCascade_prioritizesLiveDiscoveredModelsAndRejectsEmptyInlineMedia() {
        AiFallbackPolicy.clearExhaustedModels()
        // When live discovery returns only Gemini 3.x models, live models MUST appear before unverified Gen 4 entries
        val ocrCandidates = GeminiThinkingConfigResolver.buildOcrCandidateModelIds(
            effectiveOcrModel = GeminiModelOption.GEMINI_3_5_FLASH_LITE,
            userSelected = GeminiModelOption.GEMINI_3_8_FLASH
        )
        val liveOnly3x = listOf("gemini-3.6-flash", "gemini-3.8-flash", "gemini-3.5-flash-lite")
        val resolved = GeminiDirectRestClient.resolveTextModelCandidates(
            cleanKey = "dummy-live",
            primaryCandidates = ocrCandidates,
            liveModelsOverride = liveOnly3x
        )
        assertEquals("gemini-3.5-flash-lite", resolved[0])
        assertEquals("gemini-3.8-flash", resolved[1])
        assertEquals("gemini-3.6-flash", resolved[2])
        // gemini-3.5-flash is also prioritized as compatibility-routed to live gemini-3.6-flash
        assertEquals("gemini-3.5-flash", resolved[3])
        // Unverified Gen 4 models stay at the tail behind live-verified models
        assertTrue(resolved.indexOf("gemini-4-hydrogen") > resolved.indexOf("gemini-3.6-flash"))

        // OCR thinkingConfig must never send integer thinkingBudget to Gemini 3.x / 4.x models (avoids HTTP 400)
        assertNull(GeminiThinkingConfigResolver.resolve("gemini-3.5-flash-lite", AiTaskProfile.VISION_OCR).thinkingBudget)
        assertNull(GeminiThinkingConfigResolver.resolve("gemini-3.8-flash", AiTaskProfile.VISION_OCR).thinkingBudget)
        assertNull(GeminiThinkingConfigResolver.resolve("gemini-3.6-flash", AiTaskProfile.VISION_OCR).thinkingBudget)

        // Empty inlineData payload must fail locally before issuing an invalid HTTP 400 request to Gemini
        var threwForEmptyInline = false
        try {
            GeminiDirectRestClient.buildRequestBodyJson(
                inlineParts = listOf(com.example.data.ai.RestInlinePart("image/jpeg", ByteArray(0))),
                textPrompt = "OCR page",
                useJsonMimeType = false
            )
        } catch (_: IllegalArgumentException) {
            threwForEmptyInline = true
        }
        assertTrue(threwForEmptyInline)
    }

    @Test
    fun deepTeachingAndOverloadFailover_honorsUserModelSkipsDuplicateAliasAndDeprioritizes503() {
        AiFallbackPolicy.clearExhaustedModels()
        // Deep teaching & synthesis must strictly honor user's chosen model (including Flash-Lite)
        assertEquals(
            GeminiModelOption.GEMINI_3_5_FLASH_LITE,
            com.example.data.ai.DocumentIntelligenceModelConfig.deepTeachingModel(GeminiModelOption.GEMINI_3_5_FLASH_LITE)
        )
        assertEquals(
            GeminiModelOption.GEMINI_3_5_FLASH_LITE,
            com.example.data.ai.DocumentIntelligenceModelConfig.crossTopicSynthesisModel(GeminiModelOption.GEMINI_3_5_FLASH_LITE)
        )

        // Redundant compatibility-routed 3.5 <-> 3.6 alias must be skipped once its backend failed in the same cascade
        assertTrue(GeminiDirectRestClient.shouldSkipRedundantRoutedAlias("gemini-3.5-flash", setOf("gemini-3.6-flash")))
        assertTrue(GeminiDirectRestClient.shouldSkipRedundantRoutedAlias("gemini-3.6-flash", setOf("gemini-3.5-flash")))
        assertFalse(GeminiDirectRestClient.shouldSkipRedundantRoutedAlias("gemini-3.5-flash-lite", setOf("gemini-3.6-flash")))

        // Transient HTTP 503 deprioritizes overloaded models behind healthy ones without marking them QUOTA_EXHAUSTED
        val now = 1_700_000_000_000L
        AiFallbackPolicy.markModelTemporarilyOverloaded("gemini-3.8-flash", cooldownMs = 45_000L, nowMs = now)
        AiFallbackPolicy.markModelTemporarilyOverloaded("gemini-3.6-flash", cooldownMs = 45_000L, nowMs = now)
        val ordered = AiFallbackPolicy.buildCandidateModelIds(GeminiModelOption.GEMINI_3_8_FLASH, nowMs = now + 5_000L)
        assertTrue(ordered.indexOf("gemini-3.5-flash-lite") < ordered.indexOf("gemini-3.8-flash"))
        assertTrue(ordered.indexOf("gemini-3.5-flash-lite") < ordered.indexOf("gemini-3.6-flash"))
        assertTrue(ordered.indexOf("gemini-3.5-flash-lite") < ordered.indexOf("gemini-3.5-flash"))
        val quotaMap = AiFallbackPolicy.getQuotaStatusMap(nowMs = now + 5_000L)
        assertFalse(quotaMap["gemini-3.8-flash"]?.isExhausted == true)
    }

    // -------------------------------------------------------------------------
    // 2. SECURE LOCAL KEY CIPHER
    // -------------------------------------------------------------------------

    @Test
    fun secureLocalKeyCipher_encryptsDecryptsAndMigratesPlaintextSafely() {
        val keyGen = KeyGenerator.getInstance("AES").apply { init(256) }
        val secretKey = keyGen.generateKey()

        val rawApiKey = "AIzaSyExampleKeyForUnitTesting1234567890"
        val encrypted = SecureLocalKeyCipher.encryptWithKey(rawApiKey, secretKey)
        assertTrue(SecureLocalKeyCipher.isEncrypted(encrypted))
        assertNotEquals(rawApiKey, encrypted)
        assertFalse(encrypted.contains(rawApiKey))

        val decrypted = SecureLocalKeyCipher.decryptWithKey(encrypted, secretKey)
        assertEquals(rawApiKey, decrypted)

        // Legacy plaintext passes through transparently for seamless migration
        val legacyPlain = "AIzaSyLegacyPlaintextKey"
        assertFalse(SecureLocalKeyCipher.isEncrypted(legacyPlain))
        assertEquals(legacyPlain, SecureLocalKeyCipher.decryptWithKey(legacyPlain, secretKey))

        // Corrupted ciphertext fails closed (returns empty string, never crashes)
        assertEquals("", SecureLocalKeyCipher.decryptWithKey("enc_v1:corrupted:payload", secretKey))
    }

    // -------------------------------------------------------------------------
    // 3. QUERY UNDERSTANDING, HYBRID RAG & STRICT VERIFIED CITATIONS
    // -------------------------------------------------------------------------

    @Test
    fun queryUnderstanding_detectsIntentsPageHintsFollowUpsAndBilingualExpansions() {
        val pageQ = QueryUnderstandingEngine.analyze("اشرح لي صفحة 14 بالتفصيل")
        assertEquals(QueryIntent.PAGE_SPECIFIC, pageQ.intent)
        assertEquals(14, pageQ.pageHint)

        val compQ = QueryUnderstandingEngine.analyze("Compare active transport vs passive diffusion")
        assertEquals(QueryIntent.COMPARISON, compQ.intent)
        assertTrue(compQ.recommendedTopK >= 7)

        val biQ = QueryUnderstandingEngine.analyze("ما هو جهد الغشاء في العصبون؟")
        assertEquals(QueryIntent.DEFINITION, biQ.intent)
        assertTrue(biQ.expandedTerms.any { it.contains("membrane potential", ignoreCase = true) })
        assertTrue(biQ.expandedTerms.any { it.contains("neuron", ignoreCase = true) })

        val history = listOf(
            TutorChatMessage(id = "m1", subjectId = "s1", senderRole = "USER", content = "Explain sodium potassium pump ATPase mechanism")
        )
        val followUp = QueryUnderstandingEngine.analyze("اشرح أكثر", recentHistory = history)
        assertEquals(QueryIntent.FOLLOW_UP, followUp.intent)
        assertTrue(followUp.isFollowUp)
        assertTrue(followUp.effectiveSearchQuery.contains("sodium"))
    }

    @Test
    fun ragRetriever_hybridRrfMergesSemanticScoresDeduplicatesAndFallsBackCleanly() {
        val c1 = PdfChunkEntity(
            id = 1, subjectId = "sub1", pdfFileId = "docA", fileName = "Neuro.pdf",
            pageNumber = 2, chunkIndex = 0,
            text = "Resting Membrane Potential: The Na+/K+ ATPase pump transports 3 Na+ out and 2 K+ into the cell.",
            normalizedText = RagRetriever.normalizeForSearch("Resting Membrane Potential: The Na+/K+ ATPase pump transports 3 Na+ out and 2 K+ into the cell.")
        )
        val c1Dup = c1.copy(id = 2, chunkIndex = 1) // near-identical duplicate should be suppressed
        val c2 = PdfChunkEntity(
            id = 3, subjectId = "sub1", pdfFileId = "docA", fileName = "Neuro.pdf",
            pageNumber = 5, chunkIndex = 0,
            text = "Depolarization occurs when voltage-gated sodium channels open rapidly.",
            normalizedText = RagRetriever.normalizeForSearch("Depolarization occurs when voltage-gated sodium channels open rapidly.")
        )
        val cOtherDoc = PdfChunkEntity(
            id = 4, subjectId = "sub1", pdfFileId = "docB", fileName = "Other.pdf",
            pageNumber = 1, chunkIndex = 0,
            text = "Resting Membrane Potential in cardiac myocytes differs from skeletal muscle.",
            normalizedText = RagRetriever.normalizeForSearch("Resting Membrane Potential in cardiac myocytes differs from skeletal muscle.")
        )

        val analyzed = QueryUnderstandingEngine.analyze("ما هو جهد الغشاء ومضخة الصوديوم؟")

        // Lexical-only fallback (no semantic scores) still retrieves English chunk via bilingual expansion & enforces docA scope
        val lexicalOnly = RagRetriever.retrieveHybrid(
            allChunks = listOf(c1, c1Dup, c2, cOtherDoc),
            analyzedQuery = analyzed,
            scopeFileId = "docA",
            semanticScoresByChunkKey = emptyMap()
        )
        assertFalse(lexicalOnly.usedSemanticEmbeddings)
        assertTrue(lexicalOnly.chunks.isNotEmpty())
        assertTrue(lexicalOnly.chunks.all { it.pdfFileId == "docA" })
        // Duplicate c1Dup was deduplicated
        assertEquals(1, lexicalOnly.chunks.count { it.pageNumber == 2 })

        // Hybrid RRF with semantic scores promotes semantically matched depolarization chunk too
        val semScores = mapOf(
            RagRetriever.chunkStableKey(c2) to 0.92,
            RagRetriever.chunkStableKey(c1) to 0.85
        )
        val hybrid = RagRetriever.retrieveHybrid(
            allChunks = listOf(c1, c1Dup, c2, cOtherDoc),
            analyzedQuery = analyzed,
            scopeFileId = "docA",
            semanticScoresByChunkKey = semScores,
            embeddingModelUsed = "gemini-embedding-001"
        )
        assertTrue(hybrid.usedSemanticEmbeddings)
        assertEquals("gemini-embedding-001", hybrid.embeddingModelUsed)
        assertEquals(EvidenceSufficiency.STRONG, hybrid.sufficiency)
        assertTrue(hybrid.chunks.any { it.pageNumber == 5 })

        // Unrelated query -> INSUFFICIENT evidence
        val emptyResult = RagRetriever.retrieveHybrid(
            allChunks = listOf(c1, c2),
            analyzedQuery = QueryUnderstandingEngine.analyze("quantum chromodynamics quarks"),
            scopeFileId = "docA"
        )
        assertEquals(EvidenceSufficiency.INSUFFICIENT, emptyResult.sufficiency)
        assertTrue(emptyResult.chunks.isEmpty())
    }

    @Test
    fun citationValidation_rejectsWrongDocumentOutOfRangePageAndFabricatedCitations() {
        val docA = PdfFileEntity(
            id = "docA", subjectId = "sub1", displayName = "Physiology.pdf",
            localPath = "/tmp/p.pdf", fileSizeBytes = 1024L, pageCount = 10, sortOrder = 0, contentHash = "fp_abc123"
        )
        val docB = PdfFileEntity(
            id = "docB", subjectId = "sub1", displayName = "Anatomy.pdf",
            localPath = "/tmp/a.pdf", fileSizeBytes = 1024L, pageCount = 5, sortOrder = 1, contentHash = "fp_xyz789"
        )
        val page2 = PdfPageEntity(
            id = 1, subjectId = "sub1", pdfFileId = "docA", fileName = "Physiology.pdf",
            pageNumber = 2, extractedText = "Action potential reaches +40 mV during depolarization."
        )
        val evidenceChunk = PdfChunkEntity(
            id = 1, subjectId = "sub1", pdfFileId = "docA", fileName = "Physiology.pdf",
            pageNumber = 2, chunkIndex = 0, text = page2.extractedText,
            normalizedText = RagRetriever.normalizeForSearch(page2.extractedText)
        )

        val validAnchor = PdfSourceAnchor(documentId = "docA", documentName = "Physiology.pdf", pageNumber = 2, exactQuote = "Action potential reaches +40 mV")
        val outOfRangePage = PdfSourceAnchor(documentId = "docA", documentName = "Physiology.pdf", pageNumber = 99)
        val fabricatedPage = PdfSourceAnchor(documentId = "docA", documentName = "Physiology.pdf", pageNumber = 7, exactQuote = "Invented quote")
        val wrongScopeDoc = PdfSourceAnchor(documentId = "docB", documentName = "Anatomy.pdf", pageNumber = 1)
        val unknownDoc = PdfSourceAnchor(documentId = "docZ", documentName = "Fake.pdf", pageNumber = 1)

        val verified = RagRetriever.validateSourceAnchors(
            anchors = listOf(validAnchor, outOfRangePage, fabricatedPage, wrongScopeDoc, unknownDoc),
            files = listOf(docA, docB),
            pages = listOf(page2),
            evidenceChunks = listOf(evidenceChunk),
            scopeFileId = "docA"
        )
        assertEquals(1, verified.size)
        assertEquals("docA", verified.first().documentId)
        assertEquals("fp_abc123", verified.first().documentFingerprint)
        assertEquals("docA:p2:c0", verified.first().chunkId)

        // Storage round-trip preserves fingerprint and chunkId
        val serialized = verified.first().toStorageString()
        val restored = PdfSourceAnchor.fromStorageString(serialized)
        assertNotNull(restored)
        assertEquals("fp_abc123", restored?.documentFingerprint)
        assertEquals("docA:p2:c0", restored?.chunkId)
    }

    @Test
    fun semanticVectorHelpers_computeAccurateCosineSimilarityAndCsvRoundTrip() {
        val a = floatArrayOf(1f, 0f, 0f)
        val b = floatArrayOf(1f, 0f, 0f)
        val c = floatArrayOf(0f, 1f, 0f)
        assertEquals(1.0, SemanticEmbeddingEngine.cosineSimilarity(a, b), 1e-6)
        assertEquals(0.0, SemanticEmbeddingEngine.cosineSimilarity(a, c), 1e-6)

        val encoded = SemanticEmbeddingEngine.encodeFloatVector(floatArrayOf(0.25f, -0.5f, 0.75f))
        val decoded = SemanticEmbeddingEngine.decodeFloatVector(encoded)
        assertEquals(3, decoded.size)
        assertEquals(0.25f, decoded[0], 1e-4f)
        assertEquals(-0.5f, decoded[1], 1e-4f)
    }

    // -------------------------------------------------------------------------
    // 4. PDF SCIENTIFIC SYMBOL FIDELITY & TABLE RECONSTRUCTION
    // -------------------------------------------------------------------------

    @Test
    fun pdfCleaner_preservesGreekMathSubscriptsSuperscriptsAndReconstructsTables() {
        val rawScientific = """
            ΔG° = ΔH° − TΔS° ≤ 0 (α, β, γ, μ, Ω, λ)
            H₂O + CO₂ ⇌ H₂CO₃ → H⁺ + HCO₃⁻
            Velocity = 9.81 m/s² ± 0.05 ≈ 10 m/s²
            
            Ion	Intracellular (mM)	Extracellular (mM)
            Na⁺	15	145
            K⁺	150	4
            Cl⁻		110
        """.trimIndent()

        val cleaned = NativePdfTextExtractor.cleanScientificPdfText(rawScientific)
        // Greek & math operators preserved
        assertTrue(cleaned.contains("ΔG°"))
        assertTrue(cleaned.contains("≤"))
        assertTrue(cleaned.contains("α, β, γ, μ, Ω, λ"))
        // Subscripts, superscripts, equilibrium arrows preserved
        assertTrue(cleaned.contains("H₂O"))
        assertTrue(cleaned.contains("⇌"))
        assertTrue(cleaned.contains("→"))
        assertTrue(cleaned.contains("HCO₃⁻"))
        assertTrue(cleaned.contains("m/s²"))
        assertTrue(cleaned.contains("±"))
        assertTrue(cleaned.contains("≈"))
        // Table reconstructed with empty cell preserved (NOT invented!)
        assertTrue(cleaned.contains("| Ion | Intracellular (mM) | Extracellular (mM) |"))
        assertTrue(cleaned.contains("| --- | --- | --- |"))
        assertTrue(cleaned.contains("| Cl⁻ |  | 110 |"))
        assertFalse(cleaned.contains("[table-structure-uncertain]"))

        // Ragged/malformed table is explicitly flagged as uncertain instead of inventing values
        val raggedTable = """
            Metric	Value	Unit
            Km	0.45
            Vmax	120	μmol/min
        """.trimIndent()
        val raggedOut = NativePdfTextExtractor.reconstructConservativeTables(raggedTable)
        assertTrue(raggedOut.contains("[table-structure-uncertain]"))
        assertEquals(DocumentBlockType.TABLE, DocumentStructureExtractor.classifyBlockType(raggedOut))
        assertEquals(DocumentBlockType.FOOTNOTE, DocumentStructureExtractor.classifyBlockType("* Values measured at 37 °C."))
    }

    // -------------------------------------------------------------------------
    // 5. CACHE KEY HARDENING & CONVERSATION MODEL INTEGRITY
    // -------------------------------------------------------------------------

    @Test
    fun analysisCacheKey_isolatesByUserModelPromptVersionAndContextWhileStayingBackwardCompatible() {
        val legacy = ContentHashUtil.buildAnalysisCacheKey(
            subjectId = "s1", operationType = "SUMMARY", scopeFileId = "f1",
            materialHash = "hash1", focusKey = "", languageCode = "ar"
        )
        val sameDefaults = ContentHashUtil.buildAnalysisCacheKey(
            subjectId = "s1", operationType = "SUMMARY", scopeFileId = "f1",
            materialHash = "hash1", focusKey = "", languageCode = "ar",
            userId = "local", modelId = "", promptVersion = "v1", contextHash = ""
        )
        assertEquals(legacy, sameDefaults)

        val otherModel = ContentHashUtil.buildAnalysisCacheKey(
            subjectId = "s1", operationType = "SUMMARY", scopeFileId = "f1",
            materialHash = "hash1", focusKey = "", languageCode = "ar",
            modelId = "gemini-3.8-flash"
        )
        val otherUser = ContentHashUtil.buildAnalysisCacheKey(
            subjectId = "s1", operationType = "SUMMARY", scopeFileId = "f1",
            materialHash = "hash1", focusKey = "", languageCode = "ar",
            userId = "uid_user2"
        )
        val otherVersion = ContentHashUtil.buildAnalysisCacheKey(
            subjectId = "s1", operationType = "SUMMARY", scopeFileId = "f1",
            materialHash = "hash1", focusKey = "", languageCode = "ar",
            promptVersion = "v2"
        )
        assertNotEquals(legacy, otherModel)
        assertNotEquals(legacy, otherUser)
        assertNotEquals(legacy, otherVersion)
    }

    @Test
    fun conversationAndMessageEntities_preserveConversationIdModelProvenanceAndAttachments() {
        val convEntity = LocalConversationEntity(
            id = "conv_1",
            subjectId = "sub_1",
            userId = "local_guest",
            title = "Membrane Potential Review",
            linkedDocumentId = "doc_1",
            linkedDocumentName = "Neuro.pdf",
            isPinned = true,
            lastMessagePreview = "Resting potential is -70 mV",
            messageCount = 4,
            createdAtMillis = 1000L,
            updatedAtMillis = 2000L
        )
        val domainConv = convEntity.toDomain()
        assertEquals("conv_1", domainConv.id)
        assertTrue(domainConv.isPinned)
        assertEquals(4, domainConv.messageCount)

        val msgEntity = LocalChatMessageEntity(
            id = "msg_1",
            subjectId = "sub_1",
            conversationId = "conv_1",
            userId = "local_guest",
            senderRole = "TUTOR",
            content = "Resting membrane potential is approximately -70 mV.",
            citationsJson = "[]",
            scopeFileName = "Neuro.pdf",
            attachmentsJson = "[\"Neuro.pdf#p2\"]",
            modelUsed = "gemini-3.6-flash",
            requestedModelId = "gemini-3.5-flash",
            createdAtMillis = 2000L
        )
        val domainMsg = msgEntity.toDomain()
        assertEquals("conv_1", domainMsg.conversationId)
        assertEquals("gemini-3.6-flash", domainMsg.modelUsed)
        assertEquals("gemini-3.5-flash", domainMsg.requestedModelId)
        assertEquals(listOf("Neuro.pdf#p2"), domainMsg.attachments)
    }
}
