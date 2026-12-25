package com.example.data.ai

import com.google.firebase.ai.type.Schema
import kotlinx.coroutines.flow.flow

internal object StudyResponseSchemas {
    val knowledgeBaseSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "overview" to Schema.string(description = "High-level executive overview of the entire subject across all PDF files"),
                "units" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "unitTitle" to Schema.string(),
                            "summary" to Schema.string(),
                            "topics" to Schema.array(items = Schema.string()),
                            "fileName" to Schema.string(),
                            "pageNumber" to Schema.integer()
                        )
                    )
                ),
                "concepts" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "term" to Schema.string(),
                            "definition" to Schema.string(),
                            "fileName" to Schema.string(),
                            "pageNumber" to Schema.integer()
                        )
                    )
                ),
                "crossFileRelations" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "title" to Schema.string(),
                            "explanation" to Schema.string(),
                            "sourceFiles" to Schema.array(items = Schema.string())
                        )
                    )
                ),
                "conflictsAndDuplicates" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "kind" to Schema.enumeration(listOf("DUPLICATE", "CONFLICT")),
                            "topic" to Schema.string(),
                            "details" to Schema.string(),
                            "references" to Schema.string()
                        )
                    )
                ),
                "glossary" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "termArabic" to Schema.string(),
                            "termEnglish" to Schema.string(),
                            "meaning" to Schema.string(),
                            "fileName" to Schema.string(),
                            "pageNumber" to Schema.integer()
                        )
                    )
                )
            )
        )
    }

    val explain3DSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "sceneTitle" to Schema.string(description = "Clear scientific title of the visual model"),
                "overview" to Schema.string(description = "Clear university-level human explanation of the system or mechanism"),
                "domain" to Schema.enumeration(listOf("BIOLOGY", "ANATOMY", "CHEMISTRY", "PHYSICS", "ENGINEERING_GEOMETRY", "CONCEPTUAL")),
                "recommendedModality" to Schema.enumeration(listOf("MODEL_3D", "DIAGRAM_2D", "TEXT_EQUATION")),
                "modalityRationale" to Schema.string(description = "Honest 1-sentence pedagogical reason why 3D or 2D/Text is the best medium for this topic"),
                "educationalObjective" to Schema.string(description = "Exact spatial or conceptual learning outcome the student should gain from inspecting this model"),
                "fidelityLevel" to Schema.enumeration(listOf("SCIENTIFIC_STRUCTURAL", "SCHEMATIC_APPROXIMATION")),
                "fidelityDisclaimer" to Schema.string(description = "Honest note clarifying whether proportions/shapes are structurally accurate or simplified pedagogically"),
                "nodes" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "id" to Schema.string(description = "Short unique slug id e.g. nucleus_1"),
                            "label" to Schema.string(description = "Clean bilingual scientific label shown on the 3D model"),
                            "x" to Schema.double(description = "3D X coordinate from -1.0 (left) to 1.0 (right)"),
                            "y" to Schema.double(description = "3D Y coordinate from -0.9 (bottom) to 0.9 (top)"),
                            "z" to Schema.double(description = "3D Z coordinate from -0.9 (back) to 0.9 (front)"),
                            "radius" to Schema.double(description = "Node size from 0.14 to 0.52"),
                            "shape" to Schema.enumeration(
                                listOf(
                                    "CELL_MEMBRANE", "NUCLEUS", "MITOCHONDRION", "HELIX",
                                    "ORGAN_CHAMBER", "VESSEL_TUBE", "TISSUE_LAYER",
                                    "ATOM_SPHERE", "ORBITAL_LOBE",
                                    "VECTOR_ARROW", "FIELD_LINES", "WAVE_SURFACE", "SPRING_COIL",
                                    "SPHERE", "ELLIPSOID", "CUBOID", "CYLINDER", "CONE", "PYRAMID", "PRISM", "TORUS"
                                )
                            ),
                            "layer" to Schema.enumeration(listOf("OUTER_SHELL", "INTERNAL", "PATHWAY_FIELD", "ANNOTATION")),
                            "scaleX" to Schema.double(description = "Width scale factor 0.5 to 2.0"),
                            "scaleY" to Schema.double(description = "Height scale factor 0.5 to 2.0"),
                            "scaleZ" to Schema.double(description = "Depth scale factor 0.5 to 2.0"),
                            "opacity" to Schema.double(description = "0.25 for translucent outer membranes/shells, 1.0 for solid internal parts"),
                            "internalDetail" to Schema.string(description = "Short label describing internal sub-structure revealed on cutaway"),
                            "motionType" to Schema.enumeration(listOf("NONE", "PULSE", "ROTATE", "OSCILLATE", "FLOW", "ORBIT")),
                            "colorRole" to Schema.enumeration(listOf("PRIMARY", "SECONDARY", "ACCENT", "ALERT", "NEUTRAL")),
                            "explanation" to Schema.string(description = "Natural, clear academic explanation of this component's role grounded in the study material"),
                            "fileName" to Schema.string(),
                            "pageNumber" to Schema.integer()
                        )
                    )
                ),
                "connections" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "fromId" to Schema.string(),
                            "toId" to Schema.string(),
                            "label" to Schema.string(),
                            "animatedFlow" to Schema.boolean(),
                            "bondOrder" to Schema.integer(description = "1, 2, or 3 for single/double/triple chemical bonds or standard flow"),
                            "style" to Schema.enumeration(listOf("FLOW", "CHEMICAL_BOND", "FORCE_VECTOR", "STRUCTURAL"))
                        )
                    )
                ),
                "guidedSteps" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "stepTitle" to Schema.string(),
                            "narration" to Schema.string(description = "Natural human professor explanation of what happens at this stage"),
                            "focusNodeId" to Schema.string(description = "ID of the node in nodes[] to highlight"),
                            "cameraYaw" to Schema.double(description = "Horizontal orbit angle in degrees from -180 to 180"),
                            "cameraPitch" to Schema.double(description = "Vertical elevation angle in degrees from -35 to 45"),
                            "crossSectionTarget" to Schema.double(description = "0.0 for exterior view up to 0.85 to slice open outer layers"),
                            "motionDescription" to Schema.string(description = "Educational note tying any visual motion or cutaway change to the scientific concept"),
                            "fileName" to Schema.string(),
                            "pageNumber" to Schema.integer()
                        )
                    )
                ),
                "fallback2DStrokes" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "d" to Schema.string(description = "SVG path d command (M, L, Q, C, Z) in 0..1000 x 0..600 space when 2D diagram is recommended"),
                            "colorRole" to Schema.enumeration(listOf("CHALK_WHITE", "CHALK_YELLOW", "CHALK_CYAN", "CHALK_GREEN", "CHALK_CORAL")),
                            "strokeWidth" to Schema.double(),
                            "filled" to Schema.boolean(),
                            "dashed" to Schema.boolean(),
                            "label" to Schema.string(),
                            "labelX" to Schema.double(),
                            "labelY" to Schema.double()
                        )
                    )
                )
            )
        )
    }

    val qaSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "items" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "question" to Schema.string(),
                            "answer" to Schema.string(),
                            "fileName" to Schema.string(),
                            "pageNumber" to Schema.integer()
                        )
                    )
                )
            )
        )
    }

    val quizSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "quizTitle" to Schema.string(),
                "questions" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "type" to Schema.enumeration(listOf("MCQ", "TRUE_FALSE", "FILL_BLANK", "SHORT_ANSWER", "MATCHING")),
                            "question" to Schema.string(),
                            "options" to Schema.array(items = Schema.string()),
                            "correctAnswer" to Schema.string(),
                            "explanation" to Schema.string(),
                            "topicTag" to Schema.string(description = "Short 2-4 word academic topic/concept tag for weak-topic mastery tracking"),
                            "matchingPairs" to Schema.array(
                                items = Schema.obj(
                                    properties = mapOf(
                                        "left" to Schema.string(),
                                        "right" to Schema.string()
                                    )
                                )
                            ),
                            "fileName" to Schema.string(),
                            "pageNumber" to Schema.integer()
                        )
                    )
                )
            )
        )
    }

    val flashcardsSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "cards" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "front" to Schema.string(),
                            "back" to Schema.string(),
                            "fileName" to Schema.string(),
                            "pageNumber" to Schema.integer()
                        )
                    )
                )
            )
        )
    }

    val comparisonSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "title" to Schema.string(),
                "columns" to Schema.array(items = Schema.string()),
                "rows" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "cells" to Schema.array(items = Schema.string())
                        )
                    )
                ),
                "takeaway" to Schema.string(),
                "citations" to Schema.array(items = Schema.string())
            )
        )
    }

    val drawingPrimitiveSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "type" to Schema.enumeration(listOf("AXES", "CURVE", "LINE", "ARROW", "RECT", "CIRCLE", "ELLIPSE", "TRIANGLE", "LABEL")),
                "points" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "x" to Schema.double(description = "Normalized X coordinate from 0.08 (left) to 0.92 (right)"),
                            "y" to Schema.double(description = "Normalized Y coordinate from 0.08 (top) to 0.92 (bottom)")
                        )
                    )
                ),
                "label" to Schema.string(description = "Short crisp label or mathematical symbol placed on the drawing"),
                "colorRole" to Schema.enumeration(listOf("CHALK_WHITE", "CHALK_YELLOW", "CHALK_CYAN", "CHALK_GREEN", "CHALK_CORAL")),
                "dashed" to Schema.boolean(),
                "filled" to Schema.boolean(),
                "strokeWidth" to Schema.double(description = "Stroke width between 1.8 and 5.0")
            )
        )
    }

    val canvasSceneSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "sceneKind" to Schema.string(description = "Kind of sketch e.g. GRAPH, GEOMETRY, PHYSICS_VECTORS, BIOLOGY_DIAGRAM, CHEMISTRY_STRUCTURE, FLOW"),
                "caption" to Schema.string(description = "Short caption under the live chalkboard drawing"),
                "primitives" to Schema.array(items = drawingPrimitiveSchema)
            )
        )
    }

    val motionCalloutSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "text" to Schema.string(
                    description = "Short scientific label. Maximum 42 characters."
                ),
                "x" to Schema.double(
                    description = "Normalized horizontal position from 0.04 to 0.92."
                ),
                "y" to Schema.double(
                    description = "Normalized vertical position from 0.12 to 0.90."
                ),
                "color" to Schema.enumeration(
                    listOf("YELLOW", "CYAN", "GREEN", "CORAL", "WHITE")
                )
            )
        )
    }

    val motionSceneSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "id" to Schema.string(),
                "title" to Schema.string(),
                "caption" to Schema.string(
                    description = "One short subtitle shown during this visual beat."
                ),
                "narration" to Schema.string(
                    description = "The exact narration sentence or sentences for this scene."
                ),
                "visualKind" to Schema.enumeration(
                    listOf(
                        "THYROID", "KIDNEY", "HEART", "LUNGS",
                        "BRAIN", "MOLECULE", "CELL", "GENERIC"
                    )
                ),
                "highlightText" to Schema.string(
                    description = "The most important term to highlight."
                ),
                "startFraction" to Schema.double(
                    description = "Scene start from 0.0 to 1.0 in the slide narration."
                ),
                "endFraction" to Schema.double(
                    description = "Scene end from 0.0 to 1.0 in the slide narration."
                ),
                "callouts" to Schema.array(items = motionCalloutSchema)
            )
        )
    }

    val whiteboardLessonSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "lessonTitle" to Schema.string(description = "Engaging academic title for the smartboard lecture"),
                "professorIntro" to Schema.string(description = "Warm spoken opening by the university professor welcoming the student to the board"),
                "slides" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "slideNumber" to Schema.integer(),
                            "title" to Schema.string(description = "Chalkboard slide title"),
                            "spokenScript" to Schema.string(description = "Natural, vivid, conversational professor voice lecture script with zero markdown symbols"),
                            "boardItems" to Schema.array(
                                items = Schema.obj(
                                    properties = mapOf(
                                        "kind" to Schema.enumeration(listOf("HEADING", "BULLET", "FORMULA", "CALLOUT", "STEP")),
                                        "text" to Schema.string(description = "Crisp line written on the chalkboard"),
                                        "subtext" to Schema.string(description = "Optional compact annotation or English scientific term"),
                                        "colorRole" to Schema.enumeration(listOf("CHALK_WHITE", "CHALK_YELLOW", "CHALK_CYAN", "CHALK_GREEN", "CHALK_CORAL"))
                                    )
                                )
                            ),
                            "diagramLinks" to Schema.array(
                                items = Schema.obj(
                                    properties = mapOf(
                                        "fromLabel" to Schema.string(),
                                        "toLabel" to Schema.string(),
                                        "relation" to Schema.string()
                                    )
                                )
                            ),
                            "canvasScene" to canvasSceneSchema,
                            "motionScenes" to Schema.array(
                                items = motionSceneSchema
                            ),
                            "checkpointQuestion" to Schema.obj(
                                properties = mapOf(
                                    "prompt" to Schema.string(description = "Thoughtful interactive question the professor asks the student at the end of this board"),
                                    "quickOptions" to Schema.array(items = Schema.string()),
                                    "expectedKeyPoints" to Schema.string(),
                                    "hint" to Schema.string(),
                                    "difficulty" to Schema.enumeration(listOf("EASY", "MEDIUM", "CHALLENGE"))
                                )
                            ),
                            "fileName" to Schema.string(),
                            "pageNumber" to Schema.integer()
                        )
                    )
                ),
                "summaryTakeaway" to Schema.string(description = "Closing professor recap of the whole lecture")
            )
        )
    }

    val whiteboardFeedbackSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "verdict" to Schema.enumeration(listOf("CORRECT", "PARTIAL", "NEEDS_CORRECTION", "QUESTION_ANSWERED")),
                "spokenReply" to Schema.string(description = "Warm, clear, natural professor spoken reply ready for text-to-speech with zero markdown asterisks"),
                "boardAdditions" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "kind" to Schema.enumeration(listOf("HEADING", "BULLET", "FORMULA", "CALLOUT", "STEP", "PROFESSOR_NOTE")),
                            "text" to Schema.string(description = "Short chalk note, formula, or worked correction written live on the chalkboard"),
                            "subtext" to Schema.string(),
                            "colorRole" to Schema.enumeration(listOf("CHALK_WHITE", "CHALK_YELLOW", "CHALK_CYAN", "CHALK_GREEN", "CHALK_CORAL"))
                        )
                    )
                ),
                "drawingAdditions" to Schema.array(items = drawingPrimitiveSchema),
                "followUpQuestion" to Schema.string(description = "Optional quick deepening or check question from the professor, or empty string if ready to move on"),
                "readyToAdvance" to Schema.boolean(description = "True when the student understood the concept well enough to continue to the next board"),
                "fileName" to Schema.string(),
                "pageNumber" to Schema.integer()
            )
        )
    }

    val homeworkSolverSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "recognizedProblem" to Schema.string(description = "Clean transcription of the student's handwritten, photographed, or typed question"),
                "subjectTag" to Schema.string(description = "Academic subject e.g. Mathematics, Physics, Chemistry, Biology, General"),
                "conceptSummary" to Schema.string(description = "Brief explanation of the underlying scientific or mathematical principle"),
                "keyFormula" to Schema.string(description = "Primary formula, law, or chemical/mathematical identity used"),
                "steps" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "stepNumber" to Schema.integer(),
                            "title" to Schema.string(),
                            "equation" to Schema.string(description = "Clean readable equation or expression for this step"),
                            "reasoning" to Schema.string(description = "Clear pedagogical explanation of WHY this step works")
                        )
                    )
                ),
                "finalAnswer" to Schema.string(description = "Clear final result with units"),
                "alternativeMethod" to Schema.string(description = "Concise alternative way to verify or solve the problem"),
                "diagramScene" to canvasSceneSchema
            )
        )
    }

    val knowledgeMapBatchSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "batchSummary" to Schema.string(description = "Concise academic summary of what this document batch covers"),
                "topics" to Schema.array(
                    description = "All main topics, subtopics, and nested concepts discovered in this batch without arbitrary count limits",
                    items = Schema.obj(
                        properties = mapOf(
                            "title" to Schema.string(description = "Clear academic title of the topic, subtopic, or concept"),
                            "parentTitle" to Schema.string(description = "Exact title of parent Main Topic or Subtopic, or empty string for top-level Main Topic"),
                            "level" to Schema.integer(description = "0 for Main Topic, 1 for Subtopic, 2 for Nested Concept"),
                            "nodeType" to Schema.enumeration(
                                values = listOf(
                                    "MAIN_TOPIC", "SUBTOPIC", "CONCEPT", "DEFINITION", "PROCESS",
                                    "EQUATION", "TABLE", "FIGURE", "CLASSIFICATION", "EXAMPLE",
                                    "COMPARISON", "CLINICAL"
                                ),
                                description = "Semantic category of this knowledge node"
                            ),
                            "summary" to Schema.string(description = "Detailed factual summary grounded in the source blocks"),
                            "pageNumbers" to Schema.array(items = Schema.integer(), description = "1-based original PDF page numbers where this topic appears in this batch"),
                            "blockIds" to Schema.array(items = Schema.string(), description = "Exact [BLOCK:...] identifiers from the batch supporting this node"),
                            "definitions" to Schema.array(items = Schema.string(), description = "Explicit definitions found in this batch"),
                            "terminology" to Schema.array(items = Schema.string(), description = "Key scientific terms and bilingual terminology"),
                            "mechanisms" to Schema.array(items = Schema.string(), description = "Mechanisms, pathways, steps, or biological/physical processes"),
                            "equations" to Schema.array(items = Schema.string(), description = "Mathematical/chemical equations and formulas with variable meanings"),
                            "tables" to Schema.array(items = Schema.string(), description = "Descriptions/key values of tables referencing this topic"),
                            "figures" to Schema.array(items = Schema.string(), description = "Descriptions/captions of diagrams or figures"),
                            "examples" to Schema.array(items = Schema.string(), description = "Worked examples or illustrations"),
                            "comparisons" to Schema.array(items = Schema.string(), description = "Important contrasts or comparisons"),
                            "clinicalApps" to Schema.array(items = Schema.string(), description = "Clinical, practical, or real-world applications when present"),
                            "crossReferences" to Schema.array(items = Schema.string(), description = "References to related concepts or other chapters/sections")
                        ),
                        optionalProperties = listOf(
                            "parentTitle", "definitions", "terminology", "mechanisms", "equations",
                            "tables", "figures", "examples", "comparisons", "clinicalApps", "crossReferences"
                        )
                    )
                )
            ),
            optionalProperties = listOf("batchSummary")
        )
    }

    val knowledgeMapCrossLinksSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "documentOverview" to Schema.string(description = "Comprehensive academic overview of the entire document's structure and scope"),
                "crossLinks" to Schema.array(
                    description = "Meaningful conceptual links connecting topics across different sections or chapters",
                    items = Schema.obj(
                        properties = mapOf(
                            "sourceTopic" to Schema.string(description = "Exact title of the first topic"),
                            "targetTopic" to Schema.string(description = "Exact title of the related distant topic"),
                            "relationship" to Schema.string(description = "How these two topics connect academically")
                        )
                    )
                )
            ),
            optionalProperties = listOf("crossLinks")
        )
    }
}
