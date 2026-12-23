package com.example.domain.office

import com.example.domain.pdf.DocumentFormat
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OfficeVisualParsersTest {

    private fun writeZip(target: File, entries: Map<String, String>) {
        ZipOutputStream(FileOutputStream(target)).use { zos ->
            for ((name, content) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
    }

    @Test
    fun detectRecognizesXlsxFormat() {
        assertEquals(DocumentFormat.XLSX, DocumentFormat.detect("Grades_2026.xlsx"))
        assertEquals(
            DocumentFormat.XLSX,
            DocumentFormat.detect("sheet", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
        )
        assertEquals(DocumentFormat.PPTX, DocumentFormat.detect("Lecture1.pptx"))
        assertEquals(DocumentFormat.DOCX, DocumentFormat.detect("Summary.docx"))
    }

    @Test
    fun pptxParserExtractsSlidesThemeShapesAndNotes() = runBlocking {
        val temp = File.createTempFile("test_deck", ".pptx")
        try {
            writeZip(
                temp,
                mapOf(
                    "ppt/presentation.xml" to """
                        <p:presentation>
                          <p:sldSz cx="12192000" cy="6858000"/>
                          <p:sldIdLst>
                            <p:sldId id="256" r:id="rId1"/>
                          </p:sldIdLst>
                        </p:presentation>
                    """.trimIndent(),
                    "ppt/_rels/presentation.xml.rels" to """
                        <Relationships>
                          <Relationship Id="rId1" Target="slides/slide1.xml"/>
                        </Relationships>
                    """.trimIndent(),
                    "ppt/theme/theme1.xml" to """
                        <a:theme>
                          <a:themeElements>
                            <a:clrScheme>
                              <a:accent1><a:srgbClr val="1D4ED8"/></a:accent1>
                            </a:clrScheme>
                          </a:themeElements>
                        </a:theme>
                    """.trimIndent(),
                    "ppt/slides/_rels/slide1.xml.rels" to """
                        <Relationships>
                          <Relationship Id="rIdNotes" Target="../notesSlides/notesSlide1.xml"/>
                        </Relationships>
                    """.trimIndent(),
                    "ppt/slides/slide1.xml" to """
                        <p:sld>
                          <p:cSld>
                            <p:bg><p:bgPr><a:solidFill><a:srgbClr val="F8FAFC"/></a:solidFill></p:bgPr></p:bg>
                            <p:spTree>
                              <p:sp>
                                <p:spPr>
                                  <a:xfrm><a:off x="609600" y="685800"/><a:ext cx="10972800" cy="1371600"/></a:xfrm>
                                  <a:prstGeom prst="roundRect"/>
                                  <a:solidFill><a:schemeClr val="accent1"/></a:solidFill>
                                </p:spPr>
                                <p:txBody>
                                  <a:bodyPr anchor="ctr"/>
                                  <a:lstStyle/>
                                  <a:p>
                                    <a:pPr algn="ctr" rtl="1"/>
                                    <a:r>
                                      <a:rPr b="1" sz="3200"><a:solidFill><a:srgbClr val="FFFFFF"/></a:solidFill></a:rPr>
                                      <a:t>محاضرة التشريح</a:t>
                                    </a:r>
                                  </a:p>
                                </p:txBody>
                              </p:sp>
                            </p:spTree>
                          </p:cSld>
                        </p:sld>
                    """.trimIndent(),
                    "ppt/notesSlides/notesSlide1.xml" to """
                        <p:notes><p:cSld><p:spTree><p:sp><p:txBody>
                          <a:p><a:r><a:t>Remember this for the midterm</a:t></a:r></a:p>
                        </p:txBody></p:sp></p:spTree></p:cSld></p:notes>
                    """.trimIndent()
                )
            )
            val pres = PptxVisualParser.parse(temp)
            assertEquals(1, pres.slides.size)
            assertEquals(16f / 9f, pres.aspectRatio, 0.02f)
            val slide = pres.slides.first()
            assertEquals("Remember this for the midterm", slide.speakerNotes)
            assertEquals(1, slide.elements.size)
            val shape = slide.elements.first() as PptxSlideElement.Shape
            assertEquals(PptxShapeKind.ROUND_RECT, shape.kind)
            assertEquals("محاضرة التشريح", shape.paragraphs.first().runs.first().text)
            assertTrue(shape.paragraphs.first().isRtl)
            assertTrue(shape.paragraphs.first().runs.first().bold)
        } finally {
            temp.delete()
        }
    }

    @Test
    fun docxParserExtractsHeadingRunsAndTable() = runBlocking {
        val temp = File.createTempFile("test_doc", ".docx")
        try {
            writeZip(
                temp,
                mapOf(
                    "word/document.xml" to """
                        <w:document>
                          <w:body>
                            <w:p>
                              <w:pPr><w:pStyle w:val="Heading1"/></w:pPr>
                              <w:r><w:rPr><w:b/></w:rPr><w:t>Biology Notes</w:t></w:r>
                            </w:p>
                            <w:tbl>
                              <w:tr>
                                <w:tc><w:p><w:r><w:t>Cell</w:t></w:r></w:p></w:tc>
                                <w:tc><w:p><w:r><w:t>Function</w:t></w:r></w:p></w:tc>
                              </w:tr>
                              <w:tr>
                                <w:tc><w:p><w:r><w:t>Mitochondria</w:t></w:r></w:p></w:tc>
                                <w:tc><w:p><w:r><w:t>ATP</w:t></w:r></w:p></w:tc>
                              </w:tr>
                            </w:tbl>
                          </w:body>
                        </w:document>
                    """.trimIndent()
                )
            )
            val doc = DocxVisualParser.parse(temp)
            assertEquals(2, doc.blocks.size)
            val heading = doc.blocks[0] as DocxBlock.Paragraph
            assertEquals(1, heading.headingLevel)
            assertEquals("Biology Notes", heading.runs.first().text)
            val table = doc.blocks[1] as DocxBlock.Table
            assertEquals(2, table.rows.size)
            assertEquals("Mitochondria", table.rows[1][0].paragraphs.first().runs.first().text)
        } finally {
            temp.delete()
        }
    }

    @Test
    fun xlsxParserExtractsSheetsSharedStringsAndMerges() = runBlocking {
        val temp = File.createTempFile("test_book", ".xlsx")
        try {
            writeZip(
                temp,
                mapOf(
                    "xl/workbook.xml" to """
                        <workbook><sheets>
                          <sheet name="Grades" sheetId="1" r:id="rId1"/>
                        </sheets></workbook>
                    """.trimIndent(),
                    "xl/_rels/workbook.xml.rels" to """
                        <Relationships>
                          <Relationship Id="rId1" Target="worksheets/sheet1.xml"/>
                        </Relationships>
                    """.trimIndent(),
                    "xl/sharedStrings.xml" to """
                        <sst>
                          <si><t>Student</t></si>
                          <si><t>Score</t></si>
                          <si><t>Sara</t></si>
                        </sst>
                    """.trimIndent(),
                    "xl/styles.xml" to """
                        <styleSheet>
                          <fonts><font><b/></font></fonts>
                          <fills><fill><patternFill><fgColor rgb="FFDBEAFE"/></patternFill></fill></fills>
                          <cellXfs><xf fontId="0" fillId="0" numFmtId="0"/></cellXfs>
                        </styleSheet>
                    """.trimIndent(),
                    "xl/worksheets/sheet1.xml" to """
                        <worksheet>
                          <sheetData>
                            <row r="1">
                              <c r="A1" t="s" s="0"><v>0</v></c>
                              <c r="B1" t="s" s="0"><v>1</v></c>
                            </row>
                            <row r="2">
                              <c r="A2" t="s"><v>2</v></c>
                              <c r="B2"><v>96.5</v></c>
                            </row>
                          </sheetData>
                          <mergeCells><mergeCell ref="A3:B3"/></mergeCells>
                        </worksheet>
                    """.trimIndent()
                )
            )
            val wb = XlsxVisualParser.parse(temp)
            assertEquals(1, wb.sheets.size)
            val sheet = wb.sheets.first()
            assertEquals("Grades", sheet.name)
            assertEquals("Student", sheet.cellAt(0, 0)?.displayText)
            assertTrue(sheet.cellAt(0, 0)?.isBold == true)
            assertEquals("Sara", sheet.cellAt(1, 0)?.displayText)
            assertEquals("96.5", sheet.cellAt(1, 1)?.displayText)
            assertEquals(1, sheet.mergedRanges.size)
        } finally {
            temp.delete()
        }
    }
}
