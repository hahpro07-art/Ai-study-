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
            val obj = JSONObject(extractJsonObject(jsonStr))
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
            val root = JSONObject(extractJsonObject(jsonStr))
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
            val questions = (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val optsArr = o.optJSONArray("options") ?: JSONArray()
                val options = (0 until optsArr.length()).mapNotNull { idx ->
                    optsArr.optString(idx).takeIf { it.isNotBlank() }
                }
                val pairsArr = o.optJSONArray("matchingPairs") ?: JSONArray()
                val pairs = (0 until pairsArr.length()).mapNotNull { idx ->
                    val p = pairsArr.optJSONObject(idx) ?: return@mapNotNull null
                    val l = p.optString("left").trim()
                    val r = p.optString("right").trim()
                    if (l.isNotEmpty() && r.isNotEmpty()) l to r else null
                }
                QuizQuestion(
                    id = o.optInt("id", i + 1),
                    type = QuizQuestionType.fromRaw(o.optString("type", "MCQ")),
                    question = o.optString("question"),
                    options = options,
                    correctAnswer = o.optString("correctAnswer"),
                    explanation = o.optString("explanation"),
                    fileName = o.optString("fileName"),
                    pageNumber = o.optInt("pageNumber", 1).coerceAtLeast(1),
                    topicTag = o.optString("topicTag"),
                    matchingPairs = pairs
                )
            }.filter { it.question.isNotBlank() }
            if (questions.isEmpty()) null
            else GeneratedQuiz(quizTitle = root.optString("quizTitle"), questions = questions)
        }.getOrNull()
    }
}

