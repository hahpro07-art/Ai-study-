package com.example.data.ai

import com.example.core.AppLanguage
import com.example.data.local.PdfChunkEntity
import com.example.domain.language.AcademicWritingDirectives
import com.example.domain.tutor.LessonPreparationEngine
import org.json.JSONArray
import org.json.JSONObject

/**
 * Prompts and resilient JSON parsers for the 3-phase pre-preparation classroom system,
 * targeted professor control actions, in-board multi-question quizzes, and semantic grading.
 */
object ClassroomAiPrompts {

    internal fun <T> sampleLesson(items: List<T>, limit: Int): List<T> {
        require(limit > 0)
        if (items.size <= limit) return items
        if (limit == 1) return items.take(1)
        return List(limit) { items[(it.toLong() * items.lastIndex / (limit - 1)).toInt()] }
    }

    fun buildChunksContext(chunks: List<PdfChunkEntity>, maxChars: Int = 11_000): String {
        val sb = StringBuilder()
        val selected = sampleLesson(chunks.filter { it.text.isNotBlank() }, (maxChars / 450).coerceAtLeast(1))
        for ((index,chunk) in selected.withIndex()) {
            val allowance = (maxChars - sb.length) / (selected.size - index)
            val header = "[${chunk.fileName.take(80)} | p.${chunk.pageNumber}]\n"
            if (allowance <= header.length + 2) continue
            sb.append(header).append(chunk.text.trim().take(allowance - header.length - 2)).append("\n\n")
        }
        return sb.toString().ifBlank { "(No extracted chunks supplied)" }
    }

    fun buildLessonBlueprintPrompt(
        subjectTitle: String,
        topicTitle: String,
        chunks: List<PdfChunkEntity>,
        language: AppLanguage
    ): String {
        val langRule = if (language == AppLanguage.AR) {
            "Write ALL student-facing titles, summaries, sub-points, definitions, relations, and questions in clear Modern Standard Arabic while preserving exact scientific/English terms in parentheses when helpful."
        } else {
            "Write ALL student-facing titles, summaries, sub-points, definitions, relations, and questions in clear, articulate academic English."
        }
        val sourceText = buildChunksContext(chunks, maxChars = 11_500)
        val academicStandards = AcademicWritingDirectives.buildPromptStandards(language, sourceText)

        return """
            You are an expert university curriculum architect preparing a complete interactive classroom lesson BEFORE teaching starts (Phases 1 & 2: Full Lesson Analysis & Educational Structure).
            $langRule
            $academicStandards
            Ground EVERY idea, definition, relationship, and question STRICTLY in the provided study source chunks below. Do NOT invent unrelated facts.

            SUBJECT: $subjectTitle
            LESSON / TOPIC: $topicTitle

            SOURCE MATERIAL:
            $sourceText

            Return ONLY valid JSON matching this exact schema:
            {
              "lessonTitle": "Clear lesson title",
              "analysisSummary": "2-3 sentence executive overview of what the student will master",
              "mainIdeas": [
                {
                  "ideaIndex": 0,
                  "title": "Main Idea 1 Title",
                  "subPoints": ["Sub-point A", "Sub-point B", "Sub-point C"],
                  "difficultTerms": ["Common misconception or hard concept"],
                  "definitions": [
                    { "term": "Term 1", "definition": "Concise accurate definition from the source" }
                  ],
                  "relationsNote": "How this idea builds on the previous idea (empty for ideaIndex 0)",
                  "starterExample": "Brief concrete example from the source",
                  "requiredDrawings": ["Specific diagram, chart, equation, or anatomical/scientific figure to draw step-by-step on the board"],
                  "sourceRef": "FileName p.X",
                  "questionCount": 2
                }
              ],
              "starterQuestions": [
                {
                  "id": "q_start_1",
                  "type": "MCQ | TRUE_FALSE | FILL_BLANK | COMPREHENSION",
                  "conceptIndex": 0,
                  "conceptTitle": "Main Idea 1 Title",
                  "prompt": "Grounded question text",
                  "options": ["Option A", "Option B", "Option C", "Option D"],
                  "correctAnswer": "Exact matching option or short canonical answer",
                  "hint": "Helpful pedagogical hint without giving away the answer",
                  "explanation": "Clear explanation grounded in the lesson",
                  "difficulty": "MEDIUM"
                }
              ]
            }

            REQUIREMENTS:
            - Create 4 to 6 well-ordered main ideas (ideaIndex 0, 1, 2, ...).
            - For every idea with ideaIndex >= 1, provide a meaningful `relationsNote` explaining how it builds on the previous idea.
            - For every idea, specify `requiredDrawings` describing the exact diagram/flowchart/graph/equation/anatomy/structure the professor should draw on the board.
            - Include key `definitions` inside the relevant ideas.
            - Provide 3 to 4 `starterQuestions` covering diverse types (MCQ, TRUE_FALSE, FILL_BLANK, COMPREHENSION).
        """.trimIndent()
    }

