package com.example.domain.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StudyTextPdfTest {
    @Test fun independentExportsAndPageReferences() {
        val topic = StudyTextPdf("القلب", "## القلب\n## البطين\n- **الأيسر**", true, listOf("كتاب ص ٧", "كتاب ص ٧"))
        val answer = StudyTextPdf("Teacher reply", "First line\nLast line", false)
        assertEquals(listOf("القلب", "البطين", "• الأيسر", "المصادر", "كتاب ص ٧"), topic.blocks().map { it.text }.toList())
        assertEquals(listOf("Teacher reply", "First line", "Last line"), answer.blocks().map { it.text }.toList())
        assertFalse(topic.blocks().any { it.text.contains("Last line") })
    }

    @Test fun comparisonRowsKeepTheirLabels() {
        val input = "| Name | القيمة |\n|---|:---:|\n| g | 9.81 m/s² |\n| v | 20 |"
        val blocks = StudyTextPdf("Physics", input, false).blocks().toList()
        assertEquals(4, blocks.size)
        assertEquals("Name: g\nالقيمة: 9.81 m/s²", blocks[2].text)
        assertEquals("Name: v\nالقيمة: 20", blocks[3].text)
    }

    @Test fun exactFitsAndPageBreaksDoNotSkipLines() {
        val tops = IntArray(1601) { it * 21 + it / 5 }
        assertEquals(0, StudyTextPdf.fittingEnd(0, 1600, 20, tops::get))
        assertEquals(1, StudyTextPdf.fittingEnd(0, 1600, 21, tops::get))
        val printed = mutableListOf<Int>()
        var start = 0
        while (start < 1600) {
            val end = StudyTextPdf.fittingEnd(start, 1600, 709, tops::get)
            assertTrue(end > start && tops[end] - tops[start] <= 709)
            printed.addAll(start until end)
            start = end
        }
        assertEquals((0 until 1600).toList(), printed)
    }

    @Test fun fencedCodeDoesNotBecomeAHeading() {
        val body = "\u0060\u0060\u0060python\n    # comment\n    a = 3 * 4\n\u0060\u0060\u0060"
        assertEquals("    # comment", StudyTextPdf("Code", body, false).blocks().toList()[1].text)
    }
}