data class ComparisonTableData(
    val title: String,
    val columns: List<String>,
    val rows: List<List<String>>,
    val takeaway: String,
    val citations: List<String>
) {
    companion object {
        fun fromJson(jsonStr: String): ComparisonTableData? = runCatching {
            val root = JSONObject(extractJsonObject(jsonStr))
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

enum class Domain3D(val arLabel: String, val enLabel: String) {
    BIOLOGY("الأحياء والخلية", "Biology & Cell"),
    ANATOMY("التشريح والوظائف", "Anatomy & Physiology"),
    CHEMISTRY("الكيمياء والجزيئات", "Chemistry & Molecules"),
    PHYSICS("الفيزياء والقوى", "Physics & Fields"),
    ENGINEERING_GEOMETRY("الهندسة والأشكال", "Geometry & Engineering"),
    CONCEPTUAL("نموذج مفاهيمي مكاني", "Spatial Concept Model");

    companion object {
        fun fromRaw(raw: String): Domain3D = when (raw.trim().uppercase()) {
            "BIOLOGY", "CELL", "GENETICS" -> BIOLOGY
            "ANATOMY", "PHYSIOLOGY", "MEDICINE", "MEDICAL" -> ANATOMY
            "CHEMISTRY", "MOLECULE", "MOLECULAR", "ORGANIC" -> CHEMISTRY
            "PHYSICS", "MECHANICS", "ELECTROMAGNETISM", "OPTICS" -> PHYSICS
            "ENGINEERING", "GEOMETRY", "ENGINEERING_GEOMETRY", "MATH" -> ENGINEERING_GEOMETRY
            else -> CONCEPTUAL
        }
    }
}

enum class ModalityRecommendation {
    MODEL_3D,
    DIAGRAM_2D,
    TEXT_EQUATION;

    companion object {
        fun fromRaw(raw: String): ModalityRecommendation = when (raw.trim().uppercase()) {
            "DIAGRAM_2D", "2D", "2D_DIAGRAM", "SVG" -> DIAGRAM_2D
            "TEXT_EQUATION", "TEXT", "EQUATION" -> TEXT_EQUATION
            else -> MODEL_3D
        }
    }
}

enum class FidelityLevel(val arBadge: String, val enBadge: String) {
    SCIENTIFIC_STRUCTURAL("نموذج علمي هيكلي", "Scientific Structural Model"),
    SCHEMATIC_APPROXIMATION("تمثيل تخطيطي تقريبي للشرح", "Schematic Pedagogical Approximation");

    companion object {
        fun fromRaw(raw: String): FidelityLevel = when (raw.trim().uppercase()) {
            "SCIENTIFIC_STRUCTURAL", "STRUCTURAL", "ACCURATE" -> SCIENTIFIC_STRUCTURAL
            else -> SCHEMATIC_APPROXIMATION
        }
    }
}

enum class Layer3D(val arLabel: String, val enLabel: String) {
    OUTER_SHELL("الغلاف الخارجي", "Outer Shell"),
    INTERNAL("التراكيب الداخلية", "Internal Structures"),
    PATHWAY_FIELD("المسارات والحقول", "Pathways & Fields"),
    ANNOTATION("نقاط الشرح", "Callouts");

    companion object {
        fun fromRaw(raw: String): Layer3D = when (raw.trim().uppercase()) {
            "OUTER_SHELL", "OUTER", "SHELL", "SURFACE" -> OUTER_SHELL
            "PATHWAY_FIELD", "PATHWAY", "FIELD", "FLOW" -> PATHWAY_FIELD
            "ANNOTATION", "LABEL" -> ANNOTATION
            else -> INTERNAL
        }
    }
}

enum class MotionType {
    NONE,
    PULSE,
    ROTATE,
    OSCILLATE,
    FLOW,
    ORBIT;

    companion object {
        fun fromRaw(raw: String): MotionType =
            entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: NONE
    }
}

enum class ConnectionStyle3D {
    FLOW,
    CHEMICAL_BOND,
    FORCE_VECTOR,
    STRUCTURAL;

    companion object {
        fun fromRaw(raw: String): ConnectionStyle3D = when (raw.trim().uppercase()) {
            "CHEMICAL_BOND", "BOND" -> CHEMICAL_BOND
            "FORCE_VECTOR", "VECTOR", "FORCE" -> FORCE_VECTOR
            "STRUCTURAL", "LINK" -> STRUCTURAL
            else -> FLOW
        }
    }
}

enum class Shape3D {
    // Biology
    CELL_MEMBRANE,
    NUCLEUS,
    MITOCHONDRION,
    HELIX,
    // Anatomy
    ORGAN_CHAMBER,
    VESSEL_TUBE,
    TISSUE_LAYER,
    // Chemistry
    ATOM_SPHERE,
    ORBITAL_LOBE,
    // Physics
    VECTOR_ARROW,
    FIELD_LINES,
    WAVE_SURFACE,
    SPRING_COIL,
    // Geometry & Engineering
    SPHERE,
    ELLIPSOID,
    CUBOID,
    CYLINDER,
    CONE,
    PYRAMID,
    PRISM,
    TORUS;

    companion object {
        fun fromRaw(raw: String): Shape3D = when (raw.trim().uppercase()) {
            "CELL_MEMBRANE", "CELL", "MEMBRANE", "LIPID_BILAYER" -> CELL_MEMBRANE
            "NUCLEUS", "NUCLEOLUS" -> NUCLEUS
            "MITOCHONDRION", "MITOCHONDRIA", "ORGANELLE" -> MITOCHONDRION
            "HELIX", "DNA", "DOUBLE_HELIX", "RNA" -> HELIX
            "ORGAN_CHAMBER", "ORGAN", "CHAMBER", "HEART", "LUNG", "KIDNEY" -> ORGAN_CHAMBER
            "VESSEL_TUBE", "VESSEL", "ARTERY", "VEIN", "AXON", "TUBE" -> VESSEL_TUBE
            "TISSUE_LAYER", "LAYER", "MEMBRANE_SHEET", "PLATE" -> TISSUE_LAYER
            "ATOM_SPHERE", "ATOM", "ION", "MOLECULE_NODE" -> ATOM_SPHERE
            "ORBITAL_LOBE", "ORBITAL", "ELECTRON_CLOUD" -> ORBITAL_LOBE
            "VECTOR_ARROW", "VECTOR", "ARROW", "FORCE" -> VECTOR_ARROW
            "FIELD_LINES", "MAGNETIC_FIELD", "ELECTRIC_FIELD", "FIELD" -> FIELD_LINES
            "WAVE_SURFACE", "WAVE", "SINE_WAVE" -> WAVE_SURFACE
            "SPRING_COIL", "SPRING", "COIL", "SOLENOID" -> SPRING_COIL
            "ELLIPSOID", "OVAL", "CAPSULE" -> ELLIPSOID
            "CUBOID", "BOX", "CUBE", "BLOCK" -> CUBOID
            "CYLINDER", "ROD", "COLUMN" -> CYLINDER
            "CONE" -> CONE
            "PYRAMID", "TETRAHEDRON" -> PYRAMID
            "PRISM", "HEX_PRISM" -> PRISM
            "TORUS", "RING", "DONUT" -> TORUS
            else -> entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: SPHERE
        }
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
    val pageNumber: Int,
    val layer: Layer3D = Layer3D.INTERNAL,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val scaleZ: Float = 1f,
    val opacity: Float = 1f,
    val internalDetail: String = "",
    val motionType: MotionType = MotionType.NONE
)

data class Connection3D(
    val fromId: String,
    val toId: String,
    val label: String,
    val animatedFlow: Boolean,
    val bondOrder: Int = 1,
    val style: ConnectionStyle3D = ConnectionStyle3D.FLOW
)

data class Step3D(
    val stepTitle: String,
    val narration: String,
    val focusNodeId: String,
    val cameraYaw: Float,
    val cameraPitch: Float,
    val fileName: String,
    val pageNumber: Int,
    val crossSectionTarget: Float = 0f,
    val motionDescription: String = ""
)

data class Explanation3DScene(
    val sceneTitle: String,
    val overview: String,
    val nodes: List<Node3D>,
    val connections: List<Connection3D>,
    val guidedSteps: List<Step3D>,
    val domain: Domain3D = Domain3D.CONCEPTUAL,
    val recommendedModality: ModalityRecommendation = ModalityRecommendation.MODEL_3D,
    val modalityRationale: String = "",
    val educationalObjective: String = "",
    val fidelityLevel: FidelityLevel = FidelityLevel.SCHEMATIC_APPROXIMATION,
    val fidelityDisclaimer: String = "",
    val fallback2DStrokes: List<SvgPathStroke> = emptyList()
) {
    companion object {
        fun fromJson(jsonStr: String): Explanation3DScene? = runCatching {
            val cleaned = jsonStr.trim()
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
            val start = cleaned.indexOf('{')
            val end = cleaned.lastIndexOf('}')
            val root = JSONObject(if (start >= 0 && end > start) cleaned.substring(start, end + 1) else cleaned)

            val nodesArr = root.optJSONArray("nodes") ?: JSONArray()
            val nodes = (0 until nodesArr.length()).mapNotNull { i ->
                val o = nodesArr.optJSONObject(i) ?: return@mapNotNull null
                val id = o.optString("id").trim()
                val label = o.optString("label").trim()
                if (id.isEmpty() || label.isEmpty()) return@mapNotNull null
                val shape = Shape3D.fromRaw(o.optString("shape", "SPHERE"))
                val defaultLayer = if (shape == Shape3D.CELL_MEMBRANE || shape == Shape3D.ORGAN_CHAMBER || shape == Shape3D.TISSUE_LAYER) {
                    Layer3D.OUTER_SHELL
                } else {
                    Layer3D.INTERNAL
                }
                val layerStr = o.optString("layer", "").trim()
                Node3D(
                    id = id,
                    label = label,
                    x = o.optDouble("x", 0.0).toFloat().coerceIn(-1.25f, 1.25f),
                    y = o.optDouble("y", 0.0).toFloat().coerceIn(-1.25f, 1.25f),
                    z = o.optDouble("z", 0.0).toFloat().coerceIn(-1.25f, 1.25f),
                    radius = o.optDouble("radius", 0.22).toFloat().coerceIn(0.10f, 0.58f),
                    shape = shape,
                    colorRole = o.optString("colorRole", "PRIMARY").uppercase(),
                    explanation = o.optString("explanation").trim(),
                    fileName = o.optString("fileName").trim(),
                    pageNumber = o.optInt("pageNumber", 1).coerceAtLeast(1),
                    layer = if (layerStr.isNotEmpty()) Layer3D.fromRaw(layerStr) else defaultLayer,
                    scaleX = o.optDouble("scaleX", 1.0).toFloat().coerceIn(0.4f, 2.2f),
                    scaleY = o.optDouble("scaleY", 1.0).toFloat().coerceIn(0.4f, 2.2f),
                    scaleZ = o.optDouble("scaleZ", 1.0).toFloat().coerceIn(0.4f, 2.2f),
                    opacity = o.optDouble("opacity", if (shape == Shape3D.CELL_MEMBRANE) 0.42 else 1.0).toFloat().coerceIn(0.18f, 1.0f),
                    internalDetail = o.optString("internalDetail").trim(),
                    motionType = MotionType.fromRaw(o.optString("motionType", "NONE"))
                )
            }
            val connArr = root.optJSONArray("connections") ?: JSONArray()
            val connections = (0 until connArr.length()).mapNotNull { i ->
                val o = connArr.optJSONObject(i) ?: return@mapNotNull null
                val from = o.optString("fromId").trim()
                val to = o.optString("toId").trim()
                if (from.isEmpty() || to.isEmpty()) return@mapNotNull null
                Connection3D(
                    fromId = from,
                    toId = to,
                    label = o.optString("label").trim(),
                    animatedFlow = o.optBoolean("animatedFlow", true),
                    bondOrder = o.optInt("bondOrder", 1).coerceIn(1, 3),
                    style = ConnectionStyle3D.fromRaw(o.optString("style", "FLOW"))
                )
            }
            val stepsArr = root.optJSONArray("guidedSteps") ?: JSONArray()
            val steps = (0 until stepsArr.length()).mapNotNull { i ->
                val o = stepsArr.optJSONObject(i) ?: return@mapNotNull null
                Step3D(
                    stepTitle = o.optString("stepTitle").trim(),
                    narration = o.optString("narration").trim(),
                    focusNodeId = o.optString("focusNodeId").trim(),
                    cameraYaw = o.optDouble("cameraYaw", (i * 45.0) - 45.0).toFloat(),
                    cameraPitch = o.optDouble("cameraPitch", 18.0).toFloat().coerceIn(-65f, 65f),
                    fileName = o.optString("fileName").trim(),
                    pageNumber = o.optInt("pageNumber", 1).coerceAtLeast(1),
                    crossSectionTarget = o.optDouble("crossSectionTarget", 0.0).toFloat().coerceIn(0f, 1f),
                    motionDescription = o.optString("motionDescription").trim()
                )
            }
            val fallbackArr = root.optJSONArray("fallback2DStrokes") ?: JSONArray()
            val fallbackStrokes = (0 until fallbackArr.length()).mapNotNull { i ->
                val o = fallbackArr.optJSONObject(i) ?: return@mapNotNull null
                val d = o.optString("d").trim()
                if (d.isEmpty()) return@mapNotNull null
                SvgPathStroke(
                    d = d,
                    colorRole = ChalkColorRole.fromRaw(o.optString("colorRole", "CHALK_CYAN")),
                    strokeWidth = o.optDouble("strokeWidth", 3.5).toFloat().coerceIn(1.5f, 8f),
                    filled = o.optBoolean("filled", false),
                    dashed = o.optBoolean("dashed", false),
                    label = o.optString("label").trim(),
                    labelX = o.optDouble("labelX", 0.5).toFloat().coerceIn(0.06f, 0.94f),
                    labelY = o.optDouble("labelY", 0.5).toFloat().coerceIn(0.08f, 0.92f)
                )
            }

            Explanation3DScene(
                sceneTitle = root.optString("sceneTitle").trim(),
                overview = root.optString("overview").trim(),
                nodes = nodes,
                connections = connections,
                guidedSteps = steps,
                domain = Domain3D.fromRaw(root.optString("domain", "CONCEPTUAL")),
                recommendedModality = ModalityRecommendation.fromRaw(root.optString("recommendedModality", "MODEL_3D")),
                modalityRationale = root.optString("modalityRationale").trim(),
                educationalObjective = root.optString("educationalObjective").trim(),
                fidelityLevel = FidelityLevel.fromRaw(root.optString("fidelityLevel", "SCHEMATIC_APPROXIMATION")),
                fidelityDisclaimer = root.optString("fidelityDisclaimer").trim(),
                fallback2DStrokes = fallbackStrokes
            )
        }.getOrNull()
    }
}

