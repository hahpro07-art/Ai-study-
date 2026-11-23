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
    val checkpointQuestion: WhiteboardQuestion? = null,
    val fileName: String = "",
    val pageNumber: Int = 1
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

                WhiteboardSlide(
                    slideNumber = obj.optInt("slideNumber", idx + 1).coerceAtLeast(1),
                    title = title.ifBlank { "Board ${idx + 1}" },
                    spokenScript = script,
                    boardItems = items,
                    diagramLinks = links,
                    checkpointQuestion = question,
                    fileName = obj.optString("fileName").trim(),
                    pageNumber = obj.optInt("pageNumber", 1).coerceAtLeast(1)
                )
            }
            if (slides.isEmpty()) return null

            WhiteboardLesson(
                lessonTitle = root.optString("lessonTitle").trim().ifBlank { slides.first().title },
                professorIntro = root.optString("professorIntro").trim(),
                slides = slides,
                summaryTakeaway = root.optString("summaryTakeaway").trim()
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

            ProfessorFeedbackResponse(
                verdict = ProfessorVerdict.fromRaw(root.optString("verdict")),
                spokenReply = spoken,
                boardAdditions = additions,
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

private fun extractJsonObject(raw: String): String {
    val trimmed = raw.trim()
        .removePrefix("```json")
        .removePrefix("```")
        .removeSuffix("```")
        .trim()
    val start = trimmed.indexOf('{')
    val end = trimmed.lastIndexOf('}')
    return if (start >= 0 && end > start) trimmed.substring(start, end + 1) else trimmed
}
