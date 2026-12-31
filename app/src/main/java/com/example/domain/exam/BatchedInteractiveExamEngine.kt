package com.example.domain.exam

import com.example.data.local.PdfFileEntity
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

enum class ExamQuestionDifficulty(val storageKey: String) {
    EASY("EASY"),
    MEDIUM("MEDIUM"),
    HARD("HARD")
}

enum class ExamDifficultyPreset(
    val storageKey: String,
    val arLabel: String,
    val enLabel: String
) {
    MIXED("MIXED", "متنوع", "Mixed"),
    EASY("EASY", "سهل", "Easy"),
    MEDIUM("MEDIUM", "متوسط", "Medium"),
    HARD("HARD", "صعب", "Hard");

    companion object {
        fun fromKey(raw: String?): ExamDifficultyPreset =
            entries.firstOrNull { it.storageKey.equals(raw, ignoreCase = true) } ?: MIXED
    }
}

enum class ExamQuestionSelectionType(val storageKey: String) {
    SINGLE_CHOICE("SINGLE_CHOICE"),
    MULTI_CHOICE("MULTI_CHOICE")
}

enum class ExamGenerationStatus(val storageKey: String) {
    IDLE("IDLE"),
    GENERATING("GENERATING"),
    PAUSED_RETRYABLE("PAUSED_RETRYABLE"),
    COMPLETED("COMPLETED"),
    PARTIAL_WARNING("PARTIAL_WARNING"),
    SOURCE_MISSING("SOURCE_MISSING");

    companion object {
        fun fromKey(raw: String?): ExamGenerationStatus =
            entries.firstOrNull { it.storageKey.equals(raw, ignoreCase = true) } ?: IDLE
    }
}

sealed class ExamSourceValidationResult {
    data class Valid(
        val resolvedScopeFileId: String?,
        val sourceScopeLabel: String,
        val isExplicitAllFiles: Boolean,
        val matchedFiles: List<PdfFileEntity>
    ) : ExamSourceValidationResult()

