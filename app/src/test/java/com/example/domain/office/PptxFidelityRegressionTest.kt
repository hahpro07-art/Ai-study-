package com.example.domain.office

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PptxFidelityRegressionTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun inheritsMasterTxStylesThemeRefsDecorativeShapesAndTableFlags() = runBlocking {
        val pptxFile = tempFolder.newFile("fidelity_master.pptx")
        writeZip(
            pptxFile,
            mapOf(
                "ppt/theme/theme1.xml" to """
                    <a:theme xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
                      <a:themeElements>
                        <a:clrScheme name="KnowraTheme">
                          <a:dk1><a:srgbClr val="111827"/></a:dk1>
                          <a:lt1><a:srgbClr val="FFFFFF"/></a:lt1>
                          <a:dk2><a:srgbClr val="1E293B"/></a:dk2>
                          <a:lt2><a:srgbClr val="F8FAFC"/></a:lt2>
                          <a:accent1><a:srgbClr val="2563EB"/></a:accent1>
                          <a:accent2><a:srgbClr val="0F766E"/></a:accent2>
                        </a:clrScheme>
                      </a:themeElements>
                    </a:theme>
                """.trimIndent(),
                "ppt/presentation.xml" to """
                    <p:presentation xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                                    xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                      <p:sldIdLst>
                        <p:sldId id="256" r:id="rId1"/>
                        <p:sldId id="257" r:id="rId2"/>
                      </p:sldIdLst>
                      <p:sldSz cx="12192000" cy="6858000"/>
                    </p:presentation>
                """.trimIndent(),
                "ppt/_rels/presentation.xml.rels" to """
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rId1" Target="slides/slide1.xml"/>
                      <Relationship Id="rId2" Target="slides/slide2.xml"/>
                    </Relationships>
                """.trimIndent(),
                "ppt/slides/_rels/slide1.xml.rels" to """
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rIdLayout" Target="../slideLayouts/slideLayout1.xml"/>
                    </Relationships>
                """.trimIndent(),
                "ppt/slides/_rels/slide2.xml.rels" to """
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rIdLayout" Target="../slideLayouts/slideLayout1.xml"/>
                    </Relationships>
                """.trimIndent(),
                "ppt/slideLayouts/_rels/slideLayout1.xml.rels" to """
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rIdMaster" Target="../slideMasters/slideMaster1.xml"/>
                    </Relationships>
                """.trimIndent(),
                "ppt/slideMasters/slideMaster1.xml" to """
                    <p:sldMaster xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                                 xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
                      <p:cSld><p:spTree>
                        <p:sp>
                          <p:nvSpPr><p:cNvPr id="90" name="MasterBrandBar"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr>
                          <p:spPr>
                            <a:xfrm><a:off x="0" y="0"/><a:ext cx="12192000" cy="120000"/></a:xfrm>
                            <a:prstGeom prst="rect"><a:avLst/></a:prstGeom>
                            <a:solidFill><a:schemeClr val="accent1"/></a:solidFill>
                          </p:spPr>
                          <p:txBody><a:bodyPr/><a:p><a:r><a:t>MASTER_DECOR</a:t></a:r></a:p></p:txBody>
                        </p:sp>
                        <p:sp>
                          <p:nvSpPr><p:nvPr><p:ph type="title"/></p:nvPr></p:nvSpPr>
                          <p:spPr><a:xfrm><a:off x="600000" y="300000"/><a:ext cx="10900000" cy="900000"/></a:xfrm></p:spPr>
                        </p:sp>
                      </p:spTree></p:cSld>
                      <p:txStyles>
                        <p:titleStyle>
                          <a:lvl1pPr algn="ctr">
                            <a:defRPr sz="2800"><a:solidFill><a:srgbClr val="1E3A8A"/></a:solidFill></a:defRPr>
                          </a:lvl1pPr>
                        </p:titleStyle>
                        <p:bodyStyle>
                          <a:lvl1pPr algn="r">
                            <a:defRPr sz="1600"><a:solidFill><a:srgbClr val="334155"/></a:solidFill></a:defRPr>
                          </a:lvl1pPr>
                        </p:bodyStyle>
                      </p:txStyles>
                    </p:sldMaster>
                """.trimIndent(),
                "ppt/slideLayouts/slideLayout1.xml" to """
                    <p:sldLayout xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                                 xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
                      <p:cSld><p:spTree>
                        <p:sp>
                          <p:nvSpPr><p:nvPr><p:ph type="title"/></p:nvPr></p:nvSpPr>
                          <p:spPr><a:xfrm><a:off x="600000" y="350000"/><a:ext cx="10900000" cy="1000000"/></a:xfrm></p:spPr>
                        </p:sp>
                      </p:spTree></p:cSld>
                    </p:sldLayout>
                """.trimIndent(),
                "ppt/slides/slide1.xml" to """
                    <p:sld xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                           xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
                      <p:cSld><p:spTree>
                        <p:sp>
                          <p:nvSpPr><p:nvPr><p:ph type="title"/></p:nvPr></p:nvSpPr>
                          <p:spPr/>
                          <p:txBody><a:bodyPr/><a:p><a:r><a:t>مقدمة</a:t></a:r><a:r><a:t>ATP Cycle</a:t></a:r></a:p></p:txBody>
                        </p:sp>
                        <p:sp>
                          <p:nvSpPr><p:cNvPr id="5" name="ThemeStyledCard"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr>
                          <p:spPr>
                            <a:xfrm><a:off x="800000" y="1600000"/><a:ext cx="4000000" cy="1000000"/></a:xfrm>
                            <a:prstGeom prst="roundRect"><a:avLst/></a:prstGeom>
                          </p:spPr>
                          <p:style>
                            <a:lnRef idx="2"><a:schemeClr val="accent2"/></a:lnRef>
                            <a:fillRef idx="1"><a:schemeClr val="accent1"/></a:fillRef>
                            <a:fontRef idx="minor"><a:schemeClr val="lt1"/></a:fontRef>
                          </p:style>
                          <p:txBody><a:bodyPr/><a:p><a:r><a:t>Theme Card</a:t></a:r></a:p></p:txBody>
                        </p:sp>
                        <p:grpSp>
                          <p:nvGrpSpPr><p:cNvPr id="10" name="RotGroup"/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>
                          <p:grpSpPr>
                            <a:xfrm rot="1800000">
                              <a:off x="5200000" y="1600000"/><a:ext cx="2000000" cy="1000000"/>
                              <a:chOff x="0" y="0"/><a:chExt cx="2000000" cy="1000000"/>
                            </a:xfrm>
                          </p:grpSpPr>
                          <p:sp>
                            <p:nvSpPr><p:cNvPr id="11" name="ChildBox"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr>
                            <p:spPr>
                              <a:xfrm><a:off x="0" y="0"/><a:ext cx="1000000" cy="500000"/></a:xfrm>
                              <a:prstGeom prst="rect"><a:avLst/></a:prstGeom>
                            </p:spPr>
                            <p:txBody><a:bodyPr/><a:p><a:r><a:t>GroupedChild</a:t></a:r></a:p></p:txBody>
                          </p:sp>
                        </p:grpSp>
                        <p:cxnSp>
                          <p:nvCxnSpPr><p:cNvPr id="20" name="VerticalLine"/><p:cNvCxnSpPr/><p:nvPr/></p:nvCxnSpPr>
                          <p:spPr>
                            <a:xfrm><a:off x="8000000" y="1500000"/><a:ext cx="0" cy="2000000"/></a:xfrm>
                            <a:prstGeom prst="line"><a:avLst/></a:prstGeom>
                            <a:ln w="25400"><a:solidFill><a:srgbClr val="0F172A"/></a:solidFill></a:ln>
                          </p:spPr>
                        </p:cxnSp>
                        <p:cxnSp>
                          <p:nvCxnSpPr><p:cNvPr id="21" name="HorizontalLine"/><p:cNvCxnSpPr/><p:nvPr/></p:nvCxnSpPr>
                          <p:spPr>
                            <a:xfrm><a:off x="8200000" y="1800000"/><a:ext cx="2500000" cy="0"/></a:xfrm>
                            <a:prstGeom prst="line"><a:avLst/></a:prstGeom>
                            <a:ln w="25400"><a:solidFill><a:srgbClr val="DC2626"/></a:solidFill></a:ln>
                          </p:spPr>
                        </p:cxnSp>
                        <p:cxnSp>
                          <p:nvCxnSpPr><p:cNvPr id="22" name="DiagonalLine"/><p:cNvCxnSpPr/><p:nvPr/></p:nvCxnSpPr>
                          <p:spPr>
                            <a:xfrm><a:off x="8500000" y="2100000"/><a:ext cx="1500000" cy="1200000"/></a:xfrm>
                            <a:prstGeom prst="line"><a:avLst/></a:prstGeom>
                            <a:ln w="25400"><a:solidFill><a:srgbClr val="059669"/></a:solidFill></a:ln>
                          </p:spPr>
                        </p:cxnSp>
                        <p:graphicFrame>
                          <p:xfrm><a:off x="800000" y="3800000"/><a:ext cx="10000000" cy="2200000"/></p:xfrm>
                          <a:graphic><a:graphicData><a:tbl>
                            <a:tblPr firstRow="1" bandRow="1"/>
                            <a:tblGrid><a:gridCol w="5000000"/><a:gridCol w="5000000"/></a:tblGrid>
                            <a:tr>
                              <a:tc><a:txBody><a:p><a:r><a:t>Col A</a:t></a:r></a:p></a:txBody><a:tcPr/></a:tc>
                              <a:tc><a:txBody><a:p><a:r><a:t>Col B</a:t></a:r></a:p></a:txBody><a:tcPr/></a:tc>
                            </a:tr>
                            <a:tr>
                              <a:tc><a:txBody><a:p><a:r><a:t>R1A</a:t></a:r></a:p></a:txBody><a:tcPr/></a:tc>
                              <a:tc><a:txBody><a:p><a:r><a:t>R1B</a:t></a:r></a:p></a:txBody><a:tcPr/></a:tc>
                            </a:tr>
                          </a:tbl></a:graphicData></a:graphic>
                        </p:graphicFrame>
                      </p:spTree></p:cSld>
                    </p:sld>
                """.trimIndent(),
                "ppt/slides/slide2.xml" to """
                    <p:sld showMasterSp="0"
                           xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                           xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
                      <p:cSld><p:spTree>
                        <p:sp>
                          <p:nvSpPr><p:cNvPr id="30" name="OnlySlide2"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr>
                          <p:spPr>
                            <a:xfrm><a:off x="800000" y="800000"/><a:ext cx="5000000" cy="1000000"/></a:xfrm>
                            <a:prstGeom prst="rect"><a:avLst/></a:prstGeom>
                          </p:spPr>
                          <p:txBody><a:bodyPr/><a:p><a:r><a:t>Clean Slide 2</a:t></a:r></a:p></p:txBody>
                        </p:sp>
                      </p:spTree></p:cSld>
                    </p:sld>
                """.trimIndent()
            )
        )

        val presentation = PptxVisualParser.parse(pptxFile, useCache = false)
        assertEquals(2, presentation.slides.size)

        val slide1Shapes = presentation.slides[0].elements.filterIsInstance<PptxSlideElement.Shape>()
        val slide1Text = slide1Shapes.flatMap { it.paragraphs }.flatMap { it.runs }.joinToString(" ") { it.text }

        // Master decorative bar inherited on slide 1
        assertTrue("Master decorative shape should be inherited on slide 1", slide1Text.contains("MASTER_DECOR"))
        assertEquals("MASTER_DECOR", slide1Shapes.first().paragraphs.first().runs.first().text)

        // Title inherits font size 28pt, color #1E3A8A, and CENTER align from master txStyles
        val titleShape = slide1Shapes.first { shape ->
            shape.paragraphs.any { p -> p.runs.any { it.text.contains("مقدمة") } }
        }
        val titlePara = titleShape.paragraphs.first()
        assertEquals(OfficeTextAlign.CENTER, titlePara.align)
        assertEquals(28f, titlePara.runs.first().fontSizeSp, 0.1f)
        assertEquals(0xFF1E3A8A.toInt(), titlePara.runs.first().colorArgb)

        // Theme-referenced card resolves fillRef/lnRef/fontRef
        val themeCard = slide1Shapes.first { shape ->
            shape.paragraphs.any { p -> p.runs.any { it.text == "Theme Card" } }
        }
        assertEquals(0xFF2563EB.toInt(), themeCard.fillColorArgb)
        assertEquals(0xFF0F766E.toInt(), themeCard.strokeColorArgb)
        assertEquals(0xFFFFFFFF.toInt(), themeCard.paragraphs.first().runs.first().colorArgb)

        // Group rotation propagates into child shape (1800000 / 60000 = 30 deg)
        val groupedChild = slide1Shapes.first { shape ->
            shape.paragraphs.any { p -> p.runs.any { it.text == "GroupedChild" } }
        }
        assertEquals(30f, groupedChild.rotationDeg, 0.1f)

        // Zero-width and zero-height connector lines get guarded minimum thickness
        val lines = slide1Shapes.filter { it.kind == PptxShapeKind.LINE }
        assertEquals(3, lines.size)
        assertTrue("All connectors must have non-zero width and height", lines.all { it.bounds.w > 0f && it.bounds.h > 0f })

        // Table flags parsed
        val table = presentation.slides[0].elements.filterIsInstance<PptxSlideElement.Table>().single()
        assertTrue(table.firstRowHeader)
        assertTrue(table.bandedRows)

        // Slide 2 suppresses master decorative shapes via showMasterSp="0"
        val slide2Shapes = presentation.slides[1].elements.filterIsInstance<PptxSlideElement.Shape>()
        val slide2Text = slide2Shapes.flatMap { it.paragraphs }.flatMap { it.runs }.joinToString(" ") { it.text }
        assertFalse("showMasterSp=0 must suppress MASTER_DECOR", slide2Text.contains("MASTER_DECOR"))
        assertTrue(slide2Text.contains("Clean Slide 2"))

        // Rendered HTML verifies overflow:hidden, BiDi isolation, non-scaling-stroke, orientation lines, table shading
        val html = OfficeWpsHtmlEngine.buildPptxHtml(presentation, isSystemDark = false, isAr = true)
        assertTrue("Text boxes must clip spillover with overflow:hidden", html.contains("overflow:hidden;"))
        assertTrue("Paragraphs must declare unicode-bidi:plaintext", html.contains("unicode-bidi:plaintext;"))
        assertTrue("Latin run in RTL paragraph must be wrapped in bdi", html.contains("""<bdi dir="ltr">ATP Cycle</bdi>"""))
        assertTrue("Connector lines must keep crisp stroke width", html.contains("""vector-effect="non-scaling-stroke""""))
        assertNotNull(Regex("""<line x1="50" y1="1" x2="50" y2="99"""").find(html))
        assertNotNull(Regex("""<line x1="1" y1="50" x2="99" y2="50"""").find(html))
        assertNotNull(Regex("""<line x1="1" y1="1" x2="99" y2="99"""").find(html))
        assertTrue("First row header background should be #E2E8F0", html.contains("background:#E2E8F0;"))
        assertTrue("Banded alternating row background should be #F8FAFC", html.contains("background:#F8FAFC;"))
    }

    private fun writeZip(target: File, entries: Map<String, String>) {
        ZipOutputStream(target.outputStream()).use { zos ->
            entries.forEach { (name, body) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(body.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
    }
}
