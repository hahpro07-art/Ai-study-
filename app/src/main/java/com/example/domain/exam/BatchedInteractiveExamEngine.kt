package com.example.domain.exam

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

enum class ExamQuestionDifficulty(val storageKey: String) {
    EASY("EASY"),
    MEDIUM("MEDIUM"),
    HARD("HARD")
}

enum class ExamQuestionSelectionType(val storageKey: String) {
    SINGLE_CHOICE("SINGLE_CHOICE"),
    MULTI_CHOICE("MULTI_CHOICE")
}

data class TopicExamAllocation(
    val topicTitle: String,
    val targetCount: Int
)

data class InteractiveExamBlueprint(
    val examId: String,
    val subjectId: String,
    val scopeFileId: String?,
    val title: String,
    val totalTargetQuestions: Int,
    val batchSize: Int = 10,
    val easyCount: Int,
    val mediumCount: Int,
    val hardCount: Int,
    val topicAllocations: List<TopicExamAllocation>,
    val coverageSufficient: Boolean,
    val coverageWarningAr: String = "",
    val coverageWarningEn: String = ""
) {
    val totalBatches: Int
        get() = ((totalTargetQuestions + batchSize - 1) / batchSize.coerceAtLeast(1)).coerceAtLeast(1)

    fun coverageWarning(isArabic: Boolean): String = if (isArabic) coverageWarningAr else coverageWarningEn
}

data class InteractiveExamQuestion(
    val id: String,
    val index: Int,
    val topicTitle: String,
    val questionText: String,
    val options: List<String>,
    val correctOptionIndices: Set<Int>,
    val explanation: String,
    val sourceFileName: String = "",
    val sourcePageNumber: Int? = null,
    val selectionType: ExamQuestionSelectionType = ExamQuestionSelectionType.SINGLE_CHOICE,
    val difficulty: ExamQuestionDifficulty = ExamQuestionDifficulty.MEDIUM
) {
    val isValid: Boolean
        get() = questionText.isNotBlank() &&
            options.size >= 2 &&
            correctOptionIndices.isNotEmpty() &&
            correctOptionIndices.all { it in options.indices }
}

data class InteractiveExamSession(
    val blueprint: InteractiveExamBlueprint,
    val questions: List<InteractiveExamQuestion> = emptyList(),
    val selectedAnswersByIndex: Map<Int, Set<Int>> = emptyMap(),
    val flaggedIndices: Set<Int> = emptySet(),
    val currentIndex: Int = 0,
    val isSubmitted: Boolean = false,
    val scoreCorrect: Int = 0,
    val weakTopicWrongCounts: Map<String, Int> = emptyMap(),
    val updatedAtMillis: Long = System.currentTimeMillis()
) {
    val generatedCount: Int get() = questions.size
    val answeredCount: Int get() = selectedAnswersByIndex.count { it.value.isNotEmpty() }
    val isGenerationComplete: Boolean get() = questions.size >= blueprint.totalTargetQuestions
}

/**
 * Resumable, batch-based interactive exam engine supporting up to 100+ questions safely
 * (default batch size = 10) with explicit coverage-shortage reporting, deduplication,
 * validation, grading, weak-topic memory, and crash-safe local JSON persistence.
 */
object BatchedInteractiveExamEngine {

    const val DEFAULT_BATCH_SIZE = 10
    const val MAX_QUESTIONS = 150
    private const val MIN_CHUNKS_PER_SUPPORTED_QUESTION_RATIO = 0.5 // At least ~1 substantive chunk per 2 questions

