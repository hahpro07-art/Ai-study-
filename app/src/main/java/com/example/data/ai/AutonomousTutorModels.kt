package com.example.data.ai

import org.json.JSONArray
import org.json.JSONObject

enum class AutonomousTeachingStyle(
    val key: String,
    val arLabel: String,
    val enLabel: String,
    val promptDirective: String
) {
    DETAILED_ACADEMIC(
        key = "DETAILED_ACADEMIC",
        arLabel = "أكاديمي مفصّل",
        enLabel = "Detailed Academic",
        promptDirective = "Deliver deep, rigorous university-level explanations with formal definitions, mechanisms (why and how processes occur), and exact scientific terminology."
    ),
    SIMPLE_FROM_ZERO(
        key = "SIMPLE_FROM_ZERO",
        arLabel = "مبسّط من الصفر",
        enLabel = "Simple From Scratch",
        promptDirective = "Assume zero prior knowledge. Build intuition from first principles using clear everyday Arabic/English language before introducing formal terms."
    ),
    ANALOGIES_EXAMPLES(
        key = "ANALOGIES_EXAMPLES",
        arLabel = "أمثلة وتشبيهات",
        enLabel = "Examples & Analogies",
        promptDirective = "Teach primarily through vivid real-world analogies, concrete worked examples, and relatable mental models before summarizing the formal rule."
    ),
    SOCRATIC_QA(
        key = "SOCRATIC_QA",
        arLabel = "سؤال وجواب",
        enLabel = "Socratic Q&A",
        promptDirective = "Guide the student via interactive questioning. Explain one compact idea, then pose a targeted reasoning question or ask them to explain it in their own words."
    ),
    CONCEPT_COMPARISON(
        key = "CONCEPT_COMPARISON",
        arLabel = "مقارنة المفاهيم",
        enLabel = "Concept Comparison",
        promptDirective = "Teach by contrasting related concepts, highlighting differences, similarities, boundaries, and common exam confusions using structured tables."
    ),
    STEP_BY_STEP_SOLVING(
        key = "STEP_BY_STEP_SOLVING",
        arLabel = "حل مسائل خطوة بخطوة",
        enLabel = "Step-by-Step Solving",
        promptDirective = "Walk through equations, derivations, reactions, or worked problems step by step, explaining the rationale behind every transformation."
    );

    companion object {
        fun fromKey(raw: String?): AutonomousTeachingStyle =
            entries.firstOrNull { it.key.equals(raw?.trim(), ignoreCase = true) } ?: SIMPLE_FROM_ZERO
    }
}

/**
 * Explicit Autonomous Teaching Engine lifecycle states.
 */
enum class AutonomousTeachingState(
    val key: String,
    val arLabel: String,
    val enLabel: String
) {
    IDLE("IDLE", "جاهز لبدء الدرس", "Ready to Start"),
    ANALYZING("ANALYZING", "يحلل المادة العلمية", "Analyzing Material"),
    PLANNING("PLANNING", "يجهز خطة الدرس والأهداف", "Planning Lesson & Objectives"),
    GENERATING("GENERATING", "يحضّر الشرح وعناصر السبورة", "Preparing Explanation & Board"),
    PRESENTING("PRESENTING", "يشرح ويكتب على السبورة", "Teaching & Writing on Smartboard"),
    LISTENING("LISTENING", "يطرح سؤالاً ويستمع لإجابتك", "Asking Question & Listening"),
    EVALUATING("EVALUATING", "يحلل إجابتك علمياً", "Evaluating Your Answer"),
    RETEACHING("RETEACHING", "يعيد شرح المفهوم بأسلوب مختلف", "Reteaching with Alternative Analogy"),
    RESUMING("RESUMING", "يتابع الدرس من نقطة التوقف", "Resuming Lesson Flow"),
    COMPLETING("COMPLETING", "يلخّص الموضوع ويختتم الأهداف", "Summarizing & Completing Topic"),
    COMPLETED("COMPLETED", "أكمل شرح الموضوع بالكامل", "Topic Fully Completed"),
    RECOVERING("RECOVERING", "يستعيد الاتصال ويتابع تلقائياً", "Recovering & Auto-Resuming"),
    ERROR("ERROR", "توقف مؤقت بسبب خطأ قابل للاستئناف", "Paused on Recoverable Error");

    companion object {
        fun fromKey(raw: String?): AutonomousTeachingState =
            entries.firstOrNull { it.key.equals(raw?.trim(), ignoreCase = true) } ?: IDLE
    }
}

enum class TutorQuestionType(
    val key: String,
    val arLabel: String,
    val enLabel: String
) {
    QUICK_CHECK("QUICK_CHECK", "تحقق سريع من الفهم", "Quick Understanding Check"),
    EXPLANATION("EXPLANATION", "سؤال تعليل وتفسير", "Reasoning & Explanation"),
    COMPARISON("COMPARISON", "سؤال مقارنة بين مفهومين", "Concept Comparison"),
    APPLICATION("APPLICATION", "سؤال تطبيقي عملي", "Practical Application"),
    OWN_WORDS("OWN_WORDS", "إعادة صياغة بأسلوب الطالب", "Explain in Your Own Words"),
    CONCEPT_LINK("CONCEPT_LINK", "ربط بمفهوم سابق", "Link to Prior Concept");

    companion object {
        fun fromKey(raw: String?): TutorQuestionType =
            entries.firstOrNull { it.key.equals(raw?.trim(), ignoreCase = true) } ?: QUICK_CHECK
    }
}