    data class MissingSourceFile(val missingFileId: String) : ExamSourceValidationResult()
    data class CrossSubjectMismatch(val foreignFileId: String, val expectedSubjectId: String) : ExamSourceValidationResult()
    data object NoSourceFiles : ExamSourceValidationResult()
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
    val batchSize: Int = BatchedInteractiveExamEngine.DEFAULT_BATCH_SIZE,
    val easyCount: Int,
    val mediumCount: Int,
    val hardCount: Int,
    val topicAllocations: List<TopicExamAllocation>,
    val coverageSufficient: Boolean,
    val coverageWarningAr: String = "",
    val coverageWarningEn: String = "",
    // Phase 6 backward-compatible metadata fields (defaults preserve old JSON files)
    val sourceScopeLabel: String = "",
    val isExplicitAllFilesScope: Boolean = false,
    val allowedQuestionTypes: List<String> = listOf("MCQ", "TRUE_FALSE"),
    val difficultyPreset: String = ExamDifficultyPreset.MIXED.storageKey,
    val generationStatus: String = ExamGenerationStatus.IDLE.storageKey,
    val lastGenerationError: String = "",
    val completedBatches: Int = 0,
    val examLanguage: com.example.core.ExamLanguage? = null,
    val bilingualPair: com.example.core.BilingualLanguagePair? = null
) {
    val totalBatches: Int
        get() = ((totalTargetQuestions + batchSize - 1) / batchSize.coerceAtLeast(1)).coerceAtLeast(1)

    val parsedGenerationStatus: ExamGenerationStatus
        get() = ExamGenerationStatus.fromKey(generationStatus)

    val parsedDifficultyPreset: ExamDifficultyPreset
        get() = ExamDifficultyPreset.fromKey(difficultyPreset)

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
    val difficulty: ExamQuestionDifficulty = ExamQuestionDifficulty.MEDIUM,
    val questionType: String = "MCQ"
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
 * Resumable, batch-based interactive exam engine supporting small and large exams (e.g., 5..150 questions)
 * in persistent 20-question batches with multi-question pagination (5 per page), strict subject/file
 * isolation, non-fabricated source citations, deduplication, retry safety, and atomic JSON persistence.
 */
object BatchedInteractiveExamEngine {

    const val DEFAULT_BATCH_SIZE = 20
    const val SUB_BATCH_MAX_SIZE = 10
    const val QUESTIONS_PER_PAGE = 5
    const val MAX_QUESTIONS = 150
    private const val MIN_CHUNKS_PER_SUPPORTED_QUESTION_RATIO = 0.5

    val SUPPORTED_QUESTION_TYPES: List<String> = listOf("MCQ", "TRUE_FALSE")

    /**
     * Validates that the requested exam scope strictly belongs to [subjectId].
     * Never silently broadens a single-file exam to All Files or allows foreign-subject files.
     */
    fun validateSourceScope(
        subjectId: String,
        scopeFileId: String?,
        isExplicitAllFiles: Boolean,
        subjectFiles: List<PdfFileEntity>,
        allKnownFileSubjectMap: Map<String, String> = emptyMap()
    ): ExamSourceValidationResult {
        if (subjectId.isBlank()) return ExamSourceValidationResult.NoSourceFiles
        val ownFiles = subjectFiles.filter { it.subjectId == subjectId }
        if (isExplicitAllFiles) {
            return if (ownFiles.isEmpty()) {
                ExamSourceValidationResult.NoSourceFiles
            } else {
                ExamSourceValidationResult.Valid(
                    resolvedScopeFileId = null,
                    sourceScopeLabel = "All files (${ownFiles.size})",
                    isExplicitAllFiles = true,
                    matchedFiles = ownFiles
                )
            }
        }
        val targetId = scopeFileId?.trim().orEmpty()
        if (targetId.isBlank()) {
            return ExamSourceValidationResult.NoSourceFiles
        }
        val foreignOwner = allKnownFileSubjectMap[targetId]
        if (foreignOwner != null && foreignOwner != subjectId) {
            return ExamSourceValidationResult.CrossSubjectMismatch(
                foreignFileId = targetId,
                expectedSubjectId = subjectId
            )
        }
        val matched = ownFiles.firstOrNull { it.id == targetId }
            ?: return ExamSourceValidationResult.MissingSourceFile(targetId)
        return ExamSourceValidationResult.Valid(
            resolvedScopeFileId = matched.id,
            sourceScopeLabel = matched.displayName,
            isExplicitAllFiles = false,
            matchedFiles = listOf(matched)
        )
    }

    /**
     * Strictly isolates exam library/history lists to a single subject.
     */
    fun filterSessionsForSubject(
        sessions: List<InteractiveExamSession>,
        subjectId: String
    ): List<InteractiveExamSession> =
        if (subjectId.isBlank()) emptyList()
        else sessions.filter { it.blueprint.subjectId == subjectId }

    /**
     * Sanitizes a model-reported source reference against the exact `(fileName, pageNumber)` pairs
     * actually supplied to Gemini for that generation batch. Never fabricates unverified page refs.
     */
    fun sanitizeQuestionSource(
        reportedFileName: String,
        reportedPageNumber: Int,
        suppliedSources: List<Pair<String, Int>>
    ): Pair<String, Int?> {
        val cleanName = reportedFileName.trim()
        if (cleanName.isBlank() || suppliedSources.isEmpty()) return "" to null
        val exactMatch = suppliedSources.firstOrNull { (name, page) ->
            name.trim().equals(cleanName, ignoreCase = true) && page == reportedPageNumber
        }
        if (exactMatch != null) return exactMatch.first to exactMatch.second
        val fileOnlyMatch = suppliedSources.firstOrNull { (name, _) ->
            name.trim().equals(cleanName, ignoreCase = true)
        }
        return if (fileOnlyMatch != null) fileOnlyMatch.first to null else "" to null
    }

    /**
     * Determines whether an exam can be safely regenerated using its ORIGINAL subject and source scope.
     */
    fun canRegenerate(
        session: InteractiveExamSession,
        subjectFiles: List<PdfFileEntity>,
        hasIndexedChunksForScope: Boolean
    ): Boolean {
        if (!hasIndexedChunksForScope) return false
        val bp = session.blueprint
        val validation = validateSourceScope(
            subjectId = bp.subjectId,
            scopeFileId = bp.scopeFileId,
            isExplicitAllFiles = bp.isExplicitAllFilesScope || bp.scopeFileId.isNullOrBlank(),
            subjectFiles = subjectFiles
        )
        return validation is ExamSourceValidationResult.Valid
    }

    fun pageCount(totalQuestions: Int, pageSize: Int = QUESTIONS_PER_PAGE): Int {
        if (totalQuestions <= 0) return 0
        val safeSize = pageSize.coerceAtLeast(1)
        return (totalQuestions + safeSize - 1) / safeSize
    }

    fun pageForQuestionIndex(questionIndexZeroBased: Int, pageSize: Int = QUESTIONS_PER_PAGE): Int {
        val safeSize = pageSize.coerceAtLeast(1)
        return (questionIndexZeroBased.coerceAtLeast(0)) / safeSize
    }

    fun questionsForPage(
        questions: List<InteractiveExamQuestion>,
        pageIndex: Int,
        pageSize: Int = QUESTIONS_PER_PAGE
    ): List<InteractiveExamQuestion> {
        if (questions.isEmpty()) return emptyList()
        val safeSize = pageSize.coerceAtLeast(1)
        val clampedPage = pageIndex.coerceIn(0, (pageCount(questions.size, safeSize) - 1).coerceAtLeast(0))
        val from = clampedPage * safeSize
        val to = (from + safeSize).coerceAtMost(questions.size)
        return if (from < to) questions.subList(from, to) else emptyList()
    }

    fun buildBlueprint(
        subjectId: String,
        scopeFileId: String?,
        title: String,
        requestedQuestions: Int,
        topicTitles: List<String>,
        availableEvidenceChunkCount: Int,
        batchSize: Int = DEFAULT_BATCH_SIZE,
        sourceScopeLabel: String = "",
        isExplicitAllFilesScope: Boolean = scopeFileId.isNullOrBlank(),
        allowedQuestionTypes: List<String> = SUPPORTED_QUESTION_TYPES,
        difficultyPreset: ExamDifficultyPreset = ExamDifficultyPreset.MIXED,
        examLanguage: com.example.core.ExamLanguage? = null,
        bilingualPair: com.example.core.BilingualLanguagePair? = null
    ): InteractiveExamBlueprint {
        val target = requestedQuestions.coerceIn(1, MAX_QUESTIONS)
        val safeBatch = batchSize.coerceIn(5, 25)
        val cleanTypes = allowedQuestionTypes.filter { it in SUPPORTED_QUESTION_TYPES }
            .ifEmpty { SUPPORTED_QUESTION_TYPES }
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

        val (easy, medium, hard) = when (difficultyPreset) {
            ExamDifficultyPreset.EASY -> Triple(target, 0, 0)
            ExamDifficultyPreset.MEDIUM -> Triple(0, target, 0)
            ExamDifficultyPreset.HARD -> Triple(0, 0, target)
            ExamDifficultyPreset.MIXED -> {
                val e = (target * 0.30).toInt()
                val h = (target * 0.20).toInt()
                Triple(e, (target - e - h).coerceAtLeast(0), h)
            }
        }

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
            coverageWarningEn = warningEn,
            sourceScopeLabel = sourceScopeLabel,
            isExplicitAllFilesScope = isExplicitAllFilesScope,
            allowedQuestionTypes = cleanTypes,
            difficultyPreset = difficultyPreset.storageKey,
            examLanguage = examLanguage,
            bilingualPair = bilingualPair,
            generationStatus = ExamGenerationStatus.IDLE.storageKey
        )
    }

    /**
     * Builds a fresh regeneration blueprint strictly preserving the original exam's
     * subject ID, source file/scope, question count, question types, and difficulty preset.
     */
    fun buildRegenerateBlueprint(
        previous: InteractiveExamSession,
        subjectFiles: List<PdfFileEntity>,
        availableEvidenceChunkCount: Int,
        topicTitles: List<String>
    ): InteractiveExamBlueprint? {
        val prev = previous.blueprint
        val validation = validateSourceScope(
            subjectId = prev.subjectId,
            scopeFileId = prev.scopeFileId,
            isExplicitAllFiles = prev.isExplicitAllFilesScope || prev.scopeFileId.isNullOrBlank(),
            subjectFiles = subjectFiles
        )
        if (validation !is ExamSourceValidationResult.Valid) return null
        return buildBlueprint(
            subjectId = prev.subjectId,
            scopeFileId = validation.resolvedScopeFileId,
            title = prev.title,
            requestedQuestions = prev.totalTargetQuestions,
            topicTitles = topicTitles,
            availableEvidenceChunkCount = availableEvidenceChunkCount,
            batchSize = prev.batchSize,
            sourceScopeLabel = prev.sourceScopeLabel.ifBlank { validation.sourceScopeLabel },
            isExplicitAllFilesScope = validation.isExplicitAllFiles,
            allowedQuestionTypes = prev.allowedQuestionTypes,
            difficultyPreset = prev.parsedDifficultyPreset,
            examLanguage = prev.examLanguage,
            bilingualPair = prev.bilingualPair
        )
    }

    fun nextBatchRange(session: InteractiveExamSession): IntRange? {
        val current = session.questions.size
        val target = session.blueprint.totalTargetQuestions
        if (current >= target) return null
        val start = current + 1
        val end = (current + session.blueprint.batchSize).coerceAtMost(target)
        return start..end
    }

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
        val merged = session.questions + accepted
        val isComplete = merged.size >= session.blueprint.totalTargetQuestions
        val newStatus = if (isComplete) ExamGenerationStatus.COMPLETED else session.blueprint.parsedGenerationStatus
        val completedBatches = if (accepted.isNotEmpty()) {
            (merged.size + session.blueprint.batchSize - 1) / session.blueprint.batchSize.coerceAtLeast(1)
        } else session.blueprint.completedBatches
        return session.copy(
            blueprint = session.blueprint.copy(
                generationStatus = newStatus.storageKey,
                completedBatches = completedBatches,
                lastGenerationError = if (accepted.isNotEmpty()) "" else session.blueprint.lastGenerationError
            ),
            questions = merged,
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
                put("sourceScopeLabel", bp.sourceScopeLabel)
                put("isExplicitAllFilesScope", bp.isExplicitAllFilesScope)
                put("allowedQuestionTypes", JSONArray(bp.allowedQuestionTypes))
                put("difficultyPreset", bp.difficultyPreset)
                bp.examLanguage?.let { put("examLanguage", it.code) }
                bp.bilingualPair?.let { put("bilingualPair", it.code) }
                put("generationStatus", bp.generationStatus)
                put("lastGenerationError", bp.lastGenerationError)
                put("completedBatches", bp.completedBatches)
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
                        put("questionType", q.questionType)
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
        val resolvedScopeId = if (scopeRaw == null || scopeRaw == JSONObject.NULL) null else scopeRaw.toString()
        val typesArr = bpObj.optJSONArray("allowedQuestionTypes")
        val allowedTypes = if (typesArr != null && typesArr.length() > 0) {
            (0 until typesArr.length()).mapNotNull { i -> typesArr.optString(i).takeIf { it.isNotBlank() } }
        } else SUPPORTED_QUESTION_TYPES
        val blueprint = InteractiveExamBlueprint(
            examId = bpObj.getString("examId"),
            subjectId = bpObj.getString("subjectId"),
            scopeFileId = resolvedScopeId,
            title = bpObj.getString("title"),
            totalTargetQuestions = bpObj.getInt("totalTargetQuestions"),
            batchSize = bpObj.optInt("batchSize", DEFAULT_BATCH_SIZE),
            easyCount = bpObj.optInt("easyCount", 0),
            mediumCount = bpObj.optInt("mediumCount", 0),
            hardCount = bpObj.optInt("hardCount", 0),
            topicAllocations = allocs,
            coverageSufficient = bpObj.optBoolean("coverageSufficient", true),
            coverageWarningAr = bpObj.optString("coverageWarningAr", ""),
            coverageWarningEn = bpObj.optString("coverageWarningEn", ""),
            sourceScopeLabel = bpObj.optString("sourceScopeLabel", ""),
            isExplicitAllFilesScope = bpObj.optBoolean("isExplicitAllFilesScope", resolvedScopeId.isNullOrBlank()),
            allowedQuestionTypes = allowedTypes,
            examLanguage = com.example.core.ExamLanguage.entries.firstOrNull { it.code == bpObj.optString("examLanguage") },
            bilingualPair = bpObj.optString("bilingualPair").takeIf { it.isNotBlank() }?.let(com.example.core.BilingualLanguagePair::fromCode),
            difficultyPreset = bpObj.optString("difficultyPreset", ExamDifficultyPreset.MIXED.storageKey),
            generationStatus = bpObj.optString("generationStatus", ExamGenerationStatus.IDLE.storageKey),
            lastGenerationError = bpObj.optString("lastGenerationError", ""),
            completedBatches = bpObj.optInt("completedBatches", 0)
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
                sourcePageNumber = if (o.has("sourcePageNumber") && !o.isNull("sourcePageNumber")) o.getInt("sourcePageNumber") else null,
                selectionType = ExamQuestionSelectionType.entries.firstOrNull {
                    it.storageKey == o.optString("selectionType")
                } ?: ExamQuestionSelectionType.SINGLE_CHOICE,
                difficulty = ExamQuestionDifficulty.entries.firstOrNull {
                    it.storageKey == o.optString("difficulty")
                } ?: ExamQuestionDifficulty.MEDIUM,
                questionType = o.optString("questionType", "MCQ").ifBlank { "MCQ" }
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

    /**
     * Atomically writes the exam session JSON via a temp file + rename so interruption or
     * process termination mid-write never corrupts already-saved questions or answers.
     */
    fun saveSessionToFile(baseDir: File, session: InteractiveExamSession): File {
        val dir = File(baseDir, "interactive_exams").apply { mkdirs() }
        val target = File(dir, "${session.blueprint.examId}.json")
        val tmp = File(dir, "${session.blueprint.examId}.json.tmp")
        tmp.writeText(toJson(session))
        if (!tmp.renameTo(target)) {
            target.writeText(tmp.readText())
            runCatching { tmp.delete() }
        }
        return target
    }

    fun loadSessionFromFile(file: File): InteractiveExamSession? =
        if (file.exists()) runCatching { fromJson(file.readText()) }.getOrNull() else null

    fun deleteSessionFromFile(baseDir: File, examId: String): Boolean {
        val safeId = examId.trim()
        if (safeId.isBlank() || safeId.contains("/") || safeId.contains("..")) return false
        val file = File(File(baseDir, "interactive_exams"), "$safeId.json")
        return !file.exists() || file.delete()
    }
}