    fun buildBlueprint(
        subjectId: String,
        scopeFileId: String?,
        title: String,
        requestedQuestions: Int,
        topicTitles: List<String>,
        availableEvidenceChunkCount: Int,
        batchSize: Int = DEFAULT_BATCH_SIZE
    ): InteractiveExamBlueprint {
        val target = requestedQuestions.coerceIn(1, MAX_QUESTIONS)
        val safeBatch = batchSize.coerceIn(5, 25)
        val cleanTopics = topicTitles.map { it.trim() }.filter { it.isNotBlank() }.distinct()
            .ifEmpty { listOf("General Course Topics") }

        val maxWellSupported = (availableEvidenceChunkCount / MIN_CHUNKS_PER_SUPPORTED_QUESTION_RATIO)
            .toInt()
            .coerceAtLeast(0)
        val sufficient = availableEvidenceChunkCount > 0 && target <= maxWellSupported
        val warningAr = if (!sufficient) {
            "التغطية المتاحة في الملفات ($availableEvidenceChunkCount مقطع مفهرس) قد لا تكفي لبناء $target سؤال مدعوم بالكامل؛ سيتم التوقف أو الإشعار بدلاً من اختلاق أسئلة غير مسندة."
        } else ""
        val warningEn = if (!sufficient) {
            "Indexed evidence ($availableEvidenceChunkCount chunks) may be insufficient for $target fully grounded questions; generation will notify instead of padding with unsupported items."
        } else ""

        // Balanced 30% easy / 50% medium / 20% hard distribution
        val easy = (target * 0.30).toInt()
        val hard = (target * 0.20).toInt()
        val medium = (target - easy - hard).coerceAtLeast(0)

        // Even distribution across topics
        val base = target / cleanTopics.size
        var remainder = target % cleanTopics.size
        val allocations = cleanTopics.map { topic ->
            val extra = if (remainder > 0) { remainder--; 1 } else 0
            TopicExamAllocation(topicTitle = topic, targetCount = base + extra)
        }.filter { it.targetCount > 0 }

        return InteractiveExamBlueprint(
            examId = "exam_${UUID.randomUUID().toString().take(10)}",
            subjectId = subjectId,
            scopeFileId = scopeFileId,
            title = title.ifBlank { "Interactive Exam ($target)" },
            totalTargetQuestions = target,
            batchSize = safeBatch,
            easyCount = easy,
            mediumCount = medium,
            hardCount = hard,
            topicAllocations = allocations,
            coverageSufficient = sufficient,
            coverageWarningAr = warningAr,
            coverageWarningEn = warningEn
        )
    }

    /**
     * Returns the inclusive 1-based range for the next batch to generate (e.g., 1..10, 11..20).
     * Returns null once target question count is reached.
     */
    fun nextBatchRange(session: InteractiveExamSession): IntRange? {
        val current = session.questions.size
        val target = session.blueprint.totalTargetQuestions
        if (current >= target) return null
        val start = current + 1
        val end = (current + session.blueprint.batchSize).coerceAtMost(target)
        return start..end
    }

    /**
     * Validates incoming batch questions and removes exact/normalized duplicates against existing questions.
     * Re-indexes accepted questions sequentially from `existing.size + 1`.
     */
    fun deduplicateAndValidateBatch(
        existing: List<InteractiveExamQuestion>,
        incoming: List<InteractiveExamQuestion>,
        maxTotal: Int = MAX_QUESTIONS
    ): List<InteractiveExamQuestion> {
        val seenKeys = existing.map { normalizeQuestionKey(it.questionText) }.toMutableSet()
        val accepted = mutableListOf<InteractiveExamQuestion>()
        var nextIdx = existing.size + 1
        for (q in incoming) {
            if (existing.size + accepted.size >= maxTotal) break
            if (!q.isValid) continue
            val key = normalizeQuestionKey(q.questionText)
            if (key.isEmpty() || !seenKeys.add(key)) continue
            accepted += q.copy(index = nextIdx++)
        }
        return accepted
    }

    fun appendBatch(
        session: InteractiveExamSession,
        incoming: List<InteractiveExamQuestion>
    ): InteractiveExamSession {
        val accepted = deduplicateAndValidateBatch(
            existing = session.questions,
            incoming = incoming,
            maxTotal = session.blueprint.totalTargetQuestions
        )
        return session.copy(
            questions = session.questions + accepted,
            updatedAtMillis = System.currentTimeMillis()
        )
    }

    fun recordAnswer(
        session: InteractiveExamSession,
        questionIndex: Int,
        selectedIndices: Set<Int>
    ): InteractiveExamSession {
        if (session.isSubmitted) return session
        val updated = session.selectedAnswersByIndex.toMutableMap()
        if (selectedIndices.isEmpty()) updated.remove(questionIndex) else updated[questionIndex] = selectedIndices
        return session.copy(
            selectedAnswersByIndex = updated,
            updatedAtMillis = System.currentTimeMillis()
        )
    }