enum class AnswerEvaluationVerdict(
    val key: String,
    val arLabel: String,
    val enLabel: String
) {
    NONE("NONE", "", ""),
    CORRECT("CORRECT", "إجابة صحيحة ودقيقة", "Correct Answer"),
    PARTIALLY_CORRECT("PARTIALLY_CORRECT", "إجابة صحيحة جزئياً", "Partially Correct"),
    INCORRECT("INCORRECT", "إجابة غير صحيحة — بحاجة لتصحيح المفهوم", "Incorrect — Needs Concept Correction"),
    UNCLEAR("UNCLEAR", "إجابة غير واضحة — لنوضّح الفكرة معاً", "Unclear — Let's Clarify Together");

    companion object {
        fun fromKey(raw: String?): AnswerEvaluationVerdict =
            entries.firstOrNull { it.key.equals(raw?.trim(), ignoreCase = true) } ?: NONE
    }
}

/**
 * Structured semantic evaluation of a student's spoken or typed answer.
 * Rendered directly on the Smartboard and persisted in session Q&A history.
 */
data class StudentAnswerEvaluation(
    val questionAsked: String = "",
    val studentAnswer: String = "",
    val verdict: AnswerEvaluationVerdict = AnswerEvaluationVerdict.NONE,
    val correctPart: String = "",
    val misconceptionPart: String = "",
    val explanation: String = "",
    val correctModelAnswer: String = "",
    val newExample: String = "",
    val followUpQuestion: String = "",
    val conceptEvaluated: String = ""
) {
    val isEvaluated: Boolean
        get() = verdict != AnswerEvaluationVerdict.NONE &&
            (studentAnswer.isNotBlank() || explanation.isNotBlank() || correctModelAnswer.isNotBlank())

    fun toJsonObject(): JSONObject = JSONObject()
        .put("questionAsked", questionAsked)
        .put("studentAnswer", studentAnswer)
        .put("verdict", verdict.key)
        .put("correctPart", correctPart)
        .put("misconceptionPart", misconceptionPart)
        .put("explanation", explanation)
        .put("correctModelAnswer", correctModelAnswer)
        .put("newExample", newExample)
        .put("followUpQuestion", followUpQuestion)
        .put("conceptEvaluated", conceptEvaluated)

    companion object {
        fun fromJsonObject(obj: JSONObject?): StudentAnswerEvaluation? {
            if (obj == null) return null
            val verdict = AnswerEvaluationVerdict.fromKey(obj.optString("verdict"))
            val studentAnswer = obj.optString("studentAnswer").trim()
            val explanation = obj.optString("explanation").trim()
            val correctModel = obj.optString("correctModelAnswer").trim()
            if (verdict == AnswerEvaluationVerdict.NONE && studentAnswer.isBlank() && explanation.isBlank() && correctModel.isBlank()) {
                return null
            }
            val resolvedVerdict = if (verdict == AnswerEvaluationVerdict.NONE) {
                AnswerEvaluationVerdict.PARTIALLY_CORRECT
            } else verdict
            return StudentAnswerEvaluation(
                questionAsked = obj.optString("questionAsked").trim(),
                studentAnswer = studentAnswer,
                verdict = resolvedVerdict,
                correctPart = obj.optString("correctPart").trim(),
                misconceptionPart = obj.optString("misconceptionPart").trim(),
                explanation = explanation,
                correctModelAnswer = correctModel,
                newExample = obj.optString("newExample").trim(),
                followUpQuestion = obj.optString("followUpQuestion").trim(),
                conceptEvaluated = obj.optString("conceptEvaluated").trim()
            )
        }
    }
}

enum class TopicCoverageStatus(val key: String) {
    NOT_STARTED("NOT_STARTED"),
    IN_PROGRESS("IN_PROGRESS"),
    MASTERED("MASTERED"),
    SKIPPED("SKIPPED");

    companion object {
        fun fromKey(raw: String?): TopicCoverageStatus =
            entries.firstOrNull { it.key.equals(raw?.trim(), ignoreCase = true) } ?: NOT_STARTED
    }
}

enum class TutorPedagogicalAction(val key: String) {
    EXPLAIN("EXPLAIN"),
    DRAW_VECTOR("DRAW_VECTOR"),
    SHOW_SOURCE_PAGE("SHOW_SOURCE_PAGE"),
    GENERATE_SCIENTIFIC_IMAGE("GENERATE_SCIENTIFIC_IMAGE"),
    WRITE_EQUATION("WRITE_EQUATION"),
    SHOW_TABLE("SHOW_TABLE"),
    GIVE_ANALOGY("GIVE_ANALOGY"),
    ASK_CHECKPOINT("ASK_CHECKPOINT"),
    RETEACH_ALT_STYLE("RETEACH_ALT_STYLE"),
    COMPLETE_TOPIC("COMPLETE_TOPIC");