    fun parseLessonBlueprint(
        rawJson: String,
        topicId: String,
        fallbackTopicTitle: String
    ): Pair<LessonPreparationPlan, List<InBoardQuestion>> {
        val root = JSONObject(rawJson)
        val lessonTitle = root.optString("lessonTitle").trim().ifBlank { fallbackTopicTitle }
        val analysisSummary = root.optString("analysisSummary")
            .ifBlank { root.optString("lessonSummary") }.trim()

        val ideasArr = root.optJSONArray("mainIdeas") ?: root.optJSONArray("ideas")
        val ideas = if (ideasArr != null && ideasArr.length() > 0) {
            (0 until ideasArr.length()).mapNotNull { i ->
                PreparedIdeaNode.fromJsonObject(ideasArr.optJSONObject(i), i)
            }
        } else {
            listOf(
                PreparedIdeaNode(
                    ideaIndex = 0,
                    title = lessonTitle,
                    subPoints = listOfNotNull(analysisSummary.takeIf { it.isNotBlank() })
                )
            )
        }

        val starterQuestions = InBoardQuestion.listFromJsonArray(root.optJSONArray("starterQuestions"))

        val plan = LessonPreparationPlan(
            topicId = topicId,
            lessonTitle = lessonTitle,
            analysisSummary = analysisSummary,
            mainIdeas = ideas,
            stage = PreparationStage.BUILDING_STRUCTURE,
            preparedCount = 0
        )
        return plan to starterQuestions
    }

