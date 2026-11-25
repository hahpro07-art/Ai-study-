package com.example.data.ai

import org.json.JSONArray
import org.json.JSONObject

/**
 * Dynamic board archetypes inside the interactive multi-board classroom.
 * The system dynamically instantiates as many CONCEPT / EXAMPLE / COMPARISON / PRACTICE boards
 * as the lesson requires rather than limiting the lesson to a fixed count.
 */
enum class ClassroomBoardKind(
    val key: String,
    val arLabel: String,
    val enLabel: String
) {
    INTRO("INTRO", "المقدمة", "Intro"),
    CONCEPT("CONCEPT", "شرح الفكرة", "Concept"),
    EXAMPLE("EXAMPLE", "الأمثلة والتطبيق", "Examples"),
    COMPARISON("COMPARISON", "المقارنة والربط", "Comparison"),
    PRACTICE_QA("PRACTICE_QA", "الأسئلة والتدريب", "Questions"),
    QUIZ("QUIZ", "الاختبار الشامل", "Full Quiz");

    companion object {
        fun fromKey(raw: String?): ClassroomBoardKind =
            entries.firstOrNull { it.key.equals(raw?.trim(), ignoreCase = true) } ?: CONCEPT
    }
}

enum class InBoardQuestionType(
    val key: String,
    val arLabel: String,
    val enLabel: String
) {
    MCQ("MCQ", "اختيار من متعدد", "Multiple Choice"),
    TRUE_FALSE("TRUE_FALSE", "صح أو خطأ", "True / False"),
    FILL_BLANK("FILL_BLANK", "أكمل الفراغ", "Fill in the Blank"),
    SHORT_ANSWER("SHORT_ANSWER", "سؤال قصير", "Short Answer"),
    COMPREHENSION("COMPREHENSION", "فهم واستيعاب", "Comprehension"),
    APPLICATION("APPLICATION", "سؤال تطبيقي", "Application"),
    CONCEPT_LINK("CONCEPT_LINK", "ربط الأفكار", "Concept Link");

    companion object {
        fun fromKey(raw: String?): InBoardQuestionType =
            entries.firstOrNull { it.key.equals(raw?.trim(), ignoreCase = true) } ?: MCQ
    }
}

enum class ProfessorControlAction(
    val key: String,
    val arLabel: String,
    val enLabel: String
) {
    RE_EXPLAIN_CURRENT("RE_EXPLAIN_CURRENT", "أعد شرح النقطة", "Re-explain Point"),
    EXTRA_EXAMPLE("EXTRA_EXAMPLE", "مثال إضافي", "Extra Example"),
    SIMPLIFY_IDEA("SIMPLIFY_IDEA", "بسّط الفكرة", "Simplify"),
    MORE_DETAIL("MORE_DETAIL", "شرح أعمق", "More Detail"),
    SUMMARIZE_IDEA("SUMMARIZE_IDEA", "لخّص الفكرة", "Summarize"),
    NEXT_IDEA("NEXT_IDEA", "الفكرة التالية", "Next Idea"),
    PREVIOUS_IDEA("PREVIOUS_IDEA", "الفكرة السابقة", "Previous Idea"),
    JUMP_TO_QUESTIONS("JUMP_TO_QUESTIONS", "الانتقال للأسئلة", "Jump to Questions"),
    RETURN_TO_EXPLANATION("RETURN_TO_EXPLANATION", "العودة للشرح", "Back to Lesson"),
    REDRAW_DIAGRAM("REDRAW_DIAGRAM", "أعد رسم المخطط", "Redraw Diagram")
}

/**
 * Explicit 5-state lifecycle for each main idea in the lesson.
 * An idea is NEVER marked COMPLETED just by tapping its board tab;
 * it transitions strictly through NOT_STARTED -> PREPARING -> READY -> TEACHING -> COMPLETED.
 */
enum class IdeaTeachingStatus(
    val key: String,
    val arLabel: String,
    val enLabel: String
) {
    NOT_STARTED("NOT_STARTED", "لم تبدأ بعد", "Not Started"),
    PREPARING("PREPARING", "قيد التحضير", "Preparing"),
    READY("READY", "جاهزة للشرح", "Ready to Teach"),
    TEACHING("TEACHING", "قيد الشرح الآن", "Teaching Now"),
    COMPLETED("COMPLETED", "مكتملة", "Completed");

    companion object {
        fun fromKey(raw: String?): IdeaTeachingStatus =
            entries.firstOrNull { it.key.equals(raw?.trim(), ignoreCase = true) } ?: NOT_STARTED
    }
}

