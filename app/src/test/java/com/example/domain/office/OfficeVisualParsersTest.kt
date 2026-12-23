package com.example.domain.office

import android.graphics.Bitmap
import android.graphics.Color
import com.example.domain.pdf.DocumentFormat
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OfficeVisualParsersTest {

    private fun writeZip(target: File, textEntries: Map<String, String>, binaryEntries: Map<String, ByteArray> = emptyMap()) {
        ZipOutputStream(FileOutputStream(target)).use { zos ->
            for ((name, content) in textEntries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
            for ((name, bytes) in binaryEntries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
    }

    @Test
    fun detectRecognizesXlsxAndExtendedFormats() {
        assertEquals(DocumentFormat.XLSX, DocumentFormat.detect("Grades_2026.xlsx"))
        assertEquals(
            DocumentFormat.XLSX,
            DocumentFormat.detect("sheet", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
        )
        assertEquals(DocumentFormat.PPTX, DocumentFormat.detect("Lecture1.pptx"))
        assertEquals(DocumentFormat.DOCX, DocumentFormat.detect("Summary.docx"))
        assertEquals(DocumentFormat.TXT, DocumentFormat.detect("notes.csv"))
        assertEquals(DocumentFormat.IMAGE, DocumentFormat.detect("scan.tiff"))
    }

    @Test
    fun pptxParserExtractsMasterBackgroundGradientsFlipCropAndNotes() = runBlocking {
        val temp = File.createTempFile("test_deck_full", ".pptx")
        try {
            val bmp = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.GREEN)
            }
            val pngBytes = ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
            bmp.recycle()

            writeZip(
                temp,
                textEntries = mapOf(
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
                              <a:accent2><a:srgbClr val="0EA5E9"/></a:accent2>
                            </a:clrScheme>
                          </a:themeElements>
                        </a:theme>
                    """.trimIndent(),
                    "ppt/slideMasters/slideMaster1.xml" to """
                        <p:sldMaster>
                          <p:cSld>
                            <p:bg><p:bgPr><a:solidFill><a:srgbClr val="EEF2FF"/></a:solidFill></p:bgPr></p:bg>
                          </p:cSld>
                        </p:sldMaster>
                    """.trimIndent(),
                    "ppt/slideLayouts/_rels/slideLayout1.xml.rels" to """
                        <Relationships>
                          <Relationship Id="rMaster" Target="../slideMasters/slideMaster1.xml"/>
                        </Relationships>
                    """.trimIndent(),
                    "ppt/slideLayouts/slideLayout1.xml" to """
                        <p:sldLayout><p:cSld><p:spTree/></p:cSld></p:sldLayout>
                    """.trimIndent(),
                    "ppt/slides/_rels/slide1.xml.rels" to """
                        <Relationships>
                          <Relationship Id="rLayout" Target="../slideLayouts/slideLayout1.xml"/>
                          <Relationship Id="rIdNotes" Target="../notesSlides/notesSlide1.xml"/>
                          <Relationship Id="rIdImg" Target="../media/chart1.png"/>
                        </Relationships>
                    """.trimIndent(),
                    "ppt/slides/slide1.xml" to """
                        <p:sld>
                          <p:cSld>
                            <p:spTree>
                              <p:sp>
                                <p:spPr>
                                  <a:xfrm flipH="1"><a:off x="609600" y="685800"/><a:ext cx="10972800" cy="1371600"/></a:xfrm>
                                  <a:prstGeom prst="roundRect"><a:avLst><a:gd name="adj" fmla="val 25000"/></a:avLst></a:prstGeom>
                                  <a:gradFill><a:gsLst>
                                    <a:gs pos="0"><a:schemeClr val="accent1"/></a:gs>
                                    <a:gs pos="100000"><a:schemeClr val="accent2"/></a:gs>
                                  </a:gsLst></a:gradFill>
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
                              <p:pic>
                                <p:blipFill>
                                  <a:blip r:embed="rIdImg"/>
                                  <a:srcRect l="25000" t="0" r="25000" b="0"/>
                                </p:blipFill>
                                <p:spPr>
                                  <a:xfrm flipV="1"><a:off x="1000000" y="2500000"/><a:ext cx="4000000" cy="2000000"/></a:xfrm>
                                </p:spPr>
                              </p:pic>
                            </p:spTree>
                          </p:cSld>
                        </p:sld>
                    """.trimIndent(),
                    "ppt/notesSlides/notesSlide1.xml" to """
                        <p:notes><p:cSld><p:spTree><p:sp><p:txBody>
                          <a:p><a:r><a:t>Remember this for the midterm</a:t></a:r></a:p>
                        </p:txBody></p:sp></p:spTree></p:cSld></p:notes>
                    """.trimIndent()
                ),
                binaryEntries = mapOf("ppt/media/chart1.png" to pngBytes)
            )

            val pres = PptxVisualParser.parse(temp)
            assertEquals(1, pres.slides.size)
            assertEquals(16f / 9f, pres.aspectRatio, 0.02f)
            val slide = pres.slides.first()
            // Inherited background from slideMaster via slideLayout!
            assertEquals(Color.parseColor("#EEF2FF"), slide.background.solidColor)
            assertEquals("Remember this for the midterm", slide.speakerNotes)
            assertEquals(2, slide.elements.size)

            val shape = slide.elements[0] as PptxSlideElement.Shape
            assertEquals(PptxShapeKind.ROUND_RECT, shape.kind)
            assertNotNull(shape.fillColorArgb)
            assertNotNull(shape.gradientEndColorArgb)
            assertEquals(0.25f, shape.cornerRadiusRatio, 0.01f)
            assertTrue(shape.flipH)
            assertEquals("محاضرة التشريح", shape.paragraphs.first().runs.first().text)
            assertTrue(shape.paragraphs.first().isRtl)
            assertTrue(shape.paragraphs.first().runs.first().bold)

            val img = slide.elements[1] as PptxSlideElement.Image
            assertTrue(img.flipV)
            // Cropped 25% left + 25% right -> 200px becomes ~100px wide
            assertEquals(100, img.bitmap.width)
            assertEquals(100, img.bitmap.height)
        } finally {
            temp.delete()
        }
    }

    @Test
    fun docxParserExtractsStylesInheritanceSuperscriptMonospaceAndTableImages() = runBlocking {
        val temp = File.createTempFile("test_doc_rich", ".docx")
        try {
            val highRes = Bitmap.createBitmap(1600, 800, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.BLUE)
            }
            val pngBytes = ByteArrayOutputStream().also { highRes.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
            highRes.recycle()

            writeZip(
                temp,
                textEntries = mapOf(
                    "word/styles.xml" to """
                        <w:styles>
                          <w:style w:type="paragraph" w:styleId="BaseNote">
                            <w:name w:val="BaseNote"/>
                            <w:pPr><w:spacing w:before="240" w:after="120"/><w:ind w:left="360"/></w:pPr>
                            <w:rPr><w:rFonts w:ascii="Consolas"/></w:rPr>
                          </w:style>
                          <w:style w:type="paragraph" w:styleId="CustomHeading">
                            <w:name w:val="ChapterTitle"/>
                            <w:basedOn w:val="BaseNote"/>
                            <w:pPr><w:outlineLvl w:val="1"/></w:pPr>
                          </w:style>
                        </w:styles>
                    """.trimIndent(),
                    "word/_rels/document.xml.rels" to """
                        <Relationships>
                          <Relationship Id="rImg1" Target="media/highres.png"/>
                        </Relationships>
                    """.trimIndent(),
                    "word/document.xml" to """
                        <w:document>
                          <w:body>
                            <w:p>
                              <w:pPr><w:pStyle w:val="CustomHeading"/></w:pPr>
                              <w:r><w:t>Inherited Heading</w:t></w:r>
                            </w:p>
                            <w:p>
                              <w:pPr><w:pBdr><w:left w:color="1D4ED8"/></w:pBdr></w:pPr>
                              <w:r><w:t>E = mc</w:t></w:r>
                              <w:r><w:rPr><w:vertAlign w:val="superscript"/></w:rPr><w:t>2</w:t></w:r>
                            </w:p>
                            <w:tbl>
                              <w:tr>
                                <w:tc>
                                  <w:p><w:r><w:t>Cell Figure</w:t></w:r></w:p>
                                  <w:p><w:r><w:drawing><a:blip r:embed="rImg1"/></w:drawing></w:r></w:p>
                                </w:tc>
                              </w:tr>
                            </w:tbl>
                          </w:body>
                        </w:document>
                    """.trimIndent()
                ),
                binaryEntries = mapOf("word/media/highres.png" to pngBytes)
            )
            val doc = DocxVisualParser.parse(temp)
            assertEquals(3, doc.blocks.size)

            val h = doc.blocks[0] as DocxBlock.Paragraph
            // outlineLvl 1 -> headingLevel 2
            assertEquals(2, h.headingLevel)
            assertEquals(18f, h.leftIndentDp, 0.5f)
            assertEquals(12f, h.spaceBeforeDp, 0.5f)
            assertTrue(h.runs.first().isMonospace)

            val quote = doc.blocks[1] as DocxBlock.Paragraph
            assertTrue(quote.hasLeftBorder)
            assertEquals(Color.parseColor("#1D4ED8"), quote.leftBorderColorArgb)
            assertTrue(quote.runs[1].isSuperscript)

            val table = doc.blocks[2] as DocxBlock.Table
            val cellImages = table.rows[0][0].images
            assertEquals(1, cellImages.size)
            assertEquals(1600, cellImages.first().bitmap.width)
            assertEquals(800, cellImages.first().bitmap.height)
        } finally {
            temp.delete()
        }
    }

    @Test
    fun xlsxParserExtractsThemeColorsDatesFormulasBordersAndHiddenFrozenRows() = runBlocking {
        val temp = File.createTempFile("test_book_rich", ".xlsx")
        try {
            writeZip(
                temp,
                textEntries = mapOf(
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
                    "xl/theme/theme1.xml" to """
                        <a:theme><a:themeElements><a:clrScheme>
                          <a:accent1><a:srgbClr val="2563EB"/></a:accent1>
                        </a:clrScheme></a:themeElements></a:theme>
                    """.trimIndent(),
                    "xl/sharedStrings.xml" to """
                        <sst>
                          <si><t>Student</t></si>
                          <si><t>Total Notes Here</t></si>
                        </sst>
                    """.trimIndent(),
                    "xl/styles.xml" to """
                        <styleSheet>
                          <fonts><font><b/></font></fonts>
                          <fills><fill><patternFill><fgColor theme="4" tint="0.5"/></patternFill></fill></fills>
                          <borders><border><left style="thin"/><right style="thin"/><top style="thin"/><bottom style="thin"/></border></borders>
                          <cellXfs>
                            <xf fontId="0" fillId="0" borderId="0" numFmtId="0"><alignment wrapText="1"/></xf>
                            <xf fontId="0" fillId="0" borderId="0" numFmtId="14"/>
                          </cellXfs>
                        </styleSheet>
                    """.trimIndent(),
                    "xl/worksheets/sheet1.xml" to """
                        <worksheet>
                          <sheetViews><sheetView><pane xSplit="1" ySplit="1"/></sheetView></sheetViews>
                          <sheetData>
                            <row r="1" ht="28">
                              <c r="A1" t="s" s="0"><v>0</v></c>
                              <c r="B1" s="1"><v>45678</v></c>
                            </row>
                            <row r="2" hidden="1">
                              <c r="A2"><v>99</v></c>
                            </row>
                            <row r="3">
                              <c r="A3"><f>SUM(B1:B2)</f><v>1234.5</v></c>
                            </row>
                          </sheetData>
                        </worksheet>
                    """.trimIndent()
                )
            )
            val wb = XlsxVisualParser.parse(temp)
            assertEquals(1, wb.sheets.size)
            val sheet = wb.sheets.first()
            assertEquals(1, sheet.frozenRows)
            assertEquals(1, sheet.frozenCols)
            assertTrue(1 in sheet.hiddenRows)
            assertNotNull(sheet.rowHeightsDp[0])

            val header = sheet.cellAt(0, 0)!!
            assertEquals("Student", header.displayText)
            assertTrue(header.isBold)
            assertTrue(header.wrapText)
            assertTrue(header.hasTopBorder && header.hasBottomBorder && header.hasLeftBorder && header.hasRightBorder)
            assertNotNull(header.fillColorArgb)

            val dateCell = sheet.cellAt(0, 1)!!
            assertEquals("2025-01-21", dateCell.displayText)

            val formulaCell = sheet.cellAt(2, 0)!!
            assertTrue(formulaCell.isFormula)
            assertEquals("=SUM(B1:B2)", formulaCell.formulaText)
            assertEquals("1234.5", formulaCell.displayText)
        } finally {
            temp.delete()
        }
    }
}
