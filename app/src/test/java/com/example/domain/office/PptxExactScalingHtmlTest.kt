package com.example.domain.office

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PptxExactScalingHtmlTest {

    @Test
    fun buildPptxHtmlUsesExactScalingWithoutInflationAndRendersStylingMetadata() {
        // Standard 16:9 slide width = 960pt (12,192,000 EMU => ptToCanvasPx == 1.0f)
        val shape = PptxSlideElement.Shape(
            bounds = PptxRectNorm(0.1f, 0.1f, 0.8f, 0.3f),
            verticalAlign = "b",
            fontScale = 0.8f,
            paragraphs = listOf(
                PptxParagraph(
                    runs = listOf(
                        PptxTextRun(
                            text = "Scaled Heading",
                            fontSizeSp = 20f,
                            strike = true,
                            fontFamily = "Cairo"
                        )
                    ),
                    spaceBeforePt = 6f,
                    spaceAfterPt = 4f,
                    marginLeftPt = 10f
                )
            )
        )
        val table = PptxSlideElement.Table(
            bounds = PptxRectNorm(0.1f, 0.5f, 0.8f, 0.3f),
            rows = listOf(
                listOf(
                    PptxTableCell(
                        paragraphs = listOf(PptxParagraph(listOf(PptxTextRun("Merged")))),
                        colSpan = 2,
                        verticalAlign = "b"
                    ),
                    PptxTableCell(
                        paragraphs = listOf(PptxParagraph(listOf(PptxTextRun("HIDDEN_CONTINUATION")))),
                        isMergedContinuation = true
                    )
                )
            )
        )
        val presentation = PptxPresentation(
            slideWidthEmu = 12_192_000L,
            slideHeightEmu = 6_858_000L,
            slides = listOf(PptxSlide(slideNumber = 1, elements = listOf(shape, table)))
        )

        val html = OfficeWpsHtmlEngine.buildPptxHtml(
            presentation = presentation,
            isSystemDark = false,
            isAr = true
        )

        // 20pt * 0.8 fontScale * (960 / 960) = 16.0px (NOT inflated 20 * 1.15 = 23px)
        assertTrue(html.contains("font-size:16.0px"))
        assertFalse(html.contains("font-size:23.0px"))
        assertTrue(html.contains("line-through"))
        assertTrue(html.contains("Cairo"))
        assertTrue(html.contains("Noto Sans Arabic"))
        assertTrue(html.contains("justify-content:flex-end"))
        assertTrue(html.contains("vertical-align:bottom"))
        assertTrue(html.contains("colspan=\"2\""))
        assertFalse(html.contains("HIDDEN_CONTINUATION"))
    }
}