    companion object {
        fun fromKey(raw: String?): TutorPedagogicalAction =
            entries.firstOrNull { it.key.equals(raw?.trim(), ignoreCase = true) } ?: EXPLAIN
    }
}

/**
 * Autonomous visual stage direction decided dynamically by the AI Tutor based on lesson content.
 */
enum class TutorStageFocus(val key: String) {
    TUTOR_AND_BOARD("TUTOR_AND_BOARD"),
    BOARD_FULL_FOCUS("BOARD_FULL_FOCUS"),
    TUTOR_SPOTLIGHT("TUTOR_SPOTLIGHT"),
    VISUAL_IMAGE_FOCUS("VISUAL_IMAGE_FOCUS"),
    MODEL_3D_FOCUS("MODEL_3D_FOCUS");

    companion object {
        fun fromKey(raw: String?): TutorStageFocus =
            entries.firstOrNull { it.key.equals(raw?.trim(), ignoreCase = true) } ?: TUTOR_AND_BOARD
    }
}

/**
 * Dynamic facial expression & posture state of the animated AI Tutor character.
 */
enum class TutorExpression(val key: String) {
    IDLE("IDLE"),
    THINKING("THINKING"),
    EXPLAINING("EXPLAINING"),
    LISTENING("LISTENING"),
    ANSWERING("ANSWERING"),
    ENCOURAGING("ENCOURAGING"),
    POINTING_BOARD("POINTING_BOARD"),
    QUESTIONING("QUESTIONING");

    companion object {
        fun fromKey(raw: String?): TutorExpression =
            entries.firstOrNull { it.key.equals(raw?.trim(), ignoreCase = true) } ?: EXPLAINING
    }
}

enum class BoardOpType(val key: String) {
    ADD("ADD"),
    UPDATE("UPDATE"),
    HIGHLIGHT("HIGHLIGHT"),
    ERASE("ERASE"),
    CLEAR("CLEAR");

    companion object {
        fun fromKey(raw: String?): BoardOpType =
            entries.firstOrNull { it.key.equals(raw?.trim(), ignoreCase = true) } ?: ADD
    }
}

enum class BoardElementType(val key: String) {
    SVG_PATH("SVG_PATH"),
    VECTOR_PRIMITIVE("VECTOR_PRIMITIVE"),
    EQUATION("EQUATION"),
    TABLE("TABLE"),
    FLOWCHART("FLOWCHART"),
    TEXT_NOTE("TEXT_NOTE"),
    DEFINITION("DEFINITION"),
    CHECKPOINT_QUESTION("CHECKPOINT_QUESTION"),
    ANSWER_EVALUATION("ANSWER_EVALUATION"),
    SOURCE_PAGE_SNAPSHOT("SOURCE_PAGE_SNAPSHOT"),
    AI_SCIENTIFIC_IMAGE("AI_SCIENTIFIC_IMAGE");

    companion object {
        fun fromKey(raw: String?): BoardElementType =
            entries.firstOrNull { it.key.equals(raw?.trim(), ignoreCase = true) } ?: TEXT_NOTE
    }
}

data class SvgPathStroke(
    val d: String,
    val colorRole: ChalkColorRole = ChalkColorRole.CHALK_CYAN,
    val strokeWidth: Float = 3.5f,
    val filled: Boolean = false,
    val dashed: Boolean = false,
    val label: String = "",
    val labelX: Float = 0.5f,
    val labelY: Float = 0.5f
)

