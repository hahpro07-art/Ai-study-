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
import com.example.domain.language.AcademicQualityResult
import com.example.domain.language.AcademicWritingDirectives
import com.example.domain.language.LanguageQualityControlEngine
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min
import kotlin.random.Random

private const val AUTO_AI_TAG = "AutonomousTutorAi"
private const val SCIENTIFIC_IMAGE_MODEL = "gemini-nano-banana-2.1"
private const val CLOUD_TTS_MODEL_PRIMARY = "gemini-3.8-flash-tts"
private const val CLOUD_TTS_MODEL_LITE = "gemini-3.8-flash-lite-tts"
private const val CLOUD_TTS_VOICE_NAME = "Kore"
private val CLOUD_TTS_MODELS = listOf(CLOUD_TTS_MODEL_PRIMARY, CLOUD_TTS_MODEL_LITE)

/**
 * Explicit error classification for the Unified AI Request & Retry Engine.
 */
enum class AiErrorCategory {
    NETWORK_ERROR,
    TIMEOUT,
    RATE_LIMIT,
    AUTHENTICATION_ERROR,
    APP_CHECK_ERROR,
    INVALID_REQUEST,
    INVALID_JSON,
    EMPTY_RESPONSE,
    MODEL_UNAVAILABLE,
    CONTENT_TRUNCATED,
    UNKNOWN
}

/**
 * Pure, unit-testable AI Request & Retry Policy:
 * - Classifies network, timeout, HTTP 429 rate-limit, Auth, App Check, HTTP 400 invalid-request, invalid JSON, empty/truncated errors.
 * - Computes exponential backoff with bounded jitter and honors `Retry-After` headers when present.
 * - Retries ONLY transient errors (timeout, 429 rate-limit, 503 overload/model unavailable, invalid JSON, truncated/empty).
 * - Never retries user cancellation, offline/network outage, invalid request (400), authentication errors, or App Check errors.
 */
object AiRequestRetryPolicy {

    fun classifyError(error: Throwable): AiErrorCategory {
        if (error is TimeoutCancellationException || error is SocketTimeoutException) {
            return AiErrorCategory.TIMEOUT
        }
        if (StudyErrorFormatter.isAppCheckError(error)) {
            return AiErrorCategory.APP_CHECK_ERROR
        }
        if (error is GeminiApiHttpException) {
            return when (error.statusCode) {
                400 -> AiErrorCategory.INVALID_REQUEST
                401, 403 -> AiErrorCategory.AUTHENTICATION_ERROR
                408, 504 -> AiErrorCategory.TIMEOUT
                429 -> AiErrorCategory.RATE_LIMIT
                404, 500, 502, 503 -> AiErrorCategory.MODEL_UNAVAILABLE
                else -> AiErrorCategory.UNKNOWN
            }
        }
        if (StudyErrorFormatter.isAuthOrAppCheckError(error)) {
            return AiErrorCategory.AUTHENTICATION_ERROR
        }
        if (error is UnknownHostException || error is IOException) {
            return AiErrorCategory.NETWORK_ERROR
        }
        val msg = error.message.orEmpty().lowercase()
        return when {
            msg.contains("http 400") || msg.contains("invalid argument") || msg.contains("bad request") ->
                AiErrorCategory.INVALID_REQUEST
            msg.contains("429") || msg.contains("quota") || msg.contains("rate limit") || msg.contains("resource_exhausted") ->
                AiErrorCategory.RATE_LIMIT
            msg.contains("timeout") || msg.contains("timed out") -> AiErrorCategory.TIMEOUT
            msg.contains("503") || msg.contains("high demand") || msg.contains("unavailable") || msg.contains("not found") ->
                AiErrorCategory.MODEL_UNAVAILABLE
            msg.contains("invalid json") || msg.contains("invalid lesson") || msg.contains("parse") ->
                AiErrorCategory.INVALID_JSON
            msg.contains("truncat") || msg.contains("incomplete") -> AiErrorCategory.CONTENT_TRUNCATED
            msg.contains("empty") -> AiErrorCategory.EMPTY_RESPONSE
            msg.contains("offline") || msg.contains("unable to resolve host") || msg.contains("network") || msg.contains("connect") ->
                AiErrorCategory.NETWORK_ERROR
            else -> AiErrorCategory.UNKNOWN
        }
    }

    fun isRetryable(category: AiErrorCategory): Boolean = when (category) {
        AiErrorCategory.TIMEOUT,
        AiErrorCategory.RATE_LIMIT,
        AiErrorCategory.INVALID_JSON,
        AiErrorCategory.EMPTY_RESPONSE,
        AiErrorCategory.MODEL_UNAVAILABLE,
        AiErrorCategory.CONTENT_TRUNCATED -> true

        AiErrorCategory.NETWORK_ERROR,
        AiErrorCategory.INVALID_REQUEST,
        AiErrorCategory.AUTHENTICATION_ERROR,
        AiErrorCategory.APP_CHECK_ERROR,
        AiErrorCategory.UNKNOWN -> false
    }

    fun extractRetryAfterMs(errorMessage: String?): Long? {
        if (errorMessage.isNullOrBlank()) return null
        val match = Regex("(?:retry\\s+in|retry-after[:\\s]+)\\s*(\\d+(?:\\.\\d+)?)\\s*s?", RegexOption.IGNORE_CASE)
            .find(errorMessage)
        val seconds = match?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: return null
        // Cap automatic in-session wait to 6 seconds so UI stays responsive; longer waits switch fallback model
        return (seconds * 1000.0).toLong().coerceIn(500L, 6_000L)
    }

    fun computeBackoffDelayMs(
        attemptIndex: Int,
        category: AiErrorCategory,
        errorMessage: String? = null,
        jitterSeed: Double = Random.nextDouble()
    ): Long {
        if (category == AiErrorCategory.RATE_LIMIT) {
            extractRetryAfterMs(errorMessage)?.let { return it }
        }
        val base = when (category) {
            AiErrorCategory.RATE_LIMIT -> 1_100L
            AiErrorCategory.MODEL_UNAVAILABLE -> 850L
            AiErrorCategory.TIMEOUT, AiErrorCategory.NETWORK_ERROR -> 700L
            else -> 450L
        }
        val exp = base * (1L shl attemptIndex.coerceIn(0, 3))
        val jitter = (exp * 0.25 * jitterSeed.coerceIn(0.0, 1.0)).toLong()
        return min(exp + jitter, 5_500L)
    }

    /**
     * Executes [block] with bounded exponential backoff + jitter and strict cancellation safety.
     */
    suspend fun <T> executeWithRetry(
        maxAttempts: Int = 3,
        shouldFastFailOnQuota: Boolean = false,
        onRetry: (attempt: Int, category: AiErrorCategory, delayMs: Long) -> Unit = { _, _, _ -> },
        block: suspend (attempt: Int) -> T
    ): T {
        var lastError: Throwable? = null
        val total = maxAttempts.coerceIn(1, 4)
        for (attempt in 0 until total) {
            try {
                return block(attempt)
            } catch (e: CancellationException) {
                if (e !is TimeoutCancellationException) throw e
                lastError = e
                val cat = AiErrorCategory.TIMEOUT
                if (attempt + 1 < total && isRetryable(cat)) {
                    val waitMs = computeBackoffDelayMs(attempt, cat, e.message)
                    onRetry(attempt + 1, cat, waitMs)
                    delay(waitMs)
                } else {
                    throw e
                }
            } catch (e: Throwable) {
                lastError = e
                val cat = classifyError(e)
                if (shouldFastFailOnQuota && (cat == AiErrorCategory.RATE_LIMIT || StudyErrorFormatter.isModelUnavailableOrNotFoundError(e))) {
                    throw e
                }
                if (attempt + 1 < total && isRetryable(cat)) {
                    val waitMs = computeBackoffDelayMs(attempt, cat, e.message)
                    onRetry(attempt + 1, cat, waitMs)
                    delay(waitMs)
                } else {
                    throw e
                }
            }
        }
        throw lastError ?: IllegalStateException("AI request failed after $total attempts.")
    }
}