/**
 * Which side of the full-bleed chalkboard the virtual professor stands on.
 */
enum class ProfessorDockSide(
    val key: String,
    val arLabel: String,
    val enLabel: String
) {
    RIGHT("RIGHT", "يمين اللوح", "Right Side"),
    LEFT("LEFT", "يسار اللوح", "Left Side");

    companion object {
        fun fromKey(raw: String?): ProfessorDockSide =
            entries.firstOrNull { it.key.equals(raw?.trim(), ignoreCase = true) } ?: RIGHT
    }
}

/**
 * Structured visual drawing/manipulation commands synchronized to professor speech.
 */
enum class VisualCueAction(val key: String) {
    DRAW_STEP("DRAW_STEP"),
    HIGHLIGHT("HIGHLIGHT"),
    ADD_LABEL("ADD_LABEL"),
    COLOR_REGION("COLOR_REGION"),
    MOVE("MOVE"),
    ERASE("ERASE"),
    FOCUS("FOCUS");

    companion object {
        fun fromKey(raw: String?): VisualCueAction =
            entries.firstOrNull { it.key.equals(raw?.trim(), ignoreCase = true) } ?: DRAW_STEP
    }
}

/**
 * Explicit Timeline Cue synchronizing a spoken segment (and word-level progress window)
 * with progressive drawing, highlighting, labeling, moving, or erasing on the Smartboard.
 */
data class ClassroomTimelineCue(
    val id: String,
    val segmentIndex: Int,
    val startFraction: Float = 0f,
    val endFraction: Float = 1f,
    val targetElementId: String,
    val primitiveIndices: List<Int> = emptyList(),
    val strokeIndices: List<Int> = emptyList(),
    val action: VisualCueAction = VisualCueAction.DRAW_STEP,
    val highlightColorRole: ChalkColorRole = ChalkColorRole.CHALK_YELLOW,
    val moveDx: Float = 0f,
    val moveDy: Float = 0f,
    val labelText: String = "",
    val durationMs: Int = 900
) {
    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("id", id)
        put("segmentIndex", segmentIndex)
        put("startFraction", startFraction.toDouble())
        put("endFraction", endFraction.toDouble())
        put("targetElementId", targetElementId)
        put("primitiveIndices", JSONArray().apply { primitiveIndices.forEach { put(it) } })
        put("strokeIndices", JSONArray().apply { strokeIndices.forEach { put(it) } })
        put("action", action.key)
        put("highlightColorRole", highlightColorRole.name)
        put("moveDx", moveDx.toDouble())
        put("moveDy", moveDy.toDouble())
        put("labelText", labelText)
        put("durationMs", durationMs)
    }

    companion object {
        fun fromJsonObject(obj: JSONObject?, index: Int): ClassroomTimelineCue? {
            if (obj == null) return null
            val targetId = obj.optString("targetElementId").ifBlank { obj.optString("elementId") }.trim()
            if (targetId.isEmpty()) return null
            val prims = parseIntArray(obj.optJSONArray("primitiveIndices"))
            val strokes = parseIntArray(obj.optJSONArray("strokeIndices"))
            val startF = obj.optDouble("startFraction", 0.0).toFloat().coerceIn(0f, 0.95f)
            val endF = obj.optDouble("endFraction", 1.0).toFloat().coerceIn(startF + 0.05f, 1f)
            return ClassroomTimelineCue(
                id = obj.optString("id").trim().ifBlank { "cue_${index + 1}" },
                segmentIndex = obj.optInt("segmentIndex", 0).coerceAtLeast(0),
                startFraction = startF,
                endFraction = endF,
                targetElementId = targetId,
                primitiveIndices = prims,
                strokeIndices = strokes,
                action = VisualCueAction.fromKey(obj.optString("action")),
                highlightColorRole = ChalkColorRole.fromRaw(obj.optString("highlightColorRole", "CHALK_YELLOW")),
                moveDx = obj.optDouble("moveDx", 0.0).toFloat().coerceIn(-0.5f, 0.5f),
                moveDy = obj.optDouble("moveDy", 0.0).toFloat().coerceIn(-0.5f, 0.5f),
                labelText = obj.optString("labelText").trim(),
                durationMs = obj.optInt("durationMs", 900).coerceIn(250, 4000)
            )
        }

        fun listToJsonArray(cues: List<ClassroomTimelineCue>): JSONArray =
            JSONArray().apply { cues.forEach { put(it.toJsonObject()) } }

        fun listFromJsonArray(arr: JSONArray?): List<ClassroomTimelineCue> {
            if (arr == null) return emptyList()
            return (0 until arr.length()).mapNotNull { fromJsonObject(arr.optJSONObject(it), it) }
        }
    }
}