data class SmartboardElement(
    val id: String,
    val type: BoardElementType,
    val title: String = "",
    val content: String = "",
    val svgStrokes: List<SvgPathStroke> = emptyList(),
    val primitives: List<WhiteboardDrawingPrimitive> = emptyList(),
    val tableHeaders: List<String> = emptyList(),
    val tableRows: List<List<String>> = emptyList(),
    val flowSteps: List<String> = emptyList(),
    val sourceFileName: String = "",
    val sourcePageNumber: Int = 0,
    val imagePrompt: String = "",
    val imageCachePath: String = "",
    val isFromSource: Boolean = true,
    val sourceCitation: String = "",
    val colorRole: ChalkColorRole = ChalkColorRole.CHALK_WHITE,
    val highlighted: Boolean = false,
    val questionHint: String = "",
    val questionTypeKey: String = "",
    val answerEvaluation: StudentAnswerEvaluation? = null
) {
    fun toJsonObject(): JSONObject {
        val obj = JSONObject()
            .put("id", id)
            .put("type", type.key)
            .put("title", title)
            .put("content", content)
            .put("sourceFileName", sourceFileName)
            .put("sourcePageNumber", sourcePageNumber)
            .put("imagePrompt", imagePrompt)
            .put("imageCachePath", imageCachePath)
            .put("isFromSource", isFromSource)
            .put("sourceCitation", sourceCitation)
            .put("colorRole", colorRole.name)
            .put("highlighted", highlighted)
            .put("questionHint", questionHint)
            .put("questionTypeKey", questionTypeKey)

        if (answerEvaluation != null) {
            obj.put("answerEvaluation", answerEvaluation.toJsonObject())
        }

        val svgArr = JSONArray()
        svgStrokes.forEach { s ->
            svgArr.put(
                JSONObject()
                    .put("d", s.d)
                    .put("colorRole", s.colorRole.name)
                    .put("strokeWidth", s.strokeWidth.toDouble())
                    .put("filled", s.filled)
                    .put("dashed", s.dashed)
                    .put("label", s.label)
                    .put("labelX", s.labelX.toDouble())
                    .put("labelY", s.labelY.toDouble())
            )
        }
        obj.put("svgStrokes", svgArr)

        val primArr = JSONArray()
        primitives.forEach { p ->
            val ptsArr = JSONArray()
            p.points.forEach { pt -> ptsArr.put(JSONObject().put("x", pt.x.toDouble()).put("y", pt.y.toDouble())) }
            primArr.put(
                JSONObject()
                    .put("type", p.type.name)
                    .put("x1", p.x1.toDouble())
                    .put("y1", p.y1.toDouble())
                    .put("x2", p.x2.toDouble())
                    .put("y2", p.y2.toDouble())
                    .put("radius", p.radius.toDouble())
                    .put("points", ptsArr)
                    .put("label", p.label)
                    .put("subLabel", p.subLabel)
                    .put("colorRole", p.colorRole.name)
                    .put("dashed", p.dashed)
                    .put("filled", p.filled)
            )
        }
        obj.put("primitives", primArr)

        val hdrArr = JSONArray()
        tableHeaders.forEach { hdrArr.put(it) }
        obj.put("tableHeaders", hdrArr)

        val rowsArr = JSONArray()
        tableRows.forEach { row ->
            val rArr = JSONArray()
            row.forEach { rArr.put(it) }
            rowsArr.put(rArr)
        }
        obj.put("tableRows", rowsArr)

        val flowArr = JSONArray()
        flowSteps.forEach { flowArr.put(it) }
        obj.put("flowSteps", flowArr)

        return obj
    }

    companion object {
        fun fromJsonObject(obj: JSONObject): SmartboardElement? {
            val id = obj.optString("id").trim().ifBlank { "el_${System.nanoTime()}" }
            val type = BoardElementType.fromKey(obj.optString("type"))
            val svgArr = obj.optJSONArray("svgStrokes")
            val svgStrokes = if (svgArr != null) {
                (0 until svgArr.length()).mapNotNull { i ->
                    val s = svgArr.optJSONObject(i) ?: return@mapNotNull null
                    val d = s.optString("d").trim()
                    if (d.isBlank()) return@mapNotNull null
                    SvgPathStroke(
                        d = d,
                        colorRole = ChalkColorRole.fromRaw(s.optString("colorRole", "CHALK_CYAN")),
                        strokeWidth = s.optDouble("strokeWidth", 3.5).toFloat().coerceIn(1.5f, 9f),
                        filled = s.optBoolean("filled", false),
                        dashed = s.optBoolean("dashed", false),
                        label = s.optString("label").trim(),
                        labelX = s.optDouble("labelX", 0.5).toFloat().coerceIn(0.05f, 0.95f),
                        labelY = s.optDouble("labelY", 0.5).toFloat().coerceIn(0.08f, 0.92f)
                    )
                }
            } else emptyList()

            val primitives = parsePrimitivesArray(obj.optJSONArray("primitives"))

            val hdrArr = obj.optJSONArray("tableHeaders")
            val headers = if (hdrArr != null) {
                (0 until hdrArr.length()).mapNotNull { hdrArr.optString(it).trim().takeIf { s -> s.isNotEmpty() } }
            } else emptyList()

            val rowsArr = obj.optJSONArray("tableRows")
            val rows = if (rowsArr != null) {
                (0 until rowsArr.length()).mapNotNull { rIdx ->
                    val rowArr = rowsArr.optJSONArray(rIdx) ?: return@mapNotNull null
                    val cells = (0 until rowArr.length()).map { cIdx -> rowArr.optString(cIdx).trim() }
                    cells.takeIf { it.any { c -> c.isNotEmpty() } }
                }
            } else emptyList()

            val flowArr = obj.optJSONArray("flowSteps")
            val flowSteps = if (flowArr != null) {
                (0 until flowArr.length()).mapNotNull { flowArr.optString(it).trim().takeIf { s -> s.isNotEmpty() } }
            } else emptyList()

            val answerEval = StudentAnswerEvaluation.fromJsonObject(obj.optJSONObject("answerEvaluation"))

            return SmartboardElement(
                id = id,
                type = type,
                title = obj.optString("title").trim(),
                content = obj.optString("content").trim(),
                svgStrokes = svgStrokes,
                primitives = primitives,
                tableHeaders = headers,
                tableRows = rows,
                flowSteps = flowSteps,
                sourceFileName = obj.optString("sourceFileName").trim(),
                sourcePageNumber = obj.optInt("sourcePageNumber", 0).coerceAtLeast(0),
                imagePrompt = obj.optString("imagePrompt").trim(),
                imageCachePath = obj.optString("imageCachePath").trim(),
                isFromSource = obj.optBoolean("isFromSource", true),
                sourceCitation = obj.optString("sourceCitation").trim(),
                colorRole = ChalkColorRole.fromRaw(obj.optString("colorRole", "CHALK_WHITE")),
                highlighted = obj.optBoolean("highlighted", false),
                questionHint = obj.optString("questionHint").trim(),
                questionTypeKey = obj.optString("questionTypeKey").trim(),
                answerEvaluation = answerEval
            )
        }

        fun listToJson(elements: List<SmartboardElement>): String {
            val arr = JSONArray()
            elements.forEach { arr.put(it.toJsonObject()) }
            return arr.toString()
        }

        fun listFromJson(raw: String): List<SmartboardElement> = runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let { fromJsonObject(it) }
            }
        }.getOrDefault(emptyList())
    }
}