    fun buildPreparedIdeaBoardPrompt(
        subjectTitle: String,
        plan: LessonPreparationPlan,
        ideaIndex: Int,
        chunks: List<PdfChunkEntity>,
        preferredStyle: AutonomousTeachingStyle,
        language: AppLanguage
    ): String {
        val idea = plan.mainIdeas.firstOrNull { it.ideaIndex == ideaIndex } ?: plan.mainIdeas.first()
        val prevIdea = plan.mainIdeas.firstOrNull { it.ideaIndex == ideaIndex - 1 }
        val nextIdea = plan.mainIdeas.firstOrNull { it.ideaIndex == ideaIndex + 1 }
        val langRule = if (language == AppLanguage.AR) {
            "Speak and write in warm, articulate Modern Standard Arabic like a real university professor teaching live on a smartboard. Use natural conversational phrasing, occasional check-in questions ('هل تلاحظ لماذا...؟'), smooth transitions, and clear academic terms."
        } else {
            "Speak and write in warm, articulate academic English like a real university professor teaching live on a smartboard. Use natural conversational phrasing, engaging check-in questions, smooth transitions, and clear definitions."
        }
        val sourceText = buildChunksContext(chunks, maxChars = 10_500)
        val academicStandards = AcademicWritingDirectives.buildPromptStandards(language, sourceText)

        return """
            You are a real, engaging university professor preparing a rich interactive Smartboard for ONE specific main idea in the lesson.
            $langRule
            $academicStandards
            Teaching style preference: ${preferredStyle.key}
            Ground ALL explanations, examples, diagrams, equations, and questions strictly in the SOURCE MATERIAL below.

            SUBJECT: $subjectTitle
            LESSON: ${plan.lessonTitle}
            IDEA #${ideaIndex + 1} OF ${plan.mainIdeas.size}: ${idea.title}
            SUB-POINTS TO COVER: ${idea.subPoints.joinToString(" | ")}
            REQUIRED DRAWINGS FOR THIS IDEA: ${idea.requiredDrawings.joinToString(" | ").ifBlank { "Step-by-step concept diagram with labeled shapes, arrows, and relationships" }}
            DIFFICULT CONCEPTS TO CLARIFY: ${idea.difficultTerms.joinToString(" | ")}
            PREVIOUS IDEA: ${prevIdea?.title ?: "None (this is the first idea)"}
            NEXT IDEA: ${nextIdea?.title ?: "End of lesson concepts"}

            SOURCE MATERIAL:
            $sourceText

            Return ONLY valid JSON matching this exact schema:
            {
              "summary": "Short compelling summary for this board",
              "relationToPrevious": "${if (ideaIndex > 0) "Explicit clear sentence linking this idea to the previous idea (${prevIdea?.title})" else ""}",
              "keyPoints": ["Concise structured point 1", "Point 2", "Point 3", "Point 4"],
              "definitions": [
                { "term": "Key term", "definition": "Clear definition" }
              ],
              "examples": [
                "Concrete worked example #1 grounded in the material",
                "Concrete real-world or exam-style example #2"
              ],
              "boardElements": [
                {
                  "id": "el_${ideaIndex}_diagram",
                  "type": "VECTOR_PRIMITIVE",
                  "title": "Descriptive title of the diagram being drawn live on the board",
                  "content": "Brief caption of what this diagram illustrates",
                  "isFromSource": true,
                  "sourceCitation": "File p.X",
                  "colorRole": "CHALK_CYAN",
                  "primitives": [
                    { "type": "ELLIPSE | CIRCLE | RECT | TRIANGLE | LINE | ARROW | AXES | CURVE | LABEL", "x1": 0.12, "y1": 0.18, "x2": 0.42, "y2": 0.44, "radius": 0.12, "label": "Clear part label", "subLabel": "Role/value", "colorRole": "CHALK_CYAN | CHALK_YELLOW | CHALK_GREEN | CHALK_PINK | CHALK_ORANGE | CHALK_WHITE", "filled": true, "dashed": false },
                    { "type": "ARROW", "x1": 0.42, "y1": 0.31, "x2": 0.62, "y2": 0.31, "label": "Relationship / pathway", "colorRole": "CHALK_YELLOW" },
                    { "type": "RECT", "x1": 0.62, "y1": 0.18, "x2": 0.90, "y2": 0.44, "label": "Second component", "subLabel": "Function", "colorRole": "CHALK_GREEN", "filled": true }
                  ]
                },
                {
                  "id": "el_${ideaIndex}_eq",
                  "type": "EQUATION | TABLE | FLOWCHART | DEFINITION",
                  "title": "Supporting equation, comparison table, or structured breakdown",
                  "content": "Formula or concise definition",
                  "tableHeaders": ["Column 1", "Column 2"],
                  "tableRows": [["Value 1", "Value 2"]],
                  "flowSteps": ["Step 1", "Step 2"],
                  "isFromSource": true,
                  "sourceCitation": "File p.X",
                  "colorRole": "CHALK_YELLOW"
                }
              ],
              "timelineCues": [
                {
                  "id": "cue_${ideaIndex}_1",
                  "segmentIndex": 0,
                  "startFraction": 0.05,
                  "endFraction": 0.90,
                  "targetElementId": "el_${ideaIndex}_diagram",
                  "primitiveIndices": [0, 1],
                  "action": "DRAW_STEP",
                  "highlightColorRole": "CHALK_YELLOW"
                },
                {
                  "id": "cue_${ideaIndex}_2",
                  "segmentIndex": 1,
                  "startFraction": 0.05,
                  "endFraction": 0.90,
                  "targetElementId": "el_${ideaIndex}_diagram",
                  "primitiveIndices": [2],
                  "action": "DRAW_STEP",
                  "highlightColorRole": "CHALK_GREEN"
                }
              ],
              "segments": [
                {
                  "segmentId": "seg_${ideaIndex}_1",
                  "spokenText": "Natural professor speech paragraph (one or two short sentences) ready for offline TTS reading, explicitly referring to what is being drawn right now on the board ('لاحظ هنا بينما نرسم...'). Do NOT include markdown asterisks or hashes.",
                  "displayCaption": "Clean readable subtitle matching what the professor says",
                  "linkedElementIds": ["el_${ideaIndex}_diagram"],
                  "isFromSource": true,
                  "sourceCitation": "File p.X",
                  "tutorExpression": "POINTING_BOARD | EXPLAINING | ENCOURAGING | QUESTIONING"
                }
              ],
              "questions": [
                {
                  "id": "q_${ideaIndex}_1",
                  "type": "MCQ | TRUE_FALSE | FILL_BLANK | COMPREHENSION | APPLICATION | CONCEPT_LINK",
                  "conceptIndex": $ideaIndex,
                  "conceptTitle": "${idea.title}",
                  "prompt": "Interactive question to verify understanding of this idea",
                  "options": ["Option 1", "Option 2", "Option 3", "Option 4"],
                  "correctAnswer": "Exact matching option or short canonical answer",
                  "hint": "Helpful hint before showing the answer",
                  "explanation": "Why this answer is correct, linked to the concept",
                  "difficulty": "MEDIUM"
                }
              ]
            }

            MANDATORY VISUAL DRAWING & TIMELINE RULES:
            - You MUST include AT LEAST ONE rich `VECTOR_PRIMITIVE` element (with 6 to 12 well-spaced normalized 0.05..0.95 primitives: ELLIPSE/CIRCLE/RECT/TRIANGLE/AXES/CURVE/ARROW/LINE/LABEL) illustrating the ACTUAL scientific/academic structure visually:
              * For Biology / Cell topics: draw outer membrane (ELLIPSE), cytoplasm region (ELLIPSE filled), nucleus (CIRCLE), organelles (OVAL/RECT), and labeled callouts with ARROWs.
              * For Nervous System / Physiology / Pathways: draw ordered structural nodes (e.g. dendrites -> cell body -> axon -> synapse) connected by directional signal ARROWs and labeled roles.
              * For Math / Physics / Chemistry Equations: include BOTH a step-by-step `EQUATION` element (`flowSteps` showing each algebraic derivation step sequentially) AND a `VECTOR_PRIMITIVE` diagram (`AXES`+`CURVE` or step boxes with directional `ARROW`s).
              * NEVER leave the board as plain text paragraphs!
            - Provide `timelineCues` linking each `segmentIndex` (0..N-1) to the exact `primitiveIndices` or `targetElementId` drawn (`DRAW_STEP`), highlighted (`HIGHLIGHT`), labeled (`ADD_LABEL`), or colored (`COLOR_REGION`) while that segment is spoken, so each visual part draws live ONLY when the professor explains it.
            - Adapt length to difficulty. Use 2–5 brief spoken beats. Start with a motivating question, explain why, demonstrate one worked step at a time and pause for a prediction. Avoid repeating material. Correct a likely misconception only when relevant.
            - One visible change per beat. Show notation on the board, speak its meaning in natural language. Keep captions concise and notes separate. Pronounce English technical terms once. Never read control instructions or LaTeX aloud.
            - Clearly distinguish source-backed content (`"isFromSource": true`) from helpful supplemental analogies (`"isFromSource": false`).
            - NEVER put markdown symbols (*, **, #, `) inside `spokenText` so Android offline TTS reads smoothly.
            - Generate 1 to 2 grounded `questions` (preferring 4-option MCQ) and one or two relevant `examples`.
        """.trimIndent()
    }

