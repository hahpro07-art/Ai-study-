package com.example

import com.example.core.SecureLocalKeyCipher
import com.example.data.ai.GeminiDirectRestClient
import com.example.data.backup.BackupManifest
import com.example.data.local.PdfChunkEntity
import com.example.domain.intelligence.DocumentSummaryEngine
import com.example.domain.rag.RagRetriever
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Focused regression tests verifying critical & high-priority fixes from the ScholarAI audit:
 * 1. Backup schema version alignment with Room DB v14.
 * 2. Fail-closed Keystore encryption (never silent plaintext fallback).
 * 3. Precomputed BM25 RAG retrieval accuracy & bilingual stemming after optimization.
 * 4. SHA-256 keyed API key cooldown ordering in GeminiDirectRestClient.
 */
class AuditRemediationUnitTest {

    @Test
    fun backupManifestSchemaVersionMatchesRoomDatabaseV14() {
        assertEquals(14, BackupManifest.CURRENT_DB_SCHEMA_VERSION)
        val manifest = BackupManifest(
            firebaseUid = "uid_1",
            userEmail = "student@example.com",
            updatedAtMillis = 1_700_000_000_000L
        )
        assertEquals("uid_1", manifest.firebaseUid)
        assertEquals(BackupManifest.CURRENT_BACKUP_FORMAT_VERSION, manifest.backupFormatVersion)
    }

    @Test
    fun secureLocalKeyCipherFailsClosedWhenAndroidKeystoreIsUnavailable() {
        var threwSecurityException = false
        try {
            // Pure JVM unit test has no AndroidKeyStore provider -> MUST fail closed instead of returning plaintext!
            SecureLocalKeyCipher.encrypt("AIzaSySuperSecretTestKey123456")
        } catch (_: SecurityException) {
            threwSecurityException = true
        }
        assertTrue(
            "SecureLocalKeyCipher.encrypt must throw SecurityException when AndroidKeyStore is unavailable",
            threwSecurityException
        )
    }

    @Test
    fun optimizedRagRetrieverPreservesArabicStemmingAndBilingualRankingAccuracy() {
        val chunks = listOf(
            PdfChunkEntity(
                id = 1L,
                subjectId = "s1",
                pdfFileId = "f1",
                fileName = "Biology.pdf",
                pageNumber = 1,
                chunkIndex = 0,
                text = "الميتوكوندريا هي مصنع الطاقة في الخلية وتحدث فيها الفسفرة التأكسدية لإنتاج جزيئات ATP.",
                normalizedText = RagRetriever.normalizeForSearch("الميتوكوندريا هي مصنع الطاقة في الخلية وتحدث فيها الفسفرة التأكسدية لإنتاج جزيئات ATP.")
            ),
            PdfChunkEntity(
                id = 2L,
                subjectId = "s1",
                pdfFileId = "f1",
                fileName = "Biology.pdf",
                pageNumber = 2,
                chunkIndex = 0,
                text = "الغشاء البلازمي يتكون من طبقة ثنائية من الفوسفوليبيدات ويتحكم بالنفاذية الاختيارية.",
                normalizedText = RagRetriever.normalizeForSearch("الغشاء البلازمي يتكون من طبقة ثنائية من الفوسفوليبيدات ويتحكم بالنفاذية الاختيارية.")
            ),
            PdfChunkEntity(
                id = 3L,
                subjectId = "s1",
                pdfFileId = "f1",
                fileName = "Biology.pdf",
                pageNumber = 3,
                chunkIndex = 0,
                text = "Cellular respiration converts glucose through glycolysis and oxidative phosphorylation into ATP.",
                normalizedText = RagRetriever.normalizeForSearch("Cellular respiration converts glucose through glycolysis and oxidative phosphorylation into ATP.")
            )
        )

        val arResults = RagRetriever.retrieveRankedChunks(
            allChunks = chunks,
            query = "الفسفرة التأكسدية والطاقة في الميتوكوندريا",
            topK = 3
        )
        assertTrue(arResults.isNotEmpty())
        assertEquals(1, arResults.first().chunk.pageNumber)

        val bilingualResults = RagRetriever.retrieveRankedChunks(
            allChunks = chunks,
            query = "التنفس الخلوي",
            expandedTerms = listOf("cellular respiration", "glycolysis", "oxidative phosphorylation"),
            topK = 3
        )
        assertTrue(bilingualResults.isNotEmpty())
        assertEquals(3, bilingualResults.first().chunk.pageNumber)
    }

    @Test
    fun geminiDirectRestClientOrdersKeysWithSha256CooldownIsolation() {
        GeminiDirectRestClient.clearKeyCooldowns()
        val keyA = "AIzaTestKeyAlpha_0001"
        val keyB = "AIzaTestKeyBeta_0002"
        val now = 10_000_000L

        GeminiDirectRestClient.markKeyTemporarilyCoolingDown(keyA, cooldownMs = 60_000L, nowMs = now)
        val ordered = GeminiDirectRestClient.orderKeysForAttempt(listOf(keyA, keyB), nowMs = now + 5_000L)
        assertEquals(listOf(keyB, keyA), ordered)

        // Marking keyA healthy restores original priority
        GeminiDirectRestClient.markKeyHealthy(keyA)
        val restored = GeminiDirectRestClient.orderKeysForAttempt(listOf(keyA, keyB), nowMs = now + 6_000L)
        assertEquals(listOf(keyA, keyB), restored)
        GeminiDirectRestClient.clearKeyCooldowns()
    }

    @Test
    fun documentSummaryWorkflowTypeConstantMatchesFirestoreRuleValue() {
        assertEquals("DOCUMENT_SUMMARY", DocumentSummaryEngine.WORKFLOW_DOCUMENT_SUMMARY)
        assertFalse(DocumentSummaryEngine.summaryTopicId("doc1").isBlank())
        assertFalse(DocumentSummaryEngine.summaryExplanationId("doc1").isBlank())
    }
}
