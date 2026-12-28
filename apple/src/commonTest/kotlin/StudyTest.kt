package knowra

import kotlin.test.*

class StudyTest {
    @Test fun input() {
        assertEquals("", subjectTitle("  "))
        assertEquals(120, subjectTitle("م".repeat(150)).length)
    }
    @Test fun lookup() {
        val a = Subject("a","English","لغة",0,20,1)
        val b = a.copy(id="b", updated=2)
        assertEquals(listOf(b,a), listOf(a,b).search(" ENGLISH "))
        assertEquals(listOf(a), listOf(a).search("لغة"))
    }
    @Test fun order() {
        val a = Entry("1","a","b",1)
        val b = a.copy(id="2",order=2)
        assertEquals(a,listOf(b,a).ordered(Section.Tutor).first())
        assertEquals(b,listOf(a,b).ordered(Section.Lessons).first())
    }
}