    fun parsePreparedIdeaBoard(
        rawJson: String,
        plan: LessonPreparationPlan,
        ideaIndex: Int
    ): ClassroomBoard {
        val root = JSONObject(rawJson)
        val idea = plan.mainIdeas.firstOrNull { it.ideaIndex == ideaIndex }
        val boardId = LessonPreparationEngine.conceptBoardId(ideaIndex)
        val title = idea?.title ?: "Idea ${ideaIndex + 1}"
        val summary = root.optString("summary").ifBlank { root.optString("subtitle") }.trim()
            .ifBlank { idea?.subPoints?.joinToString(" • ").orEmpty() }
        val relation = root.optString("relationToPrevious").trim().ifBlank { idea?.relationsNote.orEmpty() }

        val keyPoints = parseStringArray(root.optJSONArray("keyPoints")).ifEmpty {
            idea?.subPoints.orEmpty()
        }
        val examples = parseStringArray(root.optJSONArray("examples"))

        val defsArr = root.optJSONArray("definitions")
        val definitions = if (defsArr != null) {
            (0 until defsArr.length()).mapNotNull { ConceptDefinition.fromJsonObject(defsArr.optJSONObject(it)) }
        } else idea?.definitions.orEmpty()

        val parsedElements = parseBoardElements(root.optJSONArray("boardElements") ?: root.optJSONArray("elements"), boardId)
        val hasRealDrawing = parsedElements.any {
            (it.type == BoardElementType.VECTOR_PRIMITIVE && it.primitives.size >= 2) ||
                (it.type == BoardElementType.SVG_PATH && it.svgStrokes.isNotEmpty())
        }
        val elements = if (hasRealDrawing) {
            parsedElements
        } else {
            val synthesized = synthesizeConceptVectorDiagram(
                elementId = "${boardId}_auto_diagram",
                title = title,
                keyPoints = keyPoints,
                definitions = definitions
            )
            listOf(synthesized) + parsedElements
        }

        val segments = parseSpokenSegments(root.optJSONArray("segments"), boardId, title, keyPoints)
        val parsedCues = ClassroomTimelineCue.listFromJsonArray(root.optJSONArray("timelineCues"))

        val questions = InBoardQuestion.listFromJsonArray(root.optJSONArray("questions")).map {
            it.copy(conceptIndex = ideaIndex, conceptTitle = it.conceptTitle.ifBlank { title })
        }

        val checklist = IdeaCompletenessChecklist(
            requiredPoints = idea?.subPoints?.takeIf { it.isNotEmpty() } ?: keyPoints
        )

        val preliminaryBoard = ClassroomBoard(
            id = boardId,
            kind = ClassroomBoardKind.CONCEPT,
            title = title,
            conceptIndex = ideaIndex,
            summary = summary,
            keyPoints = keyPoints,
            examples = examples,
            relationToPrevious = relation,
            difficultConcepts = idea?.difficultTerms.orEmpty(),
            definitions = definitions,
            boardElements = elements,
            segments = segments,
            questions = questions,
            isExplained = false,
            isPrepared = true,
            sourceCitation = idea?.sourceRef.orEmpty(),
            lastSpokenSegmentIndex = 0,
            timelineCues = parsedCues,
            teachingStatus = IdeaTeachingStatus.READY,
            spokenSegmentIndices = emptySet(),
            checklist = checklist
        )

        val resolvedCues = if (parsedCues.isNotEmpty()) {
            parsedCues
        } else {
            com.example.domain.tutor.ClassroomTimelineEngine.resolveEffectiveCues(preliminaryBoard)
        }
        return preliminaryBoard.copy(timelineCues = resolvedCues)
    }

    fun buildTargetedActionPrompt(
        action: ProfessorControlAction,
        board: ClassroomBoard,
        currentSegmentText: String,
        chunks: List<PdfChunkEntity>,
        language: AppLanguage
    ): String {
        val langRule = if (language == AppLanguage.AR) {
            "Respond in clear, warm Modern Standard Arabic suitable for live voice reading (no markdown symbols in spokenText)."
        } else {
            "Respond in clear, warm academic English suitable for live voice reading (no markdown symbols in spokenText)."
        }
        val actionDirective = when (action) {
            ProfessorControlAction.RE_EXPLAIN_CURRENT ->
                "Re-explain ONLY the current point below from a fresh, clearer angle with an intuitive analogy. Do NOT restart the whole lesson."
            ProfessorControlAction.EXTRA_EXAMPLE ->
                "Provide 1-2 fresh, concrete, step-by-step examples illustrating this exact idea, grounded in the study material."
            ProfessorControlAction.SIMPLIFY_IDEA ->
                "Simplify this idea to beginner-friendly everyday language using short sentences and a memorable analogy while staying 100% accurate."
            ProfessorControlAction.MORE_DETAIL ->
                "Go deeper into this idea with rigorous academic detail, underlying mechanisms, edge cases, and exam nuances from the source."
            ProfessorControlAction.SUMMARIZE_IDEA ->
                "Produce a crisp, high-retention 3-bullet recap of this idea and a 30-second spoken summary."
            ProfessorControlAction.REDRAW_DIAGRAM ->
                "Draw a BRAND NEW, super-clear step-by-step VECTOR_PRIMITIVE diagram (6-10 primitives with labels & arrows) explaining this exact concept visually while narrating each part drawn."
            else -> "Clarify the current idea concisely."
        }
        val sourceText = buildChunksContext(chunks, maxChars = 6_500)

        return """
            You are an interactive university professor responding immediately to a student's control button during a live lesson.
            $langRule
            TASK: $actionDirective

            CURRENT BOARD TITLE: ${board.title}
            CURRENT BOARD KEY POINTS: ${board.keyPoints.joinToString(" | ")}
            CURRENT SPOKEN POINT: ${currentSegmentText.ifBlank { board.summary }}

            SOURCE MATERIAL:
            $sourceText

            Return ONLY valid JSON matching:
            {
              "addedExample": "Optional new worked example string (empty if not applicable)",
              "boardElements": [
                {
                  "id": "el_act_1",
                  "type": "VECTOR_PRIMITIVE | DEFINITION | FLOWCHART | EQUATION | TABLE",
                  "title": "Card or diagram title",
                  "content": "Concise board note",
                  "primitives": [
                    { "type": "RECT | CIRCLE | ELLIPSE | ARROW | LINE | LABEL", "x1": 0.15, "y1": 0.25, "x2": 0.42, "y2": 0.55, "label": "Component", "colorRole": "CHALK_CYAN", "filled": true }
                  ],
                  "flowSteps": ["point 1", "point 2"],
                  "isFromSource": true,
                  "sourceCitation": ""
                }
              ],
              "segments": [
                {
                  "segmentId": "seg_act_1",
                  "spokenText": "Natural spoken professor response (one clear answer, then one guiding question, no markdown symbols)",
                  "displayCaption": "Readable caption matching speech",
                  "linkedElementIds": ["el_act_1"],
                  "isFromSource": true,
                  "sourceCitation": "",
                  "tutorExpression": "POINTING_BOARD | EXPLAINING | ENCOURAGING"
                }
              ]
            }
        """.trimIndent()
    }

