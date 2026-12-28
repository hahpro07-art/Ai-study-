package com.example.domain.assistant

import androidx.compose.ui.test.performClick
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.domain.core.AnswerSourceProvenance
import com.example.domain.core.AssistantIntentKind
import com.example.ui.components.CentralAssistantDynamicOutputCard
import com.example.ui.components.computeAcademicTableColumnWidthsDp
import com.example.ui.components.parseInlineAcademicMarkdown
import com.example.ui.theme.StudyCompanionTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AcademicResponseFormatterEdgeCasesTest {
    @Test
    fun topicTablePreservesAdjacentProseAndCitation() {
        val parts = AcademicResponseFormatter.topicParts(
            "مقارنة\nالمعيار | A | B\n---|---|---\nالقيمة | 3 [ص 2] | 4\nخلاصة", true
        )
        assertEquals(listOf("مقارنة", "[ص 2]", "خلاصة"), parts.map { it.first })
        val table = parts[1].second!!.blocks.single() as AcademicBlock.Table
        assertEquals(3, table.headers.size)
        assertEquals(1, table.rows.size)
    }


    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun removesOnlyOpeningBoilerplateAndPreservesLessonText() {
        val lesson = "تشرح الصفحة 12 حركة الماء."
        val opening = "أهلاً بك يا بطل، أنا نورا، مدرسة الجامعة. "
        assertEquals(lesson, AcademicResponseFormatter.directOpening(opening + lesson))
        assertEquals(lesson, AcademicResponseFormatter.directOpening("أهلاً بك يا أخي الطالب في جامعة ما!\n$lesson"))
        val example = "تعني كلمة أهلاً الترحيب."
        assertEquals(example, AcademicResponseFormatter.directOpening(example))
    }

    @Test
    fun stripsTruncatedUnclosedInternalTagsAndProtectsCodeAndEquations() {
        val raw = """
            مفهوم الطاقة في الخلية `arr[Lecture1 - p.4]` ومعدل التفاعل [Biology.pdf - ص 12] ، .

            $$
            \Delta G = \Delta H - T\Delta S \text{ [ref - p.9]}
            $$

            <think>reasoning that was truncated before closing
            secret internal prompt
        """.trimIndent()

        val formatted = AcademicResponseFormatter.format(raw, isArabic = true)
        assertFalse(formatted.cleanPlainText.contains("reasoning that was truncated"))
        assertFalse(formatted.cleanPlainText.contains("<think>"))
        assertTrue("Inline code bracket must remain untouched", formatted.cleanPlainText.contains("`arr[Lecture1 - p.4]`"))
        assertTrue("Equation block bracket must remain untouched", formatted.cleanPlainText.contains("\\Delta G"))
        assertFalse("Stray Arabic comma+dot must be cleaned", formatted.cleanPlainText.contains("، ."))
        assertEquals(1, formatted.extractedReferences.size)
        assertEquals(12, formatted.extractedReferences.single().pageNumber)
    }

    @Test
    fun parsesNestedBulletsNormalizedTablesAndArabicEnglishCallouts() {
        val raw = """
            ملاحظة مهمة: ركّز على الفرق بين الأكسدة والاختزال.

            مثال تطبيقي: تحلل الجلوكوز داخل السيتوبلازم.

            - مستوى أول
              - مستوى فرعي أول
                - مستوى فرعي ثاني

            | المفهوم | الرمز | الشرح التفصيلي الطويل للمفهوم العلمي |
            | --- | --- | --- |
            | الطاقة | E | قدرة النظام على بذل شغل |
            | الكتلة | m |
        """.trimIndent()

        val formatted = AcademicResponseFormatter.format(raw, isArabic = true)
        val callouts = formatted.blocks.filterIsInstance<AcademicBlock.Callout>()
        assertTrue(callouts.any { it.kind == CalloutKind.EXAM_TIP && it.title == "ملاحظة مهمة" })
        assertTrue(callouts.any { it.kind == CalloutKind.EXAMPLE && it.title == "مثال تطبيقي" })

        val bullets = formatted.blocks.filterIsInstance<AcademicBlock.BulletItem>()
        assertEquals(listOf(0, 1, 2), bullets.map { it.indentLevel })

        val table = formatted.blocks.filterIsInstance<AcademicBlock.Table>().single()
        assertEquals(3, table.headers.size)
        assertTrue("All rows must normalize to header count", table.rows.all { it.size == 3 })

        val widths = computeAcademicTableColumnWidthsDp(table.headers, table.rows)
        assertEquals(3, widths.size)
        assertTrue("Long column must be wider than short column", widths[2] > widths[1])
        assertTrue(widths[1] >= 88.dp && widths[2] <= 220.dp)
    }

    @Test
    fun wrapsInlineCodeAndMathInUnicodeLtrIsolates() {
        val styled = parseInlineAcademicMarkdown(
            input = "القانون هو \$E = mc^2\$ والمتغير `x[0]` مهم",
            termHighlightColor = Color.Blue,
            codeBgColor = Color.LightGray
        ).text
        assertTrue(styled.contains("\u2066E = mc^2\u2069"))
        assertTrue(styled.contains("\u2066x[0]\u2069"))
    }

    @Test
    fun stripsOnlyMcqBlocksSoIntroAndSummaryStayVisible() {
        val mixed = """
            ## مراجعة سريعة
            هذا تمهيد مهم يجب أن يبقى ظاهراً مع الأسئلة.

            Q1: What is the energy currency of the cell?

            A) ATP
            B) DNA
            Answer: A
            Explanation: ATP drives cellular work.

            الخلاصة: ركّز على دور ATP في نقل الطاقة.
        """.trimIndent()

        val stripped = AcademicResponseFormatter.stripInteractiveMcqBlocks(mixed)
        assertTrue(stripped.contains("مراجعة سريعة"))
        assertTrue(stripped.contains("هذا تمهيد مهم"))
        assertTrue(stripped.contains("الخلاصة:"))
        assertFalse(stripped.contains("Q1:"))
        assertFalse(stripped.contains("A) ATP"))
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-port-xxhdpi")
    fun outputCardShowsExplanationWithInteractiveMcqAndNonClickableUnresolvedBadge() {
        val response = CentralAssistantResponse(
            id = "resp_edge_1",
            query = "اختبرني على الميتوكوندريا",
            intent = AssistantIntentKind.EXAM,
            provenance = AnswerSourceProvenance.DOCUMENT_GROUNDED,
            sufficiency = EvidenceSufficiencyAssessment(
                isSufficient = true,
                strongHitCount = 2,
                averageScore = 0.88,
                hasMixedSubjects = false
            ),
            title = "اختبار تدريبي مع شرح",
            bodyMarkdown = """
                تمهيد شرحي قبل السؤال التدريبي [Notes.pdf - ص 7].

                Q1: Which organelle makes ATP?
                A) Mitochondria
                B) Ribosome
                Answer: A
                Explanation: Oxidative phosphorylation happens in mitochondria.

                الخلاصة: الميتوكوندريا هي مصنع الطاقة.
            """.trimIndent(),
            citations = listOf(
                CentralAssistantSourceCitation(
                    subjectId = "bio",
                    subjectTitle = "Biology",
                    fileId = "file_real_1",
                    fileName = "Lecture1.pdf",
                    pageNumber = 3,
                    sectionTitle = "Cells",
                    versionFingerprint = "v1",
                    snippet = "ATP"
                )
            ),
            smartActions = emptyList(),
            qaItems = emptyList(),
            equations = emptyList(),
            comparisonTable = null,
            conflictNote = ""
        )

        composeRule.mainClock.autoAdvance = false
        try {
            composeRule.setContent {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    StudyCompanionTheme(darkTheme = false) {
                        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                            CentralAssistantDynamicOutputCard(
                                response = response,
                                isArabic = true,
                                onJumpToCitation = {},
                                onSaveQaAsFlashcard = {},
                                onSmartAction = { _, _ -> }
                            )
                        }
                    }
                }
            }
            composeRule.mainClock.advanceTimeBy(500)

            // Intro prose AND summary callout remain visible alongside interactive MCQ
            composeRule.onNodeWithText("تمهيد شرحي قبل السؤال التدريبي.", substring = true)
                .performScrollTo()
                .assertIsDisplayed()
            composeRule.onNodeWithText("الميتوكوندريا هي مصنع الطاقة.", substring = true)
                .performScrollTo()
                .assertIsDisplayed()

            composeRule.onNodeWithTag("citation_chip_p3").assertDoesNotExist()
            composeRule.onNodeWithTag("response_sources").performScrollTo().performClick()
            // The test clock is paused. Recompose the newly expanded references before scrolling.
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            // Resolved citation is a clickable chip
            composeRule.onNodeWithTag("citation_chip_p3")
                .performScrollTo()
                .assertIsDisplayed()
            assertTrue(
                composeRule.onNodeWithTag("citation_chip_p3")
                    .fetchSemanticsNode().config.contains(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            )

            // Unresolved extracted citation (blank fileId) is rendered as a non-clickable badge (no dead end!)
            composeRule.onNodeWithTag("citation_badge_p7")
                .performScrollTo()
                .assertIsDisplayed()
            val badgeHasClick = composeRule.onNodeWithTag("citation_badge_p7")
                .fetchSemanticsNode().config.contains(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            assertFalse("Unresolved citation badge must not be clickable", badgeHasClick)
        } finally {
            composeRule.mainClock.autoAdvance = true
        }
    }
}
