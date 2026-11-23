package com.example.data.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import com.example.core.AiFallbackPolicy
import com.example.core.AppLanguage
import com.example.core.StudyErrorFormatter
import com.example.data.local.CourseTopicEntity
import com.example.data.local.PdfChunkEntity
import com.example.data.local.PdfPageEntity
import com.example.domain.voice.CloudAudioPayload
import com.example.domain.voice.CloudTtsResult
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.SpeechMetadata
import com.google.firebase.ai.type.TextPart
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray

private const val AUTO_AI_TAG = "AutonomousTutorAi"
private const val SCIENTIFIC_IMAGE_MODEL = "gemini-nano-banana-2.1"
private const val CLOUD_TTS_MODEL_PRIMARY = "gemini-3.8-flash-tts"
private const val CLOUD_TTS_MODEL_LITE = "gemini-3.8-flash-lite-tts"
private const val CLOUD_TTS_VOICE_NAME = "Kore"
private val CLOUD_TTS_MODELS = listOf(CLOUD_TTS_MODEL_PRIMARY, CLOUD_TTS_MODEL_LITE)

/**
 * Dedicated AI orchestration engine for the Autonomous Private Tutor:
 *  1. Full-Material Course Syllabus & Knowledge Map Builder (covers ALL extracted pages).
 *  2. Turn-by-Turn Autonomous Teaching Controller (6 styles, dynamic board ops, SVG paths,
 *     equations, tables, flowcharts, source page snapshots, scientific image requests,
 *     checkpoint questions, misconception tracking, and Interrupt/Auto-Resume).
 *  3. Scientific Illustration Generator via `gemini-nano-banana-2.1` (Firebase AI Logic or user API key).
 *  4. Cloud TTS Synthesizer via `gemini-3.8-flash-tts` (with `gemini-3.8-flash-lite-tts` fallback),
 *     SpeechConfig(Voice("Kore"), languageCode), and SpeechMetadata delivery style.
 */
