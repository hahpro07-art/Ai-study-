package com.example.data.ai

import com.example.core.AppLanguage
import com.example.data.local.PdfChunkEntity
import com.example.domain.tutor.LessonPreparationEngine
import org.json.JSONArray
import org.json.JSONObject

/**
 * Prompts and resilient JSON parsers for the 3-phase pre-preparation classroom system,
 * targeted professor control actions, in-board multi-question quizzes, and semantic grading.
 */
object ClassroomAiPrompts {

    fun buildChunksContext(chunks: List<PdfChunkEntity>, maxChars: Int = 11_000): String {
        val sb = StringBuilder()
        for (chunk in chunks) {
            val block = "[${chunk.fileName} | p.${chunk.pageNumber}]\n${chunk.text.trim()}\n\n"
            if (sb.length + block.length > maxChars) break
            sb.append(block)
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

        return """
            You are an expert university curriculum architect preparing a complete interactive classroom lesson BEFORE teaching starts (Phases 1 & 2: Full Lesson Analysis & Educational Structure).
            $langRule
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

        return """
            You are a real, engaging university professor preparing a rich interactive Smartboard for ONE specific main idea in the lesson.
            $langRule
            Teaching style preference: ${preferredStyle.key}
            Ground ALL explanations, examples, diagrams, equations, and questions strictly in the SOURCE MATERIAL below.

            SUBJECT: $subjectTitle
            LESSON: ${plan.lessonTitle}
            IDEA #${ideaIndex + 1} OF ${plan.mainIdeas.size}: ${idea.title}
            SUB-POINTS TO COVER: ${idea.subPoints.joinToString(" | ")}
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
                  "id": "el_${ideaIndex}_1",
                  "type": "DEFINITION | FLOWCHART | EQUATION | CALLOUT | TABLE",
                  "title": "Board card title",
                  "content": "Concise structured text or formula",
                  "flowSteps": ["Step 1", "Step 2"],
                  "sourceCitation": "File p.X"
                }
              ],
              "segments": [
                {
                  "segmentId": "seg_${ideaIndex}_1",
                  "spokenText": "Natural professor speech paragraph (70-110 words) ready for offline TTS reading, with clear punctuation for natural breath pauses. Do NOT include markdown asterisks or hashes.",
                  "displayCaption": "Clean readable subtitle matching what the professor says",
                  "linkedElementIds": ["el_${ideaIndex}_1"],
                  "isFromSource": true,
                  "sourceCitation": "File p.X",
                  "tutorExpression": "EXPLAINING | ENCOURAGING | QUESTIONING | POINTING_BOARD"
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

            QUALITY REQUIREMENTS:
            - Generate 4 to 6 rich `segments` (total ~380-550 spoken words for this idea) so the professor explains deeply, walks through examples, clarifies difficult concepts, and engages the student naturally.
            - NEVER put markdown symbols (*, **, #, `) inside `spokenText` so Android Native TextToSpeech reads it smoothly.
            - Generate 3 to 5 crisp visual `boardElements` for the Smartboard.
            - Generate 2 to 3 grounded `questions` (include at least 1 MCQ or TRUE_FALSE and 1 COMPREHENSION/APPLICATION/CONCEPT_LINK question).
            - Provide at least 2 concrete `examples`.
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

        val elements = parseBoardElements(root.optJSONArray("boardElements") ?: root.optJSONArray("elements"), boardId)
        val segments = parseSpokenSegments(root.optJSONArray("segments"), boardId, title, keyPoints)

        val questions = InBoardQuestion.listFromJsonArray(root.optJSONArray("questions")).map {
            it.copy(conceptIndex = ideaIndex, conceptTitle = it.conceptTitle.ifBlank { title })
        }

        return ClassroomBoard(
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
            lastSpokenSegmentIndex = 0
        )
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
                  "type": "DEFINITION | FLOWCHART | EQUATION | CALLOUT",
                  "title": "Card title",
                  "content": "Concise board note",
                  "flowSteps": ["point 1", "point 2"],
                  "sourceCitation": ""
                }
              ],
              "segments": [
                {
                  "segmentId": "seg_act_1",
                  "spokenText": "Natural spoken professor response (70-130 words, no markdown symbols)",
                  "displayCaption": "Readable caption matching speech",
                  "linkedElementIds": ["el_act_1"],
                  "isFromSource": true,
                  "sourceCitation": "",
                  "tutorExpression": "EXPLAINING | ENCOURAGING | POINTING_BOARD"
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
        language: AppLanguage
    ): String {
        val langRule = if (language == AppLanguage.AR) {
            "Write all quiz questions, options, hints, and explanations in clear Modern Standard Arabic (keeping technical terms when useful)."
        } else {
            "Write all quiz questions, options, hints, and explanations in clear academic English."
        }
        val coveredIdeas = plan.mainIdeas
            .filter { ideaIndices.isEmpty() || it.ideaIndex in ideaIndices }
            .joinToString("\n") { "- Idea #${it.ideaIndex}: ${it.title} (${it.subPoints.joinToString(", ")})" }
        val sourceText = buildChunksContext(chunks, maxChars = 10_000)

        return """
            You are creating an interactive in-board multi-question classroom quiz grounded strictly in the lesson material.
            $langRule

            SUBJECT: $subjectTitle
            LESSON: ${plan.lessonTitle}
            QUESTION COUNT: $questionCount
            DIFFICULTY: ${difficulty.name}
            IDEAS TO COVER:
            $coveredIdeas

            SOURCE MATERIAL:
            $sourceText

            Return ONLY valid JSON:
            {
              "questions": [
                {
                  "id": "quiz_q_1",
                  "type": "MCQ | TRUE_FALSE | FILL_BLANK | SHORT_ANSWER | COMPREHENSION | APPLICATION | CONCEPT_LINK",
                  "conceptIndex": 0,
                  "conceptTitle": "Idea title",
                  "prompt": "Clear question text",
                  "options": ["Option A", "Option B", "Option C", "Option D"],
                  "correctAnswer": "Exact matching option text (for MCQ/TRUE_FALSE) or canonical expected answer",
                  "hint": "Pedagogical hint that nudges thinking without giving away the answer",
                  "explanation": "Concise authoritative explanation of the right answer",
                  "difficulty": "${difficulty.name}"
                }
              ]
            }

            RULES:
            - Generate EXACTLY $questionCount distinct questions.
            - Mix question types naturally: include MCQ (4 options), TRUE_FALSE (options: ["${if (language == AppLanguage.AR) "صحيح" else "True"}", "${if (language == AppLanguage.AR) "خطأ" else "False"}"]), FILL_BLANK, and at least one COMPREHENSION, APPLICATION, or CONCEPT_LINK question.
            - Every question MUST specify the accurate `conceptIndex` from the covered ideas list above.
        """.trimIndent()
    }

    fun parseInBoardQuizQuestions(rawJson: String): List<InBoardQuestion> {
        val root = JSONObject(rawJson)
        return InBoardQuestion.listFromJsonArray(root.optJSONArray("questions"))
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
            val title = obj.optString("title").trim()
            val content = obj.optString("content").trim()
            val flowSteps = parseStringArray(obj.optJSONArray("flowSteps") ?: obj.optJSONArray("bullets"))
            if (title.isEmpty() && content.isEmpty() && flowSteps.isEmpty()) return@mapNotNull null
            SmartboardElement(
                id = obj.optString("id").trim().ifBlank { "${prefix}_el_${i + 1}" },
                type = BoardElementType.fromKey(obj.optString("type")),
                title = title,
                content = content,
                flowSteps = flowSteps,
                colorRole = ChalkColorRole.CHALK_CYAN,
                sourceCitation = obj.optString("sourceCitation").trim()
            )
        }
    }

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
