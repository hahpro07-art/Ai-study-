package com.example.data.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.core.AppLanguage
import com.example.data.local.PdfChunkEntity
import com.example.data.remote.StudyMode
import com.example.data.remote.TutorChatMessage
import com.example.domain.rag.RagRetriever
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import com.google.firebase.ai.type.UsageMetadata
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.ConcurrentHashMap

private const val AI_TAG = "StudyAiService"
private const val FALLBACK_MODEL_NAME = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 45_000L
private const val FALLBACK_TIMEOUT_MS = 50_000L
private const val MAX_INLINE_PDF_TOTAL_BYTES = 4L * 1024L * 1024L // Fast & reliable inline PDF cap (4 MB)
private const val MAX_INLINE_PDF_COUNT = 2

/**
 * Reference to a local PDF file on disk that Gemini can read natively via multimodal inlineData.
 */
data class PdfInlineSource(
    val displayName: String,
    val file: File
)

/**
 * Lightweight rendered JPEG snapshot of a PDF page (~50 KB) used as ultra-fast visual context
 * when PDFs are too large for full inline upload or when raw PDF parsing fails.
 */
data class PdfPageSnapshot(
    val fileName: String,
    val pageNumber: Int,
    val jpegBytes: ByteArray
)

class StudyAiService(
    private val customApiKeyProvider: suspend () -> String = { "" },
    private val onUsageRecorded: (AiUsageEvent) -> Unit = {}
) {

    private val modelCache = ConcurrentHashMap<String, GenerativeModel>()

    val autonomousTutorClient: AutonomousTutorAiClient = AutonomousTutorAiClient(
        customApiKeyProvider = customApiKeyProvider,
        onUsageRecorded = onUsageRecorded
    )

    suspend fun testCustomApiKey(apiKey: String): Result<List<String>> =
        GeminiDirectRestClient.testApiKey(apiKey)

    private fun emitUsageValues(
        modelId: String,
        taskLabel: String,
        prompt: Int,
        output: Int,
        total: Int
    ) {
        runCatching {
            onUsageRecorded(
                AiUsageEvent(
                    modelId = modelId,
                    taskLabel = taskLabel,
                    promptTokens = prompt,
                    outputTokens = output,
                    totalTokens = total
                )
            )
        }
    }

    private fun getGeneralModel(modelId: String): GenerativeModel =
        modelCache.getOrPut("general::$modelId") {
            Firebase.ai.generativeModel(modelName = modelId)
        }

    private fun getStructuredModel(modelId: String, schemaKey: String, schema: Schema): GenerativeModel =
        modelCache.getOrPut("$schemaKey::$modelId") {
            Firebase.ai.generativeModel(
                modelName = modelId,
                generationConfig = generationConfig {
                    responseMimeType = "application/json"
                    responseSchema = schema
                }
            )
        }

    private fun emitUsage(modelId: String, taskLabel: String, meta: UsageMetadata?) {
        val prompt = meta?.promptTokenCount ?: 0
        val output = meta?.candidatesTokenCount ?: 0
        val total = meta?.totalTokenCount ?: (prompt + output)
        runCatching {
            onUsageRecorded(
                AiUsageEvent(
                    modelId = modelId,
                    taskLabel = taskLabel,
                    promptTokens = prompt,
                    outputTokens = output,
                    totalTokens = total
                )
            )
        }
    }

    private val knowledgeBaseSchema by lazy {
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

    private val explain3DSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "sceneTitle" to Schema.string(description = "Clear scientific title of the 3D visual model"),
                "overview" to Schema.string(description = "Concise explanation of the 3D system or mechanism"),
                "nodes" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "id" to Schema.string(description = "Short unique slug id e.g. node_1"),
                            "label" to Schema.string(description = "Short bilingual label shown on the 3D model"),
                            "x" to Schema.double(description = "3D X coordinate from -1.0 (left) to 1.0 (right)"),
                            "y" to Schema.double(description = "3D Y coordinate from -0.9 (bottom) to 0.9 (top)"),
                            "z" to Schema.double(description = "3D Z coordinate from -0.9 (back) to 0.9 (front)"),
                            "radius" to Schema.double(description = "Node size from 0.14 to 0.30"),
                            "shape" to Schema.enumeration(listOf("SPHERE", "CYLINDER", "BOX", "RING")),
                            "colorRole" to Schema.enumeration(listOf("PRIMARY", "SECONDARY", "ACCENT", "ALERT", "NEUTRAL")),
                            "explanation" to Schema.string(description = "Detailed academic explanation of this 3D component grounded in the PDF"),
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
                            "animatedFlow" to Schema.boolean()
                        )
                    )
                ),
                "guidedSteps" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "stepTitle" to Schema.string(),
                            "narration" to Schema.string(description = "Step-by-step teacher explanation of what happens at this stage"),
                            "focusNodeId" to Schema.string(description = "ID of the node in nodes[] to highlight"),
                            "cameraYaw" to Schema.double(description = "Horizontal orbit angle in degrees from -180 to 180"),
                            "cameraPitch" to Schema.double(description = "Vertical elevation angle in degrees from -35 to 45"),
                            "fileName" to Schema.string(),
                            "pageNumber" to Schema.integer()
                        )
                    )
                )
            )
        )
    }

    private val qaSchema by lazy {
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

    private val quizSchema by lazy {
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

    private val flashcardsSchema by lazy {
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

    private val comparisonSchema by lazy {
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

    private val drawingPrimitiveSchema by lazy {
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

    private val canvasSceneSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "sceneKind" to Schema.string(description = "Kind of sketch e.g. GRAPH, GEOMETRY, PHYSICS_VECTORS, BIOLOGY_DIAGRAM, CHEMISTRY_STRUCTURE, FLOW"),
                "caption" to Schema.string(description = "Short caption under the live chalkboard drawing"),
                "primitives" to Schema.array(items = drawingPrimitiveSchema)
            )
        )
    }

    private val whiteboardLessonSchema by lazy {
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

    private val whiteboardFeedbackSchema by lazy {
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

    private val homeworkSolverSchema by lazy {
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

    /**
     * Builds primary multimodal payload (attaches raw PDFs up to 4 MB total for fast full-document fidelity;
     * falls back to lightweight rendered page JPEG snapshots when PDFs exceed 4 MB).
     */
    private suspend fun buildPrimaryContent(
        pdfSources: List<PdfInlineSource>,
        pageSnapshots: List<PdfPageSnapshot>,
        textPrompt: String
    ): Content = withContext(Dispatchers.IO) {
        val attachedFiles = mutableListOf<Pair<String, ByteArray>>()
        var totalBytes = 0L

        for (src in pdfSources.take(MAX_INLINE_PDF_COUNT)) {
            if (!src.file.exists() || !src.file.canRead()) continue
            val len = src.file.length()
            if (len <= 0L || totalBytes + len > MAX_INLINE_PDF_TOTAL_BYTES) continue
            val bytes = runCatching { src.file.readBytes() }.getOrNull() ?: continue
            attachedFiles.add(src.displayName to bytes)
            totalBytes += bytes.size
        }

        content {
            if (attachedFiles.isNotEmpty()) {
                attachedFiles.forEach { (name, bytes) ->
                    text("ATTACHED PDF DOCUMENT — Exact fileName to cite: \"$name\"")
                    inlineData(bytes, "application/pdf")
                }
            } else {
                pageSnapshots.forEach { snap ->
                    text("PDF PAGE IMAGE — fileName: \"${snap.fileName}\", page: ${snap.pageNumber}")
                    inlineData(snap.jpegBytes, "image/jpeg")
                }
            }
            text(textPrompt)
        }
    }

    private suspend fun buildPrimaryRestParts(
        pdfSources: List<PdfInlineSource>,
        pageSnapshots: List<PdfPageSnapshot>
    ): List<RestInlinePart> = withContext(Dispatchers.IO) {
        val parts = mutableListOf<RestInlinePart>()
        var totalBytes = 0L

        for (src in pdfSources.take(MAX_INLINE_PDF_COUNT)) {
            if (!src.file.exists() || !src.file.canRead()) continue
            val len = src.file.length()
            if (len <= 0L || totalBytes + len > MAX_INLINE_PDF_TOTAL_BYTES) continue
            val bytes = runCatching { src.file.readBytes() }.getOrNull() ?: continue
            parts.add(
                RestInlinePart(
                    mimeType = "application/pdf",
                    bytes = bytes,
                    label = "ATTACHED PDF DOCUMENT — Exact fileName to cite: \"${src.displayName}\""
                )
            )
            totalBytes += bytes.size
        }

        if (parts.isEmpty()) {
            pageSnapshots.take(4).forEach { snap ->
                parts.add(
                    RestInlinePart(
                        mimeType = "image/jpeg",
                        bytes = snap.jpegBytes,
                        label = "PDF PAGE IMAGE — fileName: \"${snap.fileName}\", page: ${snap.pageNumber}"
                    )
                )
            }
        }
        parts
    }

    private fun buildCompactRestParts(pageSnapshots: List<PdfPageSnapshot>): List<RestInlinePart> =
        pageSnapshots.take(4).map { snap ->
            RestInlinePart(
                mimeType = "image/jpeg",
                bytes = snap.jpegBytes,
                label = "PDF PAGE IMAGE — fileName: \"${snap.fileName}\", page: ${snap.pageNumber}"
            )
        }

    /**
     * Compact fallback payload using lightweight page JPEG snapshots + RAG text excerpts
     * (never exceeds ~300 KB so Gemini responds rapidly even when raw PDF bytes fail or time out).
     */
    private fun buildCompactFallbackContent(
        pageSnapshots: List<PdfPageSnapshot>,
        textPrompt: String
    ): Content = content {
        pageSnapshots.take(4).forEach { snap ->
            text("PDF PAGE IMAGE — fileName: \"${snap.fileName}\", page: ${snap.pageNumber}")
            inlineData(snap.jpegBytes, "image/jpeg")
        }
        text(textPrompt)
    }

    /**
     * Executes a unary Gemini request with the user's selected Gemini model + automatic resilient fallback:
     * 1) Primary selected Gemini model with primary multimodal content
     * 2) On timeout OR any transient/payload exception -> Gemini 3.5 Flash-Lite with compact visual/text payload.
     */
    private suspend fun generateWithResilientFallback(
        selectedModel: GeminiModelOption,
        schemaKey: String,
        schema: Schema,
        pdfSources: List<PdfInlineSource>,
        pageSnapshots: List<PdfPageSnapshot>,
        textPrompt: String,
        taskLabel: String
    ): String = withContext(Dispatchers.IO) {
        val customApiKey = runCatching { customApiKeyProvider().trim() }.getOrDefault("")
        if (customApiKey.isNotEmpty()) {
            val primaryParts = buildPrimaryRestParts(pdfSources, pageSnapshots)
            val candidates = GeminiDirectRestClient.candidateRestModels(selectedModel)
            return@withContext try {
                val res = withTimeout(PRIMARY_TIMEOUT_MS) {
                    GeminiDirectRestClient.generateContent(
                        apiKey = customApiKey,
                        modelCandidates = candidates,
                        inlineParts = primaryParts,
                        textPrompt = textPrompt,
                        responseSchemaKey = schemaKey
                    )
                }
                emitUsageValues(res.modelUsed, taskLabel, res.usage.promptTokens, res.usage.outputTokens, res.usage.totalTokens)
                res.text.trim()
            } catch (e: CancellationException) {
                if (e !is TimeoutCancellationException) throw e
                Log.w(AI_TAG, "$taskLabel timed out via custom API key; retrying compact payload", e)
                val compact = buildCompactRestParts(pageSnapshots)
                val res = withTimeout(FALLBACK_TIMEOUT_MS) {
                    GeminiDirectRestClient.generateContent(
                        apiKey = customApiKey,
                        modelCandidates = GeminiDirectRestClient.candidateRestModels(GeminiModelOption.GEMINI_3_5_FLASH_LITE),
                        inlineParts = compact,
                        textPrompt = textPrompt,
                        responseSchemaKey = schemaKey
                    )
                }
                emitUsageValues(res.modelUsed, taskLabel, res.usage.promptTokens, res.usage.outputTokens, res.usage.totalTokens)
                res.text.trim()
            } catch (e: GeminiApiHttpException) {
                if (e.statusCode == 400 || e.statusCode == 401 || e.statusCode == 403) throw e
                Log.w(AI_TAG, "$taskLabel REST error (${e.message}); retrying compact payload", e)
                val compact = buildCompactRestParts(pageSnapshots)
                val res = withTimeout(FALLBACK_TIMEOUT_MS) {
                    GeminiDirectRestClient.generateContent(
                        apiKey = customApiKey,
                        modelCandidates = GeminiDirectRestClient.candidateRestModels(GeminiModelOption.GEMINI_3_5_FLASH_LITE),
                        inlineParts = compact,
                        textPrompt = textPrompt,
                        responseSchemaKey = schemaKey
                    )
                }
                emitUsageValues(res.modelUsed, taskLabel, res.usage.promptTokens, res.usage.outputTokens, res.usage.totalTokens)
                res.text.trim()
            }
        }

        val primaryModelId = selectedModel.modelId
        val primary = getStructuredModel(primaryModelId, schemaKey, schema)
        val fallback = getStructuredModel(FALLBACK_MODEL_NAME, schemaKey, schema)
        val primaryInput = buildPrimaryContent(pdfSources, pageSnapshots, textPrompt)
        try {
            val response = withTimeout(PRIMARY_TIMEOUT_MS) {
                primary.generateContent(primaryInput)
            }
            val text = response.text?.trim()
            if (!text.isNullOrBlank()) {
                emitUsage(primaryModelId, taskLabel, response.usageMetadata)
                return@withContext text
            }
            throw IllegalStateException("Empty response from Gemini ($taskLabel).")
        } catch (e: TimeoutCancellationException) {
            Log.w(AI_TAG, "$taskLabel timed out on $primaryModelId; retrying with $FALLBACK_MODEL_NAME compact payload", e)
            return@withContext runFallbackUnary(fallback, pageSnapshots, textPrompt, taskLabel, e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(AI_TAG, "$taskLabel failed on $primaryModelId (${e.message}); retrying with $FALLBACK_MODEL_NAME compact payload", e)
            return@withContext runFallbackUnary(fallback, pageSnapshots, textPrompt, taskLabel, e)
        }
    }

    private suspend fun runFallbackUnary(
        fallback: GenerativeModel,
        pageSnapshots: List<PdfPageSnapshot>,
        textPrompt: String,
        taskLabel: String,
        originalError: Throwable
    ): String {
        val compactInput = buildCompactFallbackContent(pageSnapshots, textPrompt)
        return try {
            val fallbackResp = withTimeout(FALLBACK_TIMEOUT_MS) {
                fallback.generateContent(compactInput)
            }
            val fbText = fallbackResp.text?.trim()
            if (!fbText.isNullOrBlank()) {
                emitUsage(FALLBACK_MODEL_NAME, taskLabel, fallbackResp.usageMetadata)
                fbText
            } else {
                throw IllegalStateException("Gemini returned an empty response ($taskLabel).")
            }
        } catch (fbErr: TimeoutCancellationException) {
            Log.e(AI_TAG, "$taskLabel fallback timed out on $FALLBACK_MODEL_NAME", fbErr)
            throw fbErr
        } catch (fbErr: CancellationException) {
            throw fbErr
        } catch (fbErr: Exception) {
            Log.e(AI_TAG, "$taskLabel fallback failed on $FALLBACK_MODEL_NAME", fbErr)
            throw IllegalStateException(
                fbErr.localizedMessage ?: originalError.localizedMessage ?: "Gemini AI request failed.",
                fbErr
            )
        }
    }

    /**
     * Streams a Gemini text response using the selected Gemini version with automatic resilient fallback
     * to compact Gemini 3.5 Flash-Lite if the primary stream times out or rejects a large PDF before producing output.
     */
    private fun streamWithResilientFallback(
        selectedModel: GeminiModelOption,
        pdfSources: List<PdfInlineSource>,
        pageSnapshots: List<PdfPageSnapshot>,
        textPrompt: String,
        taskLabel: String
    ): Flow<String> = flow {
        val customApiKey = runCatching { customApiKeyProvider().trim() }.getOrDefault("")
        if (customApiKey.isNotEmpty()) {
            val primaryParts = buildPrimaryRestParts(pdfSources, pageSnapshots)
            val candidates = GeminiDirectRestClient.candidateRestModels(selectedModel)
            val accumulatedRest = StringBuilder()
            var restFailed = false
            var restError: Throwable? = null

            try {
                withTimeout(PRIMARY_TIMEOUT_MS) {
                    GeminiDirectRestClient.streamGenerateContent(
                        apiKey = customApiKey,
                        modelCandidates = candidates,
                        inlineParts = primaryParts,
                        textPrompt = textPrompt,
                        onCompleted = { usedModel, usage ->
                            emitUsageValues(usedModel, taskLabel, usage.promptTokens, usage.outputTokens, usage.totalTokens)
                        }
                    ).collect { partial ->
                        accumulatedRest.clear()
                        accumulatedRest.append(partial)
                        emit(partial)
                    }
                }
            } catch (e: GeminiApiHttpException) {
                if (e.statusCode == 400 || e.statusCode == 401 || e.statusCode == 403) throw e
                if (accumulatedRest.isBlank()) {
                    restFailed = true
                    restError = e
                } else throw e
            } catch (e: TimeoutCancellationException) {
                if (accumulatedRest.isBlank()) {
                    restFailed = true
                    restError = e
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (accumulatedRest.isBlank()) {
                    restFailed = true
                    restError = e
                } else throw e
            }

            if (restFailed && accumulatedRest.isBlank()) {
                val compact = buildCompactRestParts(pageSnapshots)
                val liteCandidates = GeminiDirectRestClient.candidateRestModels(GeminiModelOption.GEMINI_3_5_FLASH_LITE)
                try {
                    withTimeout(FALLBACK_TIMEOUT_MS) {
                        GeminiDirectRestClient.streamGenerateContent(
                            apiKey = customApiKey,
                            modelCandidates = liteCandidates,
                            inlineParts = compact,
                            textPrompt = textPrompt,
                            onCompleted = { usedModel, usage ->
                                emitUsageValues(usedModel, taskLabel, usage.promptTokens, usage.outputTokens, usage.totalTokens)
                            }
                        ).collect { partial ->
                            accumulatedRest.clear()
                            accumulatedRest.append(partial)
                            emit(partial)
                        }
                    }
                } catch (fbErr: Exception) {
                    if (fbErr is CancellationException && fbErr !is TimeoutCancellationException) throw fbErr
                    throw IllegalStateException(
                        fbErr.localizedMessage ?: restError?.localizedMessage ?: "Gemini API request failed.",
                        fbErr
                    )
                }
            }
            if (accumulatedRest.isBlank()) {
                throw IllegalStateException("Gemini API returned an empty response.")
            }
            return@flow
        }

        val primaryModelId = selectedModel.modelId
        val primaryModel = getGeneralModel(primaryModelId)
        val fallbackModel = getGeneralModel(FALLBACK_MODEL_NAME)
        val primaryInput = buildPrimaryContent(pdfSources, pageSnapshots, textPrompt)
        val accumulated = StringBuilder()

        var primaryFailed = false
        var primaryError: Throwable? = null
        var latestMeta: UsageMetadata? = null
        var actualModelId = primaryModelId

        try {
            withTimeout(PRIMARY_TIMEOUT_MS) {
                primaryModel.generateContentStream(primaryInput).collect { chunk ->
                    chunk.usageMetadata?.let { latestMeta = it }
                    val piece = chunk.text.orEmpty()
                    if (piece.isNotEmpty()) {
                        accumulated.append(piece)
                        emit(accumulated.toString())
                    }
                }
            }
        } catch (e: TimeoutCancellationException) {
            if (accumulated.isBlank()) {
                primaryFailed = true
                primaryError = e
                Log.w(AI_TAG, "Streaming $taskLabel timed out on $primaryModelId; falling back to $FALLBACK_MODEL_NAME", e)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (accumulated.isBlank()) {
                primaryFailed = true
                primaryError = e
                Log.w(AI_TAG, "Streaming $taskLabel failed on $primaryModelId (${e.message}); falling back to $FALLBACK_MODEL_NAME", e)
            } else {
                throw e
            }
        }

        if (primaryFailed && accumulated.isBlank()) {
            actualModelId = FALLBACK_MODEL_NAME
            latestMeta = null
            val compactInput = buildCompactFallbackContent(pageSnapshots, textPrompt)
            try {
                withTimeout(FALLBACK_TIMEOUT_MS) {
                    fallbackModel.generateContentStream(compactInput).collect { chunk ->
                        chunk.usageMetadata?.let { latestMeta = it }
                        val piece = chunk.text.orEmpty()
                        if (piece.isNotEmpty()) {
                            accumulated.append(piece)
                            emit(accumulated.toString())
                        }
                    }
                }
            } catch (fbErr: TimeoutCancellationException) {
                Log.e(AI_TAG, "Fallback stream $taskLabel timed out on $FALLBACK_MODEL_NAME", fbErr)
                throw fbErr
            } catch (fbErr: CancellationException) {
                throw fbErr
            } catch (fbErr: Exception) {
                Log.e(AI_TAG, "Fallback stream $taskLabel failed on $FALLBACK_MODEL_NAME", fbErr)
                throw IllegalStateException(
                    fbErr.localizedMessage ?: primaryError?.localizedMessage ?: "Gemini AI failed to respond.",
                    fbErr
                )
            }
        }

        if (accumulated.isBlank()) {
            throw IllegalStateException("Gemini AI returned an empty response.")
        }
        emitUsage(actualModelId, taskLabel, latestMeta)
    }

    /**
     * Fast multimodal Vision OCR + Scientific Diagram & Table Extractor for scanned or image-rich PDF pages.
     */
    suspend fun ocrAndAnalyzePage(
        bitmap: Bitmap,
        fileName: String,
        pageNumber: Int,
        language: AppLanguage,
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_5_FLASH_LITE,
        timeoutMs: Long = FALLBACK_TIMEOUT_MS
    ): Pair<String, Boolean> = withContext(Dispatchers.IO) {
        val langHint = if (language == AppLanguage.AR) "Arabic and English" else "English and Arabic"
        val prompt = """
            Transcribe all readable text, headings, equations, and table entries from this PDF page ($fileName, p.$pageNumber) accurately in its original language ($langHint).
            If the page has a scientific diagram, chart, or figure, add a concise section starting with [DIAGRAM_DETECTED] explaining the key labels/relationships.
            Be direct and accurate; do not invent unseen content.
        """.trimIndent()

        val jpegBytes = ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 75, out)
            out.toByteArray()
        }

        val customApiKey = runCatching { customApiKeyProvider().trim() }.getOrDefault("")
        if (customApiKey.isNotEmpty()) {
            return@withContext try {
                val res = withTimeout(timeoutMs) {
                    GeminiDirectRestClient.generateContent(
                        apiKey = customApiKey,
                        modelCandidates = GeminiDirectRestClient.candidateRestModels(selectedModel),
                        inlineParts = listOf(RestInlinePart(mimeType = "image/jpeg", bytes = jpegBytes)),
                        textPrompt = prompt,
                        responseSchemaKey = null
                    )
                }
                emitUsageValues(res.modelUsed, "VisionOCR", res.usage.promptTokens, res.usage.outputTokens, res.usage.totalTokens)
                val text = res.text.trim()
                val hasDiagram = text.contains("[DIAGRAM_DETECTED]", ignoreCase = true)
                text.replace("[DIAGRAM_DETECTED]", "📊 ").trim() to hasDiagram
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(AI_TAG, "Custom API Vision OCR failed for $fileName p.$pageNumber", e)
                throw e
            }
        }

        val ocrModelId = selectedModel.modelId
        val ocrModel = getGeneralModel(ocrModelId)

        try {
            val response = withTimeout(timeoutMs) {
                ocrModel.generateContent(
                    content {
                        inlineData(jpegBytes, "image/jpeg")
                        text(prompt)
                    }
                )
            }
            emitUsage(ocrModelId, "VisionOCR", response.usageMetadata)
            val text = response.text.orEmpty().trim()
            val hasDiagram = text.contains("[DIAGRAM_DETECTED]", ignoreCase = true)
            text.replace("[DIAGRAM_DETECTED]", "📊 ").trim() to hasDiagram
        } catch (e: TimeoutCancellationException) {
            Log.e(AI_TAG, "Vision OCR timed out for $fileName p.$pageNumber after ${timeoutMs}ms", e)
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(AI_TAG, "Vision OCR failed for $fileName p.$pageNumber", e)
            throw e
        }
    }

    suspend fun buildKnowledgeBase(
        subjectTitle: String,
        pdfSources: List<PdfInlineSource>,
        pageSnapshots: List<PdfPageSnapshot>,
        chunks: List<PdfChunkEntity>,
        language: AppLanguage,
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_8_FLASH
    ): KnowledgeBaseData {
        val sources = formatOptionalSources(chunks, pdfSources)
        val langInstruction = languagePrompt(language)
        val prompt = """
            You are a senior academic curriculum architect powered by Google Gemini analyzing the subject "$subjectTitle".
            $langInstruction
            Analyze ALL provided PDF documents, page images, and excerpts together as a unified knowledge base.
            Rules:
            1. Organize content into logical Units/Chapters with main & sub-topics.
            2. Extract key concepts & precise definitions with exact fileName and 1-based pageNumber.
            3. Identify cross-file relationships showing how concepts connect.
            4. Identify any repeated (DUPLICATE) or conflicting (CONFLICT) information across files.
            5. Build a bilingual Arabic + English scientific terminology glossary with citations.
            6. Ground EVERY item strictly in the provided material. Never fabricate file names or page numbers.

            $sources
        """.trimIndent()

        val rawJson = generateWithResilientFallback(
            selectedModel = selectedModel,
            schemaKey = "kb",
            schema = knowledgeBaseSchema,
            pdfSources = pdfSources,
            pageSnapshots = pageSnapshots,
            textPrompt = prompt,
            taskLabel = "KnowledgeBase"
        )
        return KnowledgeBaseData.fromJsonString(rawJson)
            ?: throw IllegalStateException("Failed to parse Knowledge Base JSON.")
    }

    suspend fun generate3DExplanationJson(
        subjectTitle: String,
        pdfSources: List<PdfInlineSource>,
        pageSnapshots: List<PdfPageSnapshot>,
        chunks: List<PdfChunkEntity>,
        focusTopic: String,
        language: AppLanguage,
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_8_FLASH
    ): String {
        val sources = formatOptionalSources(chunks, pdfSources)
        val focusClause = if (focusTopic.isNotBlank()) {
            "Build the interactive 3D scientific model specifically explaining: $focusTopic."
        } else {
            "Select the single most central anatomical, physiological, physical, chemical, or conceptual mechanism in the PDFs and construct an interactive 3D spatial model of it."
        }

        val prompt = """
            You are an expert 3D scientific visualization educator powered by Google Gemini teaching "$subjectTitle".
            ${languagePrompt(language)}
            $focusClause

            DESIGN RULES FOR THE 3D MODEL:
            1. Create 6 to 10 spatially well-distributed 3D nodes representing the real structures, organs, molecules, ions, layers, or stages from the PDF.
            2. Spread coordinates cleanly in 3D space (x in [-0.95, 0.95], y in [-0.75, 0.85], z in [-0.85, 0.85]) so nodes do NOT overlap and form a recognizable 3D structure!
            3. Use varied shapes meaningfully: SPHERE, CYLINDER, BOX, RING.
            4. Use colorRole meaningfully: PRIMARY, SECONDARY, ACCENT, ALERT, NEUTRAL.
            5. Define 5 to 10 directed connections (fromId -> toId) showing real signal/ion/causal flow with concise labels and animatedFlow=true.
            6. Provide 4 to 6 sequential guidedSteps walking the student step by step, each focusing a valid node id from nodes[] with distinct cameraYaw (-120 to 120) and cameraPitch (10 to 38).
            7. Cite exact fileName and 1-based pageNumber for every node and step.

            $sources
        """.trimIndent()

        return generateWithResilientFallback(
            selectedModel = selectedModel,
            schemaKey = "explain3d",
            schema = explain3DSchema,
            pdfSources = pdfSources,
            pageSnapshots = pageSnapshots,
            textPrompt = prompt,
            taskLabel = "Explain3D"
        )
    }

    fun streamProseStudyMode(
        mode: StudyMode,
        subjectTitle: String,
        scopeLabel: String,
        pdfSources: List<PdfInlineSource>,
        pageSnapshots: List<PdfPageSnapshot>,
        chunks: List<PdfChunkEntity>,
        language: AppLanguage,
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_8_FLASH
    ): Flow<String> {
        val sources = formatOptionalSources(chunks, pdfSources)
        val langInstruction = languagePrompt(language)
        val citationFormat = if (language == AppLanguage.AR) "[اسم الملف - صفحة X]" else "[fileName - p. X]"

        val modeDirective = when (mode) {
            StudyMode.EXPLAIN -> """
                Deliver a progressive, start-to-finish guided explanation of the material like an inspiring university professor.
                Structure clearly into sequential lessons/sections with clear explanations, clinical/scientific worked examples, diagram walkthroughs, and smooth transitions.
            """.trimIndent()
            StudyMode.SUMMARY -> """
                Create a structured, chapter-by-chapter Smart Summary.
                Preserve ALL critical scientific facts, values, formulas, and core mechanisms without dropping essential details. Use bullet hierarchies and bold key terms.
            """.trimIndent()
            StudyMode.SIMPLIFIED -> """
                Re-explain every complex concept in simple, crystal-clear everyday language with relatable real-life analogies and intuition builders.
            """.trimIndent()
            StudyMode.DETAILED -> """
                Provide an in-depth academic study guide for each topic. Include both Arabic and English scientific terminology, mechanisms, equations/steps, and subtle nuances.
            """.trimIndent()
            StudyMode.EXAM_REVIEW -> """
                Create a high-yield Pre-Exam Intensive Review:
                1. Top Must-Know Core Points & Numbers
                2. Common Exam Traps & Distinctions
                3. High-Probability Expected Exam Questions with concise model answers.
            """.trimIndent()
            else -> "Provide a comprehensive academic study guide."
        }

        val prompt = """
            Subject: $subjectTitle
            Scope: $scopeLabel
            $langInstruction

            Task:
            $modeDirective

            CRITICAL GROUNDING RULES:
            - Read and explain the attached PDF document(s), page images, and excerpts directly, including text, tables, equations, and figures.
            - Cite exact sources inline using $citationFormat with the exact fileName and 1-based page number.
            - Never invent information not present in the student's PDFs.

            $sources
        """.trimIndent()

        return streamWithResilientFallback(selectedModel, pdfSources, pageSnapshots, prompt, mode.key)
    }

    suspend fun generateQaBankJson(
        subjectTitle: String,
        pdfSources: List<PdfInlineSource>,
        pageSnapshots: List<PdfPageSnapshot>,
        chunks: List<PdfChunkEntity>,
        language: AppLanguage,
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_8_FLASH
    ): String {
        val sources = formatOptionalSources(chunks, pdfSources)
        val prompt = """
            Subject: $subjectTitle
            ${languagePrompt(language)}
            Read the provided PDF material and generate 10 to 14 comprehensive Questions & Answers covering the full breadth of the material.
            Each item MUST cite the exact fileName and 1-based pageNumber.

            $sources
        """.trimIndent()

        return generateWithResilientFallback(selectedModel, "qa", qaSchema, pdfSources, pageSnapshots, prompt, "QABank")
    }

    suspend fun generateQuiz(
        subjectTitle: String,
        pdfSources: List<PdfInlineSource>,
        pageSnapshots: List<PdfPageSnapshot>,
        chunks: List<PdfChunkEntity>,
        questionCount: Int,
        language: AppLanguage,
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_8_FLASH,
        difficulty: ExamDifficulty = ExamDifficulty.MEDIUM,
        weakTopicsFocus: List<String> = emptyList()
    ): GeneratedQuiz {
        val safeCount = questionCount.coerceIn(4, 15)
        val sources = formatOptionalSources(chunks, pdfSources)
        val tfOptions = if (language == AppLanguage.AR) "[\"صحيح\", \"خطأ\"]" else "[\"True\", \"False\"]"
        val weakTopicsDirective = if (weakTopicsFocus.isNotEmpty()) {
            "PRIORITY WEAK TOPICS TO TARGET: Focus heavily on testing and reinforcing these specific weak concepts: ${weakTopicsFocus.joinToString(", ")}."
        } else ""
        val difficultyDirective = when (difficulty) {
            ExamDifficulty.EASY -> "Difficulty: EASY — test core definitions, clear recall, and fundamental concepts."
            ExamDifficulty.MEDIUM -> "Difficulty: MEDIUM — mix conceptual understanding, application, and standard university exam questions."
            ExamDifficulty.HARD -> "Difficulty: HARD — include challenging analytical, multi-step, clinical/problem-solving, and subtle exam-trap questions."
        }
        val prompt = """
            Subject: $subjectTitle
            ${languagePrompt(language)}
            $difficultyDirective
            $weakTopicsDirective
            Read the provided study material and generate an interactive exam quiz with EXACTLY $safeCount questions mixing ALL 5 question formats appropriately:
            - Multiple choice (MCQ): provide 4 options; correctAnswer must exactly match one option; matchingPairs = [].
            - True/False (TRUE_FALSE): options MUST be $tfOptions; correctAnswer must match one of them; matchingPairs = [].
            - Fill-in-the-Blank (FILL_BLANK): write a sentence containing "____" for the missing key term; options = []; correctAnswer is the exact missing term; matchingPairs = [].
            - Short Answer (SHORT_ANSWER): options = []; correctAnswer is the concise model answer; matchingPairs = [].
            - Matching Pairs (MATCHING): include 1 matching question when questionCount >= 5 with 3 to 4 pairs in matchingPairs[{left, right}]; options = []; correctAnswer = "All pairs matched".
            For EVERY question provide:
            - 'topicTag': short 2-4 word topic/concept name (consistent across related questions for analytics).
            - 'explanation': helpful explanation citing why the answer is right.
            - exact 'fileName' and 1-based 'pageNumber'.

            $sources
        """.trimIndent()

        val raw = generateWithResilientFallback(selectedModel, "quiz", quizSchema, pdfSources, pageSnapshots, prompt, "Quiz")
        val root = JSONObject(raw)
        val title = root.optString("quizTitle").ifBlank { subjectTitle }
        val qArr = root.optJSONArray("questions") ?: JSONArray()
        val questions = (0 until qArr.length()).map { i ->
            val o = qArr.getJSONObject(i)
            val optArr = o.optJSONArray("options") ?: JSONArray()
            val pairsArr = o.optJSONArray("matchingPairs") ?: JSONArray()
            val pairs = (0 until pairsArr.length()).mapNotNull { p ->
                val po = pairsArr.optJSONObject(p) ?: return@mapNotNull null
                val l = po.optString("left").trim()
                val r = po.optString("right").trim()
                if (l.isNotEmpty() && r.isNotEmpty()) l to r else null
            }
            QuizQuestion(
                id = i + 1,
                type = QuizQuestionType.fromRaw(o.optString("type", "MCQ")),
                question = o.optString("question"),
                options = (0 until optArr.length()).map { optArr.optString(it) },
                correctAnswer = o.optString("correctAnswer"),
                explanation = o.optString("explanation"),
                fileName = o.optString("fileName"),
                pageNumber = o.optInt("pageNumber", 1).coerceAtLeast(1),
                topicTag = o.optString("topicTag").trim().ifBlank { subjectTitle },
                matchingPairs = pairs
            )
        }
        return GeneratedQuiz(quizTitle = title, questions = questions)
    }

    suspend fun generateFlashcards(
        subjectTitle: String,
        pdfSources: List<PdfInlineSource>,
        pageSnapshots: List<PdfPageSnapshot>,
        chunks: List<PdfChunkEntity>,
        count: Int,
        language: AppLanguage,
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_8_FLASH
    ): List<Triple<String, String, String>> {
        val sources = formatOptionalSources(chunks, pdfSources)
        val prompt = """
            Subject: $subjectTitle
            ${languagePrompt(language)}
            Read the provided PDF material and generate ${count.coerceIn(6, 18)} high-retention study flashcards for key terms, definitions, laws, and facts that require memorization.
            Keep 'front' crisp (term/question) and 'back' accurate and memorable.
            Include exact fileName and 1-based pageNumber.

            $sources
        """.trimIndent()

        val raw = generateWithResilientFallback(selectedModel, "flashcards", flashcardsSchema, pdfSources, pageSnapshots, prompt, "Flashcards")
        val arr = JSONObject(raw).optJSONArray("cards") ?: JSONArray()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.getJSONObject(i)
            val front = o.optString("front").trim()
            val back = o.optString("back").trim()
            val file = o.optString("fileName").trim()
            val page = o.optInt("pageNumber", 1).coerceAtLeast(1)
            if (front.isNotEmpty() && back.isNotEmpty()) {
                Triple(front, back, if (file.isNotBlank()) "$file|$page" else "")
            } else null
        }
    }

    suspend fun generateComparisonJson(
        subjectTitle: String,
        pdfSources: List<PdfInlineSource>,
        pageSnapshots: List<PdfPageSnapshot>,
        chunks: List<PdfChunkEntity>,
        focusTopic: String,
        language: AppLanguage,
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_8_FLASH
    ): String {
        val sources = formatOptionalSources(chunks, pdfSources)
        val focusClause = if (focusTopic.isNotBlank()) {
            "Focus specifically on comparing: $focusTopic."
        } else {
            "Choose the most important comparable concepts, types, or mechanisms from the material."
        }
        val prompt = """
            Subject: $subjectTitle
            ${languagePrompt(language)}
            $focusClause
            Read the provided PDF material and create a structured comparison table with 3 to 4 clear columns and 5 to 8 informative rows.
            Provide a concise 'takeaway' and 'citations' formatted as "fileName|pageNumber".

            $sources
        """.trimIndent()

        return generateWithResilientFallback(selectedModel, "comparison", comparisonSchema, pdfSources, pageSnapshots, prompt, "Comparison")
    }

    suspend fun generateWhiteboardLessonJson(
        subjectTitle: String,
        scopeLabel: String,
        pdfSources: List<PdfInlineSource>,
        pageSnapshots: List<PdfPageSnapshot>,
        chunks: List<PdfChunkEntity>,
        focusTopic: String,
        language: AppLanguage,
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_8_FLASH
    ): String {
        val sources = formatOptionalSources(chunks, pdfSources)
        val focusClause = if (focusTopic.isNotBlank()) {
            "Deliver a complete, deep interactive chalkboard lecture specifically focused on: \"$focusTopic\"."
        } else {
            "Deliver a complete, start-to-finish interactive university chalkboard lecture covering the ENTIRE uploaded material cleanly across progressive boards."
        }

        val prompt = """
            You are an inspiring, master university professor teaching "$subjectTitle" ($scopeLabel) live in front of an interactive smart chalkboard.
            ${languagePrompt(language)}
            $focusClause

            PROFESSOR SMARTBOARD DESIGN RULES:
            1. Structure the lecture into 4 to 6 progressive boards (slides[]) that build intuition step by step from fundamentals to mastery.
            2. For EVERY slide:
               - 'title': crisp lecture board heading.
               - 'spokenScript': 3 to 5 warm, natural, spoken sentences as if you are speaking aloud while drawing and writing on the board (use natural teaching cues like "انظروا معي إلى الرسم على اللوح..." or "Watch as I sketch this on the board..."). NEVER include markdown symbols like **, ##, or raw brackets in spokenScript because it is spoken aloud via Text-to-Speech!
               - 'boardItems': 3 to 5 concise, high-impact chalkboard lines (mix HEADING, STEP, BULLET, FORMULA for laws/equations/relationships, and CALLOUT for exam traps or key takeaways) with distinct chalk colors (CHALK_YELLOW for headings/key terms, CHALK_CYAN for formulas/mechanisms, CHALK_GREEN for takeaways, CHALK_CORAL for warnings/traps, CHALK_WHITE for concise points).
               - 'canvasScene': MANDATORY live vector drawing drawn stroke-by-stroke by the professor while lecturing!
                 * Coordinates are normalized inside [0.08..0.92] where (0.08, 0.08) is top-left and (0.92, 0.92) is bottom-right.
                 * Include 4 to 9 crisp primitives matching the topic:
                   - For math/graphs/functions: AXES (2 points: origin/bottom-left [0.14,0.82] & top-right [0.88,0.14]), CURVE (4-7 points tracing the smooth parabola/wave/curve), dashed LINE guides, and short LABEL markers!
                   - For physics/forces/mechanics: RECT/CIRCLE body + colored ARROW vectors (2 points: start -> tip) with labels (e.g., "F", "mg", "v₀").
                   - For geometry: TRIANGLE (3 vertices), CIRCLE (2 points: center & edge point), ELLIPSE, dashed height LINE, and crisp angle/side LABELs.
                   - For biology/chemistry/systems: labeled CIRCLE/RECT/ELLIPSE organs/molecules/stages connected by ARROW primitives showing clear directional flow!
                 * Keep labels short (1-3 words) and well separated so nothing overlaps.
               - 'diagramLinks': 1 to 3 compact concept-flow links (fromLabel -> toLabel with short relation) when helpful.
               - 'checkpointQuestion': an engaging interactive question where you pause the lecture to check the student's understanding! Provide 3 short 'quickOptions' (1 correct + 2 plausible distractors), 'expectedKeyPoints', a gentle 'hint', and 'difficulty'.
               - 'fileName' and 1-based 'pageNumber': exact citation from the student's documents.
            3. Ground EVERY concept strictly in the provided documents and excerpts. Never invent facts not in the sources.

            $sources
        """.trimIndent()

        return generateWithResilientFallback(
            selectedModel = selectedModel,
            schemaKey = "whiteboard_lesson",
            schema = whiteboardLessonSchema,
            pdfSources = pdfSources,
            pageSnapshots = pageSnapshots,
            textPrompt = prompt,
            taskLabel = "WhiteboardLesson"
        )
    }

    suspend fun evaluateWhiteboardStudentTurn(
        subjectTitle: String,
        slide: WhiteboardSlide,
        studentInput: String,
        isStudentQuestion: Boolean,
        recentTurns: List<WhiteboardInteractionEntry>,
        pdfSources: List<PdfInlineSource>,
        pageSnapshots: List<PdfPageSnapshot>,
        chunks: List<PdfChunkEntity>,
        language: AppLanguage,
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_8_FLASH
    ): ProfessorFeedbackResponse {
        val sources = formatOptionalSources(chunks, pdfSources)
        val boardSummary = slide.boardItems.joinToString("\n") { "- [${it.kind.name}] ${it.text} ${it.subtext}" }
        val checkpointBlock = slide.checkpointQuestion?.let { q ->
            "CURRENT PROFESSOR QUESTION: ${q.prompt}\nEXPECTED KEY POINTS: ${q.expectedKeyPoints}"
        }.orEmpty()
        val turnsBlock = recentTurns.takeLast(4).joinToString("\n") { t ->
            "Student (${if (t.isStudentQuestion) "Question" else "Answer"}): ${t.studentInput}\nProfessor (${t.feedback.verdict.name}): ${t.feedback.spokenReply}"
        }
        val modeInstruction = if (isStudentQuestion) {
            """
            The student raised their hand during this board to ask a QUESTION.
            - Set verdict = "QUESTION_ANSWERED".
            - Answer clearly, warmly, and accurately grounded in the study sources.
            - Write 1 to 2 crisp new chalk notes in 'boardAdditions' AND optionally add 1-2 vector highlights in 'drawingAdditions' (e.g., an ARROW or CIRCLE or LABEL in [0.10..0.90] pointing out a key detail on the drawing!).
            - Optionally add a brief 'followUpQuestion' to make sure they understood before continuing.
            """.trimIndent()
        } else {
            """
            The student is ANSWERING your checkpoint or follow-up question on this board.
            - Carefully evaluate their answer against the source facts and expected key points.
            - Set verdict = "CORRECT" if accurate, "PARTIAL" if mostly right but missing a detail, or "NEEDS_CORRECTION" if incorrect or confused.
            - In 'spokenReply': praise what is right, gently correct any misconception with a crystal-clear explanation like a caring university professor.
            - Write 1 to 2 concise chalk notes in 'boardAdditions' (e.g., checkmark summary, corrected rule, or worked mini-example) AND optionally 1-2 'drawingAdditions' chalk highlights to draw directly on the chalkboard!
            - If PARTIAL or NEEDS_CORRECTION, ask a friendly guiding 'followUpQuestion' and set readyToAdvance = false (or true if they already got the core idea). If CORRECT, set readyToAdvance = true and optionally ask a quick bonus thought question or leave followUpQuestion empty.
            """.trimIndent()
        }

        val prompt = """
            You are the live university professor at the interactive chalkboard teaching "$subjectTitle".
            ${languagePrompt(language)}

            ACTIVE CHALKBOARD SLIDE #${slide.slideNumber}: ${slide.title}
            BOARD CONTENT:
            $boardSummary
            $checkpointBlock

            PRIOR DIALOGUE ON THIS BOARD:
            $turnsBlock

            STUDENT JUST SAID:
            "$studentInput"

            INSTRUCTIONS:
            $modeInstruction
            - 'spokenReply' MUST be natural spoken speech ready for Text-to-Speech (NO markdown symbols like **, ##, or bullets).
            - Ground everything strictly in the sources below and include exact 'fileName' and 1-based 'pageNumber'.

            $sources
        """.trimIndent()

        val raw = generateWithResilientFallback(
            selectedModel = selectedModel,
            schemaKey = "whiteboard_feedback",
            schema = whiteboardFeedbackSchema,
            pdfSources = pdfSources,
            pageSnapshots = pageSnapshots,
            textPrompt = prompt,
            taskLabel = "WhiteboardProfessor"
        )
        return ProfessorFeedbackResponse.fromJson(raw)
            ?: ProfessorFeedbackResponse(
                verdict = if (isStudentQuestion) ProfessorVerdict.QUESTION_ANSWERED else ProfessorVerdict.PARTIAL,
                spokenReply = raw.take(600),
                boardAdditions = emptyList(),
                followUpQuestion = "",
                readyToAdvance = true,
                fileName = slide.fileName,
                pageNumber = slide.pageNumber
            )
    }

    /**
     * Solvely-level Multimodal Step-by-Step AI Homework Solver (supports camera photo, gallery image, or typed problem).
     */
    suspend fun solveHomeworkProblem(
        problemText: String,
        imageBitmap: Bitmap?,
        subjectTag: HomeworkSubjectTag,
        language: AppLanguage,
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_8_FLASH
    ): HomeworkSolutionData = withContext(Dispatchers.IO) {
        val snapshots = if (imageBitmap != null) {
            val jpegBytes = ByteArrayOutputStream().use { out ->
                imageBitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
                out.toByteArray()
            }
            listOf(PdfPageSnapshot(fileName = "homework_photo.jpg", pageNumber = 1, jpegBytes = jpegBytes))
        } else {
            emptyList()
        }

        val typedBlock = if (problemText.isNotBlank()) {
            "STUDENT TYPED QUESTION / NOTES:\n$problemText"
        } else {
            "Read the handwritten or printed problem directly from the attached photo carefully."
        }

        val prompt = """
            You are an elite, Solvely-caliber AI Academic Homework Solver and STEM Tutor specializing in ${subjectTag.enLabel} (Math, Physics, Chemistry, Biology, Engineering, and General Academic subjects).
            ${languagePrompt(language)}

            $typedBlock

            MANDATORY SOLVING RULES:
            1. NEVER return only the final answer! Always teach step by step with crystal-clear reasoning.
            2. 'recognizedProblem': Accurately transcribe the complete problem (including numbers, symbols, units, and given values).
            3. 'conceptSummary': Explain the core scientific/mathematical concept behind this problem in 2 concise sentences.
            4. 'keyFormula': Write the main formula, law, or identity cleanly using readable Unicode math symbols (×, ÷, √, ², ³, π, θ, Δ, →, ≤, ≥).
            5. 'steps': Provide 3 to 7 numbered, logical solution steps. Each step has a crisp 'title', the clean 'equation' or transformation, and clear 'reasoning' explaining WHY that step is taken.
            6. 'finalAnswer': State the exact final answer clearly with units.
            7. 'alternativeMethod': Provide a useful alternative method, shortcut, or verification check.
            8. 'diagramScene': Whenever helpful (geometry, graphs, physics vectors, circuits, reactions, biology pathways), include 3 to 7 clean normalized [0.10..0.90] vector drawing primitives (AXES, CURVE, ARROW, TRIANGLE, CIRCLE, RECT, LINE, LABEL) illustrating the problem setup! If purely textual with no visual diagram needed, return primitives = [].
        """.trimIndent()

        val raw = generateWithResilientFallback(
            selectedModel = selectedModel,
            schemaKey = "homework_solver",
            schema = homeworkSolverSchema,
            pdfSources = emptyList(),
            pageSnapshots = snapshots,
            textPrompt = prompt,
            taskLabel = "HomeworkSolver"
        )
        HomeworkSolutionData.fromJson(raw)
            ?: throw IllegalStateException("Failed to parse Homework Solution JSON.")
    }

    /**
     * Follow-up interactive Q&A on a solved homework problem.
     */
    fun streamHomeworkFollowUp(
        solution: HomeworkSolutionData,
        followUpQuestion: String,
        history: List<HomeworkFollowUpTurn>,
        language: AppLanguage,
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_8_FLASH
    ): Flow<String> {
        val stepsSummary = solution.steps.joinToString("\n") { s ->
            "Step ${s.stepNumber} (${s.title}): ${s.equation} — ${s.reasoning}"
        }
        val historyBlock = history.takeLast(6).joinToString("\n") { t ->
            "${if (t.isUser) "Student" else "Tutor"}: ${t.text.take(400)}"
        }
        val prompt = """
            You are a warm, crystal-clear AI Homework Tutor answering a follow-up question about a solved problem.
            ${languagePrompt(language)}

            PROBLEM: ${solution.recognizedProblem}
            KEY FORMULA: ${solution.keyFormula}
            SOLUTION STEPS:
            $stepsSummary
            FINAL ANSWER: ${solution.finalAnswer}

            PRIOR FOLLOW-UP CHAT:
            $historyBlock

            STUDENT FOLLOW-UP QUESTION:
            $followUpQuestion

            Explain clearly, intuitively, and concisely using clean Unicode math notation. Check understanding gently if helpful.
        """.trimIndent()

        return streamWithResilientFallback(
            selectedModel = selectedModel,
            pdfSources = emptyList(),
            pageSnapshots = emptyList(),
            textPrompt = prompt,
            taskLabel = "HomeworkFollowUp"
        )
    }

    /**
     * Personalized AI Revision Plan targeting weak topics discovered in Timed Exams.
     */
    fun streamWeakTopicsRevisionPlan(
        subjectTitle: String,
        weakTopicsSummary: String,
        chunks: List<PdfChunkEntity>,
        language: AppLanguage,
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_8_FLASH
    ): Flow<String> {
        val sources = formatOptionalSources(chunks, emptyList())
        val prompt = """
            You are a senior academic study coach building a personalized Weak-Topic Revision Plan for "$subjectTitle".
            ${languagePrompt(language)}

            STUDENT WEAK TOPICS & ACCURACY STATS:
            $weakTopicsSummary

            Produce a concise, actionable, high-impact revision plan:
            1. Diagnostic Snapshot: Why these weak topics matter on exams.
            2. Targeted Micro-Lessons: Quick crystal-clear fixes for the top weak topics (with exact source citations if available).
            3. 3-Day Action Schedule: Concrete study steps (Flashcards, Smartboard walkthrough, Practice Exam).

            $sources
        """.trimIndent()

        return streamWithResilientFallback(
            selectedModel = selectedModel,
            pdfSources = emptyList(),
            pageSnapshots = emptyList(),
            textPrompt = prompt,
            taskLabel = "RevisionPlan"
        )
    }

    fun streamTutorReply(
        subjectTitle: String,
        question: String,
        selectedSnippet: String?,
        scopeFileName: String?,
        pdfSources: List<PdfInlineSource>,
        pageSnapshots: List<PdfPageSnapshot>,
        retrievedChunks: List<PdfChunkEntity>,
        recentHistory: List<TutorChatMessage>,
        language: AppLanguage,
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_8_FLASH,
        teachingStyle: TutorTeachingStyle = TutorTeachingStyle.SIMPLE
    ): Flow<String> {
        val sources = formatOptionalSources(retrievedChunks, pdfSources)
        val citationFmt = if (language == AppLanguage.AR) "[اسم الملف - صفحة X]" else "[fileName - p. X]"
        val externalTag = if (language == AppLanguage.AR) {
            "[توضيح علمي إضافي خارج الملفات]"
        } else {
            "[Supplementary External Scientific Context]"
        }
        val historyBlock = recentHistory.takeLast(6).joinToString("\n") { msg ->
            "${if (msg.senderRole == "USER") "Student" else "Tutor"}: ${msg.content.take(400)}"
        }
        val snippetBlock = if (!selectedSnippet.isNullOrBlank()) {
            "\nSELECTED EXCERPT BY STUDENT:\n\"$selectedSnippet\"\n"
        } else ""
        val scopeNote = if (!scopeFileName.isNullOrBlank()) {
            "The student scoped this question specifically to file: $scopeFileName."
        } else {
            "The student is asking across all uploaded study files in this subject."
        }

        val prompt = """
            You are a dedicated, expert AI Study Tutor powered by Google Gemini for the subject "$subjectTitle".
            ${languagePrompt(language)}
            $scopeNote
            TEACHING STYLE: ${teachingStyle.promptDirective}

            MANDATORY TUTOR RULES:
            1. Rely FIRST AND FOREMOST on the student's attached study documents, page images, and excerpts below.
            2. ALWAYS cite exact sources inline as $citationFmt using the exact fileName and 1-based page number.
            3. NEVER invent information or attribute any fact to the uploaded files if it is not actually in them.
            4. If the answer is NOT present in the uploaded files (or no files are uploaded yet), state that explicitly and honestly right away.
            5. You may add brief external scientific context ONLY to help understanding, clearly labeled under the heading: $externalTag
            6. Support Arabic and English scientific terminology clearly.

            RECENT CONVERSATION:
            $historyBlock
            $snippetBlock
            STUDENT QUESTION:
            $question

            $sources
        """.trimIndent()

        return streamWithResilientFallback(selectedModel, pdfSources, pageSnapshots, prompt, "AiTutor")
    }

    private fun formatOptionalSources(
        chunks: List<PdfChunkEntity>,
        pdfSources: List<PdfInlineSource>
    ): String {
        val sb = StringBuilder()
        if (pdfSources.isNotEmpty()) {
            sb.appendLine("SUBJECT PDF FILES (${pdfSources.size}):")
            pdfSources.forEach { sb.appendLine("- ${it.displayName}") }
            sb.appendLine()
        }
        if (chunks.isNotEmpty()) {
            sb.appendLine("INDEXED TEXT EXCERPTS:")
            sb.append(RagRetriever.formatChunksForPrompt(chunks))
        }
        return sb.toString().trim()
    }

    private fun languagePrompt(language: AppLanguage): String = when (language) {
        AppLanguage.AR -> "Respond in clear, scholarly Modern Standard Arabic (العربية الفصحى الميسرة) while retaining accurate English scientific terms in parentheses where helpful."
        AppLanguage.EN -> "Respond in clear, scholarly English while retaining any Arabic terms from the source documents where helpful."
    }
}