    fun toggleFlag(session: InteractiveExamSession, questionIndex: Int): InteractiveExamSession {
        val updated = session.flaggedIndices.toMutableSet()
        if (!updated.add(questionIndex)) updated.remove(questionIndex)
        return session.copy(flaggedIndices = updated, updatedAtMillis = System.currentTimeMillis())
    }

    fun submitAndGrade(session: InteractiveExamSession): InteractiveExamSession {
        var correct = 0
        val wrongByTopic = mutableMapOf<String, Int>()
        for (q in session.questions) {
            val chosen = session.selectedAnswersByIndex[q.index].orEmpty()
            if (chosen == q.correctOptionIndices) {
                correct++
            } else {
                val topic = q.topicTitle.ifBlank { "General" }
                wrongByTopic[topic] = (wrongByTopic[topic] ?: 0) + 1
            }
        }
        return session.copy(
            isSubmitted = true,
            scoreCorrect = correct,
            weakTopicWrongCounts = wrongByTopic,
            updatedAtMillis = System.currentTimeMillis()
        )
    }

    private fun normalizeQuestionKey(text: String): String =
        text.trim()
            .lowercase()
            .replace(Regex("""[^\p{L}\p{N}\s]"""), "")
            .replace(Regex("""\s+"""), " ")

    fun toJson(session: InteractiveExamSession): String {
        val bp = session.blueprint
        val root = JSONObject().apply {
            put("blueprint", JSONObject().apply {
                put("examId", bp.examId)
                put("subjectId", bp.subjectId)
                put("scopeFileId", bp.scopeFileId ?: JSONObject.NULL)
                put("title", bp.title)
                put("totalTargetQuestions", bp.totalTargetQuestions)
                put("batchSize", bp.batchSize)
                put("easyCount", bp.easyCount)
                put("mediumCount", bp.mediumCount)
                put("hardCount", bp.hardCount)
                put("coverageSufficient", bp.coverageSufficient)
                put("coverageWarningAr", bp.coverageWarningAr)
                put("coverageWarningEn", bp.coverageWarningEn)
                put("topicAllocations", JSONArray().apply {
                    bp.topicAllocations.forEach { alloc ->
                        put(JSONObject().apply {
                            put("topicTitle", alloc.topicTitle)
                            put("targetCount", alloc.targetCount)
                        })
                    }
                })
            })
            put("questions", JSONArray().apply {
                session.questions.forEach { q ->
                    put(JSONObject().apply {
                        put("id", q.id)
                        put("index", q.index)
                        put("topicTitle", q.topicTitle)
                        put("questionText", q.questionText)
                        put("options", JSONArray(q.options))
                        put("correctOptionIndices", JSONArray(q.correctOptionIndices.toList()))
                        put("explanation", q.explanation)
                        put("sourceFileName", q.sourceFileName)
                        if (q.sourcePageNumber != null) put("sourcePageNumber", q.sourcePageNumber)
                        put("selectionType", q.selectionType.storageKey)
                        put("difficulty", q.difficulty.storageKey)
                    })
                }
            })
            put("answers", JSONObject().apply {
                session.selectedAnswersByIndex.forEach { (idx, set) ->
                    put(idx.toString(), JSONArray(set.toList()))
                }
            })
            put("flagged", JSONArray(session.flaggedIndices.toList()))
            put("currentIndex", session.currentIndex)
            put("isSubmitted", session.isSubmitted)
            put("scoreCorrect", session.scoreCorrect)
            put("weakTopicWrongCounts", JSONObject().apply {
                session.weakTopicWrongCounts.forEach { (k, v) -> put(k, v) }
            })
            put("updatedAtMillis", session.updatedAtMillis)
        }
        return root.toString()
    }

