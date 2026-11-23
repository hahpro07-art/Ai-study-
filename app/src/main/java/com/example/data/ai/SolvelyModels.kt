package com.example.data.ai

import org.json.JSONArray
import org.json.JSONObject

enum class TutorTeachingStyle(
    val key: String,
    val arLabel: String,
    val enLabel: String,
    val promptDirective: String
) {
    SIMPLE(
        key = "SIMPLE",
        arLabel = "شرح مبسّط",
        enLabel = "Simple",
        promptDirective = "Use simple, intuitive everyday language, short sentences, clear analogies, and avoid unnecessary jargon."
    ),
    DETAILED_ACADEMIC(
        key = "DETAILED_ACADEMIC",
        arLabel = "أكاديمي تفصيلي",
        enLabel = "Detailed Academic",
        promptDirective = "Give a thorough university-level academic explanation with formal definitions, theoretical grounding, and precise scientific terminology."
    ),
    STEP_BY_STEP(
        key = "STEP_BY_STEP",
        arLabel = "خطوة بخطوة",
        enLabel = "Step-by-Step",
        promptDirective = "Break the explanation into clear numbered steps, verifying understanding with a small hint or guiding question before jumping to conclusions."
    ),
    EXAM_FOCUSED(
        key = "EXAM_FOCUSED",
        arLabel = "مركّز للامتحان",
        enLabel = "Exam-Focused",
        promptDirective = "Focus on high-yield exam points, common traps/misconceptions, memory hooks, key formulas, and concise scoring keywords."
    )
}

enum class HomeworkSubjectTag(
    val key: String,
    val arLabel: String,
    val enLabel: String
) {
    GENERAL("GENERAL", "عام", "General"),
    MATH("MATH", "رياضيات", "Math"),
    PHYSICS("PHYSICS", "فيزياء", "Physics"),
    CHEMISTRY("CHEMISTRY", "كيمياء", "Chemistry"),
    BIOLOGY("BIOLOGY", "أحياء", "Biology")
}

enum class ExamDifficulty(
    val key: String,
    val arLabel: String,
    val enLabel: String
) {
    EASY("EASY", "سهل", "Easy"),
    MEDIUM("MEDIUM", "متوسط", "Medium"),
    HARD("HARD", "صعب", "Hard")
}

enum class ExamFeedbackMode {
    END_OF_EXAM,
    IMMEDIATE
}

data class HomeworkStep(
    val stepNumber: Int,
    val title: String,
    val equation: String = "",
    val explanation: String
) {
    val reasoning: String get() = explanation
}

data class HomeworkSolutionData(
    val detectedSubject: String,
    val recognizedProblem: String,
    val conceptSummary: String,
    val keyFormula: String = "",
    val steps: List<HomeworkStep>,
    val finalAnswer: String,
    val alternativeMethod: String = "",
    val visualPrimitives: List<WhiteboardDrawingPrimitive> = emptyList()
) {
    val diagramScene: WhiteboardCanvasScene?
        get() = if (visualPrimitives.isNotEmpty()) {
            WhiteboardCanvasScene(
                sceneKind = "SOLVER",
                caption = keyFormula.ifBlank { detectedSubject },
                primitives = visualPrimitives
            )
        } else null

    fun toJsonString(): String {
        val stepsArr = JSONArray()
        steps.forEach { s ->
            stepsArr.put(
                JSONObject()
                    .put("stepNumber", s.stepNumber)
                    .put("title", s.title)
                    .put("equation", s.equation)
                    .put("explanation", s.explanation)
            )
        }
        val primArr = JSONArray()
        visualPrimitives.forEach { p ->
            val ptsArr = JSONArray()
            p.points.forEach { pt ->
                ptsArr.put(JSONObject().put("x", pt.x.toDouble()).put("y", pt.y.toDouble()))
            }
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
        return JSONObject()
            .put("detectedSubject", detectedSubject)
            .put("recognizedProblem", recognizedProblem)
            .put("conceptSummary", conceptSummary)
            .put("keyFormula", keyFormula)
            .put("steps", stepsArr)
            .put("finalAnswer", finalAnswer)
            .put("alternativeMethod", alternativeMethod)
            .put("visualPrimitives", primArr)
            .toString()
    }

    companion object {
        fun fromJson(raw: String): HomeworkSolutionData? = runCatching {
            val cleaned = extractJsonObject(raw)
            val root = JSONObject(cleaned)
            val stepsArr = root.optJSONArray("steps") ?: JSONArray()
            val steps = (0 until stepsArr.length()).mapNotNull { i ->
                val o = stepsArr.optJSONObject(i) ?: return@mapNotNull null
                val title = o.optString("title").trim()
                val expl = o.optString("explanation").ifBlank { o.optString("reasoning") }.trim()
                if (title.isEmpty() && expl.isEmpty()) return@mapNotNull null
                HomeworkStep(
                    stepNumber = o.optInt("stepNumber", i + 1).coerceAtLeast(1),
                    title = title.ifBlank { "Step ${i + 1}" },
                    equation = o.optString("equation").trim(),
                    explanation = expl
                )
            }
            val finalAns = root.optString("finalAnswer").trim()
            if (steps.isEmpty() && finalAns.isEmpty()) return null

            HomeworkSolutionData(
                detectedSubject = root.optString("detectedSubject", "General").trim(),
                recognizedProblem = root.optString("recognizedProblem").trim(),
                conceptSummary = root.optString("conceptSummary").trim(),
                keyFormula = root.optString("keyFormula").trim(),
                steps = steps,
                finalAnswer = finalAns,
                alternativeMethod = root.optString("alternativeMethod").trim(),
                visualPrimitives = parsePrimitivesArray(root.optJSONArray("visualPrimitives"))
            )
        }.getOrNull()
    }
}

data class HomeworkFollowUpTurn(
    val isUser: Boolean,
    val text: String
) {
    companion object {
        fun listFromJson(raw: String): List<HomeworkFollowUpTurn> = runCatching {
            val arr = JSONArray(raw)
            val result = mutableListOf<HomeworkFollowUpTurn>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (o.has("text")) {
                    val t = o.optString("text").trim()
                    if (t.isNotEmpty()) {
                        result += HomeworkFollowUpTurn(
                            isUser = o.optBoolean("isUser", true),
                            text = t
                        )
                    }
                } else {
                    val q = o.optString("q").trim()
                    val a = o.optString("a").trim()
                    if (q.isNotEmpty()) result += HomeworkFollowUpTurn(isUser = true, text = q)
                    if (a.isNotEmpty()) result += HomeworkFollowUpTurn(isUser = false, text = a)
                }
            }
            result
        }.getOrDefault(emptyList())

        fun listToJson(turns: List<HomeworkFollowUpTurn>): String {
            val arr = JSONArray()
            turns.forEach { t ->
                arr.put(JSONObject().put("isUser", t.isUser).put("text", t.text))
            }
            return arr.toString()
        }
    }
}