    fun parseTargetedActionResponse(
        rawJson: String,
        action: ProfessorControlAction,
        boardId: String
    ): Triple<List<SpokenBoardSegment>, List<SmartboardElement>, String> {
        val root = JSONObject(rawJson)
        val tag = "${boardId}_${action.name.lowercase()}_${System.currentTimeMillis() % 10_000}"
        val elements = parseBoardElements(root.optJSONArray("boardElements") ?: root.optJSONArray("elements"), tag)
        val segments = parseSpokenSegments(root.optJSONArray("segments"), tag, action.name, emptyList())
        val addedExample = root.optString("addedExample").trim()
        return Triple(segments, elements, addedExample)
    }

    fun buildInBoardMultiQuizPrompt(
        subjectTitle: String,
        plan: LessonPreparationPlan,
        ideaIndices: List<Int>,
        questionCount: Int,
        difficulty: ExamDifficulty,
        chunks: List<PdfChunkEntity>,
        language: AppLanguage,
        avoidPrompts: List<String> = emptyList()
    ): String {
        val langRule = if (language == AppLanguage.AR) {
            "Write all quiz questions, 4 options, hints, and explanations in clear Modern Standard Arabic (keeping technical terms when useful)."
        } else {
            "Write all quiz questions, 4 options, hints, and explanations in clear academic English."
        }
        val coveredIdeas = plan.mainIdeas
            .filter { ideaIndices.isEmpty() || it.ideaIndex in ideaIndices }
            .joinToString("\n") { "- Idea #${it.ideaIndex}: ${it.title} (${it.subPoints.joinToString(", ")})" }
        val sourceText = buildChunksContext(chunks, maxChars = 10_500)
        val avoidBlock = if (avoidPrompts.isNotEmpty()) {
            "\nDO NOT REPEAT OR PARAPHRASE THESE ALREADY-GENERATED QUESTIONS:\n" +
                avoidPrompts.take(15).joinToString("\n") { "- $it" }
        } else ""

        return """
            You are creating an official university-grade MULTIPLE-CHOICE ONLY (MCQ) classroom exam grounded strictly in the lesson material.
            $langRule

            SUBJECT: $subjectTitle
            LESSON: ${plan.lessonTitle}
            REQUIRED QUESTION COUNT: $questionCount
            DIFFICULTY: ${difficulty.name}
            IDEAS TO COVER:
            $coveredIdeas$avoidBlock

            SOURCE MATERIAL:
            $sourceText

            Return ONLY valid JSON:
            {
              "questions": [
                {
                  "id": "quiz_q_1",
                  "type": "MCQ",
                  "conceptIndex": 0,
                  "conceptTitle": "Idea title",
                  "prompt": "Clear, unambiguous multiple-choice question text",
                  "options": [
                    "First distinct option",
                    "Second distinct option",
                    "Third distinct option",
                    "Fourth distinct option"
                  ],
                  "correctAnswer": "EXACT verbatim copy of the single correct option from options[]",
                  "hint": "Helpful pedagogical hint without giving away the answer",
                  "explanation": "Clear authoritative explanation of why this option is right and why distractors are wrong",
                  "difficulty": "${difficulty.name}"
                }
              ]
            }

            STRICT MANDATORY RULES (ZERO EXCEPTIONS):
            1. EVERY SINGLE QUESTION MUST BE `"type": "MCQ"` ONLY.
            2. STRICTLY FORBIDDEN: TRUE_FALSE, FILL_BLANK, SHORT_ANSWER, essay, or open-ended written questions. Any non-MCQ question will be rejected by our validator.
            3. EVERY question MUST have AT LEAST 4 clear, plausible, DISTINCT options in `"options"` (no duplicate or empty options, no "All of the above" filler unless scientifically meaningful).
            4. `"correctAnswer"` MUST be an EXACT verbatim copy of ONE of the 4 options in `"options"`.
            5. Generate EXACTLY $questionCount distinct MCQ questions distributed across the covered ideas with accurate `conceptIndex`.
            6. Include a clear, educational `"explanation"` for EVERY question so the student learns from every answer.
        """.trimIndent()
    }