    fun fromJson(json: String): InteractiveExamSession {
        val root = JSONObject(json)
        val bpObj = root.getJSONObject("blueprint")
        val allocsArr = bpObj.optJSONArray("topicAllocations") ?: JSONArray()
        val allocs = (0 until allocsArr.length()).map { i ->
            val o = allocsArr.getJSONObject(i)
            TopicExamAllocation(o.getString("topicTitle"), o.getInt("targetCount"))
        }
        val scopeRaw = bpObj.opt("scopeFileId")
        val blueprint = InteractiveExamBlueprint(
            examId = bpObj.getString("examId"),
            subjectId = bpObj.getString("subjectId"),
            scopeFileId = if (scopeRaw == null || scopeRaw == JSONObject.NULL) null else scopeRaw.toString(),
            title = bpObj.getString("title"),
            totalTargetQuestions = bpObj.getInt("totalTargetQuestions"),
            batchSize = bpObj.optInt("batchSize", DEFAULT_BATCH_SIZE),
            easyCount = bpObj.optInt("easyCount", 0),
            mediumCount = bpObj.optInt("mediumCount", 0),
            hardCount = bpObj.optInt("hardCount", 0),
            topicAllocations = allocs,
            coverageSufficient = bpObj.optBoolean("coverageSufficient", true),
            coverageWarningAr = bpObj.optString("coverageWarningAr", ""),
            coverageWarningEn = bpObj.optString("coverageWarningEn", "")
        )
        val qArr = root.optJSONArray("questions") ?: JSONArray()
        val questions = (0 until qArr.length()).map { i ->
            val o = qArr.getJSONObject(i)
            val optsArr = o.getJSONArray("options")
            val corrArr = o.getJSONArray("correctOptionIndices")
            InteractiveExamQuestion(
                id = o.getString("id"),
                index = o.getInt("index"),
                topicTitle = o.optString("topicTitle", ""),
                questionText = o.getString("questionText"),
                options = (0 until optsArr.length()).map { optsArr.getString(it) },
                correctOptionIndices = (0 until corrArr.length()).map { corrArr.getInt(it) }.toSet(),
                explanation = o.optString("explanation", ""),
                sourceFileName = o.optString("sourceFileName", ""),
                sourcePageNumber = if (o.has("sourcePageNumber")) o.getInt("sourcePageNumber") else null,
                selectionType = ExamQuestionSelectionType.entries.firstOrNull {
                    it.storageKey == o.optString("selectionType")
                } ?: ExamQuestionSelectionType.SINGLE_CHOICE,
                difficulty = ExamQuestionDifficulty.entries.firstOrNull {
                    it.storageKey == o.optString("difficulty")
                } ?: ExamQuestionDifficulty.MEDIUM
            )
        }
        val ansObj = root.optJSONObject("answers") ?: JSONObject()
        val answers = mutableMapOf<Int, Set<Int>>()
        ansObj.keys().forEach { key ->
            val arr = ansObj.getJSONArray(key)
            val idx = key.toIntOrNull() ?: return@forEach
            answers[idx] = (0 until arr.length()).map { arr.getInt(it) }.toSet()
        }
        val flagArr = root.optJSONArray("flagged") ?: JSONArray()
        val flagged = (0 until flagArr.length()).map { flagArr.getInt(it) }.toSet()
        val weakObj = root.optJSONObject("weakTopicWrongCounts") ?: JSONObject()
        val weak = mutableMapOf<String, Int>()
        weakObj.keys().forEach { k -> weak[k] = weakObj.getInt(k) }

        return InteractiveExamSession(
            blueprint = blueprint,
            questions = questions,
            selectedAnswersByIndex = answers,
            flaggedIndices = flagged,
            currentIndex = root.optInt("currentIndex", 0),
            isSubmitted = root.optBoolean("isSubmitted", false),
            scoreCorrect = root.optInt("scoreCorrect", 0),
            weakTopicWrongCounts = weak,
            updatedAtMillis = root.optLong("updatedAtMillis", System.currentTimeMillis())
        )
    }

    fun saveSessionToFile(baseDir: File, session: InteractiveExamSession): File {
        val dir = File(baseDir, "interactive_exams").apply { mkdirs() }
        val file = File(dir, "${session.blueprint.examId}.json")
        file.writeText(toJson(session))
        return file
    }

    fun loadSessionFromFile(file: File): InteractiveExamSession? =
        if (file.exists()) runCatching { fromJson(file.readText()) }.getOrNull() else null
}
