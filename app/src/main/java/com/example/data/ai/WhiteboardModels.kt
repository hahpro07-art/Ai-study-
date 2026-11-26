package com.example.data.ai

import org.json.JSONArray
import org.json.JSONObject

enum class ChalkColorRole {
    CHALK_WHITE,
    CHALK_YELLOW,
    CHALK_CYAN,
    CHALK_GREEN,
    CHALK_CORAL;

    companion object {
        fun fromRaw(raw: String?): ChalkColorRole =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: CHALK_WHITE
    }
}

enum class BoardItemKind {
    HEADING,
    BULLET,
    FORMULA,
    CALLOUT,
    STEP,
    PROFESSOR_NOTE;

    companion object {
        fun fromRaw(raw: String?): BoardItemKind =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: BULLET
    }
}

enum class DrawingPrimitiveType {
    AXES,
    CURVE,
    LINE,
    ARROW,
    RECT,
    CIRCLE,
    ELLIPSE,
    TRIANGLE,
    LABEL;

    companion object {
        fun fromRaw(raw: String?): DrawingPrimitiveType =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: LINE
    }
}

data class DrawingPoint(
    val x: Float,
    val y: Float
)

data class WhiteboardDrawingPrimitive(
    val type: DrawingPrimitiveType,
    val x1: Float = 0.1f,
    val y1: Float = 0.5f,
    val x2: Float = 0.9f,
    val y2: Float = 0.5f,
    val radius: Float = 0.12f,
    val points: List<DrawingPoint> = emptyList(),
    val label: String = "",
    val subLabel: String = "",
    val colorRole: ChalkColorRole = ChalkColorRole.CHALK_WHITE,
    val dashed: Boolean = false,
    val filled: Boolean = false
)

data class WhiteboardCanvasScene(
    val sceneKind: String = "DIAGRAM",
    val caption: String = "",
    val primitives: List<WhiteboardDrawingPrimitive> = emptyList()
)

data class WhiteboardBoardItem(
    val kind: BoardItemKind,
    val text: String,
    val subtext: String = "",
    val colorRole: ChalkColorRole = ChalkColorRole.CHALK_WHITE
)

data class WhiteboardDiagramLink(
    val fromLabel: String,
    val toLabel: String,
    val relation: String = ""
)

data class WhiteboardQuestion(
    val prompt: String,
    val quickOptions: List<String> = emptyList(),
    val expectedKeyPoints: String = "",
    val hint: String = "",
    val difficulty: String = "MEDIUM"
)

data class WhiteboardSlide(
    val slideNumber: Int,
    val title: String,
    val spokenScript: String,
    val boardItems: List<WhiteboardBoardItem>,
    val diagramLinks: List<WhiteboardDiagramLink> = emptyList(),
    val canvasScene: WhiteboardCanvasScene? = null,
    val checkpointQuestion: WhiteboardQuestion? = null,
    val fileName: String = "",
    val pageNumber: Int = 1,
    val motionScenes: List<MotionScene> = emptyList()
)

