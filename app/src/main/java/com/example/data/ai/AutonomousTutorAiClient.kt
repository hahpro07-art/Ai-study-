package com.example.data.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import com.example.core.AppLanguage
import com.example.data.local.CourseTopicEntity
import com.example.data.local.PdfChunkEntity
import com.example.data.local.PdfPageEntity
import com.example.domain.voice.CloudAudioPayload
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray

private const val AUTO_AI_TAG = "AutonomousTutorAi"
private const val SCIENTIFIC_IMAGE_MODEL = "gemini-nano-banana-2.1"
private const val CLOUD_TTS_MODEL = "gemini-3.1-flash-tts-preview"

/**
 * Dedicated AI orchestration engine for the Autonomous Private Tutor:
 *  1. Full-Material Course Syllabus & Knowledge Map Builder (covers ALL extracted pages).
 *  2. Turn-by-Turn Autonomous Teaching Controller (6 styles, dynamic board ops, SVG paths,
 *     equations, tables, flowcharts, source page snapshots, scientific image requests,
 *     checkpoint questions, misconception tracking, and Interrupt/Auto-Resume).
 *  3. Scientific Illustration Generator via `gemini-nano-banana-2.1` (Firebase AI Logic or user API key).
 *  4. Cloud TTS Fallback Synthesizer via `gemini-3.1-flash-tts-preview` for real-device audio safety.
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

            STRICT SCIENTIFIC ACCURACY, WRITING QUALITY & SMARTBOARD RULES:
            1. NEVER invent citations or pretend unread content exists in the file. Distinguish `isFromSource: true` (directly grounded in source below with `[File - p. X]`) vs `isFromSource: false` (helpful analogy or extra context).
            2. Break your spoken teaching into 2–4 natural, connected `segments` (each 1–3 clear sentences, natural for TTS voice — NO markdown symbols, NO raw JSON/tool names, NO repetitive filler) and link each segment via `linkedElementIds` to the exact board element IDs it explains!
            3. For `SVG_PATH` elements: provide clean `svgStrokes` using ONLY standard SVG `d` commands (`M`, `L`, `Q`, `C`, `Z`) in a `0..1000` (width) x `0..600` (height) coordinate space with clear non-overlapping labels (`labelX`, `labelY` in `0.08..0.92`). Keep drawings well-spaced, structured, and scientifically accurate!
            4. For `AI_SCIENTIFIC_IMAGE`: use ONLY when a rich anatomical/biological/scientific illustration genuinely elevates understanding; write a crystal-clear educational diagram prompt in English in `imagePrompt`.
            5. For `SOURCE_PAGE_SNAPSHOT`: specify exact `sourceFileName` and `sourcePageNumber` from the uploaded source below.

            RETURN ONLY VALID RAW JSON (no markdown code fences) matching:
            {
              "action": "EXPLAIN|DRAW_VECTOR|SHOW_SOURCE_PAGE|GENERATE_SCIENTIFIC_IMAGE|WRITE_EQUATION|SHOW_TABLE|GIVE_ANALOGY|ASK_CHECKPOINT|RETEACH_ALT_STYLE|COMPLETE_TOPIC",
              "chosenStyle": "DETAILED_ACADEMIC|SIMPLE_FROM_ZERO|ANALOGIES_EXAMPLES|SOCRATIC_QA|CONCEPT_COMPARISON|STEP_BY_STEP_SOLVING",
              "turnHeadline": "concise title for this teaching step",
              "segments": [
                {
                  "segmentId": "seg_1",
                  "spokenText": "natural clear sentence(s) for voice narration",
                  "displayCaption": "matching clean text caption shown to student",
                  "linkedElementIds": ["el_1"],
                  "isFromSource": true,
                  "sourceCitation": "file.pdf - p. 3"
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
     * Cloud TTS Fallback using `gemini-3.1-flash-tts-preview` (via Firebase AI Logic or custom API key).
     * Automatically invoked by HybridProfessorAudioEngine when local Android TTS fails or lacks an Arabic voice.
     */
    suspend fun synthesizeCloudSpeech(
        text: String,
        language: AppLanguage
    ): CloudAudioPayload? = withContext(Dispatchers.IO) {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) return@withContext null

        val ttsPrompt = if (language == AppLanguage.AR) {
            "اقرأ النص التالي بصوت أستاذ جامعي واضح وهادئ وطبيعي باللغة العربية الفصحى المبسطة بدون إضافة أي كلمات من عندك:\n$cleanText"
        } else {
            "Read the following lesson excerpt clearly in a calm, natural university professor voice without adding extra commentary:\n$cleanText"
        }

        val customKey = customApiKeyProvider().trim()
        if (customKey.isNotEmpty()) {
            val pair = runCatching {
                withTimeout(28_000L) {
                    GeminiDirectRestClient.generateBinaryModality(
                        apiKey = customKey,
                        modelCandidates = listOf(CLOUD_TTS_MODEL),
                        textPrompt = ttsPrompt,
                        responseModalities = listOf("AUDIO"),
                        speechVoiceName = "Kore",
                        readTimeoutMs = 25_000
                    )
                }
            }.getOrNull()
            if (pair != null && pair.first.isNotEmpty()) {
                return@withContext CloudAudioPayload(bytes = pair.first, mimeType = pair.second.ifBlank { "audio/L16;codec=pcm;rate=24000" })
            }
        }

        return@withContext runCatching {
            val ttsModel = Firebase.ai.generativeModel(
                modelName = CLOUD_TTS_MODEL,
                generationConfig = generationConfig {
                    responseModalities = listOf(ResponseModality.AUDIO)
                }
            )
            val response = withTimeout(28_000L) {
                ttsModel.generateContent(ttsPrompt)
            }
            val inlineAudio = response.candidates.firstOrNull()
                ?.content?.parts
                ?.filterIsInstance<InlineDataPart>()
                ?.firstOrNull { it.mimeType.startsWith("audio/", ignoreCase = true) }
            if (inlineAudio != null && inlineAudio.inlineData.isNotEmpty()) {
                CloudAudioPayload(bytes = inlineAudio.inlineData, mimeType = inlineAudio.mimeType)
            } else {
                null
            }
        }.onFailure { err ->
            if (err is CancellationException) throw err
            Log.w(AUTO_AI_TAG, "Cloud Gemini TTS fallback unavailable", err)
        }.getOrNull()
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
                return res.text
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
        val firebaseCandidates = listOf(
            selectedModel.modelId,
            GeminiModelOption.GEMINI_3_8_FLASH.modelId,
            GeminiModelOption.GEMINI_3_5_FLASH_LITE.modelId
        ).distinct()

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
                    return text
                }
                lastError = IllegalStateException("AI returned an empty JSON response ($modelId).")
            } catch (e: CancellationException) {
                if (e !is kotlinx.coroutines.TimeoutCancellationException) throw e
                lastError = e
                Log.w(AUTO_AI_TAG, "$taskLabel timed out on $modelId; trying next model...")
            } catch (e: Exception) {
                lastError = e
                Log.w(AUTO_AI_TAG, "$taskLabel failed on $modelId (${e.message}); trying next model...")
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
                return text
            }
        } catch (e: CancellationException) {
            if (e !is kotlinx.coroutines.TimeoutCancellationException) throw e
            lastError = e
        } catch (e: Exception) {
            lastError = e
        }

        throw lastError ?: IllegalStateException("All AI models failed for $taskLabel.")
    }

    private fun parseJsonStringList(raw: String): List<String> = runCatching {
        val arr = JSONArray(raw)
        (0 until arr.length()).mapNotNull { arr.optString(it).trim().takeIf { s -> s.isNotEmpty() } }
    }.getOrDefault(emptyList())
}