/**
 * Per-idea completeness checklist ensuring no idea is cut short before its core points,
 * drawing, example, and summary are actually taught.
 */
data class IdeaCompletenessChecklist(
    val requiredPoints: List<String> = emptyList(),
    val coveredPoints: List<String> = emptyList(),
    val definitionCovered: Boolean = false,
    val visualDrawn: Boolean = false,
    val exampleCovered: Boolean = false,
    val summaryCovered: Boolean = false,
    val checkCovered: Boolean = false
) {
    fun missingPoints(): List<String> {
        val coveredLower = coveredPoints.map { it.trim().lowercase() }.toSet()
        return requiredPoints.filter { it.trim().lowercase() !in coveredLower }
    }

    fun missingMilestones(isAr: Boolean): List<String> = buildList {
        if (!definitionCovered) add(if (isAr) "التعريف والمفهوم الأساسي" else "Core definition")
        if (!visualDrawn) add(if (isAr) "الرسم التوضيحي على اللوح" else "Board diagram drawing")
        if (!exampleCovered) add(if (isAr) "مثال تطبيقي" else "Worked example")
        if (!summaryCovered) add(if (isAr) "خلاصة الفكرة" else "Idea summary")
    }

    fun completionRatio(): Float {
        val pointRatio = if (requiredPoints.isEmpty()) {
            if (definitionCovered) 1f else 0f
        } else {
            (coveredPoints.size.toFloat() / requiredPoints.size.toFloat()).coerceIn(0f, 1f)
        }
        val milestones = listOf(definitionCovered, visualDrawn, exampleCovered, summaryCovered)
        val milestoneRatio = milestones.count { it }.toFloat() / milestones.size.toFloat()
        return (pointRatio * 0.55f + milestoneRatio * 0.45f).coerceIn(0f, 1f)
    }

    val isComplete: Boolean
        get() = missingPoints().isEmpty() && definitionCovered && visualDrawn && exampleCovered && summaryCovered

    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("requiredPoints", JSONArray().apply { requiredPoints.forEach { put(it) } })
        put("coveredPoints", JSONArray().apply { coveredPoints.forEach { put(it) } })
        put("definitionCovered", definitionCovered)
        put("visualDrawn", visualDrawn)
        put("exampleCovered", exampleCovered)
        put("summaryCovered", summaryCovered)
        put("checkCovered", checkCovered)
    }

    companion object {
        fun fromJsonObject(obj: JSONObject?): IdeaCompletenessChecklist {
            if (obj == null) return IdeaCompletenessChecklist()
            return IdeaCompletenessChecklist(
                requiredPoints = parseStrArray(obj.optJSONArray("requiredPoints")),
                coveredPoints = parseStrArray(obj.optJSONArray("coveredPoints")),
                definitionCovered = obj.optBoolean("definitionCovered", false),
                visualDrawn = obj.optBoolean("visualDrawn", false),
                exampleCovered = obj.optBoolean("exampleCovered", false),
                summaryCovered = obj.optBoolean("summaryCovered", false),
                checkCovered = obj.optBoolean("checkCovered", false)
            )
        }
    }
}

enum class PreparationStage(
    val key: String,
    val arLabel: String,
    val enLabel: String
) {
    IDLE("IDLE", "لم يبدأ التحضير المسبق", "Not prepared yet"),
    ANALYZING_MATERIAL("ANALYZING_MATERIAL", "المرحلة 1: تحليل محتوى الدرس بالكامل...", "Phase 1: Analyzing full lesson material..."),
    BUILDING_STRUCTURE("BUILDING_STRUCTURE", "المرحلة 2: بناء الهيكل التعليمي والأفكار...", "Phase 2: Building lesson outline & boards..."),
    PREPARING_FIRST_IDEA("PREPARING_FIRST_IDEA", "المرحلة 3: تجهيز الفكرة الأولى وأمثلتها وأسئلتها...", "Phase 3: Preparing first concept, examples & Q&A..."),
    PREFETCHING_NEXT_IDEAS("PREFETCHING_NEXT_IDEAS", "الأستاذ يحضّر الفكرة التالية في الخلفية...", "Professor is preparing the next idea in background..."),
    FULLY_PREPARED("FULLY_PREPARED", "تم تحضير أفكار الدرس بالكامل", "Full lesson prepared");

    companion object {
        fun fromKey(raw: String?): PreparationStage =
            entries.firstOrNull { it.key.equals(raw?.trim(), ignoreCase = true) } ?: IDLE
    }
}