data class WhiteboardLesson(
    val lessonTitle: String,
    val professorIntro: String,
    val slides: List<WhiteboardSlide>,
    val summaryTakeaway: String = ""
) {
    companion object {
        fun fromJson(raw: String): WhiteboardLesson? = runCatching {
            val cleaned = extractJsonObject(raw)
            val root = JSONObject(cleaned)
            val slidesArr = root.optJSONArray("slides") ?: JSONArray()
            val slides = (0 until slidesArr.length()).mapNotNull { idx ->
                val obj = slidesArr.optJSONObject(idx) ?: return@mapNotNull null
                val title = obj.optString("title").trim()
                val script = obj.optString("spokenScript").trim()
                if (title.isEmpty() && script.isEmpty()) return@mapNotNull null

                val itemsArr = obj.optJSONArray("boardItems") ?: JSONArray()
                val items = (0 until itemsArr.length()).mapNotNull { j ->
                    val itemObj = itemsArr.optJSONObject(j) ?: return@mapNotNull null
                    val text = itemObj.optString("text").trim()
                    if (text.isEmpty()) return@mapNotNull null
                    WhiteboardBoardItem(
                        kind = BoardItemKind.fromRaw(itemObj.optString("kind")),
                        text = text,
                        subtext = itemObj.optString("subtext").trim(),
                        colorRole = ChalkColorRole.fromRaw(itemObj.optString("colorRole"))
                    )
                }

                val linksArr = obj.optJSONArray("diagramLinks") ?: JSONArray()
                val links = (0 until linksArr.length()).mapNotNull { j ->
                    val linkObj = linksArr.optJSONObject(j) ?: return@mapNotNull null
                    val from = linkObj.optString("fromLabel").trim()
                    val to = linkObj.optString("toLabel").trim()
                    if (from.isEmpty() || to.isEmpty()) return@mapNotNull null
                    WhiteboardDiagramLink(
                        fromLabel = from,
                        toLabel = to,
                        relation = linkObj.optString("relation").trim()
                    )
                }

                val sceneObj = obj.optJSONObject("canvasScene")
                val canvasScene = sceneObj?.let { parseCanvasScene(it) }

                val qObj = obj.optJSONObject("checkpointQuestion")
                val question = if (qObj != null && qObj.optString("prompt").isNotBlank()) {
                    val optArr = qObj.optJSONArray("quickOptions") ?: JSONArray()
                    val options = (0 until optArr.length())
                        .map { optArr.optString(it).trim() }
                        .filter { it.isNotEmpty() }
                    WhiteboardQuestion(
                        prompt = qObj.optString("prompt").trim(),
                        quickOptions = options,
                        expectedKeyPoints = qObj.optString("expectedKeyPoints").trim(),
                        hint = qObj.optString("hint").trim(),
                        difficulty = qObj.optString("difficulty", "MEDIUM").trim()
                    )
                } else null

                val motionScenes = MotionScene.listFromJson(obj.optJSONArray("motionScenes"))

                WhiteboardSlide(
                    slideNumber = obj.optInt("slideNumber", idx + 1).coerceAtLeast(1),
                    title = title.ifBlank { "Board ${idx + 1}" },
                    spokenScript = script,
                    boardItems = items,
                    diagramLinks = links,
                    canvasScene = canvasScene,
                    checkpointQuestion = question,
                    fileName = obj.optString("fileName").trim(),
                    pageNumber = obj.optInt("pageNumber", 1).coerceAtLeast(1),
                    motionScenes = motionScenes
                )
            }
            if (slides.isEmpty()) return null

            WhiteboardLesson(
                lessonTitle = root.optString("lessonTitle").trim().ifBlank { slides.first().title },
                professorIntro = root.optString("professorIntro").trim(),
                slides = slides,
                summaryTakeaway = root.optString("summaryTakeaway").trim()
            )
        }.getOrNull() ?: parseFallbackWithoutOrgJson(raw)

        private fun parseFallbackWithoutOrgJson(raw: String): WhiteboardLesson? = runCatching {
            val cleaned = extractJsonObject(raw)
            fun strField(src: String, key: String): String =
                Regex("\"$key\"\\s*:\\s*\"([^\"]*)\"").find(src)?.groupValues?.getOrNull(1)?.trim().orEmpty()

            val lessonTitle = strField(cleaned, "lessonTitle").ifBlank { "Lecture" }
            val intro = strField(cleaned, "professorIntro")
            val takeaway = strField(cleaned, "summaryTakeaway")
            val slideTitle = strField(cleaned, "title").ifBlank { "Board 1" }
            val spokenScript = strField(cleaned, "spokenScript")
            if (spokenScript.isBlank() && slideTitle.isBlank()) return null

            val sceneBlocks = Regex("\\{\\s*\"id\"\\s*:\\s*\"([^\"]+)\"[\\s\\S]*?\"callouts\"\\s*:\\s*\\[[\\s\\S]*?\\]\\s*\\}")
                .findAll(cleaned)
                .toList()
            val parsedScenes = sceneBlocks.mapIndexed { idx, match ->
                val block = match.value
                val start = Regex("\"startFraction\"\\s*:\\s*([0-9.]+)").find(block)?.groupValues?.getOrNull(1)?.toFloatOrNull() ?: 0f
                val end = Regex("\"endFraction\"\\s*:\\s*([0-9.]+)").find(block)?.groupValues?.getOrNull(1)?.toFloatOrNull() ?: 1f
                val calloutMatches = Regex("\\{\\s*\"text\"\\s*:\\s*\"([^\"]+)\"\\s*,\\s*\"x\"\\s*:\\s*([0-9.]+)\\s*,\\s*\"y\"\\s*:\\s*([0-9.]+)\\s*,\\s*\"color\"\\s*:\\s*\"([^\"]+)\"\\s*\\}")
                    .findAll(block)
                    .map { cm ->
                        MotionCallout(
                            text = cm.groupValues[1].take(42),
                            x = (cm.groupValues[2].toFloatOrNull() ?: 0.5f).coerceIn(0.04f, 0.92f),
                            y = (cm.groupValues[3].toFloatOrNull() ?: 0.72f).coerceIn(0.12f, 0.90f),
                            color = cm.groupValues[4].uppercase()
                        )
                    }.toList()

                MotionScene(
                    id = strField(block, "id").ifBlank { "motion_scene_${idx + 1}" },
                    title = strField(block, "title"),
                    caption = strField(block, "caption"),
                    narration = strField(block, "narration"),
                    visualKind = MotionVisualKind.fromRaw(strField(block, "visualKind")),
                    highlightText = strField(block, "highlightText"),
                    startFraction = start.coerceIn(0f, 0.99f),
                    endFraction = end.coerceIn(start + 0.01f, 1f),
                    callouts = calloutMatches.take(5)
                )
            }

            WhiteboardLesson(
                lessonTitle = lessonTitle,
                professorIntro = intro,
                slides = listOf(
                    WhiteboardSlide(
                        slideNumber = 1,
                        title = slideTitle,
                        spokenScript = spokenScript,
                        boardItems = emptyList(),
                        fileName = strField(cleaned, "fileName"),
                        pageNumber = Regex("\"pageNumber\"\\s*:\\s*(\\d+)").find(cleaned)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 1,
                        motionScenes = parsedScenes
                    )
                ),
                summaryTakeaway = takeaway
            )
        }.getOrNull()
    }
}

