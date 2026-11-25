package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.DrawingPrimitiveType
import com.example.data.ai.HomeworkSolutionData
import com.example.data.ai.WhiteboardLesson
import com.example.domain.pdf.MultiFormatDocumentExtractor
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("AI Study Companion", appName)
    }

    @Test
    fun `parse whiteboard lesson with vector canvas primitives`() {
        val json = """
            {
              "lessonTitle": "Projectile Motion",
              "professorIntro": "Let's draw the parabolic trajectory.",
              "slides": [
                {
                  "boardNumber": 1,
                  "title": "Parabolic Path",
                  "spokenNarration": "Notice the curve peaks at the midpoint.",
                  "boardItems": [
                    {"kind": "FORMULA", "text": "y = v0t - 0.5gt^2", "highlight": true}
                  ],
                  "canvasScene": {
                    "sceneKind": "GRAPH",
                    "caption": "Trajectory y(x)",
                    "primitives": [
                      {"type": "AXES", "x1": 0.1, "y1": 0.85, "x2": 0.9, "y2": 0.15, "label": "x, y", "color": "WHITE"},
                      {"type": "CURVE", "points": [[0.15, 0.82], [0.5, 0.25], [0.85, 0.82]], "label": "Path", "color": "YELLOW"},
                      {"type": "ARROW", "x1": 0.5, "y1": 0.25, "x2": 0.5, "y2": 0.45, "label": "g", "color": "CORAL"}
                    ]
                  },
                  "checkpointQuestion": "What is vertical velocity at the peak?",
                  "checkpointHint": "Think about turning point."
                }
              ],
              "finalTakeaway": "Gravity accelerates vertically downward."
            }
        """.trimIndent()

        val lesson = WhiteboardLesson.fromJson(json)
        assertNotNull(lesson)
        assertEquals(1, lesson!!.slides.size)
        val scene = lesson.slides[0].canvasScene
        assertNotNull(scene)
        assertEquals(3, scene!!.primitives.size)
        assertEquals(DrawingPrimitiveType.AXES, scene.primitives[0].type)
        assertEquals(DrawingPrimitiveType.CURVE, scene.primitives[1].type)
        assertEquals(3, scene.primitives[1].points.size)
        assertEquals(DrawingPrimitiveType.ARROW, scene.primitives[2].type)
    }

    @Test
    fun `round-trip homework solution json with steps and diagram`() {
        val json = """
            {
              "detectedSubject": "Math",
              "recognizedProblem": "Solve 2x + 4 = 10",
              "conceptSummary": "Linear equation isolation",
              "keyFormula": "ax + b = c",
              "steps": [
                {"stepNumber": 1, "title": "Subtract 4", "equation": "2x = 6", "explanation": "Subtract 4 from both sides."},
                {"stepNumber": 2, "title": "Divide by 2", "equation": "x = 3", "explanation": "Isolate x."}
              ],
              "finalAnswer": "x = 3",
              "alternativeMethod": "Graph y = 2x + 4 and intersect y = 10",
              "visualPrimitives": [
                {"type": "LINE", "x1": 0.1, "y1": 0.8, "x2": 0.9, "y2": 0.2, "label": "y = 2x + 4", "color": "CYAN"}
              ]
            }
        """.trimIndent()

        val parsed = HomeworkSolutionData.fromJson(json)
        assertNotNull(parsed)
        assertEquals("x = 3", parsed!!.finalAnswer)
        assertEquals(2, parsed.steps.size)
        assertEquals(1, parsed.visualPrimitives.size)

        val reparsed = HomeworkSolutionData.fromJson(parsed.toJsonString())
        assertNotNull(reparsed)
        assertEquals(parsed.finalAnswer, reparsed!!.finalAnswer)
        assertEquals(parsed.steps.size, reparsed.steps.size)
        assertEquals(parsed.visualPrimitives.size, reparsed.visualPrimitives.size)
    }

    @Test
    fun `extract docx and pptx zip archives`() = runTest {
        val docxFile = File.createTempFile("sample_", ".docx")
        val pptxFile = File.createTempFile("sample_", ".pptx")
        try {
            ZipOutputStream(FileOutputStream(docxFile)).use { zip ->
                zip.putNextEntry(ZipEntry("word/document.xml"))
                zip.write(
                    """<w:document><w:body><w:p><w:r><w:t>Quantum Mechanics Intro</w:t></w:r></w:p></w:body></w:document>""".toByteArray()
                )
                zip.closeEntry()
            }
            val docxPages = MultiFormatDocumentExtractor.extractDocxPages(docxFile)
            assertEquals(1, docxPages.size)
            assertTrue(docxPages[0].text.contains("Quantum Mechanics Intro"))

            ZipOutputStream(FileOutputStream(pptxFile)).use { zip ->
                zip.putNextEntry(ZipEntry("ppt/slides/slide1.xml"))
                zip.write(
                    """<p:sld><p:cSld><p:spTree><p:sp><p:txBody><a:p><a:r><a:t>Cell Biology Slide 1</a:t></a:r></a:p></p:txBody></p:sp></p:spTree></p:cSld></p:sld>""".toByteArray()
                )
                zip.closeEntry()
            }
            val pptxSlides = MultiFormatDocumentExtractor.extractPptxSlides(pptxFile)
            assertEquals(1, pptxSlides.size)
            assertTrue(pptxSlides[0].text.contains("Cell Biology Slide 1"))
        } finally {
            docxFile.delete()
            pptxFile.delete()
        }
    }

    @Test
    fun `parse prepared classroom board preserves vector primitives timeline cues and fallback`() {
        val plan = com.example.data.ai.LessonPreparationPlan(
            topicId = "topic_heart",
            lessonTitle = "الدورة الدموية والقلب",
            mainIdeas = listOf(
                com.example.data.ai.PreparedIdeaNode(
                    ideaIndex = 0,
                    title = "حجرات القلب الأربعة",
                    subPoints = listOf("الأذين الأيمن", "البطين الأيسر", "الصمامات القلبية")
                )
            )
        )

        val richJson = """
            {
              "title": "حجرات القلب الأربعة",
              "summary": "يضخ القلب الدم المؤكسج وغير المؤكسج عبر أربع حجرات متكاملة.",
              "keyPoints": ["الأذين الأيمن يستقبل الدم", "البطين الأيسر يضخ الدم للجسم"],
              "boardElements": [
                {
                  "id": "el_heart_diag",
                  "type": "VECTOR_PRIMITIVE",
                  "title": "مخطط حجرات القلب",
                  "content": "رسم تخطيطي لحجرات القلب الأربعة",
                  "primitives": [
                    {"type": "RECT", "x1": 0.15, "y1": 0.15, "x2": 0.45, "y2": 0.45, "label": "الأذين الأيمن", "color": "CHALK_CYAN"},
                    {"type": "RECT", "x1": 0.15, "y1": 0.52, "x2": 0.45, "y2": 0.85, "label": "البطين الأيمن", "color": "CHALK_YELLOW"},
                    {"type": "ARROW", "x1": 0.30, "y1": 0.45, "x2": 0.30, "y2": 0.52, "label": "صمام", "color": "CHALK_GREEN"}
                  ]
                }
              ],
              "segments": [
                {"segmentId": "s0", "spokenText": "نبدأ برسم الأذين الأيمن.", "displayCaption": "الأذين الأيمن", "linkedElementIds": ["el_heart_diag"]},
                {"segmentId": "s1", "spokenText": "ثم ينتقل الدم عبر الصمام.", "displayCaption": "الصمام والبطين", "linkedElementIds": ["el_heart_diag"]}
              ],
              "timelineCues": [
                {"id": "c1", "segmentIndex": 0, "startFraction": 0.0, "endFraction": 1.0, "action": "DRAW_STEP", "targetElementId": "el_heart_diag", "primitiveIndices": [0]},
                {"id": "c2", "segmentIndex": 1, "startFraction": 0.0, "endFraction": 0.6, "action": "DRAW_STEP", "targetElementId": "el_heart_diag", "primitiveIndices": [1, 2]},
                {"id": "c3", "segmentIndex": 1, "startFraction": 0.6, "endFraction": 1.0, "action": "HIGHLIGHT", "targetElementId": "el_heart_diag", "primitiveIndices": [2]}
              ]
            }
        """.trimIndent()

        val parsed = com.example.data.ai.ClassroomAiPrompts.parsePreparedIdeaBoard(richJson, plan, 0)
        val vectorEl = parsed.boardElements.firstOrNull { it.type == com.example.data.ai.BoardElementType.VECTOR_PRIMITIVE }
        assertNotNull(vectorEl)
        assertEquals(3, vectorEl!!.primitives.size)
        assertEquals(3, parsed.timelineCues.size)

        val textOnlyJson = """
            {
              "title": "حجرات القلب الأربعة",
              "summary": "ملخص نصي بدون رسم",
              "keyPoints": ["الأذين الأيمن", "البطين الأيمن", "الصمامات"],
              "boardElements": [
                {"id": "note_1", "type": "TEXT_NOTE", "title": "ملاحظة", "content": "نص فقط"}
              ],
              "segments": [
                {"segmentId": "s0", "spokenText": "الشرح الأول للأذين الأيمن.", "displayCaption": "الأذين"}
              ]
            }
        """.trimIndent()
        val fallback = com.example.data.ai.ClassroomAiPrompts.parsePreparedIdeaBoard(textOnlyJson, plan, 0)
        val synthesized = fallback.boardElements.firstOrNull { it.type == com.example.data.ai.BoardElementType.VECTOR_PRIMITIVE }
        assertNotNull(synthesized)
        assertTrue(synthesized!!.primitives.size >= 4)
    }
}


