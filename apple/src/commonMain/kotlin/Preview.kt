package knowra

/** In-memory simulator data. No account, network, or persistent storage. */
internal class Preview(private val state: Session, native: Platform) : Platform by native {
    private val owner = "offline-preview"
    private var selected = ""
    private var revision = 1L
    private val scores = mutableMapOf<String, List<Entry>>()
    private val learned = mutableSetOf<String>()
    private val cards = listOf(
        "ما وحدة قياس السرعة؟" to "متر لكل ثانية",
        "ما وحدة قياس القوة؟" to "نيوتن",
        "ما وحدة قياس الطاقة؟" to "جول",
        "ما وحدة قياس القدرة؟" to "واط"
    )
    init {
        state.account(owner, "تجربة محلية · Demo")
        state.library(owner, listOf(Subject("physics", "الفيزياء", "الحركة والقوى", 1, 0, 1)), false)
    }
    override fun create(title: String) {
        revision++
        state.library(owner, state.subjects + Subject("demo-$revision", title, "", 0, 0, revision), false)
    }
    override fun login() = Unit
    override fun logout() = Unit
    override fun ask(question: String, context: String) = state.answered(false)
    override fun watch(subject: String, collection: String) {
        selected = subject
        if (collection == "quizResults") return state.content(owner, scores[subject].orEmpty())
        val rows = when {
            subject != "physics" -> emptyList()
            collection == "knowledgeTopics" -> listOf(
                "السرعة المتوسطة" to "المسافة الكلية مقسومة على الزمن الكلي.",
                "التسارع" to "معدل تغيّر السرعة المتجهة مع الزمن.",
                "القوة" to "القوة المحصلة تساوي الكتلة مضروبة في التسارع."
            )
            collection == "topicExplanations" -> listOf("كيف نحسب السرعة المتوسطة؟" to
                "إذا قطع درّاج ١٢٠ مترًا في ٢٠ ثانية، نقسم المسافة على الزمن.\n\n١٢٠ ÷ ٢٠ = ٦ أمتار في الثانية.\n\nهذه السرعة تصف الرحلة كاملة، حتى لو تغيّرت سرعة الدرّاج في الطريق.")
            collection == "chatMessages" -> listOf("USER" to "هل يمكن أن تتغير السرعة أثناء الرحلة؟",
                "TUTOR" to "نعم. قد يتوقف الدرّاج عند إشارة، ونحسب وقت التوقف ضمن الزمن الكلي عند حساب السرعة المتوسطة.")
            collection == "flashcards" -> cards
            collection == "artifacts" -> listOf("ملخّص الحركة" to "السرعة المتوسطة = المسافة ÷ الزمن\nالقوة المحصلة = الكتلة × التسارع")
            else -> emptyList()
        }
        // Keep quiz results separate from the sample question/answer pairs.
        state.content(owner, rows.mapIndexed { index, pair ->
            Entry(index.toString(), pair.first, pair.second, index.toLong())
        })
    }
    override fun review(card: String, mastered: Boolean) {
        if (mastered) learned.add(card) else learned.remove(card)
        state.library(owner, state.subjects.map {
            if (it.id == selected) it.copy(progress = learned.size * 100 / cards.size) else it
        }, false)
    }
    override fun saveScore(title: String, correct: Int, total: Int) {
        revision++
        scores[selected] = scores[selected].orEmpty() + Entry("score-$revision", title, "$correct / $total", revision)
    }
}