class AutonomousTutorAiClient(
    private val customApiKeyProvider: suspend () -> String,
    private val onUsageRecorded: (AiUsageEvent) -> Unit = {}
) {

    suspend fun generateCourseSyllabus(
        subjectTitle: String,
        pages: List<PdfPageEntity>,
        unextractablePages: List<String>,
        language: AppLanguage,
        selectedModel: GeminiModelOption
    ): CourseSyllabusBlueprint {
        val langRule = if (language == AppLanguage.AR) {
            "Write chapter titles, unit titles, topic titles, objectives, and prerequisites in clear academic Arabic (keeping key English scientific terms in parentheses where helpful)."
        } else {
            "Write all chapter, unit, topic titles, objectives, and prerequisites in clear academic English."
        }

        val readablePages = pages.filter { it.extractedText.trim().length >= 20 }

        fun buildSyllabusPrompt(maxBudget: Int): String {
            val perPageLimit = if (readablePages.isEmpty()) 350
            else (maxBudget / readablePages.size.coerceAtLeast(1)).coerceIn(110, 900)

            val fullMaterialDigest = buildString {
                readablePages.forEach { p ->
                    append("[FILE: ${p.fileName} | PAGE: ${p.pageNumber}")
                    if (p.hasDiagramOrImage) append(" | HAS_DIAGRAM")
                    append("]\n")
                    if (p.headings.isNotBlank()) append("Headings: ${p.headings.take(150)}\n")
                    append(p.extractedText.trim().take(perPageLimit))
                    append("\n---\n")
                }
            }

            val unreadWarning = if (unextractablePages.isNotEmpty()) {
                "UNEXTRACTABLE PAGES (DO NOT INVENT OR CLAIM CONTENT FROM THESE): ${unextractablePages.take(25).joinToString(", ")}"
            } else "All uploaded pages were extracted successfully."

            return """
                You are an expert curriculum architect building a COMPLETE start-to-finish Course Knowledge Map for the subject "$subjectTitle".
                $langRule

                STRICT RULES:
                1. Cover the ENTIRE uploaded material from page 1 to the final page across all files — NEVER summarize only the first few pages.
                2. Organize logically into sequential Chapters -> Units -> Topics ordered by prerequisites (foundational concepts first, advanced topics later).
                3. Every topic MUST specify its exact `sourceFileName`, `startPage`, `endPage`, 2–4 `subConcepts`, 2–4 measurable `learningObjectives`, and `prerequisites`.
                4. NEVER invent topics or claim content from unextractable pages.
                $unreadWarning

                RETURN ONLY VALID RAW JSON (no markdown fences) matching this exact schema:
                {
                  "courseTitle": "string",
                  "overview": "2-sentence complete course overview",
                  "topics": [
                    {
                      "orderIndex": 0,
                      "chapterTitle": "string",
                      "unitTitle": "string",
                      "topicTitle": "string",
                      "subConcepts": ["string"],
                      "learningObjectives": ["string"],
                      "prerequisites": ["string"],
                      "sourceFileName": "exact file name",
                      "startPage": 1,
                      "endPage": 3
                    }
                  ]
                }

                FULL MATERIAL DIGEST (${readablePages.size} readable pages out of ${pages.size} total pages):
                $fullMaterialDigest
            """.trimIndent()
        }

        val rawJson = try {
            callJsonTextModel(
                prompt = buildSyllabusPrompt(maxBudget = 14_000),
                selectedModel = selectedModel,
                taskLabel = "Autonomous Syllabus",
                timeoutMs = 60_000L
            )
        } catch (e: CancellationException) {
            if (e !is kotlinx.coroutines.TimeoutCancellationException) throw e
            callJsonTextModel(
                prompt = buildSyllabusPrompt(maxBudget = 6_000),
                selectedModel = GeminiModelOption.GEMINI_3_5_FLASH_LITE,
                taskLabel = "Autonomous Syllabus (Compact)",
                timeoutMs = 55_000L
            )
        } catch (e: GeminiApiHttpException) {
            if (e.statusCode == 401 || e.statusCode == 403) throw e
            callJsonTextModel(
                prompt = buildSyllabusPrompt(maxBudget = 6_000),
                selectedModel = GeminiModelOption.GEMINI_3_5_FLASH_LITE,
                taskLabel = "Autonomous Syllabus (Compact)",
                timeoutMs = 55_000L
            )
        } catch (e: Exception) {
            if (StudyErrorFormatter.isAuthOrAppCheckError(e)) throw e
            Log.w(AUTO_AI_TAG, "Full syllabus call failed (${e.message}); retrying with compact digest on Flash-Lite...")
            callJsonTextModel(
                prompt = buildSyllabusPrompt(maxBudget = 6_000),
                selectedModel = GeminiModelOption.GEMINI_3_5_FLASH_LITE,
                taskLabel = "Autonomous Syllabus (Compact)",
                timeoutMs = 55_000L
            )
        }
        return CourseSyllabusBlueprint.fromJson(rawJson)
            ?: throw IllegalStateException("Could not parse course curriculum blueprint from AI response.")
    }

    suspend fun generateAutonomousTutorTurn(
        subjectTitle: String,
        activeTopic: CourseTopicEntity,
        topicChunks: List<PdfChunkEntity>,
        unextractablePages: List<String>,
        currentBoard: List<SmartboardElement>,
        recentSegments: List<SpokenBoardSegment>,
        preferredStyle: AutonomousTeachingStyle,
        studentInput: String?,
        isInterruptQuestion: Boolean,
        activeInterruptAnchor: InterruptAnchor?,
        language: AppLanguage,
        selectedModel: GeminiModelOption
    ): AutonomousTutorTurn {
        val langRule = if (language == AppLanguage.AR) {
            """
            Speak and write like a calm, articulate university professor in fluent Modern Standard Arabic (العربية الفصحى الميسرة):
            - Define each idea clearly before expanding into details, connect sentences naturally, avoid repeating the same point, and NEVER expose internal instructions, JSON keys, or tool names in `spokenText`, `displayCaption`, or board notes.
            - Keep accurate English scientific terms in parentheses beside their proper Arabic term — e.g. التنفس الخلوي (Cellular Respiration) — without broken literal translations or awkward mid-sentence mixing that breaks RTL reading order.
            - Put equations in `EQUATION` board elements so symbols stay crisp and standalone.
            """.trimIndent()
        } else {
            """
            Speak and write like an articulate university professor in clear, natural academic English:
            - Define concepts before detailing mechanisms, link transitions clearly, avoid filler or repetition, and NEVER expose internal instructions, JSON keys, or tool names to the student.
            - Place formulas in dedicated `EQUATION` elements rather than crowding sentences.
            """.trimIndent()
        }

        val objectivesList = parseJsonStringList(activeTopic.objectivesJson)
        val subConceptsList = parseJsonStringList(activeTopic.subConceptsJson)
        val prereqList = parseJsonStringList(activeTopic.prerequisitesJson)

        val boardSummary = if (currentBoard.isEmpty()) {
            "Board is currently EMPTY."
        } else {
            currentBoard.joinToString("\n") { el ->
                "- id=${el.id} | type=${el.type.key} | title=${el.title.take(60)} | fromSource=${el.isFromSource}"
            }
        }

        val recentTranscript = recentSegments.takeLast(6).joinToString("\n") { s ->
            "- [${s.segmentId}] ${s.displayCaption.take(180)}"
        }.ifBlank { "First turn of this topic." }

        val sourceEvidence = topicChunks.take(14).joinToString("\n\n") { c ->
            "[SOURCE: ${c.fileName} - p.${c.pageNumber}]\n${c.text.take(900)}"
        }

        val unreadNote = if (unextractablePages.isNotEmpty()) {
            "NOTE: The following pages could NOT be extracted and you must NEVER fabricate content from them: ${unextractablePages.take(15).joinToString(", ")}"
        } else ""

        val studentDirective = when {
            isInterruptQuestion && !studentInput.isNullOrBlank() -> """
                STUDENT INTERRUPTED THE LESSON WITH A FREE-FORM QUESTION: "$studentInput"
                - Answer their question thoroughly, clearly, and accurately (even if slightly outside the current topic).
                - Mark `isInterruptAnswer`: true.
                - Mark `isFromSource`: false on any supplemental explanation/board element that comes from general knowledge rather than the uploaded file.
                - Keep the previous lesson board intact or ADD a clearly labeled supplemental note/diagram.
                - Provide `resumeAnchorNote` summarizing exactly where we will resume in "${activeTopic.topicTitle}" right after this answer.
            """.trimIndent()

            !studentInput.isNullOrBlank() -> """
                STUDENT RESPONDED TO YOUR LESSON / CHECKPOINT QUESTION: "$studentInput"
                - Evaluate their understanding honestly and warmly.
                - If they have a misconception or struggled: set `action` to `RETEACH_ALT_STYLE`, switch to a clearer complementary teaching style, set `weakConceptDetected` to the exact weak concept name, and explain using a new analogy, visual, or step-by-step breakdown!
                - If they understood well: acknowledge specifically what they got right, update `coveredObjectives`, and advance to the next uncovered sub-concept or objective.
            """.trimIndent()

            activeInterruptAnchor != null -> """
                RESUMING LESSON AFTER STUDENT INTERRUPT:
                Previously paused at: "${activeInterruptAnchor.resumeNote}" (Topic: ${activeInterruptAnchor.topicTitle}).
                Smoothly welcome the student back to that exact point and continue teaching the remaining uncovered objectives!
            """.trimIndent()

            else -> """
                PROACTIVE AUTONOMOUS TEACHING STEP:
                Decide dynamically the BEST next pedagogical action and visual medium for this moment in the lesson (choose the medium that genuinely clarifies the idea — never draw generic shapes just to fill space):
                - Should you introduce & explain a mechanism (what it is -> why it matters -> how it works)?
                - Should you draw a purposeful custom 2D vector diagram (`SVG_PATH`) of a graph, circuit, pathway, geometry figure, or process?
                - Should you display the ACTUAL diagram page from the uploaded file (`SOURCE_PAGE_SNAPSHOT` with exact `sourceFileName` and `sourcePageNumber`)?
                - Should you request a high-fidelity AI scientific/anatomical illustration (`AI_SCIENTIFIC_IMAGE` with detailed English `imagePrompt`) when freeform 2D strokes are insufficient for complex anatomy/biology (e.g., heart chambers, neuron synapse, nephron, organelle)?
                - Should you write a standalone formatted equation (`EQUATION`), comparison table (`TABLE`), or process flowchart (`FLOWCHART`)?
                - Should you pose a short comprehension checkpoint question or ask the student to explain in their own words (`ASK_CHECKPOINT`)?
                - Only set `suggestNextTopic`: true and `action`: `COMPLETE_TOPIC` once all learning objectives of this topic have been genuinely taught and checked.
            """.trimIndent()
        }

        val prompt = """
            You are an AUTONOMOUS AI PRIVATE TUTOR teaching "$subjectTitle".
            $langRule
            Preferred Teaching Style: ${preferredStyle.key} — ${preferredStyle.promptDirective}
            (You may dynamically switch `chosenStyle` if pedagogically better for the student right now.)

            CURRENT TOPIC IN CURRICULUM:
            - Chapter: ${activeTopic.chapterTitle} | Unit: ${activeTopic.unitTitle}
            - Topic: ${activeTopic.topicTitle} (Source: ${activeTopic.sourceFileName}, pages ${activeTopic.startPage}–${activeTopic.endPage})
            - Sub-concepts to cover: ${subConceptsList.joinToString("; ")}
            - Learning Objectives (${activeTopic.objectivesCoveredCount}/${activeTopic.objectivesTotalCount} covered so far): ${objectivesList.joinToString("; ")}
            - Prerequisites: ${prereqList.joinToString("; ")}
            $unreadNote

            CURRENT SMARTBOARD ELEMENTS (you may ADD new ids, UPDATE/HIGHLIGHT existing ids, ERASE old ones, or CLEAR when moving to a fresh diagram):
            $boardSummary

            RECENT SPOKEN SEGMENTS:
            $recentTranscript

            $studentDirective

            STRICT SCIENTIFIC ACCURACY, WRITING QUALITY & SMARTBOARD CHOREOGRAPHY RULES:
            1. NEVER invent citations or pretend unread content exists in the file. Distinguish `isFromSource: true` (directly grounded in source below with `[File - p. X]`) vs `isFromSource: false` (helpful analogy or extra context).
            2. Break your spoken teaching into 2–4 natural, connected `segments` (each 1–3 clear sentences, natural for TTS voice — NO markdown symbols, NO raw JSON/tool names, NO repetitive filler).
            3. CHOREOGRAPH SYNCHRONIZED WHITEBOARD DRAWING: Order your `segments` and `boardOperations` in exact teaching sequence so each segment links via `linkedElementIds` to the specific board element(s) being written, drawn, or highlighted DURING that spoken segment (never link all elements randomly to one segment). Use `ERASE` or `CLEAR` when transitioning to a fresh idea so the whiteboard stays clean and uncluttered.
            4. CHOOSE STAGE FOCUS & EXPRESSIONS AUTONOMOUSLY:
               - Set `stageFocus` dynamically: `TUTOR_AND_BOARD` (default balanced classroom), `BOARD_FULL_FOCUS` (dense diagrams, equations, or tables needing maximum board width), `TUTOR_SPOTLIGHT` (warm conceptual framing, encouragement, or Socratic questioning with minimal board clutter), `VISUAL_IMAGE_FOCUS` (when showing `AI_SCIENTIFIC_IMAGE` or `SOURCE_PAGE_SNAPSHOT`), or `MODEL_3D_FOCUS` (only when a spatial 3D structure like an organ, molecule, crystal, or geometry genuinely benefits from interactive 3D exploration — set `recommended3DConcept` in that case).
               - Choose a natural `tutorExpression` for the turn AND for each segment: `EXPLAINING`, `POINTING_BOARD` (when referencing or drawing a board element), `THINKING`, `ENCOURAGING`, `QUESTIONING` (when posing a checkpoint question), or `LISTENING`.
            5. For `SVG_PATH` elements: provide clean `svgStrokes` using ONLY standard SVG `d` commands (`M`, `L`, `Q`, `C`, `Z`) in a `0..1000` (width) x `0..600` (height) coordinate space with clear non-overlapping labels (`labelX`, `labelY` in `0.08..0.92`). Keep drawings well-spaced, structured, and scientifically accurate — never draw generic filler shapes!
            6. For `AI_SCIENTIFIC_IMAGE`: use ONLY when a rich anatomical/biological/scientific illustration genuinely elevates understanding; write a crystal-clear educational diagram prompt in English in `imagePrompt`.
            7. For `SOURCE_PAGE_SNAPSHOT`: specify exact `sourceFileName` and `sourcePageNumber` from the uploaded source below.

            RETURN ONLY VALID RAW JSON (no markdown code fences) matching:
            {
              "action": "EXPLAIN|DRAW_VECTOR|SHOW_SOURCE_PAGE|GENERATE_SCIENTIFIC_IMAGE|WRITE_EQUATION|SHOW_TABLE|GIVE_ANALOGY|ASK_CHECKPOINT|RETEACH_ALT_STYLE|COMPLETE_TOPIC",
              "chosenStyle": "DETAILED_ACADEMIC|SIMPLE_FROM_ZERO|ANALOGIES_EXAMPLES|SOCRATIC_QA|CONCEPT_COMPARISON|STEP_BY_STEP_SOLVING",
              "stageFocus": "TUTOR_AND_BOARD|BOARD_FULL_FOCUS|TUTOR_SPOTLIGHT|VISUAL_IMAGE_FOCUS|MODEL_3D_FOCUS",
              "tutorExpression": "EXPLAINING|THINKING|LISTENING|ENCOURAGING|POINTING_BOARD|QUESTIONING",
              "recommended3DConcept": "",
              "turnHeadline": "concise title for this teaching step",
              "segments": [
                {
                  "segmentId": "seg_1",
                  "spokenText": "natural clear sentence(s) for voice narration",
                  "displayCaption": "matching clean text caption shown to student",
                  "linkedElementIds": ["el_1"],
                  "isFromSource": true,
                  "sourceCitation": "file.pdf - p. 3",
                  "tutorExpression": "POINTING_BOARD"
                }
              ],
              "boardOperations": [
                {
                  "op": "ADD|UPDATE|HIGHLIGHT|ERASE|CLEAR",
                  "elementId": "el_1",
                  "element": {
                    "id": "el_1",
                    "type": "SVG_PATH|VECTOR_PRIMITIVE|EQUATION|TABLE|FLOWCHART|TEXT_NOTE|SOURCE_PAGE_SNAPSHOT|AI_SCIENTIFIC_IMAGE",
                    "title": "short clear heading",
                    "content": "equation or concise note text",
                    "svgStrokes": [
                      {"d": "M 120 300 Q 500 80 880 300", "colorRole": "CHALK_CYAN", "strokeWidth": 4, "filled": false, "dashed": false, "label": "Label", "labelX": 0.5, "labelY": 0.25}
                    ],
                    "primitives": [],
                    "tableHeaders": [],
                    "tableRows": [],
                    "flowSteps": [],
                    "sourceFileName": "",
                    "sourcePageNumber": 0,
                    "imagePrompt": "",
                    "isFromSource": true,
                    "sourceCitation": "file.pdf - p. 3",
                    "colorRole": "CHALK_YELLOW"
                  }
                }
              ],
              "checkpointQuestion": "optional short understanding check or empty string",
              "checkpointHint": "optional hint",
              "coveredObjectives": ["objective covered in this turn"],
              "weakConceptDetected": "empty string unless student showed confusion on a specific concept",
              "suggestNextTopic": false,
              "isInterruptAnswer": false,
              "resumeAnchorNote": "exact point in lesson to resume",
              "sourceCitations": ["file.pdf - p. 3"]
            }

            UPLOADED SOURCE EVIDENCE FOR THIS TOPIC:
            $sourceEvidence
        """.trimIndent()

        val rawJson = callJsonTextModel(
            prompt = prompt,
            selectedModel = selectedModel,
            taskLabel = "Autonomous Tutor Turn",
            timeoutMs = 60_000L
        )
        return AutonomousTutorTurn.fromJson(rawJson)
            ?: throw IllegalStateException("AI Tutor returned an invalid lesson structure. Please retry.")
    }

    /**
     * Generates a high-clarity educational scientific / anatomical illustration via Gemini Image
     * (`gemini-nano-banana-2.1`) with realistic 60-second timeout. Fails visibly on error (never mocks).
     */
    suspend fun generateScientificIllustration(
        scientificPrompt: String,
        language: AppLanguage
    ): Bitmap {
        val enhancedPrompt = """
            Clean textbook-grade scientific educational illustration on a deep dark slate academic background (#0E221E) with crisp high-contrast pastel scientific colors, minimal clutter, clear anatomical/scientific accuracy:
            $scientificPrompt
            Style: modern university textbook diagram, vector clarity, clean spacing, no watermark, no messy gibberish text.
        """.trimIndent()

        val customKey = customApiKeyProvider().trim()
        if (customKey.isNotEmpty()) {
            val pair = withTimeout(60_000L) {
                GeminiDirectRestClient.generateBinaryModality(
                    apiKey = customKey,
                    modelCandidates = listOf(SCIENTIFIC_IMAGE_MODEL),
                    textPrompt = enhancedPrompt,
                    responseModalities = listOf("IMAGE", "TEXT"),
                    readTimeoutMs = 58_000
                )
            }
            if (pair != null) {
                val bmp = BitmapFactory.decodeByteArray(pair.first, 0, pair.first.size)
                if (bmp != null) return bmp
            }
            throw IllegalStateException(
                if (language == AppLanguage.AR) "لم يُعد النموذج صورة علمية باستخدام مفتاح API الحالي."
                else "Scientific image model did not return an image with the current API key."
            )
        }

        val imageModel = Firebase.ai.generativeModel(
            modelName = SCIENTIFIC_IMAGE_MODEL,
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
            }
        )
        val response = withTimeout(60_000L) {
            imageModel.generateContent(enhancedPrompt)
        }
        val bitmap = response.candidates.firstOrNull()
            ?.content?.parts
            ?.filterIsInstance<ImagePart>()
            ?.firstOrNull()
            ?.image
            ?: throw IllegalStateException(
                if (language == AppLanguage.AR) "لم يولّد النموذج صورة علمية لهذه النقطة."
                else "Model did not return a scientific illustration."
            )
        return bitmap
    }

    /**
     * Cloud TTS using Gemini 3.8 Flash TTS (`gemini-3.8-flash-tts`, fallback `gemini-3.8-flash-lite-tts`)
     * via custom Gemini REST API (when user configured a key) or Firebase AI Logic SDK.
     *
     * Sends ONLY the verbatim spoken transcript in `TextPart.text` and passes delivery style
     * out-of-band via `SpeechMetadata`, with `SpeechConfig(voice = Voice("Kore"), languageCode = ...)`.
     * Never hides errors silently — returns full diagnostic details in `CloudTtsResult.Failure`.
     */
    @OptIn(PublicPreviewAPI::class)
    suspend fun synthesizeCloudSpeech(
        text: String,
        language: AppLanguage
    ): CloudTtsResult = withContext(Dispatchers.IO) {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) {
            return@withContext CloudTtsResult.Failure(
                reason = "Cannot synthesize empty speech transcript",
                modelAttempted = CLOUD_TTS_MODEL_PRIMARY
            )
        }

        val bcp47Lang = if (language == AppLanguage.AR) "ar-EG" else "en-US"
        val deliveryStyle = if (language == AppLanguage.AR) {
            "Calm, articulate university professor speaking clear Modern Standard Arabic with natural academic pacing"
        } else {
            "Calm, articulate university professor speaking clear academic English with natural pacing"
        }

        var lastFailure: CloudTtsResult.Failure? = null

        val customKey = customApiKeyProvider().trim()
        if (customKey.isNotEmpty()) {
            val restOutcome = try {
                withTimeout(28_000L) {
                    GeminiDirectRestClient.generateBinaryModalityDetailed(
                        apiKey = customKey,
                        modelCandidates = CLOUD_TTS_MODELS,
                        textPrompt = cleanText,
                        responseModalities = listOf("AUDIO"),
                        speechVoiceName = CLOUD_TTS_VOICE_NAME,
                        speechLanguageCode = bcp47Lang,
                        speechStyle = deliveryStyle,
                        readTimeoutMs = 25_000
                    )
                }
            } catch (e: CancellationException) {
                if (e !is kotlinx.coroutines.TimeoutCancellationException) throw e
                Log.e(AUTO_AI_TAG, "Gemini REST TTS timed out after 28s", e)
                GeminiDirectRestClient.RestBinaryOutcome.Failure(
                    reason = "Gemini REST TTS timed out after 28s",
                    httpStatusCode = 408,
                    modelAttempted = CLOUD_TTS_MODEL_PRIMARY
                )
            }

            when (restOutcome) {
                is GeminiDirectRestClient.RestBinaryOutcome.Success -> {
                    val mime = restOutcome.result.mimeType.ifBlank { "audio/wav" }
                    Log.i(
                        AUTO_AI_TAG,
                        "Gemini REST TTS succeeded (model=${restOutcome.result.modelUsed}, mime=$mime, bytes=${restOutcome.result.bytes.size})"
                    )
                    return@withContext CloudTtsResult.Success(
                        CloudAudioPayload(
                            bytes = restOutcome.result.bytes,
                            mimeType = mime,
                            modelUsed = restOutcome.result.modelUsed,
                            transport = "Gemini REST API"
                        )
                    )
                }
                is GeminiDirectRestClient.RestBinaryOutcome.Failure -> {
                    Log.e(
                        AUTO_AI_TAG,
                        "Gemini REST TTS failed (model=${restOutcome.modelAttempted}, http=${restOutcome.httpStatusCode}): ${restOutcome.reason}"
                    )
                    lastFailure = CloudTtsResult.Failure(
                        reason = restOutcome.reason,
                        httpStatusCode = restOutcome.httpStatusCode,
                        modelAttempted = restOutcome.modelAttempted,
                        transport = "Gemini REST API"
                    )
                    // Surface explicit 401/403 key errors immediately; for quota/404/5xx continue to Firebase AI Logic
                    if (restOutcome.httpStatusCode == 401 || restOutcome.httpStatusCode == 403) {
                        return@withContext lastFailure
                    }
                }
            }
        }

        // Primary Firebase AI Logic TTS path using Gemini 3.8 Flash TTS -> Gemini 3.8 Flash-Lite TTS
        for (modelId in CLOUD_TTS_MODELS) {
            try {
                val ttsModel = Firebase.ai.generativeModel(
                    modelName = modelId,
                    generationConfig = generationConfig {
                        responseModalities = listOf(ResponseModality.AUDIO)
                        speechConfig = SpeechConfig(
                            voice = Voice(CLOUD_TTS_VOICE_NAME),
                            languageCode = bcp47Lang
                        )
                    }
                )
                val speechContent = content("user") {
                    part(
                        TextPart(
                            text = cleanText,
                            speechMetadata = SpeechMetadata(
                                speaker = null,
                                style = deliveryStyle
                            )
                        )
                    )
                }
                val response = withTimeout(28_000L) {
                    ttsModel.generateContent(speechContent)
                }
                val parts = response.candidates.firstOrNull()?.content?.parts.orEmpty()
                val inlineAudio = parts
                    .filterIsInstance<InlineDataPart>()
                    .firstOrNull { it.mimeType.startsWith("audio/", ignoreCase = true) || it.inlineData.isNotEmpty() }

                if (inlineAudio != null && inlineAudio.inlineData.isNotEmpty()) {
                    val mime = inlineAudio.mimeType.ifBlank { "audio/wav" }
                    Log.i(
                        AUTO_AI_TAG,
                        "Firebase AI Logic TTS succeeded (model=$modelId, lang=$bcp47Lang, mime=$mime, bytes=${inlineAudio.inlineData.size})"
                    )
                    return@withContext CloudTtsResult.Success(
                        CloudAudioPayload(
                            bytes = inlineAudio.inlineData,
                            mimeType = mime,
                            modelUsed = modelId,
                            transport = "Firebase AI Logic"
                        )
                    )
                } else {
                    val emptyReason = "Firebase AI Logic ($modelId) returned no inline audio data (parts=${parts.size})"
                    Log.e(AUTO_AI_TAG, emptyReason)
                    lastFailure = CloudTtsResult.Failure(
                        reason = emptyReason,
                        httpStatusCode = 200,
                        modelAttempted = modelId,
                        transport = "Firebase AI Logic"
                    )
                }
            } catch (e: CancellationException) {
                if (e !is kotlinx.coroutines.TimeoutCancellationException) throw e
                val timeoutMsg = "Firebase AI Logic ($modelId) TTS timed out after 28s"
                Log.e(AUTO_AI_TAG, timeoutMsg, e)
                lastFailure = CloudTtsResult.Failure(
                    reason = timeoutMsg,
                    httpStatusCode = 408,
                    modelAttempted = modelId,
                    transport = "Firebase AI Logic"
                )
            } catch (e: Exception) {
                val msg = "${e.javaClass.simpleName}: ${e.localizedMessage ?: "unknown Firebase AI error"}"
                val extractedCode = extractHttpCodeFromError(msg)
                Log.e(AUTO_AI_TAG, "Firebase AI Logic TTS failed on $modelId (http=$extractedCode): $msg", e)
                lastFailure = CloudTtsResult.Failure(
                    reason = msg,
                    httpStatusCode = extractedCode,
                    modelAttempted = modelId,
                    transport = "Firebase AI Logic"
                )
                if (extractedCode == 503 || extractedCode == 429 || extractedCode == 500) {
                    kotlinx.coroutines.delay(950L)
                }
            }
        }

        lastFailure ?: CloudTtsResult.Failure(
            reason = "All Gemini 3.8 TTS models failed",
            modelAttempted = CLOUD_TTS_MODEL_PRIMARY,
            transport = "Firebase AI Logic"
        )
    }

    private fun extractHttpCodeFromError(message: String): Int? {
        return Regex("\\b(400|401|403|404|408|429|500|502|503|504)\\b")
            .find(message)?.groupValues?.getOrNull(1)?.toIntOrNull()
    }

    private suspend fun callJsonTextModel(
        prompt: String,
        selectedModel: GeminiModelOption,
        taskLabel: String,
        timeoutMs: Long
    ): String {
        val customKey = customApiKeyProvider().trim()
        var customKeyError: Throwable? = null
        if (customKey.isNotEmpty()) {
            try {
                val res = withTimeout(timeoutMs) {
                    GeminiDirectRestClient.generateContent(
                        apiKey = customKey,
                        modelCandidates = GeminiDirectRestClient.candidateRestModels(selectedModel),
                        inlineParts = emptyList(),
                        textPrompt = prompt,
                        responseSchemaKey = null,
                        readTimeoutMs = timeoutMs.toInt()
                    )
                }
                onUsageRecorded(
                    AiUsageEvent(
                        modelId = res.modelUsed,
                        taskLabel = taskLabel,
                        promptTokens = res.usage.promptTokens,
                        outputTokens = res.usage.outputTokens,
                        totalTokens = res.usage.totalTokens
                    )
                )
                return extractJsonObject(res.text)
            } catch (e: CancellationException) {
                if (e !is kotlinx.coroutines.TimeoutCancellationException) throw e
                customKeyError = e
                Log.w(AUTO_AI_TAG, "$taskLabel timed out on custom API key; falling back to Firebase AI Logic...", e)
            } catch (e: GeminiApiHttpException) {
                // Invalid API key (401/403) should be surfaced clearly; quota/rate/server errors fall back to Firebase AI Logic!
                if (e.statusCode == 401 || e.statusCode == 403) throw e
                customKeyError = e
                Log.w(AUTO_AI_TAG, "$taskLabel hit HTTP ${e.statusCode} on custom key; falling back to Firebase AI Logic...", e)
            } catch (e: Exception) {
                customKeyError = e
                Log.w(AUTO_AI_TAG, "$taskLabel failed on custom key (${e.message}); falling back to Firebase AI Logic...", e)
            }
        }

        // Resilient Firebase AI Logic cascade using ONLY active Gemini 3.x / 4.x models.
        // Never include retired gemini-2.x models (which reject new users with ServerException).
        val firebaseCandidates = AiFallbackPolicy.buildCandidateModelIds(selectedModel)

        var lastError: Throwable? = customKeyError
        for (modelId in firebaseCandidates) {
            try {
                val model = Firebase.ai.generativeModel(
                    modelName = modelId,
                    generationConfig = generationConfig {
                        responseMimeType = "application/json"
                    }
                )
                val response = withTimeout(timeoutMs) {
                    model.generateContent(prompt)
                }
                val text = response.text?.trim()
                if (!text.isNullOrBlank()) {
                    val meta = response.usageMetadata
                    onUsageRecorded(
                        AiUsageEvent(
                            modelId = modelId,
                            taskLabel = taskLabel,
                            promptTokens = meta?.promptTokenCount ?: 0,
                            outputTokens = meta?.candidatesTokenCount ?: 0,
                            totalTokens = meta?.totalTokenCount ?: 0
                        )
                    )
                    return extractJsonObject(text)
                }
                lastError = IllegalStateException("AI returned an empty JSON response ($modelId).")
            } catch (e: CancellationException) {
                if (e !is kotlinx.coroutines.TimeoutCancellationException) throw e
                lastError = e
                Log.w(AUTO_AI_TAG, "$taskLabel timed out on $modelId; trying next model...")
            } catch (e: Exception) {
                lastError = e
                Log.w(AUTO_AI_TAG, "$taskLabel failed on $modelId (${e.message}); trying next model...")
                if (StudyErrorFormatter.isTransientOverloadOrRateLimit(e)) {
                    kotlinx.coroutines.delay(950L)
                }
            }
        }
        // Final safety net: retry once without responseMimeType constraint on Flash-Lite,
        // since callers strip markdown fences and extract the JSON object safely.
        val plainModelId = GeminiModelOption.GEMINI_3_5_FLASH_LITE.modelId
        try {
            val plainModel = Firebase.ai.generativeModel(modelName = plainModelId)
            val response = withTimeout(timeoutMs) {
                plainModel.generateContent(prompt)
            }
            val text = response.text?.trim()
            if (!text.isNullOrBlank()) {
                val meta = response.usageMetadata
                onUsageRecorded(
                    AiUsageEvent(
                        modelId = plainModelId,
                        taskLabel = taskLabel,
                        promptTokens = meta?.promptTokenCount ?: 0,
                        outputTokens = meta?.candidatesTokenCount ?: 0,
                        totalTokens = meta?.totalTokenCount ?: 0
                    )
                )
                return extractJsonObject(text)
            }
        } catch (e: CancellationException) {
            if (e !is kotlinx.coroutines.TimeoutCancellationException) throw e
            lastError = e
        } catch (e: Exception) {
            lastError = e
        }

        val finalError = if (customKeyError != null && lastError != null && StudyErrorFormatter.isAppCheckError(lastError!!)) {
            customKeyError
        } else {
            lastError
        }
        throw finalError ?: IllegalStateException("All AI models failed for $taskLabel.")
    }

    private fun parseJsonStringList(raw: String): List<String> = runCatching {
        val arr = JSONArray(raw)
        (0 until arr.length()).mapNotNull { arr.optString(it).trim().takeIf { s -> s.isNotEmpty() } }
    }.getOrDefault(emptyList())
}
