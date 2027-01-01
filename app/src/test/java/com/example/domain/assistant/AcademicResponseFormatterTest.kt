package com.example.domain.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AcademicResponseFormatterTest {
    @org.junit.Test
    fun studentTopicSeparatesSectionsAndProtectsExamples() {
        val text = "[OCR_PENDING]\nنقل سلبي [B:chunk|P3|id] ## المواد\n```\n[OCR_FAILED]\n```"
        val clean = AcademicResponseFormatter.studentTopic(text)
        org.junit.Assert.assertFalse(clean.contains("OCR_PENDING"))
        org.junit.Assert.assertFalse(clean.contains("chunk"))
        org.junit.Assert.assertTrue(clean.contains("\n\n## المواد"))
        org.junit.Assert.assertTrue(clean.contains("[OCR_FAILED]"))
    }


    @Test fun separatesExternalContextAndRemovesOnlyUnsolicitedTrailingInvitation() {
        val raw = "شرح علمي. **إثراء علمي خارجي:** معلومة إضافية.\nهل تود معرفة الفرق؟"
        val result = AcademicResponseFormatter.presentationProse(raw)
        assertTrue(result.contains("\n\n### إثراء علمي خارجي\n\n"))
        assertTrue(result.endsWith("معلومة إضافية."))
        assertEquals("سؤال: لماذا؟", AcademicResponseFormatter.presentationProse("سؤال: لماذا؟"))
        assertEquals(result, AcademicResponseFormatter.presentationProse(result))
    }

    @Test
    fun stripsThinkBlocksInternalTagsAndTechnicalIds() {
        val raw = """
            <think>Internal reasoning chain that must never be shown.</think>
            <system>Hidden system hint</system>
            # Photosynthesis [INTERNAL:debug]
            Plants convert light into chemical energy chunk_id:abc_123 doc_id="d-9".
        """.trimIndent()

        val result = AcademicResponseFormatter.format(raw, isArabic = false)

        assertFalse(result.cleanPlainText.contains("<think>", ignoreCase = true))
        assertFalse(result.cleanPlainText.contains("Internal reasoning"))
        assertFalse(result.cleanPlainText.contains("Hidden system hint"))
        assertFalse(result.cleanPlainText.contains("[INTERNAL"))
        assertFalse(result.cleanPlainText.contains("chunk_id"))
        assertFalse(result.cleanPlainText.contains("doc_id"))
        assertTrue(result.blocks.any { it is AcademicBlock.Heading && it.text.contains("Photosynthesis") })
    }

    @Test
    fun extractsInlineCitationsOutOfProseIntoSeparateList() {
        val raw = """
            ATP synthase generates ATP using the proton gradient [Biochemistry.pdf - p.4].
            This mechanism occurs across the inner membrane [ص 12].
        """.trimIndent()

        val result = AcademicResponseFormatter.format(raw, isArabic = false)

        assertFalse(result.cleanPlainText.contains("Biochemistry.pdf"))
        assertFalse(result.cleanPlainText.contains("[ص 12]"))
        assertEquals(2, result.extractedReferences.size)
        assertEquals("Biochemistry.pdf", result.extractedReferences[0].fileName)
        assertEquals(4, result.extractedReferences[0].pageNumber)
        assertEquals(12, result.extractedReferences[1].pageNumber)
    }

    @Test
    fun parsesHeadingsBulletsNumberedEquationsCalloutsTablesAndDivider() {
        val raw = """
            # Cellular Respiration
            **Definition:** Metabolic conversion of glucose into ATP.
            - Glycolysis occurs in the cytosol
            1. Payoff phase yields NADH
            $$
            C6H12O6 + 6O2 -> 6CO2 + 6H2O + ATP
            $$
            | Stage | Location |
            | --- | --- |
            | Krebs | Matrix |
            ---
            **Exam Tip:** Remember substrate-level vs oxidative phosphorylation.
        """.trimIndent()

        val result = AcademicResponseFormatter.format(raw, isArabic = false)

        assertTrue(result.blocks.any { it is AcademicBlock.Heading && it.level == 1 })
        assertTrue(result.blocks.any { it is AcademicBlock.Callout && it.kind == CalloutKind.DEFINITION })
        assertTrue(result.blocks.any { it is AcademicBlock.BulletItem && it.number == null })
        assertTrue(result.blocks.any { it is AcademicBlock.BulletItem && it.number == 1 })
        assertTrue(result.blocks.any { it is AcademicBlock.Equation && it.expression.contains("C6H12O6") })
        assertTrue(result.blocks.any { it is AcademicBlock.Table && it.headers == listOf("Stage", "Location") && it.rows.size == 1 })
        assertTrue(result.blocks.any { it is AcademicBlock.Divider })
        assertTrue(result.blocks.any { it is AcademicBlock.Callout && it.kind == CalloutKind.EXAM_TIP })
    }
}