/**
 * Compact rolling teaching context passed on each autonomous turn so large topics are covered
 * sequentially across multiple steps without repeating content or hitting prompt size limits.
 */
data class AutonomousTurnContext(
    val completedObjectives: List<String> = emptyList(),
    val remainingObjectives: List<String> = emptyList(),
    val currentSubConcept: String = "",
    val rollingContextSummary: String = "",
    val askedQuestionsHistory: List<String> = emptyList(),
    val pendingCheckpointQuestion: String = "",
    val reteachAttemptCount: Int = 0,
    val forceAdvanceAfterReteach: Boolean = false,
    val turnNumber: Int = 0,
    val isAutopilotMode: Boolean = true
)

/**
 * Dedicated AI orchestration engine for the Autonomous Private Tutor:
 *  1. Full-Material Course Syllabus & Knowledge Map Builder (covers ALL extracted pages).
 *  2. Turn-by-Turn Autonomous Teaching Controller (6 styles, dynamic board ops, SVG paths,
 *     equations, tables, flowcharts, definitions, in-board checkpoint questions, semantic answer
 *     evaluation & correction, source page snapshots, scientific image requests, and Interrupt/Auto-Resume).
 *  3. Unified Retry, Error Classification, Request Deduplication, & Fallback Model Cascade.
 *  4. Scientific Illustration Generator via `gemini-nano-banana-2.1`.
 *  5. Cloud TTS Synthesizer via `gemini-3.8-flash-tts` / `gemini-3.8-flash-lite-tts`.
 */