data class ConceptDefinition(
    val term: String,
    val definition: String
) {
    fun toJsonObject(): JSONObject = JSONObject()
        .put("term", term)
        .put("definition", definition)

    companion object {
        fun fromJsonObject(obj: JSONObject?): ConceptDefinition? {
            if (obj == null) return null
            val t = obj.optString("term").trim()
            val d = obj.optString("definition").trim()
            return if (t.isNotEmpty() && d.isNotEmpty()) ConceptDefinition(t, d) else null
        }
    }
}

data class InBoardQuestion(
    val id: String,
    val type: InBoardQuestionType = InBoardQuestionType.MCQ,
    val conceptIndex: Int = 0,
    val conceptTitle: String = "",
    val difficulty: String = "MEDIUM",
    val prompt: String,
    val options: List<String> = emptyList(),
    val correctAnswer: String = "",
    val explanation: String = "",
    val hint: String = "",
    val sourceCitation: String = "",
    val studentAnswer: String = "",
    val isSubmitted: Boolean = false,
    val isCorrect: Boolean? = null,
    val aiFeedback: String = "",
    val hintRevealed: Boolean = false,
    val attempts: Int = 0
) {
    /**
     * Strictly validates that this question is a genuine 4+ option single-choice MCQ
     * with 1 unambiguous correct answer matching one of its options.
     */
    fun isValidStrictMcq(): Boolean = normalizedMcqOrNull() != null

    /**
     * Normalizes option formatting and resolves letter/prefix correct answers (e.g. "A", "أ", "B) ...")
     * against the options list. Returns null if the question is non-MCQ, has fewer than 4 distinct
     * non-blank options, or lacks a single unambiguous matching correct option.
     */
    fun normalizedMcqOrNull(): InBoardQuestion? {
        if (type != InBoardQuestionType.MCQ) return null
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isEmpty()) return null

        val distinctOptions = options
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
        if (distinctOptions.size < 4) return null

        val rawCorrect = correctAnswer.trim()
        if (rawCorrect.isEmpty()) return null

        val matchedOption = resolveMatchingMcqOption(distinctOptions, rawCorrect) ?: return null
        return copy(
            type = InBoardQuestionType.MCQ,
            prompt = cleanPrompt,
            options = distinctOptions,
            correctAnswer = matchedOption
        )
    }

    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("id", id)
        put("type", type.key)
        put("conceptIndex", conceptIndex)
        put("conceptTitle", conceptTitle)
        put("difficulty", difficulty)
        put("prompt", prompt)
        put("options", JSONArray().apply { options.forEach { put(it) } })
        put("correctAnswer", correctAnswer)
        put("explanation", explanation)
        put("hint", hint)
        put("sourceCitation", sourceCitation)
        put("studentAnswer", studentAnswer)
        put("isSubmitted", isSubmitted)
        if (isCorrect != null) put("isCorrect", isCorrect)
        put("aiFeedback", aiFeedback)
        put("hintRevealed", hintRevealed)
        put("attempts", attempts)
    }

    companion object {
        fun fromJsonObject(obj: JSONObject?): InBoardQuestion? {
            if (obj == null) return null
            val prompt = obj.optString("prompt").ifBlank { obj.optString("question") }.trim()
            if (prompt.isEmpty()) return null
            val opts = mutableListOf<String>()
            obj.optJSONArray("options")?.let { arr ->
                for (i in 0 until arr.length()) {
                    arr.optString(i).trim().takeIf { it.isNotEmpty() }?.let { opts.add(it) }
                }
            }
            val type = InBoardQuestionType.fromKey(obj.optString("type"))
            val resolvedOpts = if (type == InBoardQuestionType.TRUE_FALSE && opts.isEmpty()) {
                listOf("صحيح", "خطأ")
            } else opts
            return InBoardQuestion(
                id = obj.optString("id").trim().ifBlank { "q_${prompt.hashCode()}" },
                type = type,
                conceptIndex = obj.optInt("conceptIndex", 0),
                conceptTitle = obj.optString("conceptTitle").trim(),
                difficulty = obj.optString("difficulty", "MEDIUM").trim().uppercase(),
                prompt = prompt,
                options = resolvedOpts,
                correctAnswer = obj.optString("correctAnswer").trim(),
                explanation = obj.optString("explanation").trim(),
                hint = obj.optString("hint").trim(),
                sourceCitation = obj.optString("sourceCitation").trim(),
                studentAnswer = obj.optString("studentAnswer").trim(),
                isSubmitted = obj.optBoolean("isSubmitted", false),
                isCorrect = if (obj.has("isCorrect") && !obj.isNull("isCorrect")) obj.optBoolean("isCorrect") else null,
                aiFeedback = obj.optString("aiFeedback").trim(),
                hintRevealed = obj.optBoolean("hintRevealed", false),
                attempts = obj.optInt("attempts", 0)
            )
        }

        fun listToJsonArray(items: List<InBoardQuestion>): JSONArray =
            JSONArray().apply { items.forEach { put(it.toJsonObject()) } }

        fun listFromJsonArray(arr: JSONArray?): List<InBoardQuestion> {
            if (arr == null) return emptyList()
            return (0 until arr.length()).mapNotNull { fromJsonObject(arr.optJSONObject(it)) }
        }
    }
}