data class SmartboardOperation(
    val op: BoardOpType,
    val elementId: String,
    val element: SmartboardElement? = null
)

data class SpokenBoardSegment(
    val segmentId: String,
    val spokenText: String,
    val displayCaption: String,
    val linkedElementIds: List<String> = emptyList(),
    val isFromSource: Boolean = true,
    val sourceCitation: String = "",
    val tutorExpression: TutorExpression = TutorExpression.EXPLAINING,
    val preparedSpeechText: String = "",
    val detectedLanguageCode: String = "",
    val qualityStatusCode: String = ""
) {
    fun toJsonObject(): JSONObject {
        val ids = JSONArray()
        linkedElementIds.forEach { ids.put(it) }
        return JSONObject()
            .put("segmentId", segmentId)
            .put("spokenText", spokenText)
            .put("displayCaption", displayCaption)
            .put("linkedElementIds", ids)
            .put("isFromSource", isFromSource)
            .put("sourceCitation", sourceCitation)
            .put("tutorExpression", tutorExpression.key)
            .put("preparedSpeechText", preparedSpeechText)
            .put("detectedLanguageCode", detectedLanguageCode)
            .put("qualityStatusCode", qualityStatusCode)
    }

    companion object {
        fun fromJsonObject(obj: JSONObject, index: Int): SpokenBoardSegment? {
            val spoken = obj.optString("spokenText").trim()
            val caption = obj.optString("displayCaption").trim().ifBlank { spoken }
            if (spoken.isBlank() && caption.isBlank()) return null
            val idsArr = obj.optJSONArray("linkedElementIds")
            val ids = if (idsArr != null) {
                (0 until idsArr.length()).mapNotNull { idsArr.optString(it).trim().takeIf { s -> s.isNotEmpty() } }
            } else emptyList()
            val rawExpr = obj.optString("tutorExpression").trim()
            val defaultExpr = if (ids.isNotEmpty()) TutorExpression.POINTING_BOARD else TutorExpression.EXPLAINING
            return SpokenBoardSegment(
                segmentId = obj.optString("segmentId").trim().ifBlank { "seg_${index + 1}" },
                spokenText = spoken.ifBlank { caption },
                displayCaption = caption,
                linkedElementIds = ids,
                isFromSource = obj.optBoolean("isFromSource", true),
                sourceCitation = obj.optString("sourceCitation").trim(),
                tutorExpression = if (rawExpr.isBlank()) defaultExpr else TutorExpression.fromKey(rawExpr),
                preparedSpeechText = obj.optString("preparedSpeechText").trim(),
                detectedLanguageCode = obj.optString("detectedLanguageCode").trim(),
                qualityStatusCode = obj.optString("qualityStatusCode").trim()
            )
        }

        fun listToJson(list: List<SpokenBoardSegment>): String {
            val arr = JSONArray()
            list.forEach { arr.put(it.toJsonObject()) }
            return arr.toString()
        }

        fun listFromJson(raw: String): List<SpokenBoardSegment> = runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let { fromJsonObject(it, i) }
            }
        }.getOrDefault(emptyList())
    }
}

