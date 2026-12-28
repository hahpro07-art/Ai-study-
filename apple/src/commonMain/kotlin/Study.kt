package knowra

data class Subject(val id: String, val title: String, val summary: String,
                   val files: Int, val progress: Int, val updated: Long, val color: Int = 0, val icon: String = "science")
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
    fun ask(question: String, context: String)
    fun logout()
    fun saveSubject(id: String, title: String, summary: String, color: Int, icon: String)
    fun loadLibrary(): String
    fun persistLibrary(value: String)
    fun importDocument(subject: String, images: Boolean)
    fun notebook(subject: String, title: String, kind: String, template: String, paper: Int, lines: Int, pages: Int)
    fun selectDocument(id: String)
    fun removeDocument(id: String)
    fun watch(subject: String, collection: String)
    fun openPdf()
    fun exportPdf(heading: String, text: String)
    fun review(card: String, mastered: Boolean)
    fun saveScore(title: String, correct: Int, total: Int)
}

internal data class Question(val prompt: String, val answer: String, val options: List<String>)

internal fun practice(rows: List<Entry>): List<Question> {
    val cards = rows.filter { it.title.isNotBlank() && it.body.isNotBlank() }
        .groupBy { it.title.trim() }.filterValues { group -> group.map { it.body.trim() }.distinct().size == 1 }
        .map { it.value.first() }
    val answers = cards.map { it.body.trim() }.distinct()
    if (answers.size < 2) return emptyList()
    return cards.shuffled().take(10).map { card ->
        val correct = card.body.trim()
        val others = answers.filterNot { it == correct }.shuffled().take(3)
        Question(card.title, correct, (others + correct).shuffled())
    }
}

internal fun List<Entry>.pdfText(section: Section) = ordered(section)
    .filter { section != Section.Tutor || it.title == "TUTOR" }
    .joinToString("\n\n") { if (section == Section.Tutor) it.body else it.title + "\n" + it.body }

internal fun List<Entry>.recentChat() = ordered(Section.Tutor).takeLast(6)
    .joinToString("\n") { it.title + " · " + it.body.take(1200) }