data class PreparedIdeaNode(
    val ideaIndex: Int,
    val title: String,
    val subPoints: List<String> = emptyList(),
    val difficultTerms: List<String> = emptyList(),
    val definitions: List<ConceptDefinition> = emptyList(),
    val relationsNote: String = "",
    val starterExample: String = "",
    val isPrepared: Boolean = false,
    val isExplained: Boolean = false,
    val questionCount: Int = 0,
    val status: IdeaTeachingStatus = if (isExplained) IdeaTeachingStatus.COMPLETED else if (isPrepared) IdeaTeachingStatus.READY else IdeaTeachingStatus.NOT_STARTED,
    val requiredDrawings: List<String> = emptyList(),
    val sourceRef: String = "",
    val checklist: IdeaCompletenessChecklist = IdeaCompletenessChecklist(requiredPoints = subPoints)
) {
    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("ideaIndex", ideaIndex)
        put("title", title)
        put("subPoints", JSONArray().apply { subPoints.forEach { put(it) } })
        put("difficultTerms", JSONArray().apply { difficultTerms.forEach { put(it) } })
        put("definitions", JSONArray().apply { definitions.forEach { put(it.toJsonObject()) } })
        put("relationsNote", relationsNote)
        put("starterExample", starterExample)
        put("isPrepared", isPrepared)
        put("isExplained", isExplained)
        put("questionCount", questionCount)
        put("status", status.key)
        put("requiredDrawings", JSONArray().apply { requiredDrawings.forEach { put(it) } })
        put("sourceRef", sourceRef)
        put("checklist", checklist.toJsonObject())
    }

    companion object {
        fun fromJsonObject(obj: JSONObject?, fallbackIndex: Int): PreparedIdeaNode? {
            if (obj == null) return null
            val title = obj.optString("title").trim()
            if (title.isEmpty()) return null
            val subs = parseStrArray(obj.optJSONArray("subPoints"))
            val diff = parseStrArray(obj.optJSONArray("difficultTerms"))
            val defs = mutableListOf<ConceptDefinition>()
            obj.optJSONArray("definitions")?.let { arr ->
                for (i in 0 until arr.length()) {
                    ConceptDefinition.fromJsonObject(arr.optJSONObject(i))?.let { defs.add(it) }
                }
            }
            val prepared = obj.optBoolean("isPrepared", false)
            val explained = obj.optBoolean("isExplained", false)
            val rawStatus = obj.optString("status").trim()
            val resolvedStatus = if (rawStatus.isNotEmpty()) {
                IdeaTeachingStatus.fromKey(rawStatus)
            } else when {
                explained -> IdeaTeachingStatus.COMPLETED
                prepared -> IdeaTeachingStatus.READY
                else -> IdeaTeachingStatus.NOT_STARTED
            }
            val parsedChecklist = obj.optJSONObject("checklist")
                ?.let { IdeaCompletenessChecklist.fromJsonObject(it) }
                ?: IdeaCompletenessChecklist(requiredPoints = subs)
            return PreparedIdeaNode(
                ideaIndex = obj.optInt("ideaIndex", fallbackIndex),
                title = title,
                subPoints = subs,
                difficultTerms = diff,
                definitions = defs,
                relationsNote = obj.optString("relationsNote").trim(),
                starterExample = obj.optString("starterExample").trim(),
                isPrepared = prepared,
                isExplained = explained,
                questionCount = obj.optInt("questionCount", 0),
                status = resolvedStatus,
                requiredDrawings = parseStrArray(obj.optJSONArray("requiredDrawings")),
                sourceRef = obj.optString("sourceRef").trim(),
                checklist = parsedChecklist
            )
        }
    }
}