class AutonomousTutorAiClient(
    private val customApiKeyProvider: suspend () -> String,
    private val providerApiKeysProvider: suspend () -> ProviderApiKeys = {
        ProviderApiKeys(geminiKey = customApiKeyProvider())
    },
    private val isOnlineProvider: () -> Boolean = { true },
    private val onUsageRecorded: (AiUsageEvent) -> Unit = {}
) {

    // Concurrent request deduplication table (requestSignature -> in-flight Deferred)
    private val inFlightTextRequests = ConcurrentHashMap<String, CompletableDeferred<String>>()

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

        val readablePages = com.example.domain.ai.SmartPdfPageFilter
            .filterBlankAndDuplicatePages(pages)
            .keptPages
            .filter { it.extractedText.trim().length >= 20 }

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

        val sig = "syllabus:${subjectTitle}:${pages.size}:${language.name}:${selectedModel.name}"
        val rawJson = try {
            callJsonTextModel(
                requestSignature = sig,
                prompt = buildSyllabusPrompt(maxBudget = 11_000),
                selectedModel = selectedModel,
                taskLabel = "Autonomous Syllabus",
                timeoutMs = 34_000L
            )
        } catch (e: CancellationException) {
            if (e !is TimeoutCancellationException) throw e
            callJsonTextModel(
                requestSignature = "${sig}:compact",
                prompt = buildSyllabusPrompt(maxBudget = 5_000),
                selectedModel = selectedModel,
                taskLabel = "Autonomous Syllabus (Compact)",
                timeoutMs = 26_000L
            )
        } catch (e: Exception) {
            val cat = AiRequestRetryPolicy.classifyError(e)
            if (cat == AiErrorCategory.AUTHENTICATION_ERROR ||
                cat == AiErrorCategory.APP_CHECK_ERROR ||
                cat == AiErrorCategory.NETWORK_ERROR ||
                cat == AiErrorCategory.INVALID_REQUEST ||
                !isOnlineProvider()
            ) throw e
            Log.w(AUTO_AI_TAG, "Full syllabus call failed ($cat: ${e.message}); retrying compact digest across remaining Gemini cascade...")
            callJsonTextModel(
                requestSignature = "${sig}:compact",
                prompt = buildSyllabusPrompt(maxBudget = 5_000),
                selectedModel = selectedModel,
                taskLabel = "Autonomous Syllabus (Compact)",
                timeoutMs = 26_000L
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
        selectedModel: GeminiModelOption,
        turnContext: AutonomousTurnContext = AutonomousTurnContext()
    ): AutonomousTutorTurn {
        val langRule = if (language == AppLanguage.AR) {
            "Persona: calm, articulate university professor in fluent Modern Standard Arabic. Place formulas in `EQUATION` board elements."
        } else {
            "Persona: articulate university professor in clear academic English. Place formulas in `EQUATION` board elements."
        }

        val objectivesList = parseJsonStringList(activeTopic.objectivesJson)
        val subConceptsList = parseJsonStringList(activeTopic.subConceptsJson)
        val prereqList = parseJsonStringList(activeTopic.prerequisitesJson)

        val completedObjText = turnContext.completedObjectives.ifEmpty {
            objectivesList.take(activeTopic.objectivesCoveredCount.coerceAtMost(objectivesList.size))
        }.joinToString("; ").ifBlank { "None yet" }

        val remainingObjText = turnContext.remainingObjectives.ifEmpty {
            objectivesList.drop(activeTopic.objectivesCoveredCount.coerceAtMost(objectivesList.size))
        }.joinToString("; ").ifBlank { "All core objectives covered — prepare final comprehensive topic summary and set action=COMPLETE_TOPIC." }

        val boardSummary = if (currentBoard.isEmpty()) {
            "Board is currently EMPTY. Start by writing the lesson heading + core definition or diagram directly onto the Smartboard."
        } else {
            currentBoard.takeLast(10).joinToString("\n") { el ->
                "- id=${el.id} | type=${el.type.key} | title=${el.title.take(60)} | fromSource=${el.isFromSource}"
            }
        }

        val rollingMemoryBlock = buildString {
            if (turnContext.rollingContextSummary.isNotBlank()) {
                append("ROLLING LESSON MEMORY (do NOT repeat already taught points):\n${turnContext.rollingContextSummary.take(650)}\n")
            }
            if (turnContext.currentSubConcept.isNotBlank()) {
                append("LAST SUB-CONCEPT DISCUSSED: ${turnContext.currentSubConcept}\n")
            }
            if (turnContext.askedQuestionsHistory.isNotEmpty()) {
                append("PREVIOUSLY ASKED QUESTIONS (DO NOT REPEAT THESE): ${turnContext.askedQuestionsHistory.takeLast(5).joinToString(" | ")}\n")
            }
            val recent = recentSegments.takeLast(4).joinToString("\n") { s ->
                "- [${s.segmentId}] ${s.displayCaption.take(150)}"
            }
            if (recent.isNotBlank()) {
                append("RECENT SPOKEN SEGMENTS:\n$recent")
            } else {
                append("First teaching turn of this topic.")
            }
        }

        val sourceEvidence = topicChunks.take(14).joinToString("\n\n") { c ->
            "[SOURCE: ${c.fileName} - p.${c.pageNumber}]\n${c.text.take(850)}"
        }

        val unreadNote = if (unextractablePages.isNotEmpty()) {
            "NOTE: The following pages could NOT be extracted and you must NEVER fabricate content from them: ${unextractablePages.take(15).joinToString(", ")}"
        } else ""

        val studentDirective = when {
            isInterruptQuestion && !studentInput.isNullOrBlank() -> """
                STUDENT INTERRUPTED THE LESSON WITH A FREE-FORM QUESTION: "$studentInput"
                - Answer their question thoroughly, clearly, and accurately (even if slightly outside the current topic).
                - Mark `isInterruptAnswer`: true.
                - Write a concise explanation card or diagram directly onto the Smartboard for their question (`isFromSource`: false if from general knowledge).
                - Keep the previous lesson board intact so nothing is lost.
                - Provide `resumeAnchorNote` summarizing exactly where we will resume in "${activeTopic.topicTitle}" right after this answer.
            """.trimIndent()

            !studentInput.isNullOrBlank() -> """
                STUDENT ANSWERED YOUR CHECKPOINT QUESTION:
                - Question asked: "${turnContext.pendingCheckpointQuestion.ifBlank { "Current lesson check" }}"
                - Student's spoken/written answer: "$studentInput"
                - Reteach attempts on this concept so far: ${turnContext.reteachAttemptCount}
                ${if (turnContext.forceAdvanceAfterReteach) "- ANTI-LOOP GUARD ACTIVE: You already retaught this concept twice. Provide a fresh simplified visual/analogy summary of the correct answer on the Smartboard, do NOT mark the weak objective mastered yet, and gently advance to the next sub-concept instead of repeating the same question!" else ""}

                SEMANTIC ANSWER EVALUATION REQUIREMENTS (MANDATORY):
                1. Evaluate SCIENTIFIC MEANING — accept synonyms, student's own phrasing, and mixed Arabic/English scientific terms; do NOT require verbatim textbook wording!
                2. Populate the `answerEvaluation` object with:
                   - `verdict`: `CORRECT` | `PARTIALLY_CORRECT` | `INCORRECT` | `UNCLEAR`
                   - `studentAnswer`: concise normalized restatement of what the student answered
                   - `correctPart`: specifically praise any correct idea or intuition they showed
                   - `misconceptionPart`: pinpoint the exact scientific gap or error (empty if fully correct)
                   - `explanation`: clear, supportive explanation of WHY the correct answer holds
                   - `correctModelAnswer`: crisp textbook-accurate model answer
                   - `newExample`: a fresh, concrete example or analogy (especially when PARTIALLY_CORRECT / INCORRECT / UNCLEAR)
                   - `conceptEvaluated`: the exact sub-concept tested
                3. ALWAYS write an `ANSWER_EVALUATION` element onto the Smartboard (and if INCORRECT/PARTIALLY_CORRECT, also add a clarifying diagram/equation/example element).
                4. Pedagogical routing:
                   - If `CORRECT`: praise specifically, add the mastered objective(s) to `coveredObjectives`, and IMMEDIATELY teach the next uncovered sub-concept in this same turn (or complete the topic if all objectives are now covered)!
                   - If `PARTIALLY_CORRECT` or `INCORRECT` or `UNCLEAR` (and anti-loop guard is not active): set `action`: `RETEACH_ALT_STYLE`, switch `chosenStyle` to a more intuitive style, set `weakConceptDetected`, re-explain with a DIFFERENT analogy/example, and ask a fresh, easier confirmation question (NEVER repeat the exact same question verbatim).
            """.trimIndent()

            activeInterruptAnchor != null -> """
                RESUMING LESSON AFTER STUDENT INTERRUPT:
                Previously paused at: "${activeInterruptAnchor.resumeNote}" (Topic: ${activeTopic.topicTitle}).
                Smoothly welcome the student back to that exact point and continue teaching the remaining uncovered objectives!
            """.trimIndent()

            else -> """
                AUTONOMOUS UNIVERSITY PROFESSOR STEP (Turn #${turnContext.turnNumber + 1}):
                You are actively leading the full lecture from start to finish WITHOUT waiting for manual prompts.
                1. Teach the NEXT uncovered learning objective / sub-concept in depth:
                   - Definition & core idea -> Mechanism (how & why it works) -> Scientific Law/Equation/Diagram/Comparison -> Concrete Worked Example.
                2. SMARTBOARD-FIRST RULE (CRITICAL): Write ALL core educational content directly onto the Smartboard using structured elements:
                   - Use `DEFINITION` for clear concept definitions & key terminology.
                   - Use `EQUATION` for formulas/reactions, `TABLE` for comparisons, `FLOWCHART` for multi-step processes, `SVG_PATH` for custom vector diagrams/graphs, `SOURCE_PAGE_SNAPSHOT` for actual file diagrams, and `AI_SCIENTIFIC_IMAGE` only when complex biological/anatomical imagery truly helps.
                   - Prefer ADDING/HIGHLIGHTING cumulative elements so the student can scroll back; only CLEAR when switching to a major new sub-section.
                3. INTERACTIVE CHECKPOINT CADENCE:
                   - After finishing a meaningful sub-concept (typically every 1–2 teaching turns, NOT before explaining the concept), pose ONE natural, thought-provoking question (`checkpointQuestion`, `questionType`, `checkpointHint`) AND write it onto the Smartboard (`CHECKPOINT_QUESTION`) so the student can answer by voice or text!
                   - If this turn is purely introducing the first half of a complex concept and you want Autopilot to seamlessly continue explaining the second half right after you finish speaking, leave `checkpointQuestion` empty (`""`) and Autopilot will automatically continue to the next step!
                4. TOPIC COMPLETION RULE:
                   - Do NOT set `action`: `COMPLETE_TOPIC` or `suggestNextTopic`: true until ALL learning objectives of "${activeTopic.topicTitle}" have been genuinely explained!
                   - Once all remaining objectives are covered, set `action`: `COMPLETE_TOPIC`, `suggestNextTopic`: true, and write a crisp Topic Summary Card on the Smartboard.
            """.trimIndent()
        }

        val academicStandards = AcademicWritingDirectives.buildPromptStandards(language, sourceEvidence)

        val prompt = """
            You are an AUTONOMOUS UNIVERSITY PROFESSOR teaching "$subjectTitle".
            $langRule
            $academicStandards
            Preferred Teaching Style: ${preferredStyle.key} — ${preferredStyle.promptDirective}

            CURRENT TOPIC IN CURRICULUM:
            - Chapter: ${activeTopic.chapterTitle} | Unit: ${activeTopic.unitTitle}
            - Topic: ${activeTopic.topicTitle} (Source: ${activeTopic.sourceFileName}, pages ${activeTopic.startPage}–${activeTopic.endPage})
            - All Sub-concepts: ${subConceptsList.joinToString("; ")}
            - Completed Objectives: $completedObjText
            - Remaining Objectives to Cover: $remainingObjText
            - Prerequisites: ${prereqList.joinToString("; ")}
            $unreadNote

            CURRENT SMARTBOARD ELEMENTS:
            $boardSummary

            $rollingMemoryBlock

            $studentDirective

            STRICT QUALITY & SMARTBOARD SYNCHRONIZATION RULES:
            1. NEVER invent citations or fabricate content from unread pages. Mark `isFromSource: true` for file-grounded content and `isFromSource: false` for analogies/extra examples.
            2. Structure spoken narration into 2–4 natural, fluid `segments` (each 1–3 clear sentences, ideal for spoken TTS — NO markdown asterisks, NO JSON/tool leakage).
            3. Link each spoken segment via `linkedElementIds` to the exact board element(s) written/highlighted during that segment so Smartboard reveal syncs word-by-word with your voice.
            4. Always output `currentSubConcept`, `nextSubConcept`, and a 1–2 sentence `rollingSummary` updating what has been covered so far (for compact long-topic memory).
            5. For `SVG_PATH`: use ONLY standard SVG `d` commands (`M`, `L`, `Q`, `C`, `Z`) in `0..1000` x `0..600` space with well-spaced labels (`labelX`, `labelY` in `0.08..0.92`).

            RETURN ONLY VALID RAW JSON (no markdown code fences) matching:
            {
              "action": "EXPLAIN|DRAW_VECTOR|SHOW_SOURCE_PAGE|GENERATE_SCIENTIFIC_IMAGE|WRITE_EQUATION|SHOW_TABLE|GIVE_ANALOGY|ASK_CHECKPOINT|RETEACH_ALT_STYLE|COMPLETE_TOPIC",
              "chosenStyle": "DETAILED_ACADEMIC|SIMPLE_FROM_ZERO|ANALOGIES_EXAMPLES|SOCRATIC_QA|CONCEPT_COMPARISON|STEP_BY_STEP_SOLVING",
              "stageFocus": "TUTOR_AND_BOARD|BOARD_FULL_FOCUS|TUTOR_SPOTLIGHT|VISUAL_IMAGE_FOCUS|MODEL_3D_FOCUS",
              "tutorExpression": "EXPLAINING|THINKING|LISTENING|ANSWERING|ENCOURAGING|POINTING_BOARD|QUESTIONING",
              "recommended3DConcept": "",
              "turnHeadline": "concise lesson step heading",
              "currentSubConcept": "exact sub-concept taught in this turn",
              "nextSubConcept": "next sub-concept planned (or empty if completing topic)",
              "rollingSummary": "compact 1-2 sentence cumulative summary of everything covered in this topic so far",
              "segments": [
                {
                  "segmentId": "seg_1",
                  "spokenText": "natural clear sentence(s) for voice narration",
                  "displayCaption": "matching clean text caption",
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
                    "type": "DEFINITION|SVG_PATH|VECTOR_PRIMITIVE|EQUATION|TABLE|FLOWCHART|TEXT_NOTE|CHECKPOINT_QUESTION|ANSWER_EVALUATION|SOURCE_PAGE_SNAPSHOT|AI_SCIENTIFIC_IMAGE",
                    "title": "short clear heading",
                    "content": "clean definition, equation, note, or question",
                    "questionHint": "",
                    "questionTypeKey": "",
                    "svgStrokes": [],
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
              "answerEvaluation": null,
              "checkpointQuestion": "optional interactive question (also add CHECKPOINT_QUESTION to boardOperations when non-empty) or empty string",
              "checkpointHint": "optional supportive hint",
              "questionType": "QUICK_CHECK|EXPLANATION|COMPARISON|APPLICATION|OWN_WORDS|CONCEPT_LINK",
              "coveredObjectives": ["exact objective covered in this turn"],
              "weakConceptDetected": "",
              "suggestNextTopic": false,
              "isInterruptAnswer": false,
              "resumeAnchorNote": "exact resume point",
              "sourceCitations": ["file.pdf - p. 3"]
            }

            UPLOADED SOURCE EVIDENCE FOR THIS TOPIC:
            $sourceEvidence
        """.trimIndent()

        val sig = "turn:${activeTopic.id}:${turnContext.turnNumber}:${studentInput.orEmpty().hashCode()}:${isInterruptQuestion}"
        val adaptiveTimeoutMs = if (!studentInput.isNullOrBlank()) 26_000L else 30_000L
        val rawJson = callJsonTextModel(
            requestSignature = sig,
            prompt = prompt,
            selectedModel = selectedModel,
            taskLabel = if (!studentInput.isNullOrBlank()) "Evaluate Student Answer" else "Autonomous Tutor Turn",
            timeoutMs = adaptiveTimeoutMs
        )
        val parsed = AutonomousTutorTurn.fromJson(rawJson)
            ?: throw IllegalStateException("AI Tutor returned an invalid JSON lesson structure. Please retry.")

        val repaired = validateAndRepairTutorTurn(parsed, activeTopic, studentInput, language)
        val reviewedSegments = applyLanguageQualityControlToSegments(
            segments = repaired.segments,
            language = language,
            selectedModel = selectedModel,
            sourceContextHint = sourceEvidence.take(900),
            enableAiReviewPass = false
        )
        return repaired.copy(segments = reviewedSegments)
    }

    /**
     * Independent 4-Stage Language Quality Control stage running AFTER generation and BEFORE display/TTS.
     * Combines contextual AI review (when reachable) with deterministic linguistic & academic rules,
     * caches results by content hash, and reports status transparently if AI review is unavailable.
     */
    suspend fun runIndependentLanguageQualityControl(
        rawText: String,
        language: AppLanguage,
        selectedModel: GeminiModelOption,
        sourceContextHint: String = "",
        hasEnglishTtsAvailable: Boolean = true
    ): AcademicQualityResult {
        return LanguageQualityControlEngine.reviewWithAiAndRules(
            rawText = rawText,
            preferredLanguage = language,
            hasEnglishTtsAvailable = hasEnglishTtsAvailable,
            sourceContextHint = sourceContextHint,
            aiJsonExecutor = { qcPrompt ->
                callJsonTextModel(
                    requestSignature = "lqc_${language.name}_${rawText.hashCode()}",
                    prompt = qcPrompt,
                    selectedModel = selectedModel,
                    taskLabel = "LanguageQualityControl",
                    timeoutMs = 15_000L
                )
            }
        )
    }

    /**
     * Runs the independent Language Quality Control stage on generated board segments before they
     * reach the Smartboard captions or TTS queue. Uses SHA-256 caching and keeps latency
     * bounded by running contextual AI QC on the primary explanation segment when enabled and fast
     * deterministic 4-stage LQC on all segments.
     */
    private suspend fun applyLanguageQualityControlToSegments(
        segments: List<SpokenBoardSegment>,
        language: AppLanguage,
        selectedModel: GeminiModelOption,
        sourceContextHint: String = "",
        enableAiReviewPass: Boolean = false
    ): List<SpokenBoardSegment> {
        if (segments.isEmpty()) return segments
        return segments.mapIndexed { idx, seg ->
            val qc = if (enableAiReviewPass && idx == 0 && seg.spokenText.length in 24..1_800) {
                runIndependentLanguageQualityControl(
                    rawText = seg.spokenText,
                    language = language,
                    selectedModel = selectedModel,
                    sourceContextHint = sourceContextHint
                )
            } else {
                LanguageQualityControlEngine.reviewLocally(
                    rawText = seg.spokenText,
                    preferredLanguage = language
                )
            }
            val cleanCaption = if (seg.displayCaption.isBlank() || seg.displayCaption == seg.spokenText) {
                qc.displayedText
            } else {
                LanguageQualityControlEngine.reviewLocally(
                    rawText = seg.displayCaption,
                    preferredLanguage = language
                ).displayedText
            }
            seg.copy(
                spokenText = qc.displayedText.ifBlank { seg.spokenText },
                displayCaption = cleanCaption.ifBlank { seg.displayCaption },
                preparedSpeechText = qc.preparedSpeechText,
                detectedLanguageCode = qc.detectedLanguage.code,
                qualityStatusCode = qc.qualityStatus.code
            )
        }
    }

    /**
     * Semantic output validator & light repair so partially empty or malformed responses
     * never produce a broken silent turn or lose the student's evaluation.
     */
    internal fun validateAndRepairTutorTurn(
        turn: AutonomousTutorTurn,
        activeTopic: CourseTopicEntity,
        studentInput: String?,
        language: AppLanguage
    ): AutonomousTutorTurn {
        val isAr = language == AppLanguage.AR
        val repairedSegments = if (turn.segments.isNotEmpty()) {
            turn.segments
        } else {
            val fallbackSpoken = buildString {
                if (turn.turnHeadline.isNotBlank()) append(turn.turnHeadline).append(". ")
                turn.boardOperations.mapNotNull { it.element?.content?.takeIf { c -> c.isNotBlank() } }
                    .firstOrNull()?.let { append(it) }
                if (turn.checkpointQuestion.isNotBlank()) {
                    append(" ").append(turn.checkpointQuestion)
                }
            }.trim().ifBlank {
                if (isAr) "دعنا ننتقل معاً إلى الفكرة التالية في ${activeTopic.topicTitle}."
                else "Let us continue to the next concept in ${activeTopic.topicTitle}."
            }
            listOf(
                SpokenBoardSegment(
                    segmentId = "seg_repaired_1",
                    spokenText = fallbackSpoken,
                    displayCaption = fallbackSpoken,
                    linkedElementIds = turn.boardOperations.mapNotNull { it.element?.id ?: it.elementId.takeIf { id -> id.isNotBlank() } }.take(2),
                    isFromSource = true,
                    sourceCitation = turn.sourceCitations.firstOrNull().orEmpty(),
                    tutorExpression = turn.tutorExpression
                )
            )
        }

        // If the student submitted an answer and the model forgot `studentAnswer` inside `answerEvaluation`, attach it
        val repairedEval = turn.answerEvaluation?.let { ev ->
            if (ev.studentAnswer.isBlank() && !studentInput.isNullOrBlank()) {
                ev.copy(studentAnswer = studentInput.trim())
            } else ev
        }

        return turn.copy(
            segments = repairedSegments,
            answerEvaluation = repairedEval,
            turnHeadline = turn.turnHeadline.ifBlank { activeTopic.topicTitle },
            currentSubConcept = turn.currentSubConcept.ifBlank { turn.turnHeadline.ifBlank { activeTopic.topicTitle } }
        )
    }

    /**
     * Phases 1 & 2 of Smart Lesson Pre-Preparation:
     * Analyzes the full topic chunks and constructs the ordered educational structure
     * (main ideas, sub-points, difficult concepts, definitions, relationships, starter questions).
     */
    suspend fun generateLessonBlueprint(
        subjectTitle: String,
        topicId: String,
        topicTitle: String,
        chunks: List<PdfChunkEntity>,
        language: AppLanguage,
        selectedModel: GeminiModelOption
    ): Pair<LessonPreparationPlan, List<InBoardQuestion>> {
        val prompt = ClassroomAiPrompts.buildLessonBlueprintPrompt(
            subjectTitle = subjectTitle,
            topicTitle = topicTitle,
            chunks = chunks,
            language = language
        )
        val rawJson = callJsonTextModel(
            requestSignature = "blueprint_${topicId}_${language.name}_${chunks.size}",
            prompt = prompt,
            selectedModel = selectedModel,
            taskLabel = "LessonBlueprint",
            timeoutMs = 34_000L
        )
        return ClassroomAiPrompts.parseLessonBlueprint(
            rawJson = rawJson,
            topicId = topicId,
            fallbackTopicTitle = topicTitle
        )
    }

    /**
     * Phase 3 & Background Prefetch:
     * Deeply prepares one main idea board (multi-segment natural spoken explanation,
     * Smartboard cards, explicit link to previous idea, worked examples, and interactive questions).
     */
    suspend fun generatePreparedIdeaBoard(
        subjectTitle: String,
        plan: LessonPreparationPlan,
        ideaIndex: Int,
        chunks: List<PdfChunkEntity>,
        preferredStyle: AutonomousTeachingStyle,
        language: AppLanguage,
        selectedModel: GeminiModelOption
    ): ClassroomBoard {
        val prompt = ClassroomAiPrompts.buildPreparedIdeaBoardPrompt(
            subjectTitle = subjectTitle,
            plan = plan,
            ideaIndex = ideaIndex,
            chunks = chunks,
            preferredStyle = preferredStyle,
            language = language
        )
        val rawJson = callJsonTextModel(
            requestSignature = "idea_board_${plan.topicId}_${ideaIndex}_${preferredStyle.key}_${language.name}",
            prompt = prompt,
            selectedModel = selectedModel,
            taskLabel = "IdeaBoard#$ideaIndex",
            timeoutMs = 36_000L
        )
        val board = ClassroomAiPrompts.parsePreparedIdeaBoard(
            rawJson = rawJson,
            plan = plan,
            ideaIndex = ideaIndex
        )
        val reviewedSegments = applyLanguageQualityControlToSegments(
            segments = board.segments,
            language = language,
            selectedModel = selectedModel,
            sourceContextHint = chunks.firstOrNull()?.text?.take(700).orEmpty(),
            enableAiReviewPass = false
        )
        val reviewedSummary = LanguageQualityControlEngine.reviewLocally(
            rawText = board.summary,
            preferredLanguage = language
        ).displayedText
        return board.copy(
            summary = reviewedSummary.ifBlank { board.summary },
            segments = reviewedSegments
        )
    }

    /**
     * Targeted professor control action (re-explain current point only, extra example,
     * simplify, more detail, summarize) without restarting the lesson.
     */
    suspend fun generateTargetedBoardAction(
        action: ProfessorControlAction,
        board: ClassroomBoard,
        currentSegmentText: String,
        chunks: List<PdfChunkEntity>,
        language: AppLanguage,
        selectedModel: GeminiModelOption
    ): Triple<List<SpokenBoardSegment>, List<SmartboardElement>, String> {
        val prompt = ClassroomAiPrompts.buildTargetedActionPrompt(
            action = action,
            board = board,
            currentSegmentText = currentSegmentText,
            chunks = chunks,
            language = language
        )
        val rawJson = callJsonTextModel(
            requestSignature = "targeted_${board.id}_${action.name}_${currentSegmentText.hashCode()}",
            prompt = prompt,
            selectedModel = selectedModel,
            taskLabel = "ProfessorAction_${action.name}",
            timeoutMs = 28_000L
        )
        val (segs, elements, note) = ClassroomAiPrompts.parseTargetedActionResponse(
            rawJson = rawJson,
            action = action,
            boardId = board.id
        )
        val reviewedSegs = applyLanguageQualityControlToSegments(
            segments = segs,
            language = language,
            selectedModel = selectedModel,
            sourceContextHint = chunks.firstOrNull()?.text?.take(700).orEmpty(),
            enableAiReviewPass = false
        )
        return Triple(reviewedSegs, elements, note)
    }

    /**
     * Generates a configurable multi-question quiz embedded directly inside the Smartboard.
     */
    suspend fun generateInBoardMultiQuiz(
        subjectTitle: String,
        plan: LessonPreparationPlan,
        ideaIndices: List<Int>,
        questionCount: Int,
        difficulty: ExamDifficulty,
        chunks: List<PdfChunkEntity>,
        language: AppLanguage,
        selectedModel: GeminiModelOption
    ): List<InBoardQuestion> {
        val targetCount = questionCount.coerceIn(3, 20)
        val prompt = ClassroomAiPrompts.buildInBoardMultiQuizPrompt(
            subjectTitle = subjectTitle,
            plan = plan,
            ideaIndices = ideaIndices,
            questionCount = targetCount,
            difficulty = difficulty,
            chunks = chunks,
            language = language
        )
        val rawJson = callJsonTextModel(
            requestSignature = "inboard_quiz_${plan.topicId}_${targetCount}_${difficulty.name}_${ideaIndices.joinToString("-")}",
            prompt = prompt,
            selectedModel = selectedModel,
            taskLabel = "InBoardQuiz",
            timeoutMs = 38_000L
        )
        val firstBatch = ClassroomAiPrompts.parseInBoardQuizQuestions(rawJson)
        if (firstBatch.size >= targetCount) {
            return firstBatch.take(targetCount)
        }

        // Strict MCQ Repair/Top-Up: if any invalid/non-MCQ items were rejected by validator,
        // automatically request the remaining count as strict 4-option MCQs (max 1 retry).
        val remaining = (targetCount - firstBatch.size).coerceAtLeast(1)
        val topUpBatch = runCatching {
            val topUpPrompt = ClassroomAiPrompts.buildInBoardMultiQuizPrompt(
                subjectTitle = subjectTitle,
                plan = plan,
                ideaIndices = ideaIndices,
                questionCount = remaining,
                difficulty = difficulty,
                chunks = chunks,
                language = language,
                avoidPrompts = firstBatch.map { it.prompt }
            )
            val topUpJson = callJsonTextModel(
                requestSignature = "inboard_quiz_topup_${plan.topicId}_${remaining}_${System.currentTimeMillis() % 10_000}",
                prompt = topUpPrompt,
                selectedModel = selectedModel,
                taskLabel = "InBoardQuizTopUp",
                timeoutMs = 32_000L
            )
            ClassroomAiPrompts.parseInBoardQuizQuestions(topUpJson)
        }.getOrDefault(emptyList())

        return ClassroomAiPrompts.validateAndFilterStrictMcq(firstBatch + topUpBatch)
            .take(targetCount)
    }

    /**
     * Semantically grades open-ended in-board questions and generates professor feedback.
     */
    suspend fun evaluateInBoardQuestionAnswer(
        question: InBoardQuestion,
        studentAnswer: String,
        chunks: List<PdfChunkEntity>,
        language: AppLanguage,
        selectedModel: GeminiModelOption
    ): Pair<Boolean, String> {
        val prompt = ClassroomAiPrompts.buildEvaluateAnswerPrompt(
            question = question,
            studentAnswer = studentAnswer,
            chunks = chunks,
            language = language
        )
        val rawJson = callJsonTextModel(
            requestSignature = "eval_q_${question.id}_${studentAnswer.trim().hashCode()}",
            prompt = prompt,
            selectedModel = selectedModel,
            taskLabel = "EvaluateInBoardAnswer",
            timeoutMs = 22_000L
        )
        return ClassroomAiPrompts.parseAnswerEvaluation(rawJson, question.explanation)
    }

    /**
     * Generates a high-clarity educational scientific / anatomical illustration via Gemini Image
     * (`gemini-nano-banana-2.1`) asynchronously with realistic 35-second timeout. Fails visibly on error.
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
            val pair = withTimeout(35_000L) {
                GeminiDirectRestClient.generateBinaryModality(
                    apiKey = customKey,
                    modelCandidates = listOf(SCIENTIFIC_IMAGE_MODEL),
                    textPrompt = enhancedPrompt,
                    responseModalities = listOf("IMAGE", "TEXT"),
                    readTimeoutMs = 32_000
                )
            }
            if (pair != null && pair.first.isNotEmpty()) {
                val rawBytes = pair.first
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
                var sampleSize = 1
                val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
                while (maxDim > 0 && maxDim / sampleSize > 1280) {
                    sampleSize *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                val bmp = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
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
        val response = withTimeout(35_000L) {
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
     * via custom Gemini REST API or Firebase AI Logic SDK.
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
        var customKeyFailure: CloudTtsResult.Failure? = null

        val customKey = customApiKeyProvider().trim()
        if (customKey.isNotEmpty()) {
            val transportLabel = if (
                GeminiDirectRestClient.getResolvedEndpointMode(customKey) ==
                GeminiDirectRestClient.ApiEndpointMode.VERTEX_EXPRESS
            ) {
                "Vertex AI Express REST"
            } else {
                "Gemini REST API"
            }
            val restOutcome = try {
                withTimeout(22_000L) {
                    GeminiDirectRestClient.generateBinaryModalityDetailed(
                        apiKey = customKey,
                        modelCandidates = CLOUD_TTS_MODELS,
                        textPrompt = cleanText,
                        responseModalities = listOf("AUDIO"),
                        speechVoiceName = CLOUD_TTS_VOICE_NAME,
                        speechLanguageCode = bcp47Lang,
                        speechStyle = deliveryStyle,
                        readTimeoutMs = 20_000
                    )
                }
            } catch (e: CancellationException) {
                if (e !is TimeoutCancellationException) throw e
                Log.e(AUTO_AI_TAG, "$transportLabel TTS timed out after 22s", e)
                GeminiDirectRestClient.RestBinaryOutcome.Failure(
                    reason = "$transportLabel TTS timed out after 22s",
                    httpStatusCode = 408,
                    modelAttempted = CLOUD_TTS_MODEL_PRIMARY
                )
            }

            when (restOutcome) {
                is GeminiDirectRestClient.RestBinaryOutcome.Success -> {
                    val mime = restOutcome.result.mimeType.ifBlank { "audio/wav" }
                    Log.i(
                        AUTO_AI_TAG,
                        "$transportLabel TTS succeeded (model=${restOutcome.result.modelUsed}, mime=$mime, bytes=${restOutcome.result.bytes.size})"
                    )
                    return@withContext CloudTtsResult.Success(
                        CloudAudioPayload(
                            bytes = restOutcome.result.bytes,
                            mimeType = mime,
                            modelUsed = restOutcome.result.modelUsed,
                            transport = transportLabel
                        )
                    )
                }
                is GeminiDirectRestClient.RestBinaryOutcome.Failure -> {
                    Log.e(
                        AUTO_AI_TAG,
                        "$transportLabel TTS failed (model=${restOutcome.modelAttempted}, http=${restOutcome.httpStatusCode}): ${restOutcome.reason}"
                    )
                    val fail = CloudTtsResult.Failure(
                        reason = restOutcome.reason,
                        httpStatusCode = restOutcome.httpStatusCode,
                        modelAttempted = restOutcome.modelAttempted,
                        transport = transportLabel
                    )
                    lastFailure = fail
                    customKeyFailure = fail
                    if (restOutcome.httpStatusCode == 401 || restOutcome.httpStatusCode == 403) {
                        return@withContext fail
                    }
                }
            }
        }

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
                val response = withTimeout(22_000L) {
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
                if (e !is TimeoutCancellationException) throw e
                val timeoutMsg = "Firebase AI Logic ($modelId) TTS timed out after 22s"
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
                if (StudyErrorFormatter.isAppCheckError(e) && customKeyFailure != null) {
                    // Never mask a real custom API key error with a Huawei/non-GMS Firebase App Check failure
                    return@withContext customKeyFailure
                }
                lastFailure = CloudTtsResult.Failure(
                    reason = msg,
                    httpStatusCode = extractedCode,
                    modelAttempted = modelId,
                    transport = "Firebase AI Logic"
                )
                if (StudyErrorFormatter.isAuthOrAppCheckError(e)) {
                    break
                }
            }
        }

        customKeyFailure ?: lastFailure ?: CloudTtsResult.Failure(
            reason = "All Gemini 3.8 TTS models failed",
            modelAttempted = CLOUD_TTS_MODEL_PRIMARY,
            transport = "Firebase AI Logic"
        )
    }

    private fun extractHttpCodeFromError(message: String): Int? {
        return Regex("\\b(400|401|403|404|408|429|500|502|503|504)\\b")
            .find(message)?.groupValues?.getOrNull(1)?.toIntOrNull()
    }

    /**
     * Unified JSON text model caller with:
     * - Concurrent request deduplication (`inFlightTextRequests` by signature)
     * - Exponential backoff + jitter via `AiRequestRetryPolicy`
     * - Automatic fallback model cascade (primary -> secondary -> lite)
     * - Strict non-retry on User Cancellation, Auth, or App Check failures
     */
    private suspend fun callJsonTextModel(
        requestSignature: String,
        prompt: String,
        selectedModel: GeminiModelOption,
        taskLabel: String,
        timeoutMs: Long
    ): String {
        val existing = inFlightTextRequests[requestSignature]
        if (existing != null) {
            Log.i(AUTO_AI_TAG, "Coalescing duplicate in-flight AI request: $requestSignature")
            return existing.await()
        }

        val deferred = CompletableDeferred<String>()
        val prev = inFlightTextRequests.putIfAbsent(requestSignature, deferred)
        if (prev != null) {
            return prev.await()
        }

        try {
            val result = executeJsonTextModelWithRetry(
                prompt = prompt,
                selectedModel = selectedModel,
                taskLabel = taskLabel,
                timeoutMs = timeoutMs
            )
            deferred.complete(result)
            return result
        } catch (e: Throwable) {
            deferred.completeExceptionally(e)
            throw e
        } finally {
            inFlightTextRequests.remove(requestSignature, deferred)
        }
    }

    internal suspend fun executeJsonTextModelWithRetry(
        prompt: String,
        selectedModel: GeminiModelOption,
        taskLabel: String,
        timeoutMs: Long
    ): String {
        if (!isOnlineProvider()) {
            throw IOException("Device is offline — internet connection is required for $taskLabel.")
        }
        val startedMs = System.currentTimeMillis()
        var retried = false
        var retryReason = ""
        val boundedTimeoutMs = timeoutMs.coerceIn(12_000L, 36_000L)
        val tutorTotalBudgetMs = (boundedTimeoutMs * 2L).coerceIn(40_000L, 65_000L)
        val tutorDeadlineMs = startedMs + tutorTotalBudgetMs
        fun remainingTutorBudgetMs(): Long = (tutorDeadlineMs - System.currentTimeMillis()).coerceAtLeast(0L)
        val providerKeys = runCatching { providerApiKeysProvider() }.getOrElse { ProviderApiKeys() }.let { keys ->
            if (keys.geminiKey.isBlank()) {
                val legacy = runCatching { customApiKeyProvider().trim() }.getOrDefault("")
                if (legacy.isNotEmpty()) keys.copy(geminiKey = legacy) else keys
            } else keys
        }
        val customKey = providerKeys.geminiKey.trim()
        val effectiveGeminiModel = if (selectedModel.provider == AiProvider.GEMINI) {
            selectedModel
        } else {
            GeminiModelOption.GEMINI_3_8_FLASH
        }
        var customKeyError: Throwable? = null

        suspend fun tryExternalJson(
            provider: AiProvider,
            preferred: GeminiModelOption?,
            isRescue: Boolean
        ): Pair<String?, Throwable?> {
            val apiKey = providerKeys.keyFor(provider)
            if (apiKey.isEmpty()) return null to null
            val candidates = ExternalAiProvidersClient.candidateModelsForProvider(provider, preferred)
            val perModelReadMs = boundedTimeoutMs.toInt().coerceIn(16_000, 28_000)
            val cascadeBudgetMs = (boundedTimeoutMs * 2L).coerceIn(45_000L, 65_000L)
            return try {
                val res = withTimeout(cascadeBudgetMs) {
                    ExternalAiProvidersClient.generateContent(
                        provider = provider,
                        rawApiKey = apiKey,
                        modelCandidates = candidates,
                        inlineParts = emptyList(),
                        textPrompt = prompt,
                        expectJson = true,
                        responseSchemaKey = null,
                        readTimeoutMs = perModelReadMs
                    )
                }
                val extracted = extractJsonObject(res.text)
                if (extracted.isBlank() || !extracted.trimStart().startsWith("{")) {
                    return null to IllegalStateException("Invalid JSON returned by ${provider.displayNameEn}")
                }
                onUsageRecorded(
                    AiUsageEvent(
                        modelId = res.modelUsed,
                        taskLabel = taskLabel,
                        promptTokens = res.usage.promptTokens,
                        outputTokens = res.usage.outputTokens,
                        totalTokens = res.usage.totalTokens,
                        usageMetadataAvailable = res.usage.usageMetadataAvailable,
                        apiRequestCount = 1,
                        durationMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L),
                        retried = isRescue || retried,
                        retryReason = if (isRescue) "CrossProviderRescue:${provider.shortBadge}" else retryReason,
                        transport = provider.transportTag
                    )
                )
                extracted to null
            } catch (e: CancellationException) {
                if (e !is TimeoutCancellationException) throw e
                null to e
            } catch (e: Exception) {
                val cat = AiRequestRetryPolicy.classifyError(e)
                if (cat == AiErrorCategory.NETWORK_ERROR || !isOnlineProvider()) throw e
                null to e
            }
        }

        if (selectedModel.provider != AiProvider.GEMINI) {
            if (!providerKeys.hasKeyFor(selectedModel.provider)) {
                throw GeminiApiHttpException(
                    401,
                    "مفتاح ${selectedModel.provider.displayNameAr} غير مضاف. أضفه من إعدادات محرك الذكاء الاصطناعي أو اختر Gemini المجاني. (${selectedModel.provider.displayNameEn} API key is not configured.)"
                )
            }
            val (extJson, extErr) = tryExternalJson(selectedModel.provider, selectedModel, isRescue = false)
            if (extJson != null) return extJson
            val httpErr = extErr as? GeminiApiHttpException
            if (httpErr != null && (httpErr.statusCode == 401 || httpErr.statusCode == 403)) throw extErr
            customKeyError = extErr
            retried = true
            retryReason = httpErr?.let { "HTTP ${it.statusCode}" } ?: "ExternalFallback"
            for (altProvider in providerKeys.configuredExternalProviders(excluding = selectedModel.provider)) {
                val (altJson, _) = tryExternalJson(altProvider, null, isRescue = true)
                if (altJson != null) return altJson
            }
            if (customKey.isEmpty() && !com.example.core.isFirebaseAppCheckReadyForFallback()) {
                throw extErr ?: IllegalStateException("$taskLabel failed on ${selectedModel.provider.displayNameEn}.")
            }
        }

        if (customKey.isNotEmpty()) {
            // Single HTTP retry owner: GeminiDirectRestClient handles bounded retries & cascade (max 3 models)
            // within the unified total budget. Only retry once here if a 200 response produced non-JSON prose.
            try {
                val baseCandidates = GeminiDirectRestClient.candidateRestModels(effectiveGeminiModel)
                for (formatAttempt in 0..1) {
                    if (!isOnlineProvider()) throw IOException("Device is offline.")
                    val attemptBudgetMs = remainingTutorBudgetMs()
                    if (formatAttempt > 0 && attemptBudgetMs < 15_000L) break
                    val restModels = if (formatAttempt > 0 && baseCandidates.size > 1) {
                        baseCandidates.drop(1) + baseCandidates.first()
                    } else {
                        baseCandidates
                    }
                    val effectiveBudget = attemptBudgetMs.coerceAtLeast(15_000L)
                    val perModelReadMs = boundedTimeoutMs.toInt().coerceIn(20_000, 36_000)
                    val res = withTimeout(effectiveBudget + 4_000L) {
                        GeminiDirectRestClient.generateContent(
                            apiKey = customKey,
                            modelCandidates = restModels,
                            inlineParts = emptyList(),
                            textPrompt = prompt,
                            responseSchemaKey = null,
                            readTimeoutMs = perModelReadMs,
                            maxCascadeModels = if (formatAttempt == 0) 3 else 2,
                            totalBudgetMs = effectiveBudget,
                            taskLabel = taskLabel
                        )
                    }
                    val extracted = extractJsonObject(res.text)
                    if (extracted.isBlank() || !extracted.trimStart().startsWith("{")) {
                        retried = true
                        retryReason = "InvalidJsonFormat"
                        val formatErr = IllegalStateException("Invalid JSON returned by custom REST endpoint")
                        customKeyError = formatErr
                        if (formatAttempt == 0 && remainingTutorBudgetMs() >= 15_000L) {
                            Log.w(AUTO_AI_TAG, "$taskLabel returned non-JSON from ${res.modelUsed}; retrying once on next candidate")
                            continue
                        }
                        throw formatErr
                    }
                    onUsageRecorded(
                        AiUsageEvent(
                            modelId = res.modelUsed,
                            taskLabel = taskLabel,
                            promptTokens = res.usage.promptTokens,
                            outputTokens = res.usage.outputTokens,
                            totalTokens = res.usage.totalTokens,
                            usageMetadataAvailable = res.usage.usageMetadataAvailable,
                            apiRequestCount = 1,
                            durationMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L),
                            retried = retried || formatAttempt > 0,
                            retryReason = retryReason,
                            transport = "DIRECT_REST"
                        )
                    )
                    return extracted
                }
            } catch (e: CancellationException) {
                if (e !is TimeoutCancellationException) throw e
                customKeyError = e
                Log.w(AUTO_AI_TAG, "$taskLabel timed out on custom API key", e)
            } catch (e: GeminiApiHttpException) {
                if (e.statusCode == 400 || e.statusCode == 401 || e.statusCode == 403 || e.statusCode == 413) throw e
                customKeyError = e
                Log.w(AUTO_AI_TAG, "$taskLabel hit HTTP ${e.statusCode} on custom key", e)
            } catch (e: Exception) {
                val cat = AiRequestRetryPolicy.classifyError(e)
                if (cat == AiErrorCategory.NETWORK_ERROR || cat == AiErrorCategory.INVALID_REQUEST || !isOnlineProvider()) {
                    throw e
                }
                customKeyError = e
                Log.w(AUTO_AI_TAG, "$taskLabel failed on custom key (${e.message})", e)
            }
            if (!com.example.core.isFirebaseAppCheckReadyForFallback()) {
                if (selectedModel.provider == AiProvider.GEMINI && providerKeys.allowExternalFallbackFromGemini) {
                    for (altProvider in providerKeys.configuredExternalProviders()) {
                        val (altJson, _) = tryExternalJson(altProvider, null, isRescue = true)
                        if (altJson != null) return altJson
                    }
                }
                throw customKeyError ?: IllegalStateException("$taskLabel failed across all Gemini REST models.")
            }
        }

        if (!isOnlineProvider()) {
            throw customKeyError ?: IOException("Device is offline — internet connection is required.")
        }

        // Resilient Firebase AI Logic bounded cascade (max 3 models, single pass each within unified budget)
        val firebaseCandidates = AiFallbackPolicy.buildCandidateModelIds(effectiveGeminiModel).take(3)
        var lastError: Throwable? = customKeyError

        for ((modelIdx, modelId) in firebaseCandidates.withIndex()) {
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            if (!isOnlineProvider()) {
                lastError = IOException("Connection lost during $taskLabel.")
                break
            }
            val sdkRemainingMs = remainingTutorBudgetMs()
            if (modelIdx > 0 && sdkRemainingMs < 10_000L) break
            val attemptTimeoutMs = sdkRemainingMs.coerceIn(10_000L, boundedTimeoutMs)
            try {
                val model = Firebase.ai.generativeModel(
                    modelName = modelId,
                    generationConfig = generationConfig {
                        responseMimeType = "application/json"
                    }
                )
                val response = withTimeout(attemptTimeoutMs) {
                    model.generateContent(prompt)
                }
                val text = response.text?.trim().orEmpty()
                if (text.isBlank()) {
                    throw IllegalStateException("AI returned an empty JSON response ($modelId).")
                }
                val extracted = extractJsonObject(text)
                if (extracted.isBlank() || !extracted.trimStart().startsWith("{")) {
                    throw IllegalStateException("AI returned invalid JSON payload ($modelId).")
                }
                AiFallbackPolicy.markModelHealthy(modelId)
                val meta = response.usageMetadata
                onUsageRecorded(
                    AiUsageEvent(
                        modelId = modelId,
                        taskLabel = taskLabel,
                        promptTokens = meta?.promptTokenCount ?: 0,
                        outputTokens = meta?.candidatesTokenCount ?: 0,
                        totalTokens = meta?.totalTokenCount ?: 0,
                        usageMetadataAvailable = meta != null,
                        apiRequestCount = 1,
                        durationMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L),
                        retried = retried || modelIdx > 0,
                        retryReason = if (retryReason.isBlank() && modelIdx > 0) "ModelFallback" else retryReason
                    )
                )
                return extracted
            } catch (e: CancellationException) {
                if (e !is TimeoutCancellationException) throw e
                lastError = e
                retried = true
                retryReason = "Timeout"
                Log.w(AUTO_AI_TAG, "$taskLabel timed out on $modelId; falling back to next Gemini version...")
            } catch (e: Exception) {
                lastError = e
                val cat = AiRequestRetryPolicy.classifyError(e)
                Log.w(AUTO_AI_TAG, "$taskLabel failed on $modelId ($cat: ${e.message}); trying next Gemini version...")
                if (cat == AiErrorCategory.AUTHENTICATION_ERROR ||
                    cat == AiErrorCategory.APP_CHECK_ERROR ||
                    cat == AiErrorCategory.INVALID_REQUEST ||
                    cat == AiErrorCategory.NETWORK_ERROR
                ) {
                    break
                }
                val isUnavailable = StudyErrorFormatter.isModelUnavailableOrNotFoundError(e)
                if (cat == AiErrorCategory.RATE_LIMIT || isUnavailable) {
                    AiFallbackPolicy.markModelExhausted(
                        modelId = modelId,
                        errorMessage = e.message.orEmpty(),
                        isDailyOrUnavailable = isUnavailable
                    )
                }
            }
        }

        if (selectedModel.provider == AiProvider.GEMINI && providerKeys.allowExternalFallbackFromGemini) {
            for (altProvider in providerKeys.configuredExternalProviders()) {
                val (altJson, _) = tryExternalJson(altProvider, null, isRescue = true)
                if (altJson != null) return altJson
            }
        }

        val resolvedLastError = lastError
        val finalError = if (customKeyError != null && resolvedLastError != null && StudyErrorFormatter.isAppCheckError(resolvedLastError)) {
            customKeyError
        } else {
            resolvedLastError
        }
        throw finalError ?: IllegalStateException("All AI models failed for $taskLabel.")
    }

    private fun parseJsonStringList(raw: String): List<String> = runCatching {
        val arr = JSONArray(raw)
        (0 until arr.length()).mapNotNull { arr.optString(it).trim().takeIf { s -> s.isNotEmpty() } }
    }.getOrDefault(emptyList())
}
