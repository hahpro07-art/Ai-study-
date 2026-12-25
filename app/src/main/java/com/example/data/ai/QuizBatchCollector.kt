package com.example.data.ai

/** Bound retries, keep distinct questions, and never report partial output as a complete exam. */
internal suspend fun collectQuizQuestions(
    target: Int,
    previous: List<String>,
    generate: suspend (count: Int, avoid: List<String>, offset: Int) -> List<QuizQuestion>
): List<QuizQuestion> {
    require(target in 1..100)
    val spaces = Regex("\\s+")
    fun key(text: String) = text.trim().lowercase().replace(spaces, " ").trimEnd('?', '؟', '.')
    val known = previous.mapTo(hashSetOf(), ::key)
    val accepted = mutableListOf<QuizQuestion>()
    val attempts = (target + 9) / 10 + 2
    repeat(attempts) { index ->
        val batch = try {
            generate(minOf(10, target - accepted.size), previous + accepted.map { it.question }, index)
        } catch (error: AiInvalidJsonResponseException) {
            if (index == attempts - 1) throw error
            emptyList()
        }
        for (candidate in batch) {
            val stem = key(candidate.question)
            if (stem.isEmpty() || !known.add(stem)) continue
            accepted += candidate.copy(id = accepted.size + 1)
            if (accepted.size == target) return accepted
        }
    }
    error("تم توليد ${accepted.size} من $target سؤالاً مختلفاً. وسّع نطاق الصفحات أو أعد المحاولة. / Only ${accepted.size} of $target distinct questions. Expand the page range or retry.")
}