    /**
     * Pure-Kotlin strict MCQ validator & filter (100% unit-testable on JVM):
     * - Rejects any question whose type != MCQ.
     * - Rejects any question with fewer than 4 distinct non-blank options.
     * - Rejects any question whose correctAnswer cannot be unambiguously matched to 1 option.
     * - Deduplicates repeated prompts.
     */
    fun validateAndFilterStrictMcq(questions: List<InBoardQuestion>): List<InBoardQuestion> {
        val seenPrompts = mutableSetOf<String>()
        return questions.mapNotNull { q ->
            val normalized = q.normalizedMcqOrNull() ?: return@mapNotNull null
            val key = normalized.prompt.lowercase().replace(Regex("\\s+"), " ")
            if (!seenPrompts.add(key)) return@mapNotNull null
            normalized
        }
    }

    fun parseInBoardQuizQuestions(rawJson: String): List<InBoardQuestion> {
        val root = JSONObject(rawJson)
        val parsed = InBoardQuestion.listFromJsonArray(root.optJSONArray("questions"))
        return validateAndFilterStrictMcq(parsed)
    }

    fun buildEvaluateAnswerPrompt(
        question: InBoardQuestion,
        studentAnswer: String,
        chunks: List<PdfChunkEntity>,
        language: AppLanguage
    ): String {
        val langRule = if (language == AppLanguage.AR) {
            "Respond in encouraging, constructive Modern Standard Arabic as a supportive professor (no markdown symbols)."
        } else {
            "Respond in encouraging, constructive academic English as a supportive professor (no markdown symbols)."
        }
        val sourceSnippet = buildChunksContext(chunks, maxChars = 4_500)
        return """
            Evaluate the student's answer to this classroom question accurately and fairly.
            $langRule

            QUESTION (${question.type.key}): ${question.prompt}
            REFERENCE ANSWER: ${question.correctAnswer}
            REFERENCE EXPLANATION: ${question.explanation}
            STUDENT ANSWER: $studentAnswer

            SOURCE CONTEXT:
            $sourceSnippet

            Return ONLY valid JSON:
            {
              "isCorrect": true,
              "feedback": "Encouraging confirmation if correct, or gentle correction + clear explanation if incorrect or partial (2-3 sentences)."
            }
        """.trimIndent()
    }

    fun parseAnswerEvaluation(rawJson: String, fallbackExplanation: String): Pair<Boolean, String> {
        val root = JSONObject(rawJson)
        val isCorrect = root.optBoolean("isCorrect", false)
        val feedback = root.optString("feedback").trim().ifBlank { fallbackExplanation }
        return isCorrect to feedback
    }