data class AutonomousTutorTurn(
    val action: TutorPedagogicalAction,
    val chosenStyle: AutonomousTeachingStyle,
    val turnHeadline: String,
    val segments: List<SpokenBoardSegment>,
    val boardOperations: List<SmartboardOperation>,
    val checkpointQuestion: String = "",
    val checkpointHint: String = "",
    val questionType: TutorQuestionType = TutorQuestionType.QUICK_CHECK,
    val answerEvaluation: StudentAnswerEvaluation? = null,
    val coveredObjectives: List<String> = emptyList(),
    val weakConceptDetected: String = "",
    val suggestNextTopic: Boolean = false,
    val isInterruptAnswer: Boolean = false,
    val resumeAnchorNote: String = "",
    val sourceCitations: List<String> = emptyList(),
    val stageFocus: TutorStageFocus = TutorStageFocus.TUTOR_AND_BOARD,
    val tutorExpression: TutorExpression = TutorExpression.EXPLAINING,
    val recommended3DConcept: String = "",
    val currentSubConcept: String = "",
    val nextSubConcept: String = "",
    val rollingSummary: String = ""
) {
    companion object {
        fun inferStageFocus(action: TutorPedagogicalAction, rawStage: String): TutorStageFocus {
            val cleaned = rawStage.trim()
            return when {
                cleaned.isNotBlank() -> TutorStageFocus.fromKey(cleaned)
                action == TutorPedagogicalAction.GENERATE_SCIENTIFIC_IMAGE ||
                    action == TutorPedagogicalAction.SHOW_SOURCE_PAGE -> TutorStageFocus.VISUAL_IMAGE_FOCUS
                action == TutorPedagogicalAction.ASK_CHECKPOINT ||
                    action == TutorPedagogicalAction.GIVE_ANALOGY -> TutorStageFocus.TUTOR_SPOTLIGHT
                action == TutorPedagogicalAction.SHOW_TABLE ||
                    action == TutorPedagogicalAction.WRITE_EQUATION -> TutorStageFocus.BOARD_FULL_FOCUS
                else -> TutorStageFocus.TUTOR_AND_BOARD
            }
        }

        fun inferTutorExpression(action: TutorPedagogicalAction, rawExpr: String): TutorExpression {
            val cleaned = rawExpr.trim()
            return when {
                cleaned.isNotBlank() -> TutorExpression.fromKey(cleaned)
                action == TutorPedagogicalAction.ASK_CHECKPOINT -> TutorExpression.QUESTIONING
                action == TutorPedagogicalAction.COMPLETE_TOPIC -> TutorExpression.ENCOURAGING
                action == TutorPedagogicalAction.DRAW_VECTOR ||
                    action == TutorPedagogicalAction.WRITE_EQUATION -> TutorExpression.POINTING_BOARD
                else -> TutorExpression.EXPLAINING
            }
        }

        fun fromJson(raw: String): AutonomousTutorTurn? = runCatching {
            val root = JSONObject(extractJsonObject(raw))
            val segArr = root.optJSONArray("segments") ?: JSONArray()
            val segments = (0 until segArr.length()).mapNotNull { i ->
                segArr.optJSONObject(i)?.let { SpokenBoardSegment.fromJsonObject(it, i) }
            }
            val opArr = root.optJSONArray("boardOperations") ?: JSONArray()
            val ops = (0 until opArr.length()).mapNotNull { i ->
                val o = opArr.optJSONObject(i) ?: return@mapNotNull null
                val opType = BoardOpType.fromKey(o.optString("op"))
                val elemObj = o.optJSONObject("element")
                val elem = elemObj?.let { SmartboardElement.fromJsonObject(it) }
                val elId = o.optString("elementId").trim().ifBlank { elem?.id.orEmpty() }
                SmartboardOperation(op = opType, elementId = elId, element = elem)
            }
            if (segments.isEmpty() && ops.isEmpty()) return null

            val covArr = root.optJSONArray("coveredObjectives")
            val covered = if (covArr != null) {
                (0 until covArr.length()).mapNotNull { covArr.optString(it).trim().takeIf { s -> s.isNotEmpty() } }
            } else emptyList()

            val citArr = root.optJSONArray("sourceCitations")
            val citations = if (citArr != null) {
                (0 until citArr.length()).mapNotNull { citArr.optString(it).trim().takeIf { s -> s.isNotEmpty() } }
            } else emptyList()

            val action = TutorPedagogicalAction.fromKey(root.optString("action"))
            val inferredStage = inferStageFocus(action, root.optString("stageFocus"))
            val inferredExpr = inferTutorExpression(action, root.optString("tutorExpression"))
            val qType = TutorQuestionType.fromKey(root.optString("questionType"))
            val answerEval = StudentAnswerEvaluation.fromJsonObject(root.optJSONObject("answerEvaluation"))

            AutonomousTutorTurn(
                action = action,
                chosenStyle = AutonomousTeachingStyle.fromKey(root.optString("chosenStyle")),
                turnHeadline = root.optString("turnHeadline").trim(),
                segments = segments,
                boardOperations = ops,
                checkpointQuestion = root.optString("checkpointQuestion").trim(),
                checkpointHint = root.optString("checkpointHint").trim(),
                questionType = qType,
                answerEvaluation = answerEval,
                coveredObjectives = covered,
                weakConceptDetected = root.optString("weakConceptDetected").trim(),
                suggestNextTopic = root.optBoolean("suggestNextTopic", false),
                isInterruptAnswer = root.optBoolean("isInterruptAnswer", false),
                resumeAnchorNote = root.optString("resumeAnchorNote").trim(),
                sourceCitations = citations,
                stageFocus = inferredStage,
                tutorExpression = inferredExpr,
                recommended3DConcept = root.optString("recommended3DConcept").trim(),
                currentSubConcept = root.optString("currentSubConcept").trim(),
                nextSubConcept = root.optString("nextSubConcept").trim(),
                rollingSummary = root.optString("rollingSummary").trim()
            )
        }.getOrNull()
    }
}

data class CourseSyllabusTopic(
    val orderIndex: Int,
    val chapterTitle: String,
    val unitTitle: String,
    val topicTitle: String,
    val subConcepts: List<String>,
    val learningObjectives: List<String>,
    val prerequisites: List<String>,
    val sourceFileName: String,
    val startPage: Int,
    val endPage: Int
)

