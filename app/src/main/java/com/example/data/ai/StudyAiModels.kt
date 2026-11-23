package com.example.data.ai

import org.json.JSONArray
import org.json.JSONObject

data class KnowledgeUnit(
    val unitTitle: String,
    val summary: String,
    val topics: List<String>,
    val fileName: String,
    val pageNumber: Int
)

data class ConceptItem(
    val term: String,
    val definition: String,
    val fileName: String,
    val pageNumber: Int
)

data class CrossFileRelation(
    val title: String,
    val explanation: String,
    val sourceFiles: List<String>
)

data class ConflictOrDuplicate(
    val kind: String, // "DUPLICATE" or "CONFLICT"
    val topic: String,
    val details: String,
    val references: String
)

data class GlossaryTerm(
    val termArabic: String,
    val termEnglish: String,
    val meaning: String,
    val fileName: String,
    val pageNumber: Int
)

data class KnowledgeBaseData(
    val overview: String,
    val units: List<KnowledgeUnit>,
    val concepts: List<ConceptItem>,
    val crossFileRelations: List<CrossFileRelation>,
    val conflictsAndDuplicates: List<ConflictOrDuplicate>,
    val glossary: List<GlossaryTerm>
) {
    fun toJsonString(): String {
        return JSONObject().apply {
            put("overview", overview)
            put("units", JSONArray().apply {
                units.forEach { u ->
                    put(JSONObject().apply {
                        put("unitTitle", u.unitTitle)
                        put("summary", u.summary)
                        put("topics", JSONArray(u.topics))
                        put("fileName", u.fileName)
                        put("pageNumber", u.pageNumber)
                    })
                }
            })
            put("concepts", JSONArray().apply {
                concepts.forEach { c ->
                    put(JSONObject().apply {
                        put("term", c.term)
                        put("definition", c.definition)
                        put("fileName", c.fileName)
                        put("pageNumber", c.pageNumber)
                    })
                }
            })
            put("crossFileRelations", JSONArray().apply {
                crossFileRelations.forEach { r ->
                    put(JSONObject().apply {
                        put("title", r.title)
                        put("explanation", r.explanation)
                        put("sourceFiles", JSONArray(r.sourceFiles))
                    })
                }
            })
            put("conflictsAndDuplicates", JSONArray().apply {
                conflictsAndDuplicates.forEach { cd ->
                    put(JSONObject().apply {
                        put("kind", cd.kind)
                        put("topic", cd.topic)
                        put("details", cd.details)
                        put("references", cd.references)
                    })
                }
            })
            put("glossary", JSONArray().apply {
                glossary.forEach { g ->
                    put(JSONObject().apply {
                        put("termArabic", g.termArabic)
                        put("termEnglish", g.termEnglish)
                        put("meaning", g.meaning)
                        put("fileName", g.fileName)
                        put("pageNumber", g.pageNumber)
                    })
                }
            })
        }.toString()
    }

    companion object {
        fun fromJsonString(jsonStr: String): KnowledgeBaseData? = runCatching {
            val obj = JSONObject(jsonStr)
            val unitsArr = obj.optJSONArray("units") ?: JSONArray()
            val units = (0 until unitsArr.length()).map { i ->
                val u = unitsArr.getJSONObject(i)
                val topicsArr = u.optJSONArray("topics") ?: JSONArray()
                KnowledgeUnit(
                    unitTitle = u.optString("unitTitle"),
                    summary = u.optString("summary"),
                    topics = (0 until topicsArr.length()).map { topicsArr.optString(it) },
                    fileName = u.optString("fileName"),
                    pageNumber = u.optInt("pageNumber", 1).coerceAtLeast(1)
                )
            }
            val conceptsArr = obj.optJSONArray("concepts") ?: JSONArray()
            val concepts = (0 until conceptsArr.length()).map { i ->
                val c = conceptsArr.getJSONObject(i)
                ConceptItem(
                    term = c.optString("term"),
                    definition = c.optString("definition"),
                    fileName = c.optString("fileName"),
                    pageNumber = c.optInt("pageNumber", 1).coerceAtLeast(1)
                )
            }
            val relArr = obj.optJSONArray("crossFileRelations") ?: JSONArray()
            val relations = (0 until relArr.length()).map { i ->
                val r = relArr.getJSONObject(i)
                val sf = r.optJSONArray("sourceFiles") ?: JSONArray()
                CrossFileRelation(
                    title = r.optString("title"),
                    explanation = r.optString("explanation"),
                    sourceFiles = (0 until sf.length()).map { sf.optString(it) }
                )
            }
            val cdArr = obj.optJSONArray("conflictsAndDuplicates") ?: JSONArray()
            val conflicts = (0 until cdArr.length()).map { i ->
                val cd = cdArr.getJSONObject(i)
                ConflictOrDuplicate(
                    kind = cd.optString("kind", "DUPLICATE"),
                    topic = cd.optString("topic"),
                    details = cd.optString("details"),
                    references = cd.optString("references")
                )
            }
            val glossArr = obj.optJSONArray("glossary") ?: JSONArray()
            val glossary = (0 until glossArr.length()).map { i ->
                val g = glossArr.getJSONObject(i)
                GlossaryTerm(
                    termArabic = g.optString("termArabic"),
                    termEnglish = g.optString("termEnglish"),
                    meaning = g.optString("meaning"),
                    fileName = g.optString("fileName"),
                    pageNumber = g.optInt("pageNumber", 1).coerceAtLeast(1)
                )
            }
            KnowledgeBaseData(
                overview = obj.optString("overview"),
                units = units,
                concepts = concepts,
                crossFileRelations = relations,
                conflictsAndDuplicates = conflicts,
                glossary = glossary
            )
        }.getOrNull()
    }
}