data class LessonPreparationPlan(
    val topicId: String = "",
    val lessonTitle: String = "",
    val analysisSummary: String = "",
    val mainIdeas: List<PreparedIdeaNode> = emptyList(),
    val stage: PreparationStage = PreparationStage.IDLE,
    val preparedCount: Int = 0,
    val currentlyPreparingIdeaTitle: String = ""
) {
    val totalIdeasCount: Int get() = mainIdeas.size
    val isReady: Boolean get() = mainIdeas.isNotEmpty()

    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("topicId", topicId)
        put("lessonTitle", lessonTitle)
        put("analysisSummary", analysisSummary)
        put("stage", stage.key)
        put("preparedCount", preparedCount)
        put("currentlyPreparingIdeaTitle", currentlyPreparingIdeaTitle)
        put("mainIdeas", JSONArray().apply { mainIdeas.forEach { put(it.toJsonObject()) } })
    }

    companion object {
        fun fromJsonObject(obj: JSONObject?): LessonPreparationPlan {
            if (obj == null) return LessonPreparationPlan()
            val ideas = mutableListOf<PreparedIdeaNode>()
            obj.optJSONArray("mainIdeas")?.let { arr ->
                for (i in 0 until arr.length()) {
                    PreparedIdeaNode.fromJsonObject(arr.optJSONObject(i), i)?.let { ideas.add(it) }
                }
            }
            return LessonPreparationPlan(
                topicId = obj.optString("topicId").trim(),
                lessonTitle = obj.optString("lessonTitle").trim(),
                analysisSummary = obj.optString("analysisSummary").trim(),
                mainIdeas = ideas,
                stage = PreparationStage.fromKey(obj.optString("stage")),
                preparedCount = obj.optInt("preparedCount", ideas.count { it.isPrepared }),
                currentlyPreparingIdeaTitle = obj.optString("currentlyPreparingIdeaTitle").trim()
            )
        }
    }
}