data class CourseSyllabusBlueprint(
    val courseTitle: String,
    val overview: String,
    val topics: List<CourseSyllabusTopic>
) {
    companion object {
        fun fromJson(raw: String): CourseSyllabusBlueprint? = runCatching {
            val root = JSONObject(extractJsonObject(raw))
            val arr = root.optJSONArray("topics") ?: JSONArray()
            val topics = (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val title = o.optString("topicTitle").trim()
                if (title.isBlank()) return@mapNotNull null
                CourseSyllabusTopic(
                    orderIndex = o.optInt("orderIndex", i),
                    chapterTitle = o.optString("chapterTitle").trim(),
                    unitTitle = o.optString("unitTitle").trim(),
                    topicTitle = title,
                    subConcepts = parseStringArray(o.optJSONArray("subConcepts")),
                    learningObjectives = parseStringArray(o.optJSONArray("learningObjectives")),
                    prerequisites = parseStringArray(o.optJSONArray("prerequisites")),
                    sourceFileName = o.optString("sourceFileName").trim(),
                    startPage = o.optInt("startPage", 1).coerceAtLeast(1),
                    endPage = o.optInt("endPage", o.optInt("startPage", 1)).coerceAtLeast(1)
                )
            }
            if (topics.isEmpty()) return null
            CourseSyllabusBlueprint(
                courseTitle = root.optString("courseTitle").trim(),
                overview = root.optString("overview").trim(),
                topics = topics
            )
        }.getOrNull()

        private fun parseStringArray(arr: JSONArray?): List<String> {
            if (arr == null) return emptyList()
            return (0 until arr.length()).mapNotNull { arr.optString(it).trim().takeIf { s -> s.isNotEmpty() } }
        }
    }
}

data class InterruptAnchor(
    val topicId: String,
    val topicTitle: String,
    val turnNumber: Int,
    val resumeNote: String,
    val savedBoardJson: String
) {
    fun toJsonObject(): JSONObject = JSONObject()
        .put("topicId", topicId)
        .put("topicTitle", topicTitle)
        .put("turnNumber", turnNumber)
        .put("resumeNote", resumeNote)
        .put("savedBoardJson", savedBoardJson)

    companion object {
        fun listToJson(stack: List<InterruptAnchor>): String {
            val arr = JSONArray()
            stack.forEach { a -> arr.put(a.toJsonObject()) }
            return arr.toString()
        }

        fun listFromJson(raw: String): List<InterruptAnchor> = runCatching {
            val trimmed = raw.trim()
            val arr = if (trimmed.startsWith("{")) {
                JSONObject(trimmed).optJSONArray("interrupts") ?: JSONArray()
            } else {
                JSONArray(trimmed)
            }
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val tid = o.optString("topicId").trim()
                if (tid.isEmpty()) return@mapNotNull null
                InterruptAnchor(
                    topicId = tid,
                    topicTitle = o.optString("topicTitle").trim(),
                    turnNumber = o.optInt("turnNumber", 0),
                    resumeNote = o.optString("resumeNote").trim(),
                    savedBoardJson = o.optString("savedBoardJson", "[]")
                )
            }
        }.getOrDefault(emptyList())
    }
}

/**
 * Full persistent TeachingSession state serialized backward-compatibly inside
 * `AutonomousTutorSessionEntity.interruptStackJson` (supports both legacy JSONArray
 * and full JSONObject envelope).
 */
