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
    @Test fun tutorExportOnly() {
        val a = Entry("a", "TUTOR", "شرح", 1)
        val b = Entry("b", "USER", "private", 2)
        assertEquals("شرح", listOf(b,a).pdfText(Section.Tutor))
    }
    @Test fun quizChoices() {
        val rows = (1..20).map { Entry("$it", "Q$it", "A$it", 0) }
        val quiz = practice(rows)
        assertEquals(10, quiz.size)
        quiz.forEach {
            assertEquals(4, it.options.distinct().size)
            assertEquals(1, it.options.count { option -> option == it.answer })
        }
        assertTrue(practice(rows.take(1)).isEmpty())
        assertTrue(practice(rows.map { it.copy(title = "ambiguous") }).isEmpty())
    }
    @Test fun recentChatLimit() {
        val history = (1..9).map { Entry("$it", "USER", "message-$it", it.toLong()) }.reversed()
        val context = history.recentChat()
        assertEquals(6, context.lines().size)
        assertFalse(context.contains("message-3"))
        assertTrue(context.endsWith("message-9"))
    }
}

class AndroidLibraryTest {
    @Test fun androidStorage() {
        val subject = com.example.data.remote.StudySubject(id="s",title="رياضيات",colorIndex=4)
        val doc = com.example.data.local.PdfFileEntity("d","s","Unit","d",3,123,0)
        val lib = DeviceLibrary(listOf(subject)).replace(doc).replace(doc.copy(isTrashed=true))
        assertEquals(lib, DeviceLibrary.decode(lib.encode()))
        assertEquals(1, lib.documents.size)
        assertTrue(lib.documents.single().isTrashed)
        assertTrue(DeviceLibrary.decode("").subjects.isEmpty())
    }
    @Test fun originalFolderRules() {
        val folders = listOf(com.example.domain.core.SemesterFolder("1","الفصل",setOf("s")),
            com.example.domain.core.SemesterFolder("2","Semester",emptySet()))
        val moved = com.example.domain.core.SemesterFolder.assignSubject(folders,"s","2")
        assertTrue(moved.first().subjectIds.isEmpty())
        assertEquals(setOf("s"),moved.last().subjectIds)
        assertEquals(moved, com.example.domain.core.SemesterFolder.decode(com.example.domain.core.SemesterFolder.encode(moved)))
        assertEquals("KNOWRA",com.example.core.stringsFor(com.example.core.AppLanguage.AR).appTitle)
    }
}
