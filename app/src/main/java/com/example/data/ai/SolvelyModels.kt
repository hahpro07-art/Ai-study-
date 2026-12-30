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
        promptDirective = "Build a clear mental picture with short sentences. Use a familiar analogy only if it helps, and point out its limit. Keep essential terms."
    ),
    DETAILED_ACADEMIC(
        key = "DETAILED_ACADEMIC",
        arLabel = "أكاديمي تفصيلي",
        enLabel = "Detailed Academic",
        promptDirective = "Give precise definitions, then the governing principle, cause, mechanism and result. Explain conditions, exceptions, quantitative relationships and a supported application."
    ),
    STEP_BY_STEP(
        key = "STEP_BY_STEP",
        arLabel = "خطوة بخطوة",
        enLabel = "Step-by-Step",
        promptDirective = "Use numbered steps. At each transition connect the action, why it works, and the resulting change. Include a verifiable checkpoint for problems."
    ),
    EXAM_FOCUSED(
        key = "EXAM_FOCUSED",
        arLabel = "مركّز للامتحان",
        enLabel = "Exam-Focused",
        promptDirective = "Focus on decisive keywords, numbers, contrast pairs and one or two source-supported misconceptions. Use a memory cue only when useful. Do not predict exam questions."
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
        fun fromJson(raw: String): HomeworkSolutionData? {
            val cleaned = extractJsonObject(raw)
            val viaOrgJson = runCatching {
                val root = JSONObject(cleaned)
                val stepsArr = root.optJSONArray("steps") ?: JSONArray()
                val steps = (0 until stepsArr.length()).mapNotNull { i ->
                    val o = stepsArr.optJSONObject(i) ?: return@mapNotNull null
                    val title = o.optString("title").orEmpty().trim()
                    val explRaw = o.optString("explanation").orEmpty().trim()
                    val expl = if (explRaw.isNotEmpty()) explRaw else o.optString("reasoning").orEmpty().trim()
                    if (title.isEmpty() && expl.isEmpty()) return@mapNotNull null
                    HomeworkStep(
                        stepNumber = o.optInt("stepNumber", i + 1).coerceAtLeast(1),
                        title = title.ifBlank { "Step ${i + 1}" },
                        equation = com.example.domain.text.MathExpressionParser.normalizeForMathAst(
                            o.optString("equation").orEmpty().trim()
                        ),
                        explanation = expl
                    )
                }
                val finalAns = com.example.domain.text.MathExpressionParser.normalizeForMathAst(
                    root.optString("finalAnswer").orEmpty().trim()
                )
                if (steps.isEmpty() && finalAns.isEmpty()) return@runCatching null

                val detSubj = root.optString("detectedSubject").orEmpty().trim()
                val tagSubj = root.optString("subjectTag").orEmpty().trim()
                val subject = when {
                    detSubj.isNotEmpty() -> detSubj
                    tagSubj.isNotEmpty() -> tagSubj
                    else -> "General"
                }
                val directPrims = root.optJSONArray("visualPrimitives")
                val nestedScenePrims = root.optJSONObject("diagramScene")?.optJSONArray("primitives")

                HomeworkSolutionData(
                    detectedSubject = subject,
                    recognizedProblem = com.example.domain.text.MathExpressionParser.normalizeForMathAst(
                        root.optString("recognizedProblem").orEmpty().trim()
                    ),
                    conceptSummary = root.optString("conceptSummary").orEmpty().trim(),
                    keyFormula = com.example.domain.text.MathExpressionParser.normalizeForMathAst(
                        root.optString("keyFormula").orEmpty().trim()
                    ),
                    steps = steps,
                    finalAnswer = finalAns,
                    alternativeMethod = root.optString("alternativeMethod").orEmpty().trim(),
                    visualPrimitives = parsePrimitivesArray(directPrims ?: nestedScenePrims)
                )
            }.getOrNull()

            if (viaOrgJson != null) return viaOrgJson

            // Fallback lightweight parser when running inside local JVM unit tests where android.jar stubs org.json.JSONObject
            return parseFallbackWithoutOrgJson(cleaned)
        }

        private fun parseFallbackWithoutOrgJson(cleaned: String): HomeworkSolutionData? = runCatching {
            fun strField(src: String, key: String): String =
                Regex("\"$key\"\\s*:\\s*\"([^\"]*)\"").find(src)?.groupValues?.getOrNull(1)?.trim().orEmpty()

            val finalAns = strField(cleaned, "finalAnswer")
            val subject = strField(cleaned, "detectedSubject")
                .ifBlank { strField(cleaned, "subjectTag") }
                .ifBlank { "General" }
            val stepMatches = Regex("\\{[^{}]*\"title\"\\s*:\\s*\"([^\"]*)\"[^{}]*\\}").findAll(cleaned).toList()
            val steps = stepMatches.mapIndexed { idx, m ->
                val block = m.value
                val num = Regex("\"stepNumber\"\\s*:\\s*(\\d+)").find(block)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: (idx + 1)
                val title = strField(block, "title").ifBlank { "Step ${idx + 1}" }
                val eq = strField(block, "equation")
                val expl = strField(block, "explanation").ifBlank { strField(block, "reasoning") }
                HomeworkStep(stepNumber = num, title = title, equation = eq, explanation = expl)
            }
            if (steps.isEmpty() && finalAns.isEmpty()) return null

            val ptMatches = Regex("\\{\\s*\"x\"\\s*:\\s*([0-9.]+)\\s*,\\s*\"y\"\\s*:\\s*([0-9.]+)\\s*\\}").findAll(cleaned).toList()
            val points = ptMatches.mapNotNull { pm ->
                val x = pm.groupValues.getOrNull(1)?.toFloatOrNull() ?: return@mapNotNull null
                val y = pm.groupValues.getOrNull(2)?.toFloatOrNull() ?: return@mapNotNull null
                DrawingPoint(x = x, y = y)
            }
            val primTypeMatch = Regex("\"primitives\"\\s*:\\s*\\[\\s*\\{[^{}]*\"type\"\\s*:\\s*\"([^\"]+)\"").find(cleaned)
            val visualPrims = if (primTypeMatch != null) {
                val pType = DrawingPrimitiveType.fromRaw(primTypeMatch.groupValues[1])
                listOf(
                    WhiteboardDrawingPrimitive(
                        type = pType,
                        x1 = points.getOrNull(0)?.x ?: 0.12f,
                        y1 = points.getOrNull(0)?.y ?: 0.5f,
                        x2 = points.getOrNull(1)?.x ?: 0.88f,
                        y2 = points.getOrNull(1)?.y ?: 0.5f,
                        points = points
                    )
                )
            } else emptyList()

            HomeworkSolutionData(
                detectedSubject = subject,
                recognizedProblem = strField(cleaned, "recognizedProblem"),
                conceptSummary = strField(cleaned, "conceptSummary"),
                keyFormula = strField(cleaned, "keyFormula"),
                steps = steps,
                finalAnswer = finalAns,
                alternativeMethod = strField(cleaned, "alternativeMethod"),
                visualPrimitives = visualPrims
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