data class AutonomousTeachingSessionEnvelope(
    val sessionId: String = "",
    val topicId: String = "",
    val interruptStack: List<InterruptAnchor> = emptyList(),
    val completedObjectives: List<String> = emptyList(),
    val remainingObjectives: List<String> = emptyList(),
    val currentSubConcept: String = "",
    val stageIndex: Int = 0,
    val lastBoardElementId: String = "",
    val lastExplanationPoint: String = "",
    val rollingContextSummary: String = "",
    val qaHistory: List<StudentAnswerEvaluation> = emptyList(),
    val askedQuestionsHistory: List<String> = emptyList(),
    val reteachAttemptsByConcept: Map<String, Int> = emptyMap(),
    val teachingState: AutonomousTeachingState = AutonomousTeachingState.IDLE,
    val resumePointNote: String = "",
    val checkpointQuestion: String = "",
    val checkpointHint: String = "",
    val questionType: TutorQuestionType = TutorQuestionType.QUICK_CHECK,
    val currentHeadline: String = "",
    val isAutopilotEnabled: Boolean = true,
    val isVoiceAutoListenEnabled: Boolean = true,
    val preparationPlan: LessonPreparationPlan = LessonPreparationPlan(),
    val classroomBoards: List<ClassroomBoard> = emptyList(),
    val activeBoardId: String = "",
    val activeSegmentIndexSaved: Int = 0,
    val showProfessorInBoard: Boolean = true,
    val professorDockSide: ProfessorDockSide = ProfessorDockSide.RIGHT,
    val previousBoardIdBeforeQuiz: String = "",
    val inBoardQuiz: MultiQuestionQuizState = MultiQuestionQuizState()
) {
    fun toJsonString(): String {
        val interruptsArr = JSONArray()
        interruptStack.forEach { interruptsArr.put(it.toJsonObject()) }

        val compArr = JSONArray()
        completedObjectives.forEach { compArr.put(it) }

        val remArr = JSONArray()
        remainingObjectives.forEach { remArr.put(it) }

        val qaArr = JSONArray()
        qaHistory.takeLast(12).forEach { qaArr.put(it.toJsonObject()) }

        val askedArr = JSONArray()
        askedQuestionsHistory.takeLast(15).forEach { askedArr.put(it) }

        val reteachObj = JSONObject()
        reteachAttemptsByConcept.forEach { (k, v) -> reteachObj.put(k, v) }

        return JSONObject()
            .put("sessionId", sessionId)
            .put("topicId", topicId)
            .put("interrupts", interruptsArr)
            .put("completedObjectives", compArr)
            .put("remainingObjectives", remArr)
            .put("currentSubConcept", currentSubConcept)
            .put("stageIndex", stageIndex)
            .put("lastBoardElementId", lastBoardElementId)
            .put("lastExplanationPoint", lastExplanationPoint)
            .put("rollingContextSummary", rollingContextSummary)
            .put("qaHistory", qaArr)
            .put("askedQuestionsHistory", askedArr)
            .put("reteachAttemptsByConcept", reteachObj)
            .put("teachingState", teachingState.key)
            .put("resumePointNote", resumePointNote)
            .put("checkpointQuestion", checkpointQuestion)
            .put("checkpointHint", checkpointHint)
            .put("questionType", questionType.key)
            .put("currentHeadline", currentHeadline)
            .put("isAutopilotEnabled", isAutopilotEnabled)
            .put("isVoiceAutoListenEnabled", isVoiceAutoListenEnabled)
            .put("preparationPlan", preparationPlan.toJsonObject())
            .put("classroomBoards", ClassroomBoard.listToJsonArray(classroomBoards))
            .put("activeBoardId", activeBoardId)
            .put("activeSegmentIndexSaved", activeSegmentIndexSaved)
            .put("showProfessorInBoard", showProfessorInBoard)
            .put("professorDockSide", professorDockSide.key)
            .put("previousBoardIdBeforeQuiz", previousBoardIdBeforeQuiz)
            .put("inBoardQuiz", inBoardQuiz.toJsonObject())
            .toString()
    }

    companion object {
        fun fromJsonString(raw: String): AutonomousTeachingSessionEnvelope = runCatching {
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("[")) {
                return AutonomousTeachingSessionEnvelope(
                    interruptStack = InterruptAnchor.listFromJson(trimmed)
                )
            }
            val root = JSONObject(trimmed)
            val interrupts = InterruptAnchor.listFromJson(trimmed)

            fun parseStrList(key: String): List<String> {
                val arr = root.optJSONArray(key) ?: return emptyList()
                return (0 until arr.length()).mapNotNull { arr.optString(it).trim().takeIf { s -> s.isNotEmpty() } }
            }

            val qaArr = root.optJSONArray("qaHistory")
            val qaList = if (qaArr != null) {
                (0 until qaArr.length()).mapNotNull { idx ->
                    StudentAnswerEvaluation.fromJsonObject(qaArr.optJSONObject(idx))
                }
            } else emptyList()

            val reteachObj = root.optJSONObject("reteachAttemptsByConcept")
            val reteachMap = mutableMapOf<String, Int>()
            if (reteachObj != null) {
                val keys = reteachObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    reteachMap[k] = reteachObj.optInt(k, 0)
                }
            }

            AutonomousTeachingSessionEnvelope(
                sessionId = root.optString("sessionId"),
                topicId = root.optString("topicId"),
                interruptStack = interrupts,
                completedObjectives = parseStrList("completedObjectives"),
                remainingObjectives = parseStrList("remainingObjectives"),
                currentSubConcept = root.optString("currentSubConcept"),
                stageIndex = root.optInt("stageIndex", 0),
                lastBoardElementId = root.optString("lastBoardElementId"),
                lastExplanationPoint = root.optString("lastExplanationPoint"),
                rollingContextSummary = root.optString("rollingContextSummary"),
                qaHistory = qaList,
                askedQuestionsHistory = parseStrList("askedQuestionsHistory"),
                reteachAttemptsByConcept = reteachMap,
                teachingState = AutonomousTeachingState.fromKey(root.optString("teachingState")),
                resumePointNote = root.optString("resumePointNote"),
                checkpointQuestion = root.optString("checkpointQuestion"),
                checkpointHint = root.optString("checkpointHint"),
                questionType = TutorQuestionType.fromKey(root.optString("questionType")),
                currentHeadline = root.optString("currentHeadline"),
                isAutopilotEnabled = root.optBoolean("isAutopilotEnabled", true),
                isVoiceAutoListenEnabled = root.optBoolean("isVoiceAutoListenEnabled", true),
                preparationPlan = LessonPreparationPlan.fromJsonObject(root.optJSONObject("preparationPlan")),
                classroomBoards = ClassroomBoard.listFromJsonArray(root.optJSONArray("classroomBoards")),
                activeBoardId = root.optString("activeBoardId"),
                activeSegmentIndexSaved = root.optInt("activeSegmentIndexSaved", 0),
                showProfessorInBoard = root.optBoolean("showProfessorInBoard", true),
                professorDockSide = ProfessorDockSide.fromKey(root.optString("professorDockSide")),
                previousBoardIdBeforeQuiz = root.optString("previousBoardIdBeforeQuiz"),
                inBoardQuiz = MultiQuestionQuizState.fromJsonObject(root.optJSONObject("inBoardQuiz"))
            )
        }.getOrDefault(AutonomousTeachingSessionEnvelope())
    }
}
