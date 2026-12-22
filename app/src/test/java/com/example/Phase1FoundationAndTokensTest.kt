package com.example

import androidx.compose.ui.graphics.Color
import com.example.data.local.StudyLocalDatabase
import com.example.domain.core.AnswerSourceProvenance
import com.example.domain.core.AssistantIntentKind
import com.example.domain.core.KnowledgeQueryScope
import com.example.domain.core.ProcessingLifecycleStatus
import com.example.ui.theme.CalmSkyAccent
import com.example.ui.theme.CalmSkyOnDark
import com.example.ui.theme.DarkScholarSemanticColors
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.DeepSlate
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.LightScholarSemanticColors
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.ObsidianInk
import com.example.ui.theme.OxfordCobalt
import com.example.ui.theme.WarmIvory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class Phase1FoundationAndTokensTest {

    private fun relativeLuminance(color: Color): Double {
        fun channel(c: Float): Double {
            val v = c.toDouble()
            return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)
    }

    private fun contrastRatio(fg: Color, bg: Color): Double {
        val l1 = relativeLuminance(fg)
        val l2 = relativeLuminance(bg)
        val bright = maxOf(l1, l2)
        val dark = minOf(l1, l2)
        return (bright + 0.05) / (dark + 0.05)
    }

    @Test
    fun midnightNavyAndSkyBlueTokens_meetWcagAaContrastInLightAndDarkModes() {
        // Light mode pairs
        assertTrue(
            "Light InkPrimary on WarmIvory must exceed 7:1",
            contrastRatio(InkPrimary, WarmIvory) >= 7.0
        )
        assertTrue(
            "Light InkSecondary on WarmIvory must exceed 4.5:1",
            contrastRatio(InkSecondary, WarmIvory) >= 4.5
        )
        assertTrue(
            "White text on Midnight Navy primary must exceed 7:1",
            contrastRatio(Color.White, OxfordCobalt) >= 7.0
        )
        assertTrue(
            "White text on CalmSkyAccent must exceed 4.5:1",
            contrastRatio(Color.White, CalmSkyAccent) >= 4.5
        )

        // Dark mode pairs
        assertTrue(
            "DarkTextPrimary on MidnightNavy must exceed 10:1",
            contrastRatio(DarkTextPrimary, MidnightNavy) >= 10.0
        )
        assertTrue(
            "DarkTextSecondary on DeepSlate must exceed 4.5:1",
            contrastRatio(DarkTextSecondary, DeepSlate) >= 4.5
        )
        assertTrue(
            "ObsidianInk text on CalmSkyOnDark accent button must exceed 4.5:1",
            contrastRatio(ObsidianInk, CalmSkyOnDark) >= 4.5
        )
        assertEquals(LightScholarSemanticColors.skyAccent, CalmSkyAccent)
        assertEquals(DarkScholarSemanticColors.skyOnDark, CalmSkyOnDark)
        assertFalse(LightScholarSemanticColors.isDark)
        assertTrue(DarkScholarSemanticColors.isDark)
    }

    @Test
    fun processingLifecycleStatus_neverReportsFalseCompletion() {
        assertEquals(
            ProcessingLifecycleStatus.WAITING,
            ProcessingLifecycleStatus.resolveTruthfulStatus("PENDING", totalPages = 10, processedPages = 0, failedPages = 0, ocrPendingPages = 0)
        )
        assertEquals(
            ProcessingLifecycleStatus.PARTIALLY_READY,
            ProcessingLifecycleStatus.resolveTruthfulStatus("EXTRACTING", totalPages = 10, processedPages = 4, failedPages = 0, ocrPendingPages = 0)
        )
        assertEquals(
            ProcessingLifecycleStatus.COMPLETED_WITH_WARNINGS,
            ProcessingLifecycleStatus.resolveTruthfulStatus("COMPLETED", totalPages = 10, processedPages = 8, failedPages = 2, ocrPendingPages = 0)
        )
        assertEquals(
            ProcessingLifecycleStatus.COMPLETED_WITH_WARNINGS,
            ProcessingLifecycleStatus.resolveTruthfulStatus("COMPLETED", totalPages = 10, processedPages = 7, failedPages = 0, ocrPendingPages = 3)
        )
        assertEquals(
            ProcessingLifecycleStatus.PARTIALLY_READY,
            ProcessingLifecycleStatus.resolveTruthfulStatus("COMPLETED", totalPages = 10, processedPages = 5, failedPages = 0, ocrPendingPages = 0)
        )
        assertEquals(
            ProcessingLifecycleStatus.FAILED_RESUMABLE,
            ProcessingLifecycleStatus.resolveTruthfulStatus("ERROR", totalPages = 10, processedPages = 0, failedPages = 10, ocrPendingPages = 0)
        )
        assertEquals(
            ProcessingLifecycleStatus.COMPLETED,
            ProcessingLifecycleStatus.resolveTruthfulStatus("COMPLETED", totalPages = 10, processedPages = 10, failedPages = 0, ocrPendingPages = 0)
        )
        assertTrue(ProcessingLifecycleStatus.PARTIALLY_READY.isSearchable)
        assertFalse(ProcessingLifecycleStatus.WAITING.isSearchable)
    }

    @Test
    fun answerSourceProvenanceAndIntents_provideExplicitBilingualLabels() {
        AnswerSourceProvenance.entries.forEach { provenance ->
            assertTrue(provenance.badge(isArabic = true).isNotBlank())
            assertTrue(provenance.badge(isArabic = false).isNotBlank())
            assertTrue(provenance.disclosure(isArabic = true).isNotBlank())
            assertTrue(provenance.disclosure(isArabic = false).isNotBlank())
        }
        assertNotEquals(
            AnswerSourceProvenance.DOCUMENT_GROUNDED.badge(isArabic = true),
            AnswerSourceProvenance.GENERAL_MODEL_KNOWLEDGE.badge(isArabic = true)
        )
        assertEquals(8, AssistantIntentKind.entries.size)

        val subjectScope = KnowledgeQueryScope.SubjectOnly(subjectId = "subj_bio")
        val globalScope = KnowledgeQueryScope.AllSubjectsGlobal
        assertNotEquals(subjectScope, globalScope)
    }

    @Test
    fun studyLocalDatabase_keepsSchemaVersion15WithExportEnabled() {
        val schemaDir = listOf(
            java.io.File("schemas/com.example.data.local.StudyLocalDatabase"),
            java.io.File("app/schemas/com.example.data.local.StudyLocalDatabase")
        ).firstOrNull { it.exists() }
        assertTrue("Room exported schemas directory must exist", schemaDir != null)
        val v15File = java.io.File(schemaDir, "15.json")
        assertTrue("Exported Room schema 15.json must exist when exportSchema = true", v15File.exists() && v15File.length() > 10_000L)
        val json = v15File.readText()
        assertTrue("Schema JSON must declare version 15", json.contains("\"version\": 15"))
        val entityMatches = Regex("\"tableName\"\\s*:").findAll(json).count()
        assertTrue("Expected at least 36 Room tables in schema 15.json, found $entityMatches", entityMatches >= 36)
    }
}
