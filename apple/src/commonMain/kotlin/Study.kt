package knowra

data class Subject(val id: String, val title: String, val summary: String,
                   val files: Int, val progress: Int, val updated: Long)
data class Entry(val id: String, val title: String, val body: String, val order: Long)

internal fun subjectTitle(raw: String) = raw.trim().take(120).trimEnd()
internal fun List<Subject>.search(query: String) = filter {
    it.title.contains(query.trim(), true) || it.summary.contains(query.trim(), true)
}.sortedByDescending { it.updated }

internal enum class Section(val path: String, val ar: String, val en: String) {
    Topics("knowledgeTopics", "المواضيع", "Topics"),
    Lessons("topicExplanations", "الشروحات", "Lessons"),
    Tutor("chatMessages", "المعلم", "Tutor"),
    Cards("flashcards", "البطاقات", "Flashcards"),
    Notes("artifacts", "أدوات الدراسة", "Study tools"),
    Scores("quizResults", "نتائج الاختبارات", "Quiz results")
}

internal fun List<Entry>.ordered(section: Section) = when (section) {
    Section.Topics, Section.Tutor -> sortedBy { it.order }
    else -> sortedByDescending { it.order }
}

interface Platform {
    fun login()
    fun logout()
    fun create(title: String)
    fun watch(subject: String, collection: String)
    fun openPdf()
}