data class ClassroomBoard(
    val id: String,
    val kind: ClassroomBoardKind,
    val title: String,
    val conceptIndex: Int = -1,
    val summary: String = "",
    val keyPoints: List<String> = emptyList(),
    val examples: List<String> = emptyList(),
    val relationToPrevious: String = "",
    val difficultConcepts: List<String> = emptyList(),
    val definitions: List<ConceptDefinition> = emptyList(),
    val boardElements: List<SmartboardElement> = emptyList(),
    val segments: List<SpokenBoardSegment> = emptyList(),
    val questions: List<InBoardQuestion> = emptyList(),
    val isExplained: Boolean = false,
    val isPrepared: Boolean = false,
    val sourceCitation: String = "",
    val lastSpokenSegmentIndex: Int = 0,
    val timelineCues: List<ClassroomTimelineCue> = emptyList(),
    val teachingStatus: IdeaTeachingStatus = if (isExplained) IdeaTeachingStatus.COMPLETED else if (isPrepared) IdeaTeachingStatus.READY else IdeaTeachingStatus.NOT_STARTED,
    val spokenSegmentIndices: Set<Int> = emptySet(),
    val checklist: IdeaCompletenessChecklist = IdeaCompletenessChecklist(requiredPoints = keyPoints)
) {
    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("id", id)
        put("kind", kind.key)
        put("title", title)
        put("conceptIndex", conceptIndex)
        put("summary", summary)
        put("keyPoints", JSONArray().apply { keyPoints.forEach { put(it) } })
        put("examples", JSONArray().apply { examples.forEach { put(it) } })
        put("relationToPrevious", relationToPrevious)
        put("difficultConcepts", JSONArray().apply { difficultConcepts.forEach { put(it) } })
        put("definitions", JSONArray().apply { definitions.forEach { put(it.toJsonObject()) } })
        put("boardElements", JSONArray(SmartboardElement.listToJson(boardElements)))
        put("segments", JSONArray(SpokenBoardSegment.listToJson(segments)))
        put("questions", InBoardQuestion.listToJsonArray(questions))
        put("isExplained", isExplained)
        put("isPrepared", isPrepared)
        put("sourceCitation", sourceCitation)
        put("lastSpokenSegmentIndex", lastSpokenSegmentIndex)
        put("timelineCues", ClassroomTimelineCue.listToJsonArray(timelineCues))
        put("teachingStatus", teachingStatus.key)
        put("spokenSegmentIndices", JSONArray().apply { spokenSegmentIndices.sorted().forEach { put(it) } })
        put("checklist", checklist.toJsonObject())
    }

    companion object {
        fun fromJsonObject(obj: JSONObject?): ClassroomBoard? {
            if (obj == null) return null
            val id = obj.optString("id").trim()
            val title = obj.optString("title").trim()
            if (id.isEmpty() || title.isEmpty()) return null
            val defs = mutableListOf<ConceptDefinition>()
            obj.optJSONArray("definitions")?.let { arr ->
                for (i in 0 until arr.length()) {
                    ConceptDefinition.fromJsonObject(arr.optJSONObject(i))?.let { defs.add(it) }
                }
            }
            val elementsJson = obj.optJSONArray("boardElements")?.toString() ?: "[]"
            val segmentsJson = obj.optJSONArray("segments")?.toString() ?: "[]"
            val keyPoints = parseStrArray(obj.optJSONArray("keyPoints"))
            val explained = obj.optBoolean("isExplained", false)
            val prepared = obj.optBoolean("isPrepared", false)
            val rawStatus = obj.optString("teachingStatus").trim()
            val resolvedStatus = if (rawStatus.isNotEmpty()) {
                IdeaTeachingStatus.fromKey(rawStatus)
            } else when {
                explained -> IdeaTeachingStatus.COMPLETED
                prepared -> IdeaTeachingStatus.READY
                else -> IdeaTeachingStatus.NOT_STARTED
            }
            val spokenSet = parseIntArray(obj.optJSONArray("spokenSegmentIndices")).toSet()
            val parsedChecklist = obj.optJSONObject("checklist")
                ?.let { IdeaCompletenessChecklist.fromJsonObject(it) }
                ?: IdeaCompletenessChecklist(requiredPoints = keyPoints)
            return ClassroomBoard(
                id = id,
                kind = ClassroomBoardKind.fromKey(obj.optString("kind")),
                title = title,
                conceptIndex = obj.optInt("conceptIndex", -1),
                summary = obj.optString("summary").trim(),
                keyPoints = keyPoints,
                examples = parseStrArray(obj.optJSONArray("examples")),
                relationToPrevious = obj.optString("relationToPrevious").trim(),
                difficultConcepts = parseStrArray(obj.optJSONArray("difficultConcepts")),
                definitions = defs,
                boardElements = SmartboardElement.listFromJson(elementsJson),
                segments = SpokenBoardSegment.listFromJson(segmentsJson),
                questions = InBoardQuestion.listFromJsonArray(obj.optJSONArray("questions")),
                isExplained = explained,
                isPrepared = prepared,
                sourceCitation = obj.optString("sourceCitation").trim(),
                lastSpokenSegmentIndex = obj.optInt("lastSpokenSegmentIndex", 0),
                timelineCues = ClassroomTimelineCue.listFromJsonArray(obj.optJSONArray("timelineCues")),
                teachingStatus = resolvedStatus,
                spokenSegmentIndices = spokenSet,
                checklist = parsedChecklist
            )
        }

        fun listToJsonArray(boards: List<ClassroomBoard>): JSONArray =
            JSONArray().apply { boards.forEach { put(it.toJsonObject()) } }

        fun listFromJsonArray(arr: JSONArray?): List<ClassroomBoard> {
            if (arr == null) return emptyList()
            return (0 until arr.length()).mapNotNull { fromJsonObject(arr.optJSONObject(it)) }
        }
    }
}

enum class BusyActivityKind(
    val arLabel: String,
    val enLabel: String
) {
    FLASHCARD("بطاقة مراجعة", "Review Flashcard"),
    KEY_DEFINITION("مصطلح وتعريف مهم", "Key Definition"),
    MCQ_WARMUP("سؤال سريع من المادة", "Quick Check MCQ"),
    STEP_ORDERING("ترتيب خطوات الفكرة", "Order the Steps"),
    QUICK_REVIEW("ملخص سريع للفكرة السابقة", "Quick Concept Recap")
}

data class BusyActivityItem(
    val id: String,
    val kind: BusyActivityKind,
    val title: String,
    val frontPrompt: String,
    val backAnswer: String,
    val options: List<String> = emptyList(),
    val correctOption: String = "",
    val orderedSteps: List<String> = emptyList(),
    val conceptIndex: Int = 0
)