enum class ProfessorVerdict {
    CORRECT,
    PARTIAL,
    NEEDS_CORRECTION,
    QUESTION_ANSWERED;

    companion object {
        fun fromRaw(raw: String?): ProfessorVerdict =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: QUESTION_ANSWERED
    }
}

data class ProfessorFeedbackResponse(
    val verdict: ProfessorVerdict,
    val spokenReply: String,
    val boardAdditions: List<WhiteboardBoardItem> = emptyList(),
    val drawingAdditions: List<WhiteboardDrawingPrimitive> = emptyList(),
    val followUpQuestion: String = "",
    val readyToAdvance: Boolean = true,
    val fileName: String = "",
    val pageNumber: Int = 1
) {
    companion object {
        fun fromJson(raw: String): ProfessorFeedbackResponse? = runCatching {
            val cleaned = extractJsonObject(raw)
            val root = JSONObject(cleaned)
            val spoken = root.optString("spokenReply").trim()
            if (spoken.isEmpty()) return null

            val addArr = root.optJSONArray("boardAdditions") ?: JSONArray()
            val additions = (0 until addArr.length()).mapNotNull { i ->
                val obj = addArr.optJSONObject(i) ?: return@mapNotNull null
                val text = obj.optString("text").trim()
                if (text.isEmpty()) return@mapNotNull null
                WhiteboardBoardItem(
                    kind = BoardItemKind.fromRaw(obj.optString("kind", "PROFESSOR_NOTE")),
                    text = text,
                    subtext = obj.optString("subtext").trim(),
                    colorRole = ChalkColorRole.fromRaw(obj.optString("colorRole", "CHALK_GREEN"))
                )
            }

            val drawArr = root.optJSONArray("drawingAdditions") ?: JSONArray()
            val drawAdditions = parsePrimitivesArray(drawArr)

            ProfessorFeedbackResponse(
                verdict = ProfessorVerdict.fromRaw(root.optString("verdict")),
                spokenReply = spoken,
                boardAdditions = additions,
                drawingAdditions = drawAdditions,
                followUpQuestion = root.optString("followUpQuestion").trim(),
                readyToAdvance = root.optBoolean("readyToAdvance", true),
                fileName = root.optString("fileName").trim(),
                pageNumber = root.optInt("pageNumber", 1).coerceAtLeast(1)
            )
        }.getOrNull()
    }
}