    private fun parseStringArray(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optString(it).trim().takeIf { s -> s.isNotEmpty() } }
    }

    private fun parseBoardElements(arr: JSONArray?, prefix: String): List<SmartboardElement> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val obj = arr.optJSONObject(i) ?: return@mapNotNull null
            val parsed = SmartboardElement.fromJsonObject(obj) ?: return@mapNotNull null
            val hasVisualOrText = parsed.title.isNotEmpty() ||
                parsed.content.isNotEmpty() ||
                parsed.flowSteps.isNotEmpty() ||
                parsed.primitives.isNotEmpty() ||
                parsed.svgStrokes.isNotEmpty() ||
                parsed.tableRows.isNotEmpty()
            if (!hasVisualOrText) return@mapNotNull null

            val resolvedId = obj.optString("id").trim().ifBlank { "${prefix}_el_${i + 1}" }
            val fallbackBullets = if (parsed.flowSteps.isEmpty()) {
                parseStringArray(obj.optJSONArray("bullets"))
            } else parsed.flowSteps

            // Auto-upgrade element type if primitives or svgStrokes are provided under a generic type
            val resolvedType = when {
                parsed.primitives.isNotEmpty() && parsed.type == BoardElementType.TEXT_NOTE -> BoardElementType.VECTOR_PRIMITIVE
                parsed.svgStrokes.isNotEmpty() && parsed.type == BoardElementType.TEXT_NOTE -> BoardElementType.SVG_PATH
                parsed.tableRows.isNotEmpty() && parsed.type == BoardElementType.TEXT_NOTE -> BoardElementType.TABLE
                else -> parsed.type
            }
            parsed.copy(
                id = resolvedId,
                type = resolvedType,
                flowSteps = fallbackBullets
            )
        }
    }

    /**
     * Synthesizes a rich, domain-aware, progressive multi-step vector diagram strictly from
     * the board's real extracted title, key points, and definitions when Gemini omits explicit
     * vector primitives — ensuring every lesson board (Cell biology, Nervous pathways, Equations,
     * or General concepts) always draws a real interactive chalkboard figure step-by-step.
     */
    fun synthesizeConceptVectorDiagram(
        elementId: String,
        title: String,
        keyPoints: List<String>,
        definitions: List<ConceptDefinition>
    ): SmartboardElement {
        val combinedLower = (listOf(title) + keyPoints + definitions.map { "${it.term} ${it.definition}" })
            .joinToString(" ")
            .lowercase()

        val branchItems = buildList {
            keyPoints.take(4).forEach { add(it.trim() to "") }
            if (size < 4) {
                definitions.take(4 - size).forEach { add(it.term.trim() to it.definition.trim().take(28)) }
            }
        }.filter { it.first.isNotEmpty() }.ifEmpty { listOf(title to "") }.take(4)

        val primitives = mutableListOf<WhiteboardDrawingPrimitive>()

        val isCellTopic = listOf("خلية", "الخلية", "cell", "غشاء", "نواة", "nucleus", "membrane", "cytoplasm", "سيتوبلازم", "ميتوكوندريا", "organelle")
            .any { combinedLower.contains(it) }
        val isNeuralOrPathwayTopic = listOf("عصب", "العصبي", "nervous", "neuron", "axon", "synapse", "سيال", "مسار", "pathway", "signal", "دورة", "مراحل")
            .any { combinedLower.contains(it) }
        val isEquationTopic = listOf("معادلة", "المعادلة", "equation", "formula", "قانون", "حل", "solve", "=")
            .any { combinedLower.contains(it) }

        when {
            isCellTopic -> {
                // Concentric Cell Architecture: Membrane -> Cytoplasm -> Nucleus -> Organelle Callouts
                primitives.add(
                    WhiteboardDrawingPrimitive(
                        type = DrawingPrimitiveType.ELLIPSE,
                        x1 = 0.08f, y1 = 0.12f, x2 = 0.64f, y2 = 0.88f,
                        label = branchItems.getOrNull(0)?.first?.take(28) ?: title.take(28),
                        colorRole = ChalkColorRole.CHALK_CYAN,
                        filled = true
                    )
                )
                primitives.add(
                    WhiteboardDrawingPrimitive(
                        type = DrawingPrimitiveType.CIRCLE,
                        x1 = 0.36f, y1 = 0.48f, radius = 0.13f,
                        label = branchItems.getOrNull(1)?.first?.take(22) ?: "Nucleus",
                        colorRole = ChalkColorRole.CHALK_YELLOW,
                        filled = true
                    )
                )
                val organelleSlots = listOf(
                    Triple(0.18f, 0.28f, ChalkColorRole.CHALK_GREEN),
                    Triple(0.50f, 0.72f, ChalkColorRole.CHALK_CORAL)
                )
                branchItems.drop(2).take(2).forEachIndexed { idx, (lbl, sub) ->
                    val (ox, oy, col) = organelleSlots[idx]
                    primitives.add(
                        WhiteboardDrawingPrimitive(
                            type = DrawingPrimitiveType.ELLIPSE,
                            x1 = ox - 0.06f, y1 = oy - 0.05f, x2 = ox + 0.06f, y2 = oy + 0.05f,
                            colorRole = col,
                            filled = true
                        )
                    )
                    val boxY1 = if (idx == 0) 0.16f else 0.56f
                    primitives.add(
                        WhiteboardDrawingPrimitive(
                            type = DrawingPrimitiveType.ARROW,
                            x1 = ox + 0.06f, y1 = oy, x2 = 0.69f, y2 = boxY1 + 0.10f,
                            colorRole = ChalkColorRole.CHALK_WHITE
                        )
                    )
                    primitives.add(
                        WhiteboardDrawingPrimitive(
                            type = DrawingPrimitiveType.RECT,
                            x1 = 0.70f, y1 = boxY1, x2 = 0.96f, y2 = boxY1 + 0.24f,
                            label = lbl.take(26),
                            subLabel = sub.take(24),
                            colorRole = col,
                            filled = true
                        )
                    )
                }
            }

            isNeuralOrPathwayTopic -> {
                // Directional Signal Pathway: Ordered nodes connected with signal-direction arrows
                val count = branchItems.size.coerceIn(2, 4)
                val nodeW = if (count <= 3) 0.24f else 0.19f
                val gap = if (count <= 3) 0.09f else 0.055f
                val totalW = count * nodeW + (count - 1) * gap
                val startX = ((1f - totalW) / 2f).coerceAtLeast(0.04f)
                val colors = listOf(
                    ChalkColorRole.CHALK_CYAN,
                    ChalkColorRole.CHALK_YELLOW,
                    ChalkColorRole.CHALK_GREEN,
                    ChalkColorRole.CHALK_CORAL
                )
                primitives.add(
                    WhiteboardDrawingPrimitive(
                        type = DrawingPrimitiveType.LABEL,
                        x1 = 0.50f, y1 = 0.12f,
                        label = title.take(36),
                        colorRole = ChalkColorRole.CHALK_YELLOW
                    )
                )
                branchItems.take(count).forEachIndexed { idx, (lbl, sub) ->
                    val x1 = startX + idx * (nodeW + gap)
                    val x2 = x1 + nodeW
                    primitives.add(
                        WhiteboardDrawingPrimitive(
                            type = if (idx == 0) DrawingPrimitiveType.ELLIPSE else DrawingPrimitiveType.RECT,
                            x1 = x1, y1 = 0.34f, x2 = x2, y2 = 0.72f,
                            label = lbl.take(26),
                            subLabel = sub.take(22),
                            colorRole = colors[idx % colors.size],
                            filled = true
                        )
                    )
                    if (idx < count - 1) {
                        primitives.add(
                            WhiteboardDrawingPrimitive(
                                type = DrawingPrimitiveType.ARROW,
                                x1 = x2 + 0.005f, y1 = 0.53f,
                                x2 = x2 + gap - 0.005f, y2 = 0.53f,
                                label = "→",
                                colorRole = ChalkColorRole.CHALK_YELLOW
                            )
                        )
                    }
                }
            }

            isEquationTopic -> {
                // Step-by-Step Equation Derivation Stack with Sequential Highlight Arrows
                val steps = branchItems.take(4)
                val stepH = 0.15f
                val gapY = 0.07f
                val colors = listOf(
                    ChalkColorRole.CHALK_YELLOW,
                    ChalkColorRole.CHALK_CYAN,
                    ChalkColorRole.CHALK_GREEN,
                    ChalkColorRole.CHALK_CORAL
                )
                steps.forEachIndexed { idx, (lbl, sub) ->
                    val y1 = 0.08f + idx * (stepH + gapY)
                    val y2 = (y1 + stepH).coerceAtMost(0.94f)
                    primitives.add(
                        WhiteboardDrawingPrimitive(
                            type = DrawingPrimitiveType.RECT,
                            x1 = 0.10f, y1 = y1, x2 = 0.90f, y2 = y2,
                            label = "${idx + 1}. ${lbl.take(40)}",
                            subLabel = sub.take(32),
                            colorRole = colors[idx % colors.size],
                            filled = true
                        )
                    )
                    if (idx < steps.lastIndex) {
                        primitives.add(
                            WhiteboardDrawingPrimitive(
                                type = DrawingPrimitiveType.ARROW,
                                x1 = 0.50f, y1 = y2 + 0.005f,
                                x2 = 0.50f, y2 = (y2 + gapY - 0.005f).coerceAtMost(0.95f),
                                colorRole = ChalkColorRole.CHALK_WHITE
                            )
                        )
                    }
                }
            }

            else -> {
                // Central concept hub with branching labeled nodes
                primitives.add(
                    WhiteboardDrawingPrimitive(
                        type = DrawingPrimitiveType.ELLIPSE,
                        x1 = 0.34f, y1 = 0.08f, x2 = 0.66f, y2 = 0.28f,
                        label = title.take(36),
                        colorRole = ChalkColorRole.CHALK_YELLOW,
                        filled = true
                    )
                )
                val slots = listOf(
                    QuadSlot(0.05f, 0.44f, 0.30f, 0.68f, 0.38f, 0.27f, 0.18f, 0.43f, ChalkColorRole.CHALK_CYAN),
                    QuadSlot(0.36f, 0.46f, 0.64f, 0.70f, 0.50f, 0.28f, 0.50f, 0.45f, ChalkColorRole.CHALK_GREEN),
                    QuadSlot(0.70f, 0.44f, 0.95f, 0.68f, 0.62f, 0.27f, 0.82f, 0.43f, ChalkColorRole.CHALK_CORAL),
                    QuadSlot(0.28f, 0.75f, 0.72f, 0.93f, 0.50f, 0.70f, 0.50f, 0.75f, ChalkColorRole.CHALK_YELLOW)
                )
                branchItems.forEachIndexed { idx, (label, sub) ->
                    val slot = slots[idx % slots.size]
                    primitives.add(
                        WhiteboardDrawingPrimitive(
                            type = DrawingPrimitiveType.ARROW,
                            x1 = slot.ax1, y1 = slot.ay1, x2 = slot.ax2, y2 = slot.ay2,
                            colorRole = ChalkColorRole.CHALK_WHITE
                        )
                    )
                    primitives.add(
                        WhiteboardDrawingPrimitive(
                            type = DrawingPrimitiveType.RECT,
                            x1 = slot.x1, y1 = slot.y1, x2 = slot.x2, y2 = slot.y2,
                            label = label.take(34),
                            subLabel = sub.take(28),
                            colorRole = slot.color,
                            filled = true
                        )
                    )
                }
            }
        }

        return SmartboardElement(
            id = elementId,
            type = BoardElementType.VECTOR_PRIMITIVE,
            title = title,
            content = keyPoints.firstOrNull().orEmpty(),
            primitives = primitives,
            isFromSource = true,
            colorRole = ChalkColorRole.CHALK_CYAN
        )
    }

    private data class QuadSlot(
        val x1: Float, val y1: Float, val x2: Float, val y2: Float,
        val ax1: Float, val ay1: Float, val ax2: Float, val ay2: Float,
        val color: ChalkColorRole
    )

    private fun parseSpokenSegments(
        arr: JSONArray?,
        prefix: String,
        fallbackTitle: String,
        fallbackPoints: List<String>
    ): List<SpokenBoardSegment> {
        val parsed = if (arr != null) {
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                val spoken = sanitizeForTts(obj.optString("spokenText").trim())
                val caption = obj.optString("displayCaption").trim().ifBlank { spoken }
                if (spoken.isEmpty()) return@mapNotNull null
                SpokenBoardSegment(
                    segmentId = obj.optString("segmentId").trim().ifBlank { "${prefix}_seg_${i + 1}" },
                    spokenText = spoken,
                    displayCaption = caption,
                    linkedElementIds = parseStringArray(obj.optJSONArray("linkedElementIds")),
                    isFromSource = obj.optBoolean("isFromSource", true),
                    sourceCitation = obj.optString("sourceCitation").trim(),
                    tutorExpression = TutorExpression.fromKey(obj.optString("tutorExpression"))
                )
            }
        } else emptyList()

        if (parsed.isNotEmpty()) return parsed

        val fallbackSpeech = buildString {
            append(fallbackTitle)
            if (fallbackPoints.isNotEmpty()) {
                append(". ")
                append(fallbackPoints.joinToString(". "))
            }
        }.trim()
        return if (fallbackSpeech.isNotEmpty()) {
            listOf(
                SpokenBoardSegment(
                    segmentId = "${prefix}_seg_1",
                    spokenText = sanitizeForTts(fallbackSpeech),
                    displayCaption = fallbackSpeech,
                    tutorExpression = TutorExpression.EXPLAINING
                )
            )
        } else emptyList()
    }

    private fun sanitizeForTts(text: String): String {
        return text
            .replace("**", "")
            .replace("__", "")
            .replace("###", "")
            .replace("##", "")
            .replace("#", "")
            .replace("`", "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