data class QaItem(
    val question: String,
    val answer: String,
    val fileName: String,
    val pageNumber: Int
) {
    companion object {
        fun listFromJson(jsonStr: String): List<QaItem> = runCatching {
            val root = JSONObject(jsonStr)
            val arr = root.optJSONArray("items") ?: JSONArray()
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                QaItem(
                    question = o.optString("question"),
                    answer = o.optString("answer"),
                    fileName = o.optString("fileName"),
                    pageNumber = o.optInt("pageNumber", 1).coerceAtLeast(1)
                )
            }
        }.getOrDefault(emptyList())
    }
}

enum class QuizQuestionType {
    MCQ, TRUE_FALSE, FILL_BLANK, SHORT_ANSWER, MATCHING;

    companion object {
        fun fromRaw(raw: String): QuizQuestionType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MCQ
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
)

data class ComparisonTableData(
    val title: String,
    val columns: List<String>,
    val rows: List<List<String>>,
    val takeaway: String,
    val citations: List<String>
) {
    companion object {
        fun fromJson(jsonStr: String): ComparisonTableData? = runCatching {
            val root = JSONObject(jsonStr)
            val colsArr = root.optJSONArray("columns") ?: JSONArray()
            val cols = (0 until colsArr.length()).map { colsArr.optString(it) }
            val rowsArr = root.optJSONArray("rows") ?: JSONArray()
            val rows = (0 until rowsArr.length()).map { r ->
                val rowObj = rowsArr.getJSONObject(r)
                val cells = rowObj.optJSONArray("cells") ?: JSONArray()
                (0 until cells.length()).map { cells.optString(it) }
            }
            val citArr = root.optJSONArray("citations") ?: JSONArray()
            val citations = (0 until citArr.length()).map { citArr.optString(it) }
            ComparisonTableData(
                title = root.optString("title"),
                columns = cols,
                rows = rows,
                takeaway = root.optString("takeaway"),
                citations = citations
            )
        }.getOrNull()
    }
}

enum class Shape3D {
    SPHERE, CYLINDER, BOX, RING;

