package com.example.domain.office

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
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
class PptxPlaceholderInheritanceTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun parsesRepresentativePptxWithInheritedLayoutPlaceholderBoundsAndMergedTable() = runBlocking {
        val pptxFile = tempFolder.newFile("lecture_sample.pptx")
        writeZip(
            pptxFile,
            mapOf(
                "ppt/presentation.xml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <p:presentation xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                                    xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                      <p:sldIdLst><p:sldId id="256" r:id="rId1"/></p:sldIdLst>
                      <p:sldSz cx="12192000" cy="6858000"/>
                    </p:presentation>
                """.trimIndent(),
                "ppt/_rels/presentation.xml.rels" to """
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rId1" Target="slides/slide1.xml"/>
                    </Relationships>
                """.trimIndent(),
                "ppt/slides/_rels/slide1.xml.rels" to """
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
                          <p:nvSpPr><p:nvPr><p:ph type="ftr" idx="11"/></p:nvPr></p:nvSpPr>
                          <p:spPr><a:xfrm><a:off x="4000000" y="6300000"/><a:ext cx="4000000" cy="400000"/></a:xfrm></p:spPr>
                        </p:sp>
                      </p:spTree></p:cSld>
                    </p:sldMaster>
                """.trimIndent(),
                "ppt/slideLayouts/slideLayout1.xml" to """
                    <p:sldLayout xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                                 xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
                      <p:cSld><p:spTree>
                        <p:sp>
                          <p:nvSpPr><p:nvPr><p:ph type="title"/></p:nvPr></p:nvSpPr>
                          <p:spPr><a:xfrm><a:off x="838200" y="365125"/><a:ext cx="10515600" cy="1325563"/></a:xfrm></p:spPr>
                        </p:sp>
                        <p:sp>
                          <p:nvSpPr><p:nvPr><p:ph type="body" idx="1"/></p:nvPr></p:nvSpPr>
                          <p:spPr><a:xfrm><a:off x="838200" y="1825625"/><a:ext cx="10515600" cy="2000000"/></a:xfrm></p:spPr>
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
                          <p:txBody><a:bodyPr anchor="ctr"/><a:p><a:r><a:t>الخلية والانقسام</a:t></a:r></a:p></p:txBody>
                        </p:sp>
                        <p:sp>
                          <p:nvSpPr><p:nvPr><p:ph type="body" idx="1"/></p:nvPr></p:nvSpPr>
                          <p:spPr/>
                          <p:txBody><a:bodyPr><a:normAutofit fontScale="85000"/></a:bodyPr><a:p><a:pPr rtl="1"/><a:r><a:t>شرح آلية Mitosis</a:t></a:r></a:p></p:txBody>
                        </p:sp>
                        <p:sp>
                          <p:nvSpPr><p:nvPr><p:ph type="ftr" idx="11"/></p:nvPr></p:nvSpPr>
                          <p:spPr/>
                          <p:txBody><a:bodyPr/><a:p><a:r><a:t>جامعة KNOWRA</a:t></a:r></a:p></p:txBody>
                        </p:sp>
                        <p:graphicFrame>
                          <p:xfrm><a:off x="838200" y="4000000"/><a:ext cx="10515600" cy="1800000"/></p:xfrm>
                          <a:graphic><a:graphicData><a:tbl>
                            <a:tblGrid><a:gridCol w="5257800"/><a:gridCol w="5257800"/></a:tblGrid>
                            <a:tr>
                              <a:tc gridSpan="2"><a:txBody><a:p><a:r><a:t>Header Merged</a:t></a:r></a:p></a:txBody><a:tcPr anchor="b"/></a:tc>
                              <a:tc hMerge="1"><a:txBody><a:p><a:r><a:t>Skip</a:t></a:r></a:p></a:txBody><a:tcPr/></a:tc>
                            </a:tr>
                          </a:tbl></a:graphicData></a:graphic>
                        </p:graphicFrame>
                      </p:spTree></p:cSld>
                    </p:sld>
                """.trimIndent()
            )
        )

        val presentation = PptxVisualParser.parse(pptxFile, useCache = false)
        assertEquals(1, presentation.slides.size)
        val elements = presentation.slides.first().elements
        val shapes = elements.filterIsInstance<PptxSlideElement.Shape>()
        val allText = shapes.flatMap { it.paragraphs }.flatMap { it.runs }.joinToString(" ") { it.text }

        // Previously ALL 3 placeholder shapes were dropped because their slide <p:spPr/> omitted <a:xfrm>
        assertEquals(3, shapes.size)
        assertTrue(allText.contains("الخلية والانقسام"))
        assertTrue(allText.contains("Mitosis"))
        assertTrue(allText.contains("جامعة KNOWRA"))
        assertTrue(shapes.any { it.fontScale in 0.84f..0.86f })
        assertTrue(shapes.any { it.verticalAlign == "ctr" })

        val table = elements.filterIsInstance<PptxSlideElement.Table>().single()
        assertEquals(2, table.rows.first().size)
        assertEquals(2, table.rows.first()[0].colSpan)
        assertEquals("b", table.rows.first()[0].verticalAlign)
        assertTrue(table.rows.first()[1].isMergedContinuation)

        val html = OfficeWpsHtmlEngine.buildPptxHtml(presentation, isSystemDark = false, isAr = true)
        assertTrue(html.contains("الخلية والانقسام"))
        assertTrue(html.contains("Header Merged"))
        assertTrue(!html.contains(">Skip<"))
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