data class MultiQuestionQuizState(
    val selectedQuestionCount: Int = 10,
    val selectedDifficulty: String = "MEDIUM",
    val selectedIdeaIndices: Set<Int> = emptySet(),
    val questions: List<InBoardQuestion> = emptyList(),
    val pendingSelections: Map<String, String> = emptyMap(),
    val currentIndex: Int = 0,
    val isGenerating: Boolean = false,
    val isCompleted: Boolean = false,
    val weakConceptsToReview: List<String> = emptyList(),
    val errorMessage: String? = null
) {
    val answeredCount: Int get() = questions.count { it.isSubmitted }
    val correctCount: Int get() = questions.count { it.isCorrect == true }
    val scorePercent: Int
        get() = if (questions.isEmpty()) 0 else ((correctCount * 100) / questions.size).coerceIn(0, 100)
    val weakIdeaIndices: List<Int>
        get() = questions
            .filter { it.isSubmitted && it.isCorrect != true && it.conceptIndex >= 0 }
            .map { it.conceptIndex }
            .distinct()

    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("selectedQuestionCount", selectedQuestionCount)
        put("selectedDifficulty", selectedDifficulty)
        put("selectedIdeaIndices", JSONArray().apply { selectedIdeaIndices.forEach { put(it) } })
        put("questions", InBoardQuestion.listToJsonArray(questions))
        put("currentIndex", currentIndex)
        put("isCompleted", isCompleted)
        put("weakConceptsToReview", JSONArray().apply { weakConceptsToReview.forEach { put(it) } })
    }

    companion object {
        fun fromJsonObject(obj: JSONObject?): MultiQuestionQuizState {
            if (obj == null) return MultiQuestionQuizState()
            val ideaSet = mutableSetOf<Int>()
            obj.optJSONArray("selectedIdeaIndices")?.let { arr ->
                for (i in 0 until arr.length()) ideaSet.add(arr.optInt(i))
            }
            return MultiQuestionQuizState(
                selectedQuestionCount = obj.optInt("selectedQuestionCount", 10).coerceIn(3, 20),
                selectedDifficulty = obj.optString("selectedDifficulty", "MEDIUM"),
                selectedIdeaIndices = ideaSet,
                questions = InBoardQuestion.listFromJsonArray(obj.optJSONArray("questions"))
                    .mapNotNull { it.normalizedMcqOrNull() },
                currentIndex = obj.optInt("currentIndex", 0),
                isCompleted = obj.optBoolean("isCompleted", false),
                weakConceptsToReview = parseStrArray(obj.optJSONArray("weakConceptsToReview"))
            )
        }
    }
}

private fun resolveMatchingMcqOption(options: List<String>, rawCorrect: String): String? {
    fun stripPrefix(s: String): String = s
        .trim()
        .replace(Regex("^(?:[A-Da-d]|[أبجد1-4])[\\)\\.\\-:\\s]+"), "")
        .trim()
        .lowercase()

    // 1. Exact match (case-insensitive)
    options.firstOrNull { it.equals(rawCorrect, ignoreCase = true) }?.let { return it }

    // 2. Prefix-stripped exact match
    val strippedCorrect = stripPrefix(rawCorrect)
    if (strippedCorrect.isNotEmpty()) {
        options.firstOrNull { stripPrefix(it) == strippedCorrect }?.let { return it }
    }

    // 3. Single letter / index reference (A/B/C/D or أ/ب/ج/د or 1/2/3/4)
    val letterIndex = when (rawCorrect.trim().uppercase().removeSuffix(")").removeSuffix(".")) {
        "A", "أ", "ا", "1" -> 0
        "B", "ب", "2" -> 1
        "C", "ج", "3" -> 2
        "D", "د", "4" -> 3
        else -> -1
    }
    if (letterIndex in options.indices) return options[letterIndex]

    // 4. Unambiguous substring match (only if exactly one option matches)
    if (strippedCorrect.length >= 4) {
        val matches = options.filter { opt ->
            val cleanOpt = stripPrefix(opt)
            cleanOpt.contains(strippedCorrect) || strippedCorrect.contains(cleanOpt)
        }
        if (matches.size == 1) return matches.first()
    }
    return null
}

private fun parseStrArray(arr: JSONArray?): List<String> {
    if (arr == null) return emptyList()
    return (0 until arr.length()).mapNotNull { i ->
        arr.optString(i).trim().takeIf { it.isNotEmpty() }
    }
}

private fun parseIntArray(arr: JSONArray?): List<Int> {
    if (arr == null) return emptyList()
    return (0 until arr.length()).mapNotNull { i ->
        runCatching { arr.getInt(i) }.getOrNull()
    }
}