    companion object {
        fun fromRaw(raw: String): Shape3D =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: SPHERE
    }
}

data class Node3D(
    val id: String,
    val label: String,
    val x: Float,
    val y: Float,
    val z: Float,
    val radius: Float,
    val shape: Shape3D,
    val colorRole: String, // PRIMARY, SECONDARY, ACCENT, ALERT, NEUTRAL
    val explanation: String,
    val fileName: String,
    val pageNumber: Int
)

data class Connection3D(
    val fromId: String,
    val toId: String,
    val label: String,
    val animatedFlow: Boolean
)

data class Step3D(
    val stepTitle: String,
    val narration: String,
    val focusNodeId: String,
    val cameraYaw: Float,
    val cameraPitch: Float,
    val fileName: String,
    val pageNumber: Int
)

data class Explanation3DScene(
    val sceneTitle: String,
    val overview: String,
    val nodes: List<Node3D>,
    val connections: List<Connection3D>,
    val guidedSteps: List<Step3D>
) {
    companion object {
        fun fromJson(jsonStr: String): Explanation3DScene? = runCatching {
            val root = JSONObject(jsonStr)
            val nodesArr = root.optJSONArray("nodes") ?: JSONArray()
            val nodes = (0 until nodesArr.length()).mapNotNull { i ->
                val o = nodesArr.getJSONObject(i)
                val id = o.optString("id").trim()
                val label = o.optString("label").trim()
                if (id.isEmpty() || label.isEmpty()) return@mapNotNull null
                Node3D(
                    id = id,
                    label = label,
                    x = o.optDouble("x", 0.0).toFloat().coerceIn(-1.2f, 1.2f),
                    y = o.optDouble("y", 0.0).toFloat().coerceIn(-1.2f, 1.2f),
                    z = o.optDouble("z", 0.0).toFloat().coerceIn(-1.2f, 1.2f),
                    radius = o.optDouble("radius", 0.2).toFloat().coerceIn(0.11f, 0.36f),
                    shape = Shape3D.fromRaw(o.optString("shape", "SPHERE")),
                    colorRole = o.optString("colorRole", "PRIMARY").uppercase(),
                    explanation = o.optString("explanation"),
                    fileName = o.optString("fileName"),
                    pageNumber = o.optInt("pageNumber", 1).coerceAtLeast(1)
                )
            }
            val connArr = root.optJSONArray("connections") ?: JSONArray()
            val connections = (0 until connArr.length()).mapNotNull { i ->
                val o = connArr.getJSONObject(i)
                val from = o.optString("fromId").trim()
                val to = o.optString("toId").trim()
                if (from.isEmpty() || to.isEmpty()) return@mapNotNull null
                Connection3D(
                    fromId = from,
                    toId = to,
                    label = o.optString("label"),
                    animatedFlow = o.optBoolean("animatedFlow", true)
                )
            }
            val stepsArr = root.optJSONArray("guidedSteps") ?: JSONArray()
            val steps = (0 until stepsArr.length()).map { i ->
                val o = stepsArr.getJSONObject(i)
                Step3D(
                    stepTitle = o.optString("stepTitle"),
                    narration = o.optString("narration"),
                    focusNodeId = o.optString("focusNodeId"),
                    cameraYaw = o.optDouble("cameraYaw", (i * 45.0) - 45.0).toFloat(),
                    cameraPitch = o.optDouble("cameraPitch", 18.0).toFloat().coerceIn(-65f, 65f),
                    fileName = o.optString("fileName"),
                    pageNumber = o.optInt("pageNumber", 1).coerceAtLeast(1)
                )
            }
            Explanation3DScene(
                sceneTitle = root.optString("sceneTitle"),
                overview = root.optString("overview"),
                nodes = nodes,
                connections = connections,
                guidedSteps = steps
            )
        }.getOrNull()
    }
}