data class WhiteboardInteractionEntry(
    val id: String,
    val studentInput: String,
    val isStudentQuestion: Boolean,
    val feedback: ProfessorFeedbackResponse
)

internal fun parseCanvasScene(obj: JSONObject): WhiteboardCanvasScene? {
    val prims = parsePrimitivesArray(obj.optJSONArray("primitives"))
    if (prims.isEmpty()) return null
    return WhiteboardCanvasScene(
        sceneKind = obj.optString("sceneKind", "DIAGRAM").trim(),
        caption = obj.optString("caption").trim(),
        primitives = prims
    )
}

internal fun parsePrimitivesArray(arr: JSONArray?): List<WhiteboardDrawingPrimitive> {
    if (arr == null) return emptyList()
    return (0 until arr.length()).mapNotNull { i ->
        val p = arr.optJSONObject(i) ?: return@mapNotNull null
        val type = DrawingPrimitiveType.fromRaw(p.optString("type"))
        val ptsArr = p.optJSONArray("points")
        val pts = if (ptsArr != null) {
            (0 until ptsArr.length()).mapNotNull { j ->
                val ptObj = ptsArr.optJSONObject(j)
                if (ptObj != null) {
                    DrawingPoint(
                        x = ptObj.optDouble("x", 0.5).toFloat().coerceIn(0.02f, 0.98f),
                        y = ptObj.optDouble("y", 0.5).toFloat().coerceIn(0.02f, 0.98f)
                    )
                } else {
                    val pair = ptsArr.optJSONArray(j)
                    if (pair != null && pair.length() >= 2) {
                        DrawingPoint(
                            x = pair.optDouble(0, 0.5).toFloat().coerceIn(0.02f, 0.98f),
                            y = pair.optDouble(1, 0.5).toFloat().coerceIn(0.02f, 0.98f)
                        )
                    } else null
                }
            }
        } else emptyList()

        val fallbackX1 = pts.getOrNull(0)?.x?.toDouble() ?: 0.12
        val fallbackY1 = pts.getOrNull(0)?.y?.toDouble() ?: 0.5
        val fallbackX2 = pts.getOrNull(1)?.x?.toDouble() ?: 0.88
        val fallbackY2 = pts.getOrNull(1)?.y?.toDouble() ?: 0.5

        WhiteboardDrawingPrimitive(
            type = type,
            x1 = p.optDouble("x1", fallbackX1).toFloat().coerceIn(0.02f, 0.98f),
            y1 = p.optDouble("y1", fallbackY1).toFloat().coerceIn(0.02f, 0.98f),
            x2 = p.optDouble("x2", fallbackX2).toFloat().coerceIn(0.02f, 0.98f),
            y2 = p.optDouble("y2", fallbackY2).toFloat().coerceIn(0.02f, 0.98f),
            radius = p.optDouble("radius", 0.12).toFloat().coerceIn(0.03f, 0.44f),
            points = pts,
            label = p.optString("label").trim(),
            subLabel = p.optString("subLabel").trim(),
            colorRole = ChalkColorRole.fromRaw(p.optString("colorRole", "CHALK_CYAN")),
            dashed = p.optBoolean("dashed", false),
            filled = p.optBoolean("filled", false)
        )
    }
}

internal fun extractJsonObject(raw: String): String {
    val trimmed = raw.trim()
        .removePrefix("```json")
        .removePrefix("```")
        .removeSuffix("```")
        .trim()
    val start = trimmed.indexOf('{')
    val end = trimmed.lastIndexOf('}')
    return if (start >= 0 && end > start) trimmed.substring(start, end + 1) else trimmed
}
