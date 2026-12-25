package com.example.data.ai

import org.json.JSONArray
import org.json.JSONObject

enum class QuizQuestionType {
    MCQ, TRUE_FALSE, FILL_BLANK, SHORT_ANSWER, MATCHING;

    companion object {
        fun fromRaw(raw: String): QuizQuestionType =
            entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: MCQ
    }
}

data class QuizQuestion(
    val id: Int,
    val type: QuizQuestionType,
    val question: String,
    val options: List<String>,
    val correctAnswer: String,
    val explanation: String,
    val fileName: String,
    val pageNumber: Int,
    val topicTag: String = "",
    val matchingPairs: List<Pair<String, String>> = emptyList()
)

data class GeneratedQuiz(
    val quizTitle: String,
    val questions: List<QuizQuestion>
) {
    fun toJsonString(): String {
        val arr = JSONArray()
        questions.forEach { q ->
            val opts = JSONArray()
            q.options.forEach { opts.put(it) }
            val pairs = JSONArray()
            q.matchingPairs.forEach { (l, r) ->
                pairs.put(JSONObject().apply {
                    put("left", l)
                    put("right", r)
                })
            }
            arr.put(JSONObject().apply {
                put("id", q.id)
                put("type", q.type.name)
                put("question", q.question)
                put("options", opts)
                put("correctAnswer", q.correctAnswer)
                put("explanation", q.explanation)
                put("fileName", q.fileName)
                put("pageNumber", q.pageNumber)
                put("topicTag", q.topicTag)
                put("matchingPairs", pairs)
            })
        }
        return JSONObject().apply {
            put("quizTitle", quizTitle)
            put("questions", arr)
        }.toString()
    }

    companion object {
        fun fromJsonString(jsonStr: String): GeneratedQuiz? = runCatching {
            val root = JSONObject(extractJsonObject(jsonStr))
            val arr = root.optJSONArray("questions") ?: JSONArray()
            val usedIds = mutableSetOf<Int>()
            var nextId = 1
            val questions = (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val prompt = o.optString("question").trim()
                if (o.isNull("question") || prompt.isBlank()) return@mapNotNull null
                // Saved answers and Compose list keys both depend on distinct positive IDs.
                val requestedId = o.optInt("id", i + 1)
                val id = if (requestedId > 0 && usedIds.add(requestedId)) requestedId else {
                    while (nextId in usedIds) nextId++
                    usedIds.add(nextId)
                    nextId
                }
                val optsArr = o.optJSONArray("options") ?: JSONArray()
                val options = (0 until optsArr.length()).mapNotNull { idx ->
                    optsArr.optString(idx).trim().takeIf { !optsArr.isNull(idx) && it.isNotBlank() }
                }
                val pairsArr = o.optJSONArray("matchingPairs") ?: JSONArray()
                val pairs = (0 until pairsArr.length()).mapNotNull pair@{ idx ->
                    val p = pairsArr.optJSONObject(idx) ?: return@pair null
                    if (p.isNull("left") || p.isNull("right")) return@pair null
                    val l = p.optString("left").trim()
                    val r = p.optString("right").trim()
                    if (l.isNotEmpty() && r.isNotEmpty()) l to r else null
                }
                QuizQuestion(
                    id = id,
                    type = QuizQuestionType.fromRaw(o.optString("type", "MCQ")),
                    question = prompt,
                    options = options,
                    correctAnswer = if (o.isNull("correctAnswer")) "" else o.optString("correctAnswer").trim(),
                    explanation = o.optString("explanation"),
                    fileName = o.optString("fileName"),
                    pageNumber = o.optInt("pageNumber", 1).coerceAtLeast(1),
                    topicTag = o.optString("topicTag"),
                    matchingPairs = pairs
                )
            }
            if (questions.isEmpty()) null
            else GeneratedQuiz(quizTitle = root.optString("quizTitle"), questions = questions)
        }.getOrNull()
    }
}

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
