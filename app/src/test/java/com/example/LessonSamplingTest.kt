package com.example

import com.example.data.ai.ClassroomAiPrompts
import org.junit.Assert.assertEquals
import org.junit.Test

class LessonSamplingTest {
    @Test fun includesEndWithoutDuplicatingShortLessons() {
        assertEquals(listOf(1,4,7,10), ClassroomAiPrompts.sampleLesson((1..10).toList(),4))
        assertEquals(listOf(5,6), ClassroomAiPrompts.sampleLesson(listOf(5,6),16))
        assertEquals(listOf(1), ClassroomAiPrompts.sampleLesson(listOf(1,2),1))
        assertEquals(emptyList<Int>(), ClassroomAiPrompts.sampleLesson(emptyList<Int>(),16))
    }
}
