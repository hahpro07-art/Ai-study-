package com.example.data.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.core.AiFallbackPolicy
import com.example.core.AppLanguage
import com.example.core.StudyErrorFormatter
import com.example.data.local.PdfChunkEntity
import com.example.data.remote.StudyMode
import com.example.data.remote.TutorChatMessage
import com.example.domain.language.AcademicQualityResult
import com.example.domain.language.AcademicWritingDirectives
import com.example.domain.language.LanguageQualityControlEngine
import com.example.domain.rag.RagRetriever
import com.example.domain.ai.AiCallAuditContext
import com.example.domain.ai.AiTaskProfile
import com.example.domain.ai.GeminiEmptyResponseCause
import com.example.domain.ai.GeminiEmptyResponseException
import com.example.domain.ai.GeminiResponseInspection
import com.example.domain.ai.GeminiThinkingConfigResolver
import com.example.domain.ai.StreamingUsageAccumulator
import com.example.domain.ai.TokenEstimator
import com.example.domain.intelligence.DocumentSummaryPromptBuilder
import com.example.domain.pdf.PdfSelectionAiAction
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.UsageMetadata
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.ConcurrentHashMap

private const val AI_TAG = "StudyAiService"
private const val FALLBACK_MODEL_NAME = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 45_000L
private const val REST_CASCADE_TIMEOUT_MS = 65_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val STREAM_FIRST_CHUNK_TIMEOUT_MS = 45_000L
private const val STREAM_IDLE_CHUNK_TIMEOUT_MS = 25_000L
private const val STREAM_MAX_TOTAL_DURATION_MS = 120_000L
private const val DEFAULT_MAX_OUTPUT_TOKENS = 8192
private const val MAX_INLINE_PDF_TOTAL_BYTES = 4L * 1024L * 1024L // Fast & reliable inline PDF cap (4 MB)
private const val MAX_INLINE_PDF_COUNT = 2
private const val MAX_CASCADE_CANDIDATES = 3
private const val MAX_CONTINUATION_PASSES = 2

/**
 * Thrown when a structured indexing response hits MAX_TOKENS so the caller can split the batch
 * cleanly in half instead of wasting tokens retrying the same oversized batch.
 */
class MaxTokensTruncatedException(
    val modelId: String,
    val partialText: String = "",
    cause: Throwable? = null
) : IllegalStateException("AI response truncated at MAX_TOKENS on $modelId", cause)

/**
 * Thrown when a streaming AI response cuts off mid-way after producing partial text and could not
 * be completed via automatic continuation or model fallback, preventing truncated stubs from being
 * persisted as complete.
 */
class IncompleteStreamException(
    val partialText: String,
    val reason: String,
    cause: Throwable? = null
) : IllegalStateException("AI response interrupted before completion ($reason)", cause)

/**
 * Deterministic validator detecting truncated, mid-word, mid-markdown, mid-equation, or
 * early-EOF Gemini outputs regardless of transport (Firebase AI Logic SDK or Direct REST).
 */
object AiCompletenessValidator {
    private val blockedReasons = setOf(
        "SAFETY", "RECITATION", "PROHIBITED_CONTENT", "BLOCKLIST", "SPII",
        "IMAGE_SAFETY", "IMAGE_PROHIBITED_CONTENT", "IMAGE_RECITATION"
    )

    private val danglingWordEndings = setOf(
        "في", "من", "إلى", "الى", "على", "عن", "مع", "بين", "حول", "خلال", "عند",
        "التي", "الذي", "الذين", "اللذين", "اللواتي",
        "هذا", "هذه", "ذلك", "تلك", "هؤلاء",
        "هو", "هي", "هم", "هما", "هن",
        "أن", "إن", "لأن", "حيث", "كما", "لكن", "أو", "ثم", "بل", "إذ",
        "تقديم", "شرح", "توضيح", "دراسة", "فهم", "عائلة", "نوع", "قسم",
        "للك", "للح", "للم", "للت", "للـ", "وال", "بال", "كال", "فال", "ال",
        "and", "or", "but", "the", "a", "an", "of", "to", "in", "on", "at", "by",
        "for", "with", "from", "into", "about", "as", "is", "are", "was", "were"
    )

    private val fencedCodeRegex = Regex("""```[\s\S]*?```""")
    private val unescapedBoldRegex = Regex("""(?<!\\)\*\*""")
    private val blockMathRegex = Regex("""\$\$""")
    private val cleanCitationEndingRegex = Regex(
        """\[[^\[\]]+-\s*(?:صفحة|p\.?|page)\s*\d+\]\s*$""",
        RegexOption.IGNORE_CASE
    )

    fun detectTruncationReason(
        text: String,
        finishReason: String = "",
        isStream: Boolean = true,
        requireSubstantiveProse: Boolean = false,
        sourceChars: Int = 0
    ): String? {
        val cleanFinish = finishReason.trim().uppercase()
        if (cleanFinish in blockedReasons) return cleanFinish
        if (cleanFinish.contains("MAX_TOKENS")) return "MAX_TOKENS"
        if (cleanFinish.isNotEmpty() && cleanFinish != "STOP") {
            return cleanFinish
        }

        val trimmed = text.trimEnd()
        if (trimmed.isEmpty()) return "EmptyResponse"

        val withoutFences = fencedCodeRegex.replace(trimmed, " ")
        if (unescapedBoldRegex.findAll(withoutFences).count() % 2 == 1) {
            return "UnclosedMarkdown"
        }
        if (blockMathRegex.findAll(withoutFences).count() % 2 == 1) {
            return "UnclosedMath"
        }
        if (Regex("""```""").findAll(trimmed).count() % 2 == 1) {
            return "UnclosedCodeFence"
        }

        val lastLine = trimmed.lines().lastOrNull { it.isNotBlank() }?.trim().orEmpty()
        if (lastLine.count { it == '[' } > lastLine.count { it == ']' }) {
            return "UnclosedCitation"
        }
        val lineWithoutLeadingNumParen = lastLine.replace(Regex("""^\d+\)\s+"""), "")
        if (lineWithoutLeadingNumParen.count { it == '(' } > lineWithoutLeadingNumParen.count { it == ')' }) {
            return "UnclosedParenthesis"
        }

        // Note: unclosed bold (**) and code fences (```) are already caught above.
        // Only treat trailing asterisks/underscores as dangling if they are orphaned openers (e.g. " **" or empty "****"),
        // never when they cleanly close a completed **bold sentence.** or *italic term*.
        val hasDanglingTrailingMarker = trimmed.endsWith(" **") || trimmed.endsWith("\n**") ||
            trimmed.endsWith(" *") || trimmed.endsWith("\n*") ||
            trimmed.endsWith(" _") || trimmed.endsWith("\n_") ||
            trimmed.endsWith("****") ||
            trimmed.endsWith("#") || trimmed.endsWith(":") || trimmed.endsWith("،") ||
            trimmed.endsWith(",") || trimmed.endsWith("؛") || trimmed.endsWith(";") ||
            trimmed.endsWith("-") || trimmed.endsWith("—") || trimmed.endsWith("(") ||
            trimmed.endsWith("[") || trimmed.endsWith("{") || trimmed.endsWith("«")
        if (hasDanglingTrailingMarker) {
            return "DanglingPunctuation"
        }

        // Unwrap balanced closing emphasis markers (** / * / _ / `) before checking sentence-ending punctuation
        // so valid completed endings like "**الخلاصة: انتهى الشرح.**" are not misclassified as truncated.
        val semanticEnd = trimmed.trimEnd('*', '_', '`').ifEmpty { trimmed }
        val semanticLastLine = semanticEnd.lines().lastOrNull { it.isNotBlank() }?.trim().orEmpty()
        val lastChar = semanticEnd.last()
        val hasCleanSentenceEnding = lastChar in charArrayOf('.', '!', '?', '؟', '۔', '…') ||
            trimmed.endsWith("$$") ||
            (lastLine.startsWith("|") && lastLine.endsWith("|")) ||
            (lastChar in charArrayOf(')', ']', '»', '"', '”', '’') &&
                isCompleteStructuredLastLine(semanticLastLine))

        val lastToken = semanticEnd.takeLastWhile { !it.isWhitespace() }
            .trimEnd('.', '!', '?', '؟', '۔', '…', ')', ']', '"', '”', '’', '»', '*', '`', '_')
            .lowercase()

        val hasDanglingTrailingWord = !hasCleanSentenceEnding && (
            lastToken in danglingWordEndings ||
                Regex("""^[\u0621-\u064A]{1,2}$""").matches(lastToken) ||
                Regex("""^(?:لل|وال|بال|كال|فال)[\u0621-\u064A]{1,2}$""").matches(lastToken)
            )
        if (hasDanglingTrailingWord) {
            return "TruncatedWord"
        }

        if (isStream && cleanFinish != "STOP") {
            if (trimmed.length < 80) return "EarlyEOF"
            if (trimmed.length < 240 && !hasCleanSentenceEnding) return "EarlyEOF"
            if (!hasCleanSentenceEnding && !isCompleteStructuredLastLine(lastLine)) {
                return "EarlyEOF"
            }
        }

        if (!hasCleanSentenceEnding && trimmed.length < 140 && !isCompleteStructuredLastLine(lastLine)) {
            return "ShortUnfinishedIntro"
        }

        if (requireSubstantiveProse) {
            val minExpected = if (sourceChars >= 450) 320 else 90
            if (trimmed.length < minExpected) {
                return "InsufficientAcademicDepth"
            }
            if (!hasCleanSentenceEnding && !isCompleteStructuredLastLine(lastLine)) {
                return "MissingClosingPunctuation"
            }
        }

        return null
    }

    fun isStreamOutputIncomplete(text: String, finishReason: String): Boolean =
        detectTruncationReason(
            text = text,
            finishReason = finishReason,
            isStream = true,
            requireSubstantiveProse = false
        ) != null

    private fun isCompleteStructuredLastLine(lastLine: String): Boolean {
        if (lastLine.isBlank()) return false
        val lastChar = lastLine.last()
        if (lastChar in charArrayOf('.', '!', '?', '؟', '۔', '…')) return true
        if (lastLine.endsWith("$$")) return true
        if (lastLine.startsWith("|") && lastLine.endsWith("|")) return true
        if (cleanCitationEndingRegex.containsMatchIn(lastLine)) return true
        val isBulletOrNumbered = lastLine.startsWith("- ") ||
            lastLine.startsWith("* ") ||
            Regex("""^\d+[.)]\s+""").containsMatchIn(lastLine)
        if (isBulletOrNumbered && lastLine.length >= 20 &&
            (lastChar == ']' || lastChar == ')' || lastLine.count { it == ' ' } >= 3)
        ) {
            return true
        }
        return lastChar in charArrayOf(')', ']', '»', '"', '”', '’') &&
            lastLine.count { it == ' ' } >= 3
    }
}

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
    private val providerApiKeysProvider: suspend () -> ProviderApiKeys = {
        ProviderApiKeys(geminiKey = customApiKeyProvider())
    },
    private val isOnlineProvider: () -> Boolean = { true },
    private val onUsageRecorded: (AiUsageEvent) -> Unit = {}
) {

    private val modelCache = ConcurrentHashMap<String, GenerativeModel>()

    val autonomousTutorClient: AutonomousTutorAiClient = AutonomousTutorAiClient(
        customApiKeyProvider = customApiKeyProvider,
        providerApiKeysProvider = providerApiKeysProvider,
        isOnlineProvider = isOnlineProvider,
        onUsageRecorded = onUsageRecorded
    )

    suspend fun testCustomApiKey(apiKey: String): Result<List<String>> =
        GeminiDirectRestClient.testApiKey(apiKey)

    suspend fun testProviderApiKey(provider: AiProvider, apiKey: String): Result<List<String>> =
        if (provider == AiProvider.GEMINI) {
            GeminiDirectRestClient.testApiKey(apiKey)
        } else {
            ExternalAiProvidersClient.testProviderApiKey(provider, apiKey)
        }

    private suspend fun resolveProviderApiKeys(): ProviderApiKeys {
        val keys = runCatching { providerApiKeysProvider() }.getOrElse { ProviderApiKeys() }
        return if (keys.geminiKey.isBlank()) {
            val legacy = runCatching { customApiKeyProvider().trim() }.getOrDefault("")
            if (legacy.isNotEmpty()) keys.copy(geminiKey = legacy) else keys
        } else {
            keys
        }
    }

    private fun emitUsageValues(
        modelId: String,
        taskLabel: String,
        prompt: Int,
        output: Int,
        total: Int,
        usageMetadataAvailable: Boolean = true,
        durationMs: Long = 0L,
        retried: Boolean = false,
        retryReason: String = "",
        thoughtsTokens: Int = 0,
        cachedContentTokens: Int = 0,
        estimatedInputTokens: Int = 0,
        finishReason: String = "",
        status: String = "SUCCESS",
        errorMessage: String = "",
        thinkingConfigLabel: String = "DEFAULT",
        transport: String = "FIREBASE_SDK",
        retryAttempt: Int = 0,
        payloadHash: String = "",
        auditContext: AiCallAuditContext = AiCallAuditContext(),
        requestedModelId: String = modelId,
        wasFallback: Boolean = false,
        wasRouted: Boolean = false,
        routingNote: String = ""
    ) {
        val safeTotal = if (usageMetadataAvailable) {
            if (total > 0) total else (prompt + output + thoughtsTokens)
        } else {
            0
        }
        runCatching {
            onUsageRecorded(
                AiUsageEvent(
                    modelId = modelId,
                    taskLabel = taskLabel,
                    promptTokens = if (usageMetadataAvailable) prompt else 0,
                    outputTokens = if (usageMetadataAvailable) output else 0,
                    totalTokens = safeTotal,
                    usageMetadataAvailable = usageMetadataAvailable,
                    apiRequestCount = 1,
                    durationMs = durationMs,
                    retried = retried || retryAttempt > 0,
                    retryReason = retryReason,
                    status = status,
                    requestId = TokenEstimator.newRequestId(),
                    parentOperationId = auditContext.parentOperationId,
                    documentId = auditContext.documentId,
                    documentFingerprint = auditContext.documentFingerprint,
                    stage = auditContext.stage.ifBlank { taskLabel },
                    pageNumbersCsv = auditContext.pageNumbersCsv,
                    batchIndex = auditContext.batchIndex,
                    waveIndex = auditContext.waveIndex,
                    thinkingConfigLabel = thinkingConfigLabel,
                    transport = transport,
                    retryAttempt = retryAttempt,
                    estimatedInputTokens = estimatedInputTokens,
                    thoughtsTokens = if (usageMetadataAvailable) thoughtsTokens else 0,
                    cachedContentTokens = if (usageMetadataAvailable) cachedContentTokens else 0,
                    finishReason = finishReason,
                    payloadHash = payloadHash,
                    errorMessage = errorMessage.take(240),
                    requestedModelId = requestedModelId.ifBlank { modelId },
                    wasFallback = wasFallback,
                    wasRouted = wasRouted,
                    routingNote = routingNote
                )
            )
        }
    }

    private fun resolveFirebaseThinkingLevel(
        modelId: String,
        @Suppress("UNUSED_PARAMETER") taskProfile: AiTaskProfile
    ): com.google.firebase.ai.type.ThinkingLevel? {
        val norm = modelId.trim().lowercase()
        return when {
            norm.startsWith("gemini-3.5-flash-lite") ->
                com.google.firebase.ai.type.ThinkingLevel.MINIMAL
            norm.startsWith("gemini-4-hydrogen") || norm.startsWith("gemini-3.8-flash") || norm.startsWith("gemini-3.6-flash") ->
                com.google.firebase.ai.type.ThinkingLevel.LOW
            norm.startsWith("gemini-4-argon") ->
                com.google.firebase.ai.type.ThinkingLevel.LOW
            else -> null
        }
    }

    private fun getGeneralModel(
        modelId: String,
        taskProfile: AiTaskProfile = AiTaskProfile.DEEP_TEACHING,
        maxOutputTokensLimit: Int = DEFAULT_MAX_OUTPUT_TOKENS
    ): GenerativeModel {
        val resolvedThinking = GeminiThinkingConfigResolver.resolve(modelId, taskProfile)
        val sdkLevel = resolveFirebaseThinkingLevel(modelId, taskProfile)
        val cacheKey = "general::$modelId::${resolvedThinking.label}::${sdkLevel?.toString().orEmpty()}::$maxOutputTokensLimit"
        return modelCache.getOrPut(cacheKey) {
            Firebase.ai.generativeModel(
                modelName = modelId,
                generationConfig = generationConfig {
                    maxOutputTokens = maxOutputTokensLimit
                    if (sdkLevel != null) {
                        thinkingConfig = thinkingConfig {
                            thinkingLevel = sdkLevel
                        }
                    } else {
                        resolvedThinking.thinkingBudget?.let { budget ->
                            thinkingConfig = thinkingConfig {
                                thinkingBudget = budget
                            }
                        }
                    }
                }
            )
        }
    }

    private fun getStructuredModel(
        modelId: String,
        schemaKey: String,
        schema: Schema,
        taskProfile: AiTaskProfile = AiTaskProfile.STRUCTURED_JSON,
        maxOutputTokensLimit: Int = DEFAULT_MAX_OUTPUT_TOKENS
    ): GenerativeModel {
        val resolvedThinking = GeminiThinkingConfigResolver.resolve(modelId, taskProfile)
        val sdkLevel = resolveFirebaseThinkingLevel(modelId, taskProfile)
        val cacheKey = "$schemaKey::$modelId::${resolvedThinking.label}::${sdkLevel?.toString().orEmpty()}::$maxOutputTokensLimit"
        return modelCache.getOrPut(cacheKey) {
            Firebase.ai.generativeModel(
                modelName = modelId,
                generationConfig = generationConfig {
                    responseMimeType = "application/json"
                    responseSchema = schema
                    maxOutputTokens = maxOutputTokensLimit
                    if (sdkLevel != null) {
                        thinkingConfig = thinkingConfig {
                            thinkingLevel = sdkLevel
                        }
                    } else {
                        resolvedThinking.thinkingBudget?.let { budget ->
                            thinkingConfig = thinkingConfig {
                                thinkingBudget = budget
                            }
                        }
                    }
                }
            )
        }
    }

    private fun emitUsage(
        modelId: String,
        taskLabel: String,
        meta: UsageMetadata?,
        durationMs: Long = 0L,
        retried: Boolean = false,
        retryReason: String = "",
        estimatedInputTokens: Int = 0,
        finishReason: String = "",
        status: String = "SUCCESS",
        errorMessage: String = "",
        thinkingConfigLabel: String = "DEFAULT",
        transport: String = "FIREBASE_SDK",
        retryAttempt: Int = 0,
        payloadHash: String = "",
        auditContext: AiCallAuditContext = AiCallAuditContext(),
        requestedModelId: String = modelId,
        wasFallback: Boolean = false,
        wasRouted: Boolean = false,
        routingNote: String = ""
    ) {
        val available = meta != null
        val prompt = meta?.promptTokenCount ?: 0
        val output = meta?.candidatesTokenCount ?: 0
        val thoughts = meta?.thoughtsTokenCount ?: 0
        val cached = meta?.cachedContentTokenCount ?: 0
        val total = meta?.totalTokenCount ?: (prompt + output + thoughts)
        if (thoughts > 0 || status != "SUCCESS") {
            Log.d(AI_TAG, "$taskLabel ($modelId) [$status/$thinkingConfigLabel]: in=$prompt, out=$output, thoughts=$thoughts, cached=$cached, total=$total (${durationMs}ms)")
        }
        emitUsageValues(
            modelId = modelId,
            taskLabel = taskLabel,
            prompt = prompt,
            output = output,
            total = total,
            usageMetadataAvailable = available,
            durationMs = durationMs,
            retried = retried,
            retryReason = retryReason,
            thoughtsTokens = thoughts,
            cachedContentTokens = cached,
            estimatedInputTokens = estimatedInputTokens,
            finishReason = finishReason,
            status = status,
            errorMessage = errorMessage,
            thinkingConfigLabel = thinkingConfigLabel,
            transport = transport,
            retryAttempt = retryAttempt,
            payloadHash = payloadHash,
            auditContext = auditContext,
            requestedModelId = requestedModelId,
            wasFallback = wasFallback,
            wasRouted = wasRouted,
            routingNote = routingNote
        )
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

    private val motionCalloutSchema by lazy {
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

    private val motionSceneSchema by lazy {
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
    internal suspend fun generateWithResilientFallback(
        selectedModel: GeminiModelOption,
        schemaKey: String,
        schema: Schema,
        pdfSources: List<PdfInlineSource>,
        pageSnapshots: List<PdfPageSnapshot>,
        textPrompt: String,
        taskLabel: String,
        taskProfile: AiTaskProfile = AiTaskProfile.STRUCTURED_JSON,
        auditContext: AiCallAuditContext = AiCallAuditContext(),
        maxOutputTokensLimit: Int = DEFAULT_MAX_OUTPUT_TOKENS,
        propagateMaxTokens: Boolean = false
    ): String = withContext(Dispatchers.IO) {
        if (!isOnlineProvider()) {
            throw java.io.IOException("Device is offline — internet connection is required for $taskLabel.")
        }
        val startedMs = System.currentTimeMillis()
        val deadlineMs = startedMs + REST_CASCADE_TIMEOUT_MS
        fun remainingBudgetMs(): Long = (deadlineMs - System.currentTimeMillis()).coerceAtLeast(0L)
        var retried = false
        var retryReason = ""
        val payloadHash = TokenEstimator.shortSha256("$schemaKey|$textPrompt")
        val estimatedInputTokens = TokenEstimator.estimateTextTokens(textPrompt) +
            pageSnapshots.size * 516 +
            pdfSources.size * 1_200
        val providerKeys = resolveProviderApiKeys()
        val customApiKey = providerKeys.geminiKey.trim()
        val effectiveGeminiModel = if (selectedModel.provider == AiProvider.GEMINI) {
            selectedModel
        } else {
            GeminiModelOption.GEMINI_3_8_FLASH
        }
        val primaryThinking = GeminiThinkingConfigResolver.resolve(effectiveGeminiModel.modelId, taskProfile)
        var customKeyError: Throwable? = null

        suspend fun tryExternalUnary(
            provider: AiProvider,
            preferred: GeminiModelOption?,
            isRescue: Boolean
        ): Pair<String?, Throwable?> {
            val apiKey = providerKeys.keyFor(provider)
            if (apiKey.isEmpty()) return null to null
            val extParts = if (provider == AiProvider.ANTHROPIC) {
                buildPrimaryRestParts(pdfSources, pageSnapshots)
            } else {
                buildCompactRestParts(pageSnapshots)
            }
            val candidates = ExternalAiProvidersClient.candidateModelsForProvider(provider, preferred)
            var extAttempts = 0
            return try {
                val res = withTimeout(REST_CASCADE_TIMEOUT_MS) {
                    ExternalAiProvidersClient.generateContent(
                        provider = provider,
                        rawApiKey = apiKey,
                        modelCandidates = candidates,
                        inlineParts = extParts,
                        textPrompt = textPrompt,
                        expectJson = true,
                        responseSchemaKey = schemaKey,
                        readTimeoutMs = 28_000,
                        maxOutputTokens = maxOutputTokensLimit,
                        onAttemptFailed = { failedModel, statusCode, errMsg ->
                            extAttempts++
                            emitUsageValues(
                                modelId = failedModel,
                                taskLabel = taskLabel,
                                prompt = 0,
                                output = 0,
                                total = 0,
                                usageMetadataAvailable = false,
                                durationMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L),
                                retried = isRescue || extAttempts > 1,
                                retryReason = statusCode?.let { "HTTP $it" } ?: "ProviderError",
                                estimatedInputTokens = estimatedInputTokens,
                                status = "FAILED",
                                errorMessage = errMsg,
                                thinkingConfigLabel = "DEFAULT",
                                transport = provider.transportTag,
                                retryAttempt = extAttempts,
                                payloadHash = payloadHash,
                                auditContext = auditContext
                            )
                        }
                    )
                }
                val isTruncated = isTokenLimitFinishReason(res.usage.finishReason)
                emitUsageValues(
                    modelId = res.modelUsed,
                    taskLabel = taskLabel,
                    prompt = res.usage.promptTokens,
                    output = res.usage.outputTokens,
                    total = res.usage.totalTokens,
                    usageMetadataAvailable = res.usage.usageMetadataAvailable,
                    durationMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L),
                    retried = isRescue || retried || extAttempts > 0,
                    retryReason = if (isRescue) "CrossProviderRescue:${provider.shortBadge}" else retryReason,
                    thoughtsTokens = res.usage.thoughtsTokens,
                    cachedContentTokens = res.usage.cachedContentTokens,
                    estimatedInputTokens = estimatedInputTokens,
                    finishReason = res.usage.finishReason,
                    status = if (isTruncated) "TRUNCATED" else "SUCCESS",
                    thinkingConfigLabel = "DEFAULT",
                    transport = provider.transportTag,
                    retryAttempt = extAttempts,
                    payloadHash = payloadHash,
                    auditContext = auditContext,
                    requestedModelId = res.requestedModelId,
                    wasFallback = isRescue || res.wasFallback,
                    wasRouted = res.wasRouted,
                    routingNote = res.routingNote
                )
                if (isTruncated && propagateMaxTokens) {
                    throw MaxTokensTruncatedException(res.modelUsed, res.text.trim())
                }
                extractJsonObject(res.text.trim()) to null
            } catch (e: MaxTokensTruncatedException) {
                throw e
            } catch (e: CancellationException) {
                if (e !is TimeoutCancellationException) throw e
                null to e
            } catch (e: Exception) {
                if (e is java.net.UnknownHostException || e is java.net.ConnectException || !isOnlineProvider()) {
                    throw e
                }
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
            val (primaryJson, primaryErr) = tryExternalUnary(selectedModel.provider, selectedModel, isRescue = false)
            if (primaryJson != null) return@withContext primaryJson
            val httpErr = primaryErr as? GeminiApiHttpException
            val isPermanentReject = httpErr != null && (httpErr.statusCode == 401 || httpErr.statusCode == 403 || httpErr.statusCode == 413)
            if (isPermanentReject) throw primaryErr
            customKeyError = primaryErr
            retried = true
            retryReason = httpErr?.let { "HTTP ${it.statusCode}" } ?: "ExternalFallback"
            // Try any other configured external provider before falling back to free Gemini
            for (altProvider in providerKeys.configuredExternalProviders(excluding = selectedModel.provider)) {
                val (altJson, _) = tryExternalUnary(altProvider, null, isRescue = true)
                if (altJson != null) return@withContext altJson
            }
            if (customApiKey.isEmpty() && !com.example.core.isFirebaseAppCheckReadyForFallback()) {
                throw primaryErr ?: IllegalStateException("${selectedModel.provider.displayNameEn} request failed for $taskLabel.")
            }
        }

        if (customApiKey.isNotEmpty()) {
            val primaryParts = buildPrimaryRestParts(pdfSources, pageSnapshots)
            val candidates = GeminiDirectRestClient.candidateRestModels(effectiveGeminiModel)
            var restAttemptCount = 0
            val primaryBudgetMs = remainingBudgetMs().coerceAtLeast(15_000L)
            try {
                val res = withTimeout(primaryBudgetMs + 5_000L) {
                    GeminiDirectRestClient.generateContent(
                        apiKey = customApiKey,
                        modelCandidates = candidates,
                        inlineParts = primaryParts,
                        textPrompt = textPrompt,
                        responseSchemaKey = schemaKey,
                        readTimeoutMs = 45_000,
                        maxOutputTokens = maxOutputTokensLimit,
                        thinkingBudget = primaryThinking.thinkingBudget,
                        maxCascadeModels = MAX_CASCADE_CANDIDATES,
                        totalBudgetMs = primaryBudgetMs,
                        taskLabel = taskLabel,
                        onAttemptFailed = { failedModel, statusCode, errMsg ->
                            restAttemptCount++
                            emitUsageValues(
                                modelId = failedModel,
                                taskLabel = taskLabel,
                                prompt = 0,
                                output = 0,
                                total = 0,
                                usageMetadataAvailable = false,
                                durationMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L),
                                retried = restAttemptCount > 1,
                                retryReason = statusCode?.let { "HTTP $it" } ?: "RestError",
                                estimatedInputTokens = estimatedInputTokens,
                                status = "FAILED",
                                errorMessage = errMsg,
                                thinkingConfigLabel = GeminiThinkingConfigResolver.resolve(failedModel, taskProfile).label,
                                transport = "DIRECT_REST",
                                retryAttempt = restAttemptCount,
                                payloadHash = payloadHash,
                                auditContext = auditContext
                            )
                        }
                    )
                }
                val usedThinkingLabel = GeminiThinkingConfigResolver.resolve(res.modelUsed, taskProfile).label
                val isTruncated = isTokenLimitFinishReason(res.usage.finishReason)
                emitUsageValues(
                    modelId = res.modelUsed,
                    taskLabel = taskLabel,
                    prompt = res.usage.promptTokens,
                    output = res.usage.outputTokens,
                    total = res.usage.totalTokens,
                    usageMetadataAvailable = res.usage.usageMetadataAvailable,
                    durationMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L),
                    retried = retried || restAttemptCount > 0,
                    retryReason = retryReason,
                    thoughtsTokens = res.usage.thoughtsTokens,
                    cachedContentTokens = res.usage.cachedContentTokens,
                    estimatedInputTokens = estimatedInputTokens,
                    finishReason = res.usage.finishReason,
                    status = if (isTruncated) "TRUNCATED" else "SUCCESS",
                    thinkingConfigLabel = usedThinkingLabel,
                    transport = "DIRECT_REST",
                    retryAttempt = restAttemptCount,
                    payloadHash = payloadHash,
                    auditContext = auditContext,
                    requestedModelId = res.requestedModelId,
                    wasFallback = res.wasFallback,
                    wasRouted = res.wasRouted,
                    routingNote = res.routingNote
                )
                if (isTruncated && propagateMaxTokens) {
                    throw MaxTokensTruncatedException(res.modelUsed, res.text.trim())
                }
                return@withContext extractJsonObject(res.text.trim())
            } catch (e: MaxTokensTruncatedException) {
                throw e
            } catch (e: CancellationException) {
                if (e !is TimeoutCancellationException) throw e
                customKeyError = e
                retried = true
                retryReason = "Timeout"
                emitUsageValues(
                    modelId = selectedModel.modelId,
                    taskLabel = taskLabel,
                    prompt = 0,
                    output = 0,
                    total = 0,
                    usageMetadataAvailable = false,
                    durationMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L),
                    retried = true,
                    retryReason = "Timeout",
                    estimatedInputTokens = estimatedInputTokens,
                    status = "FAILED",
                    errorMessage = "REST timeout",
                    thinkingConfigLabel = primaryThinking.label,
                    transport = "DIRECT_REST",
                    retryAttempt = restAttemptCount + 1,
                    payloadHash = payloadHash,
                    auditContext = auditContext
                )
                Log.w(AI_TAG, "$taskLabel timed out via custom API key; checking compact fallback", e)
            } catch (e: GeminiApiHttpException) {
                val isBadKey = e.statusCode == 401 || e.statusCode == 403 ||
                    e.message.contains("API key not valid", ignoreCase = true) ||
                    e.message.contains("API_KEY_INVALID", ignoreCase = true)
                if (isBadKey) {
                    if (selectedModel.provider == AiProvider.GEMINI && providerKeys.allowExternalFallbackFromGemini) {
                        for (altProvider in providerKeys.configuredExternalProviders()) {
                            val (altJson, _) = tryExternalUnary(altProvider, null, isRescue = true)
                            if (altJson != null) return@withContext altJson
                        }
                    }
                    throw e
                }
                customKeyError = e
                retried = true
                retryReason = "HTTP ${e.statusCode}"
                Log.w(AI_TAG, "$taskLabel custom key exhausted REST candidates (${e.message})")
            } catch (e: java.io.IOException) {
                if (e is java.net.UnknownHostException || e is java.net.ConnectException || !isOnlineProvider()) {
                    throw e
                }
                customKeyError = e
                retried = true
                retryReason = "Network"
            }

            // If heavy inline media was attached and primary REST timed out, hit 413, or hit 503 overload,
            // retry ONCE with genuinely smaller compact media strictly within the remaining unified budget.
            val httpCode = (customKeyError as? GeminiApiHttpException)?.statusCode
            val compactBudgetMs = remainingBudgetMs()
            val canTryCompactRest = compactBudgetMs >= 15_000L &&
                isOnlineProvider() &&
                (httpCode == 413 || ((pdfSources.isNotEmpty() || pageSnapshots.size > 2) &&
                    httpCode != 400 && httpCode != 401 && httpCode != 403 && httpCode != 429))
            if (canTryCompactRest) {
                val compact = buildCompactRestParts(pageSnapshots)
                val primaryBytes = primaryParts.sumOf { it.bytes.size }
                val compactBytes = compact.sumOf { it.bytes.size }
                if (compactBytes < primaryBytes) {
                    val compactRes = runCatching {
                        val refreshedCandidates = GeminiDirectRestClient.candidateRestModels(effectiveGeminiModel)
                        withTimeout(compactBudgetMs + 3_000L) {
                            GeminiDirectRestClient.generateContent(
                                apiKey = customApiKey,
                                modelCandidates = refreshedCandidates,
                                inlineParts = compact,
                                textPrompt = textPrompt,
                                responseSchemaKey = schemaKey,
                                readTimeoutMs = compactBudgetMs.toInt().coerceIn(15_000, 30_000),
                                maxOutputTokens = maxOutputTokensLimit,
                                thinkingBudget = null,
                                maxCascadeModels = 2,
                                totalBudgetMs = compactBudgetMs,
                                taskLabel = "$taskLabel:CompactRescue"
                            )
                        }
                    }.getOrNull()
                    if (compactRes != null) {
                        emitUsageValues(
                            modelId = compactRes.modelUsed,
                            taskLabel = taskLabel,
                            prompt = compactRes.usage.promptTokens,
                            output = compactRes.usage.outputTokens,
                            total = compactRes.usage.totalTokens,
                            usageMetadataAvailable = compactRes.usage.usageMetadataAvailable,
                            durationMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L),
                            retried = true,
                            retryReason = "CompactRestRescue",
                            thoughtsTokens = compactRes.usage.thoughtsTokens,
                            cachedContentTokens = compactRes.usage.cachedContentTokens,
                            estimatedInputTokens = estimatedInputTokens,
                            finishReason = compactRes.usage.finishReason,
                            status = "SUCCESS",
                            thinkingConfigLabel = GeminiThinkingConfigResolver.resolve(compactRes.modelUsed, taskProfile).label,
                            transport = "DIRECT_REST",
                            retryAttempt = restAttemptCount + 1,
                            payloadHash = payloadHash,
                            auditContext = auditContext,
                            requestedModelId = compactRes.requestedModelId,
                            wasFallback = compactRes.wasFallback,
                            wasRouted = compactRes.wasRouted,
                            routingNote = compactRes.routingNote
                        )
                        return@withContext extractJsonObject(compactRes.text.trim())
                    }
                }
            }

            // Never fall through to Firebase AI Logic on sideloaded APKs where App Check is unregistered.
            // Only fail over to external providers when the user explicitly opted in.
            if (!com.example.core.isFirebaseAppCheckReadyForFallback()) {
                if (selectedModel.provider == AiProvider.GEMINI && providerKeys.allowExternalFallbackFromGemini) {
                    for (altProvider in providerKeys.configuredExternalProviders()) {
                        val (altJson, _) = tryExternalUnary(altProvider, null, isRescue = true)
                        if (altJson != null) return@withContext altJson
                    }
                }
                throw customKeyError
            }
        }

        if (!isOnlineProvider()) {
            throw customKeyError ?: java.io.IOException("Device is offline — internet connection is required.")
        }

        val candidateIds = AiFallbackPolicy.buildCandidateModelIds(effectiveGeminiModel).take(MAX_CASCADE_CANDIDATES)
        val primaryInput = buildPrimaryContent(pdfSources, pageSnapshots, textPrompt)
        val compactInput by lazy { buildCompactFallbackContent(pageSnapshots, textPrompt) }
        val contractPrompt by lazy { GeminiDirectRestClient.appendJsonContractToPrompt(textPrompt, schemaKey) }
        val schemaFreeCompactInput by lazy { buildCompactFallbackContent(pageSnapshots, contractPrompt) }
        var lastError: Throwable? = customKeyError

        for ((idx, modelId) in candidateIds.withIndex()) {
            if (!isOnlineProvider()) {
                lastError = java.io.IOException("Connection lost during $taskLabel.")
                break
            }
            val sdkRemainingMs = remainingBudgetMs()
            if (idx > 0 && sdkRemainingMs < 8_000L) break
            val attemptStartedMs = System.currentTimeMillis()
            val resolvedThinking = GeminiThinkingConfigResolver.resolve(modelId, taskProfile)
            val model = getStructuredModel(modelId, schemaKey, schema, taskProfile, maxOutputTokensLimit)
            val inputPayload = if (idx == 0) primaryInput else compactInput
            val timeout = sdkRemainingMs
                .coerceAtLeast(10_000L)
                .coerceAtMost(if (idx == 0) PRIMARY_TIMEOUT_MS else FALLBACK_TIMEOUT_MS)
            try {
                val response = withTimeout(timeout) {
                    model.generateContent(inputPayload)
                }
                val finishReason = response.candidates.firstOrNull()?.finishReason?.name.orEmpty().trim()
                val text = response.text?.trim()
                val isTruncated = isTokenLimitFinishReason(finishReason)
                if (!text.isNullOrBlank()) {
                    AiFallbackPolicy.markModelHealthy(modelId)
                    val sdkExec = AiFallbackPolicy.resolveExecutionMetadata(
                        requestedModelId = selectedModel.modelId,
                        attemptedModelId = modelId,
                        reportedModelVersion = ""
                    )
                    emitUsage(
                        modelId = modelId,
                        taskLabel = taskLabel,
                        meta = response.usageMetadata,
                        durationMs = (System.currentTimeMillis() - attemptStartedMs).coerceAtLeast(1L),
                        retried = retried || idx > 0,
                        retryReason = if (idx > 0 && retryReason.isBlank()) "ModelFallback" else retryReason,
                        estimatedInputTokens = estimatedInputTokens,
                        finishReason = finishReason,
                        status = if (isTruncated) "TRUNCATED" else "SUCCESS",
                        thinkingConfigLabel = resolvedThinking.label,
                        transport = "FIREBASE_SDK",
                        retryAttempt = idx,
                        payloadHash = payloadHash,
                        auditContext = auditContext,
                        requestedModelId = sdkExec.requestedModelId,
                        wasFallback = sdkExec.wasFallback,
                        wasRouted = sdkExec.wasRouted,
                        routingNote = sdkExec.routingNote
                    )
                    if (isTruncated && propagateMaxTokens) {
                        throw MaxTokensTruncatedException(modelId, text)
                    }
                    return@withContext extractJsonObject(text)
                }
                emitUsage(
                    modelId = modelId,
                    taskLabel = taskLabel,
                    meta = response.usageMetadata,
                    durationMs = (System.currentTimeMillis() - attemptStartedMs).coerceAtLeast(1L),
                    retried = retried || idx > 0,
                    retryReason = "EmptyResponse",
                    estimatedInputTokens = estimatedInputTokens,
                    finishReason = finishReason,
                    status = "FAILED",
                    errorMessage = "Empty response",
                    thinkingConfigLabel = resolvedThinking.label,
                    transport = "FIREBASE_SDK",
                    retryAttempt = idx,
                    payloadHash = payloadHash,
                    auditContext = auditContext
                )
                lastError = IllegalStateException("Empty response from Gemini ($taskLabel on $modelId).")
            } catch (e: MaxTokensTruncatedException) {
                throw e
            } catch (e: TimeoutCancellationException) {
                Log.w(AI_TAG, "$taskLabel timed out on $modelId; cascading", e)
                emitUsage(
                    modelId = modelId,
                    taskLabel = taskLabel,
                    meta = null,
                    durationMs = (System.currentTimeMillis() - attemptStartedMs).coerceAtLeast(1L),
                    retried = true,
                    retryReason = "Timeout",
                    estimatedInputTokens = estimatedInputTokens,
                    status = "FAILED",
                    errorMessage = "Timeout",
                    thinkingConfigLabel = resolvedThinking.label,
                    transport = "FIREBASE_SDK",
                    retryAttempt = idx,
                    payloadHash = payloadHash,
                    auditContext = auditContext
                )
                lastError = e
                retried = true
                retryReason = "Timeout"
            } catch (e: CancellationException) {
                throw e
            } catch (e: com.google.firebase.ai.type.ResponseStoppedException) {
                val stoppedReason = e.response.candidates.firstOrNull()?.finishReason?.name.orEmpty().trim()
                val partialText = runCatching { e.response.text?.trim().orEmpty() }.getOrDefault("")
                Log.w(AI_TAG, "$taskLabel stopped early on $modelId ($stoppedReason, ${partialText.length} chars)", e)
                emitUsage(
                    modelId = modelId,
                    taskLabel = taskLabel,
                    meta = e.response.usageMetadata,
                    durationMs = (System.currentTimeMillis() - attemptStartedMs).coerceAtLeast(1L),
                    retried = retried || idx > 0,
                    retryReason = stoppedReason.ifBlank { "ResponseStopped" },
                    estimatedInputTokens = estimatedInputTokens,
                    finishReason = stoppedReason,
                    status = if (isTokenLimitFinishReason(stoppedReason)) "TRUNCATED" else "FAILED",
                    errorMessage = stoppedReason,
                    thinkingConfigLabel = resolvedThinking.label,
                    transport = "FIREBASE_SDK",
                    retryAttempt = idx,
                    payloadHash = payloadHash,
                    auditContext = auditContext
                )
                lastError = e
                if (isBlockedFinishReason(stoppedReason)) {
                    break
                }
                if (isTokenLimitFinishReason(stoppedReason) && propagateMaxTokens) {
                    throw MaxTokensTruncatedException(modelId, partialText, e)
                }
                retried = true
                retryReason = stoppedReason.ifBlank { "ResponseStopped" }
                if (isTokenLimitFinishReason(stoppedReason) && idx == 0) {
                    val rescueStart = System.currentTimeMillis()
                    val rescueResult = runCatching {
                        val generalModel = getGeneralModel(modelId, AiTaskProfile.DEEP_TEACHING, maxOutputTokensLimit)
                        withTimeout(FALLBACK_TIMEOUT_MS) {
                            generalModel.generateContent(schemaFreeCompactInput)
                        }
                    }.getOrNull()
                    val rescueText = rescueResult?.text?.trim()
                    if (!rescueText.isNullOrBlank()) {
                        AiFallbackPolicy.markModelHealthy(modelId)
                        emitUsage(
                            modelId = modelId,
                            taskLabel = taskLabel,
                            meta = rescueResult.usageMetadata,
                            durationMs = (System.currentTimeMillis() - rescueStart).coerceAtLeast(1L),
                            retried = true,
                            retryReason = "CompactTokenRescue",
                            estimatedInputTokens = estimatedInputTokens,
                            finishReason = rescueResult.candidates.firstOrNull()?.finishReason?.name.orEmpty(),
                            status = "SUCCESS",
                            thinkingConfigLabel = resolvedThinking.label,
                            transport = "FIREBASE_SDK",
                            retryAttempt = idx + 1,
                            payloadHash = payloadHash,
                            auditContext = auditContext
                        )
                        return@withContext extractJsonObject(rescueText)
                    }
                    break
                }
            } catch (e: Exception) {
                Log.w(AI_TAG, "$taskLabel failed on $modelId (${e.message}); checking quota/cascade", e)
                emitUsage(
                    modelId = modelId,
                    taskLabel = taskLabel,
                    meta = null,
                    durationMs = (System.currentTimeMillis() - attemptStartedMs).coerceAtLeast(1L),
                    retried = retried || idx > 0,
                    retryReason = e.javaClass.simpleName,
                    estimatedInputTokens = estimatedInputTokens,
                    status = "FAILED",
                    errorMessage = e.message.orEmpty(),
                    thinkingConfigLabel = resolvedThinking.label,
                    transport = "FIREBASE_SDK",
                    retryAttempt = idx,
                    payloadHash = payloadHash,
                    auditContext = auditContext
                )
                lastError = e
                val errCat = AiRequestRetryPolicy.classifyError(e)
                if (resolvedThinking.thinkingBudget != null &&
                    errCat == AiErrorCategory.INVALID_REQUEST &&
                    GeminiThinkingConfigResolver.isThinkingConfigRejection(e.message.orEmpty())
                ) {
                    GeminiThinkingConfigResolver.markModelRejectedThinkingBudget(modelId)
                }
                if (StudyErrorFormatter.isAuthOrAppCheckError(e)) {
                    com.example.core.markAppCheckFallbackRejected()
                    if (customKeyError != null) {
                        lastError = customKeyError
                    }
                    break
                }
                if (errCat == AiErrorCategory.NETWORK_ERROR) {
                    break
                }
                val isQuota = StudyErrorFormatter.isQuotaExhaustedError(e)
                val isUnavailable = StudyErrorFormatter.isModelUnavailableOrNotFoundError(e)
                if (isQuota || isUnavailable) {
                    AiFallbackPolicy.markModelExhausted(
                        modelId = modelId,
                        errorMessage = e.message.orEmpty(),
                        isDailyOrUnavailable = isUnavailable
                    )
                    retried = true
                    retryReason = if (isQuota) "429/Quota" else "ModelUnavailable"
                    continue
                }
                // Attempt schema-free rescue (without thinkingConfig) on the primary candidate only when remaining budget allows
                if (idx == 0 && remainingBudgetMs() >= 14_000L) {
                    val rescueStart = System.currentTimeMillis()
                    val rescueTimeout = remainingBudgetMs().coerceAtMost(FALLBACK_TIMEOUT_MS)
                    val rescueResult = runCatching {
                        val generalModel = getGeneralModel(modelId, AiTaskProfile.DEEP_TEACHING, maxOutputTokensLimit)
                        withTimeout(rescueTimeout) {
                            generalModel.generateContent(schemaFreeCompactInput)
                        }
                    }.getOrNull()
                    val rescueText = rescueResult?.text?.trim()
                    if (!rescueText.isNullOrBlank()) {
                        AiFallbackPolicy.markModelHealthy(modelId)
                        emitUsage(
                            modelId = modelId,
                            taskLabel = taskLabel,
                            meta = rescueResult.usageMetadata,
                            durationMs = (System.currentTimeMillis() - rescueStart).coerceAtLeast(1L),
                            retried = true,
                            retryReason = "SchemaFreeRescue",
                            estimatedInputTokens = estimatedInputTokens,
                            finishReason = rescueResult.candidates.firstOrNull()?.finishReason?.name.orEmpty(),
                            status = "SUCCESS",
                            thinkingConfigLabel = resolvedThinking.label,
                            transport = "FIREBASE_SDK",
                            retryAttempt = 1,
                            payloadHash = payloadHash,
                            auditContext = auditContext
                        )
                        return@withContext extractJsonObject(rescueText)
                    }
                }
            }
        }

        if (selectedModel.provider == AiProvider.GEMINI && providerKeys.allowExternalFallbackFromGemini) {
            for (altProvider in providerKeys.configuredExternalProviders()) {
                val (altJson, _) = tryExternalUnary(altProvider, null, isRescue = true)
                if (altJson != null) return@withContext altJson
            }
        }

        val capturedLastError = lastError
        val finalError = if (customKeyError != null && capturedLastError != null && StudyErrorFormatter.isAppCheckError(capturedLastError)) {
            customKeyError
        } else {
            capturedLastError
        }
        throw finalError ?: IllegalStateException("AI request failed ($taskLabel).")
    }

    /**
     * Streams a Gemini text response with stall-aware timeouts (wait up to 35s for first token,
     * 28s idle between chunks, up to 150s total), explicit `finishReason` verification, automatic
     * seamless continuation on `MAX_TOKENS` or mid-stream interruption, and transparent
     * [IncompleteStreamException] reporting instead of silently truncating after 1–2 lines.
     */
    internal fun streamWithResilientFallback(
        selectedModel: GeminiModelOption,
        pdfSources: List<PdfInlineSource>,
        pageSnapshots: List<PdfPageSnapshot>,
        textPrompt: String,
        taskLabel: String,
        lazyPageSnapshots: (suspend () -> List<PdfPageSnapshot>)? = null,
        taskProfile: AiTaskProfile = AiTaskProfile.DEEP_TEACHING,
        auditContext: AiCallAuditContext = AiCallAuditContext()
    ): Flow<String> = flow {
        if (!isOnlineProvider()) {
            throw java.io.IOException("Device is offline — internet connection is required for $taskLabel.")
        }
        val startedMs = System.currentTimeMillis()
        val streamDeadlineMs = startedMs + STREAM_MAX_TOTAL_DURATION_MS
        fun remainingStreamBudgetMs(): Long = (streamDeadlineMs - System.currentTimeMillis()).coerceAtLeast(0L)
        var retried = false
        var retryReason = ""
        val payloadHash = TokenEstimator.shortSha256(textPrompt)
        val estimatedInputTokens = TokenEstimator.estimateTextTokens(textPrompt) +
            pageSnapshots.size * 516 +
            pdfSources.size * 1_200
        val providerKeys = resolveProviderApiKeys()
        val customApiKey = providerKeys.geminiKey.trim()
        val effectiveGeminiModel = if (selectedModel.provider == AiProvider.GEMINI) {
            selectedModel
        } else {
            GeminiModelOption.GEMINI_3_8_FLASH
        }
        val primaryThinking = GeminiThinkingConfigResolver.resolve(effectiveGeminiModel.modelId, taskProfile)
        var resolvedFallbackSnapshots: List<PdfPageSnapshot>? = null
        suspend fun resolveCompactSnapshots(): List<PdfPageSnapshot> {
            if (pageSnapshots.isNotEmpty()) return pageSnapshots
            resolvedFallbackSnapshots?.let { return it }
            val loaded = runCatching { lazyPageSnapshots?.invoke().orEmpty() }.getOrDefault(emptyList())
            resolvedFallbackSnapshots = loaded
            return loaded
        }

        suspend fun kotlinx.coroutines.flow.FlowCollector<String>.streamExternalProvider(
            provider: AiProvider,
            preferred: GeminiModelOption?,
            isRescue: Boolean
        ): Pair<Boolean, Throwable?> {
            val apiKey = providerKeys.keyFor(provider)
            if (apiKey.isEmpty()) return false to null
            val extParts = if (provider == AiProvider.ANTHROPIC) {
                buildPrimaryRestParts(pdfSources, pageSnapshots)
            } else {
                buildCompactRestParts(pageSnapshots)
            }
            val candidates = ExternalAiProvidersClient.candidateModelsForProvider(provider, preferred)
            val accumulatedExt = StringBuilder()
            var extFailed = false
            var extError: Throwable? = null
            var extFinishReason = ""
            var extModelUsed = candidates.firstOrNull().orEmpty()
            var extAttemptCount = 0

            try {
                collectWithStallTimeout(
                    source = ExternalAiProvidersClient.streamGenerateContent(
                        provider = provider,
                        rawApiKey = apiKey,
                        modelCandidates = candidates,
                        inlineParts = extParts,
                        textPrompt = textPrompt,
                        maxOutputTokens = DEFAULT_MAX_OUTPUT_TOKENS,
                        onAttemptFailed = { failedModel, statusCode, errMsg ->
                            extAttemptCount++
                            emitUsageValues(
                                modelId = failedModel,
                                taskLabel = taskLabel,
                                prompt = 0,
                                output = 0,
                                total = 0,
                                usageMetadataAvailable = false,
                                durationMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L),
                                retried = isRescue || extAttemptCount > 1,
                                retryReason = statusCode?.let { "HTTP $it" } ?: "StreamError",
                                estimatedInputTokens = estimatedInputTokens,
                                status = "FAILED",
                                errorMessage = errMsg,
                                thinkingConfigLabel = "DEFAULT",
                                transport = provider.transportTag,
                                retryAttempt = extAttemptCount,
                                payloadHash = payloadHash,
                                auditContext = auditContext
                            )
                        },
                        onCompleted = { usedModel, usage ->
                            extModelUsed = usedModel
                            extFinishReason = usage.finishReason
                            emitUsageValues(
                                modelId = usedModel,
                                taskLabel = taskLabel,
                                prompt = usage.promptTokens,
                                output = usage.outputTokens,
                                total = usage.totalTokens,
                                usageMetadataAvailable = usage.usageMetadataAvailable,
                                durationMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L),
                                retried = isRescue || retried || extAttemptCount > 0,
                                retryReason = if (isRescue) "CrossProviderRescue:${provider.shortBadge}" else retryReason,
                                thoughtsTokens = usage.thoughtsTokens,
                                cachedContentTokens = usage.cachedContentTokens,
                                estimatedInputTokens = estimatedInputTokens,
                                finishReason = usage.finishReason,
                                status = if (isTokenLimitFinishReason(usage.finishReason)) "TRUNCATED" else "SUCCESS",
                                thinkingConfigLabel = "DEFAULT",
                                transport = provider.transportTag,
                                retryAttempt = extAttemptCount,
                                payloadHash = payloadHash,
                                auditContext = auditContext,
                                requestedModelId = usage.requestedModelId.ifBlank { preferred?.modelId ?: usedModel },
                                wasFallback = isRescue || usage.wasFallback,
                                wasRouted = usage.wasRouted,
                                routingNote = usage.routingNote
                            )
                        }
                    ),
                    firstItemTimeoutMs = STREAM_FIRST_CHUNK_TIMEOUT_MS,
                    idleItemTimeoutMs = STREAM_IDLE_CHUNK_TIMEOUT_MS,
                    maxTotalDurationMs = STREAM_MAX_TOTAL_DURATION_MS
                ) { partial ->
                    accumulatedExt.clear()
                    accumulatedExt.append(partial)
                    emit(partial)
                }
            } catch (e: AiStreamingInterruptedException) {
                if (e.partialText.length > accumulatedExt.length) {
                    accumulatedExt.clear()
                    accumulatedExt.append(e.partialText)
                    emit(e.partialText)
                }
                extFailed = true
                extError = e
            } catch (e: GeminiApiHttpException) {
                if (!isRescue && (e.statusCode == 401 || e.statusCode == 403 || e.statusCode == 413)) throw e
                extFailed = true
                extError = e
            } catch (e: TimeoutCancellationException) {
                extFailed = true
                extError = e
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e is java.net.UnknownHostException || e is java.net.ConnectException || !isOnlineProvider()) {
                    if (accumulatedExt.isNotBlank()) {
                        throw IncompleteStreamException(accumulatedExt.toString(), "Network", e)
                    }
                    throw e
                }
                extFailed = true
                extError = e
            }

            if (accumulatedExt.isBlank()) {
                return false to extError
            }

            // Auto-continue up to 2 passes if external stream stopped on MAX_TOKENS or mid-sentence
            var contPass = 0
            while (
                contPass < 2 &&
                isOnlineProvider() &&
                accumulatedExt.length >= 24 &&
                !isBlockedFinishReason(extFinishReason) &&
                (extFailed || AiCompletenessValidator.isStreamOutputIncomplete(accumulatedExt.toString(), extFinishReason))
            ) {
                contPass++
                val basePrefix = accumulatedExt.toString()
                val continuationPrompt = buildSeamlessContinuationPrompt(
                    alreadyGenerated = basePrefix,
                    originalPrompt = textPrompt
                )
                var contFinish = ""
                var contProgress = false
                try {
                    val ordered = ExternalAiProvidersClient.candidateModelsForProvider(provider, preferred)
                    val contCandidates = if (extModelUsed.isNotBlank()) {
                        listOf(extModelUsed) + ordered.filterNot { it == extModelUsed }
                    } else ordered
                    collectWithStallTimeout(
                        source = ExternalAiProvidersClient.streamGenerateContent(
                            provider = provider,
                            rawApiKey = apiKey,
                            modelCandidates = contCandidates,
                            inlineParts = emptyList(),
                            textPrompt = continuationPrompt,
                            maxOutputTokens = DEFAULT_MAX_OUTPUT_TOKENS,
                            onCompleted = { usedModel, usage ->
                                extModelUsed = usedModel
                                contFinish = usage.finishReason
                                emitUsageValues(
                                    modelId = usedModel,
                                    taskLabel = "$taskLabel:Continue#$contPass",
                                    prompt = usage.promptTokens,
                                    output = usage.outputTokens,
                                    total = usage.totalTokens,
                                    usageMetadataAvailable = usage.usageMetadataAvailable,
                                    durationMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L),
                                    retried = true,
                                    retryReason = if (isTokenLimitFinishReason(extFinishReason)) "MaxTokensContinue" else "StreamContinue",
                                    estimatedInputTokens = TokenEstimator.estimateTextTokens(continuationPrompt),
                                    finishReason = usage.finishReason,
                                    status = "SUCCESS",
                                    thinkingConfigLabel = "DEFAULT",
                                    transport = provider.transportTag,
                                    retryAttempt = contPass,
                                    payloadHash = TokenEstimator.shortSha256(continuationPrompt),
                                    auditContext = auditContext
                                )
                            }
                        ),
                        firstItemTimeoutMs = STREAM_FIRST_CHUNK_TIMEOUT_MS,
                        idleItemTimeoutMs = STREAM_IDLE_CHUNK_TIMEOUT_MS,
                        maxTotalDurationMs = 90_000L
                    ) { contPartial ->
                        if (contPartial.isNotBlank()) {
                            contProgress = true
                            val merged = mergeContinuationText(basePrefix, contPartial)
                            accumulatedExt.clear()
                            accumulatedExt.append(merged)
                            emit(merged)
                        }
                    }
                    extFinishReason = contFinish
                    if (isBlockedFinishReason(contFinish)) break
                    if (contProgress && !AiCompletenessValidator.isStreamOutputIncomplete(accumulatedExt.toString(), contFinish)) {
                        extFailed = false
                        break
                    }
                    if (!contProgress) break
                } catch (ce: CancellationException) {
                    if (ce !is TimeoutCancellationException) throw ce
                    break
                } catch (_: Exception) {
                    break
                }
            }

            val finalExtTrunc = AiCompletenessValidator.detectTruncationReason(
                text = accumulatedExt.toString(),
                finishReason = extFinishReason,
                isStream = true
            )
            if (isBlockedFinishReason(extFinishReason) || extFailed || finalExtTrunc != null) {
                throw IncompleteStreamException(
                    partialText = accumulatedExt.toString(),
                    reason = finalExtTrunc ?: extFinishReason.ifBlank { "StreamInterrupted" },
                    cause = extError
                )
            }
            return true to null
        }

        if (selectedModel.provider != AiProvider.GEMINI) {
            if (!providerKeys.hasKeyFor(selectedModel.provider)) {
                throw GeminiApiHttpException(
                    401,
                    "مفتاح ${selectedModel.provider.displayNameAr} غير مضاف. أضفه من إعدادات محرك الذكاء الاصطناعي أو اختر Gemini المجاني. (${selectedModel.provider.displayNameEn} API key is not configured.)"
                )
            }
            val (ok, primaryExtErr) = streamExternalProvider(selectedModel.provider, selectedModel, isRescue = false)
            if (ok) return@flow
            retried = true
            retryReason = "ExternalFallback"
            for (altProvider in providerKeys.configuredExternalProviders(excluding = selectedModel.provider)) {
                val (altOk, _) = streamExternalProvider(altProvider, null, isRescue = true)
                if (altOk) return@flow
            }
            if (customApiKey.isEmpty() && !com.example.core.isFirebaseAppCheckReadyForFallback()) {
                throw primaryExtErr ?: IllegalStateException("${selectedModel.provider.displayNameEn} streaming failed.")
            }
        }

        if (customApiKey.isNotEmpty()) {
            val primaryParts = buildPrimaryRestParts(pdfSources, pageSnapshots)
            val candidates = GeminiDirectRestClient.candidateRestModels(effectiveGeminiModel)
            val accumulatedRest = StringBuilder()
            var restFailed = false
            var restError: Throwable? = null
            var restFinishReason = ""
            var restModelUsed = candidates.firstOrNull().orEmpty()
            var restRetryAttempt = 0
            val initialStreamBudgetMs = remainingStreamBudgetMs().coerceAtLeast(20_000L)

            try {
                collectWithStallTimeout(
                    source = GeminiDirectRestClient.streamGenerateContent(
                        apiKey = customApiKey,
                        modelCandidates = candidates,
                        inlineParts = primaryParts,
                        textPrompt = textPrompt,
                        maxOutputTokens = DEFAULT_MAX_OUTPUT_TOKENS,
                        thinkingBudget = primaryThinking.thinkingBudget,
                        readTimeoutMs = STREAM_IDLE_CHUNK_TIMEOUT_MS.toInt(),
                        maxCascadeModels = MAX_CASCADE_CANDIDATES,
                        totalBudgetMs = initialStreamBudgetMs,
                        taskLabel = taskLabel,
                        onAttemptFailed = { failedModel, statusCode, errMsg ->
                            restRetryAttempt++
                            emitUsageValues(
                                modelId = failedModel,
                                taskLabel = taskLabel,
                                prompt = 0,
                                output = 0,
                                total = 0,
                                usageMetadataAvailable = false,
                                durationMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L),
                                retried = restRetryAttempt > 1,
                                retryReason = statusCode?.let { "HTTP $it" } ?: "StreamError",
                                estimatedInputTokens = estimatedInputTokens,
                                status = "FAILED",
                                errorMessage = errMsg,
                                thinkingConfigLabel = GeminiThinkingConfigResolver.resolve(failedModel, taskProfile).label,
                                transport = "DIRECT_REST",
                                retryAttempt = restRetryAttempt,
                                payloadHash = payloadHash,
                                auditContext = auditContext
                            )
                        },
                        onCompleted = { usedModel, usage ->
                            restModelUsed = usedModel
                            restFinishReason = usage.finishReason
                            emitUsageValues(
                                modelId = usedModel,
                                taskLabel = taskLabel,
                                prompt = usage.promptTokens,
                                output = usage.outputTokens,
                                total = usage.totalTokens,
                                usageMetadataAvailable = usage.usageMetadataAvailable,
                                durationMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L),
                                retried = retried || restRetryAttempt > 0,
                                retryReason = retryReason,
                                thoughtsTokens = usage.thoughtsTokens,
                                cachedContentTokens = usage.cachedContentTokens,
                                estimatedInputTokens = estimatedInputTokens,
                                finishReason = usage.finishReason,
                                status = if (isTokenLimitFinishReason(usage.finishReason)) "TRUNCATED" else "SUCCESS",
                                thinkingConfigLabel = GeminiThinkingConfigResolver.resolve(usedModel, taskProfile).label,
                                transport = "DIRECT_REST",
                                retryAttempt = restRetryAttempt,
                                payloadHash = payloadHash,
                                auditContext = auditContext,
                                requestedModelId = usage.requestedModelId.ifBlank { selectedModel.modelId },
                                wasFallback = usage.wasFallback,
                                wasRouted = usage.wasRouted,
                                routingNote = usage.routingNote
                            )
                        }
                    ),
                    firstItemTimeoutMs = STREAM_FIRST_CHUNK_TIMEOUT_MS,
                    idleItemTimeoutMs = STREAM_IDLE_CHUNK_TIMEOUT_MS,
                    maxTotalDurationMs = initialStreamBudgetMs
                ) { partial ->
                    accumulatedRest.clear()
                    accumulatedRest.append(partial)
                    emit(partial)
                }
            } catch (e: AiStreamingInterruptedException) {
                if (e.partialText.length > accumulatedRest.length) {
                    accumulatedRest.clear()
                    accumulatedRest.append(e.partialText)
                    emit(e.partialText)
                }
                restFailed = true
                restError = e
                retried = true
                retryReason = e.reason
            } catch (e: GeminiApiHttpException) {
                val msg = e.message.orEmpty()
                val isPermanentReject = e.statusCode == 401 || e.statusCode == 403 || e.statusCode == 413 ||
                    msg.contains("API_KEY_INVALID", ignoreCase = true) ||
                    msg.contains("API key not valid", ignoreCase = true)
                if (isPermanentReject) {
                    if (accumulatedRest.isBlank() && selectedModel.provider == AiProvider.GEMINI && providerKeys.allowExternalFallbackFromGemini) {
                        for (altProvider in providerKeys.configuredExternalProviders()) {
                            val (altOk, _) = streamExternalProvider(altProvider, null, isRescue = true)
                            if (altOk) return@flow
                        }
                    }
                    throw e
                }
                restFailed = true
                restError = e
                retried = true
                retryReason = "HTTP ${e.statusCode}"
            } catch (e: TimeoutCancellationException) {
                restFailed = true
                restError = e
                retried = true
                retryReason = "Timeout"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e is java.net.UnknownHostException || e is java.net.ConnectException || !isOnlineProvider()) {
                    if (accumulatedRest.isNotBlank()) {
                        throw IncompleteStreamException(accumulatedRest.toString(), "Network", e)
                    }
                    throw e
                }
                restFailed = true
                restError = e
                retried = true
                retryReason = "StreamError"
            }

            if (isBlockedFinishReason(restFinishReason)) {
                throw IncompleteStreamException(accumulatedRest.toString(), restFinishReason, restError)
            }

            val restHttpCode = (restError as? GeminiApiHttpException)?.statusCode
            val compactStreamBudgetMs = remainingStreamBudgetMs()
            val canRetryCompactRest = restFailed &&
                compactStreamBudgetMs >= 18_000L &&
                accumulatedRest.length < 120 &&
                (restHttpCode == 413 || (primaryParts.isNotEmpty() &&
                    restHttpCode != 400 &&
                    restHttpCode != 401 &&
                    restHttpCode != 403 &&
                    restHttpCode != 429))
            if (canRetryCompactRest) {
                if (!isOnlineProvider()) {
                    throw restError ?: java.io.IOException("Device is offline.")
                }
                val compact = buildCompactRestParts(resolveCompactSnapshots())
                val primaryBytes = primaryParts.sumOf { it.bytes.size }
                val compactBytes = compact.sumOf { it.bytes.size }
                if (compactBytes < primaryBytes) {
                    val nextCandidates = GeminiDirectRestClient.candidateRestModels(effectiveGeminiModel)
                    accumulatedRest.clear()
                    restFailed = false
                    restError = null
                    restFinishReason = ""
                    try {
                        collectWithStallTimeout(
                            source = GeminiDirectRestClient.streamGenerateContent(
                                apiKey = customApiKey,
                                modelCandidates = nextCandidates,
                                inlineParts = compact,
                                textPrompt = textPrompt,
                                maxOutputTokens = DEFAULT_MAX_OUTPUT_TOKENS,
                                thinkingBudget = null,
                                readTimeoutMs = STREAM_IDLE_CHUNK_TIMEOUT_MS.toInt(),
                                maxCascadeModels = 2,
                                totalBudgetMs = compactStreamBudgetMs,
                                taskLabel = "$taskLabel:CompactStream",
                                onCompleted = { usedModel, usage ->
                                    restModelUsed = usedModel
                                    restFinishReason = usage.finishReason
                                    emitUsageValues(
                                        modelId = usedModel,
                                        taskLabel = taskLabel,
                                        prompt = usage.promptTokens,
                                        output = usage.outputTokens,
                                        total = usage.totalTokens,
                                        usageMetadataAvailable = usage.usageMetadataAvailable,
                                        durationMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L),
                                        retried = true,
                                        retryReason = retryReason,
                                        thoughtsTokens = usage.thoughtsTokens,
                                        cachedContentTokens = usage.cachedContentTokens,
                                        estimatedInputTokens = estimatedInputTokens,
                                        finishReason = usage.finishReason,
                                        status = "SUCCESS",
                                        thinkingConfigLabel = GeminiThinkingConfigResolver.resolve(usedModel, taskProfile).label,
                                        transport = "DIRECT_REST",
                                        retryAttempt = restRetryAttempt + 1,
                                        payloadHash = payloadHash,
                                        auditContext = auditContext,
                                        requestedModelId = usage.requestedModelId.ifBlank { effectiveGeminiModel.modelId },
                                        wasFallback = usage.wasFallback,
                                        wasRouted = usage.wasRouted,
                                        routingNote = usage.routingNote
                                    )
                                }
                            ),
                            firstItemTimeoutMs = STREAM_FIRST_CHUNK_TIMEOUT_MS.coerceAtMost(compactStreamBudgetMs),
                            idleItemTimeoutMs = STREAM_IDLE_CHUNK_TIMEOUT_MS,
                            maxTotalDurationMs = compactStreamBudgetMs
                        ) { partial ->
                            accumulatedRest.clear()
                            accumulatedRest.append(partial)
                            emit(partial)
                        }
                    } catch (fbErr: Exception) {
                        if (fbErr is CancellationException && fbErr !is TimeoutCancellationException) throw fbErr
                        if (accumulatedRest.isNotBlank()) {
                            throw IncompleteStreamException(accumulatedRest.toString(), "FallbackInterrupted", fbErr)
                        }
                        if (selectedModel.provider == AiProvider.GEMINI && providerKeys.allowExternalFallbackFromGemini) {
                            for (altProvider in providerKeys.configuredExternalProviders()) {
                                val (altOk, _) = streamExternalProvider(altProvider, null, isRescue = true)
                                if (altOk) return@flow
                            }
                        }
                        throw IllegalStateException(
                            fbErr.localizedMessage ?: restError?.localizedMessage ?: "Gemini API request failed.",
                            fbErr
                        )
                    }
                }
            }

            // Auto-continue seamlessly (strictly capped at MAX_CONTINUATION_PASSES within remaining budget) —
            // never runs on blocked finish reasons, 400/401/403, offline, or cancellation.
            var restContPass = 0
            while (
                restContPass < MAX_CONTINUATION_PASSES &&
                isOnlineProvider() &&
                accumulatedRest.length >= 24 &&
                !isBlockedFinishReason(restFinishReason) &&
                restHttpCode !in setOf(400, 401, 403) &&
                remainingStreamBudgetMs() >= 15_000L &&
                (restFailed || AiCompletenessValidator.isStreamOutputIncomplete(accumulatedRest.toString(), restFinishReason))
            ) {
                restContPass++
                val contBudgetMs = remainingStreamBudgetMs().coerceIn(15_000L, 45_000L)
                val basePrefix = accumulatedRest.toString()
                val continuationPrompt = buildSeamlessContinuationPrompt(
                    alreadyGenerated = basePrefix,
                    originalPrompt = textPrompt
                )
                var contFinishReason = ""
                var contMadeProgress = false
                try {
                    val orderedModels = GeminiDirectRestClient.candidateRestModels(effectiveGeminiModel)
                    val contCandidates = if (restContPass == 1 && restModelUsed.isNotBlank()) {
                        listOf(restModelUsed) + orderedModels.filterNot { it == restModelUsed }
                    } else {
                        orderedModels.filterNot { it == restModelUsed }.ifEmpty { orderedModels }
                    }
                    collectWithStallTimeout(
                        source = GeminiDirectRestClient.streamGenerateContent(
                            apiKey = customApiKey,
                            modelCandidates = contCandidates,
                            inlineParts = emptyList(),
                            textPrompt = continuationPrompt,
                            maxOutputTokens = DEFAULT_MAX_OUTPUT_TOKENS,
                            thinkingBudget = GeminiThinkingConfigResolver.resolve(contCandidates.first(), AiTaskProfile.STREAM_CONTINUATION).thinkingBudget,
                            readTimeoutMs = STREAM_IDLE_CHUNK_TIMEOUT_MS.toInt(),
                            maxCascadeModels = 2,
                            totalBudgetMs = contBudgetMs,
                            taskLabel = "$taskLabel:Continue#$restContPass",
                            onCompleted = { usedModel, usage ->
                                restModelUsed = usedModel
                                contFinishReason = usage.finishReason
                                emitUsageValues(
                                    modelId = usedModel,
                                    taskLabel = "$taskLabel:Continue#$restContPass",
                                    prompt = usage.promptTokens,
                                    output = usage.outputTokens,
                                    total = usage.totalTokens,
                                    usageMetadataAvailable = usage.usageMetadataAvailable,
                                    durationMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L),
                                    retried = true,
                                    retryReason = if (isTokenLimitFinishReason(restFinishReason)) "MaxTokensContinue" else "StreamContinue",
                                    thoughtsTokens = usage.thoughtsTokens,
                                    cachedContentTokens = usage.cachedContentTokens,
                                    estimatedInputTokens = TokenEstimator.estimateTextTokens(continuationPrompt),
                                    finishReason = usage.finishReason,
                                    status = "SUCCESS",
                                    thinkingConfigLabel = GeminiThinkingConfigResolver.resolve(usedModel, AiTaskProfile.STREAM_CONTINUATION).label,
                                    transport = "DIRECT_REST",
                                    retryAttempt = restContPass,
                                    payloadHash = TokenEstimator.shortSha256(continuationPrompt),
                                    auditContext = auditContext
                                )
                            }
                        ),
                        firstItemTimeoutMs = STREAM_FIRST_CHUNK_TIMEOUT_MS.coerceAtMost(contBudgetMs),
                        idleItemTimeoutMs = STREAM_IDLE_CHUNK_TIMEOUT_MS,
                        maxTotalDurationMs = contBudgetMs
                    ) { contPartial ->
                        if (contPartial.isNotBlank()) {
                            contMadeProgress = true
                            val merged = mergeContinuationText(basePrefix, contPartial)
                            accumulatedRest.clear()
                            accumulatedRest.append(merged)
                            emit(merged)
                        }
                    }
                    restFinishReason = contFinishReason
                    if (isBlockedFinishReason(contFinishReason)) break
                    if (contMadeProgress && !AiCompletenessValidator.isStreamOutputIncomplete(accumulatedRest.toString(), contFinishReason)) {
                        restFailed = false
                        break
                    }
                    if (!contMadeProgress) break
                } catch (contErr: CancellationException) {
                    if (contErr !is TimeoutCancellationException) throw contErr
                    break
                } catch (_: Exception) {
                    break
                }
            }

            if (accumulatedRest.isBlank()) {
                if (selectedModel.provider == AiProvider.GEMINI && providerKeys.allowExternalFallbackFromGemini) {
                    for (altProvider in providerKeys.configuredExternalProviders()) {
                        val (altOk, _) = streamExternalProvider(altProvider, null, isRescue = true)
                        if (altOk) return@flow
                    }
                }
                throw restError ?: GeminiEmptyResponseException(
                    GeminiResponseInspection(
                        modelId = selectedModel.modelId,
                        apiVersion = "",
                        httpStatus = 200,
                        candidateCount = 0,
                        finishReason = restFinishReason,
                        promptBlockReason = "",
                        blockedSafetyCategories = emptyList(),
                        visibleText = "",
                        thoughtPartCount = 0,
                        nonTextPartCount = 0,
                        hasContentObject = false,
                        isStreaming = true,
                        cause = GeminiEmptyResponseCause.EMPTY_STREAM
                    )
                )
            }
            val finalRestTrunc = AiCompletenessValidator.detectTruncationReason(
                text = accumulatedRest.toString(),
                finishReason = restFinishReason,
                isStream = true
            )
            if (isBlockedFinishReason(restFinishReason) || restFailed || finalRestTrunc != null) {
                throw IncompleteStreamException(
                    partialText = accumulatedRest.toString(),
                    reason = finalRestTrunc ?: retryReason.ifBlank { restFinishReason.ifBlank { "StreamInterrupted" } },
                    cause = restError
                )
            }
            return@flow
        }

        // Firebase AI Logic SDK streaming path with StreamingUsageAccumulator across ALL passes!
        val candidateIds = AiFallbackPolicy.buildCandidateModelIds(effectiveGeminiModel).take(MAX_CASCADE_CANDIDATES)
        val primaryInput = buildPrimaryContent(pdfSources, pageSnapshots, textPrompt)
        val accumulated = StringBuilder()
        val usageAccumulator = StreamingUsageAccumulator()

        var lastError: Throwable? = null
        var actualModelId = candidateIds.first()
        var latestFinishReason = ""
        var midStreamInterrupted = false
        var completedCleanly = false
        var bestPartialText = ""
        var bestPartialReason = ""
        var bestPartialMeta: UsageMetadata? = null
        var bestPartialModelId = candidateIds.first()

        fun addMetaToAccumulator(meta: UsageMetadata?) {
            if (meta != null) {
                usageAccumulator.addPass(
                    prompt = meta.promptTokenCount ?: 0,
                    output = meta.candidatesTokenCount ?: 0,
                    thoughts = meta.thoughtsTokenCount ?: 0,
                    cached = meta.cachedContentTokenCount ?: 0,
                    total = meta.totalTokenCount ?: ((meta.promptTokenCount ?: 0) + (meta.candidatesTokenCount ?: 0) + (meta.thoughtsTokenCount ?: 0)),
                    metadataAvailable = true
                )
            }
        }

        for ((idx, modelId) in candidateIds.withIndex()) {
            if (!isOnlineProvider()) {
                lastError = java.io.IOException("Connection lost during $taskLabel.")
                break
            }
            val sdkStreamBudgetMs = remainingStreamBudgetMs()
            if (idx > 0 && sdkStreamBudgetMs < 12_000L) break
            val model = getGeneralModel(modelId, taskProfile, DEFAULT_MAX_OUTPUT_TOKENS)
            val inputPayload = if (idx == 0) {
                primaryInput
            } else {
                buildCompactFallbackContent(resolveCompactSnapshots(), textPrompt)
            }
            val attemptBuffer = StringBuilder()
            var attemptMeta: UsageMetadata? = null
            var attemptFinishReason = ""

            fun captureBestPartial(reasonHint: String) {
                if (attemptBuffer.length > bestPartialText.length) {
                    bestPartialText = attemptBuffer.toString()
                    bestPartialReason = reasonHint
                    bestPartialMeta = attemptMeta
                    bestPartialModelId = modelId
                }
            }

            try {
                val attemptMaxTotalMs = sdkStreamBudgetMs.coerceAtLeast(15_000L)
                collectWithStallTimeout(
                    source = model.generateContentStream(inputPayload),
                    firstItemTimeoutMs = STREAM_FIRST_CHUNK_TIMEOUT_MS.coerceAtMost(attemptMaxTotalMs),
                    idleItemTimeoutMs = STREAM_IDLE_CHUNK_TIMEOUT_MS,
                    maxTotalDurationMs = attemptMaxTotalMs
                ) { chunk ->
                    chunk.usageMetadata?.let { attemptMeta = it }
                    val reason = chunk.candidates.firstOrNull()?.finishReason?.name.orEmpty().trim()
                    if (reason.isNotEmpty()) {
                        attemptFinishReason = reason
                    }
                    val piece = chunk.text.orEmpty()
                    if (piece.isNotEmpty()) {
                        attemptBuffer.append(piece)
                        emit(attemptBuffer.toString())
                    }
                }
                addMetaToAccumulator(attemptMeta)
                if (attemptBuffer.isNotBlank()) {
                    actualModelId = modelId
                    latestFinishReason = attemptFinishReason
                    accumulated.clear()
                    accumulated.append(attemptBuffer)
                    val truncReason = AiCompletenessValidator.detectTruncationReason(
                        text = attemptBuffer.toString(),
                        finishReason = attemptFinishReason,
                        isStream = true
                    )
                    if (truncReason == null) {
                        AiFallbackPolicy.markModelHealthy(modelId)
                        completedCleanly = true
                        break
                    }
                    if (isBlockedFinishReason(attemptFinishReason)) {
                        break
                    }
                    if (attemptBuffer.length >= 24 || idx == candidateIds.lastIndex) {
                        midStreamInterrupted = true
                        retried = true
                        retryReason = truncReason
                        break
                    }
                    captureBestPartial(truncReason)
                    accumulated.clear()
                    Log.w(AI_TAG, "Streaming $taskLabel ended incomplete early ($truncReason, ${attemptBuffer.length} chars) on $modelId; cascading")
                }
            } catch (e: com.google.firebase.ai.type.ResponseStoppedException) {
                lastError = e
                e.response.usageMetadata?.let { attemptMeta = it }
                addMetaToAccumulator(attemptMeta)
                val stoppedReason = e.response.candidates.firstOrNull()?.finishReason?.name.orEmpty().trim()
                if (stoppedReason.isNotEmpty()) {
                    attemptFinishReason = stoppedReason
                }
                val trailingPiece = runCatching { e.response.text.orEmpty() }.getOrDefault("")
                if (trailingPiece.isNotEmpty() && !attemptBuffer.endsWith(trailingPiece)) {
                    attemptBuffer.append(trailingPiece)
                    emit(attemptBuffer.toString())
                }
                if (isBlockedFinishReason(attemptFinishReason)) {
                    actualModelId = modelId
                    latestFinishReason = attemptFinishReason
                    accumulated.clear()
                    accumulated.append(attemptBuffer)
                    break
                }
                captureBestPartial(attemptFinishReason.ifBlank { "ResponseStopped" })
                retried = true
                retryReason = attemptFinishReason.ifBlank { "ResponseStopped" }
                if (attemptBuffer.length >= 80 || (attemptBuffer.isNotBlank() && idx == candidateIds.lastIndex)) {
                    actualModelId = modelId
                    latestFinishReason = attemptFinishReason
                    accumulated.clear()
                    accumulated.append(attemptBuffer)
                    midStreamInterrupted = true
                    break
                }
                Log.w(AI_TAG, "Streaming $taskLabel stopped ($attemptFinishReason, ${attemptBuffer.length} chars) on $modelId; cascading", e)
            } catch (e: TimeoutCancellationException) {
                lastError = e
                addMetaToAccumulator(attemptMeta)
                retried = true
                retryReason = "Timeout"
                captureBestPartial("Timeout")
                if (attemptBuffer.length >= 120) {
                    actualModelId = modelId
                    latestFinishReason = attemptFinishReason
                    accumulated.clear()
                    accumulated.append(attemptBuffer)
                    midStreamInterrupted = true
                    break
                }
                Log.w(AI_TAG, "Streaming $taskLabel stalled early on $modelId (${attemptBuffer.length} chars); cascading", e)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                addMetaToAccumulator(attemptMeta)
                captureBestPartial("StreamInterrupted")
                if (attemptBuffer.length >= 120) {
                    actualModelId = modelId
                    latestFinishReason = attemptFinishReason
                    accumulated.clear()
                    accumulated.append(attemptBuffer)
                    midStreamInterrupted = true
                    retryReason = "StreamInterrupted"
                    break
                }
                Log.w(AI_TAG, "Streaming $taskLabel failed on $modelId (${e.message}); cascading", e)
                val errCat = AiRequestRetryPolicy.classifyError(e)
                if (StudyErrorFormatter.isAuthOrAppCheckError(e)) {
                    com.example.core.markAppCheckFallbackRejected()
                    break
                }
                if (errCat == AiErrorCategory.INVALID_REQUEST ||
                    errCat == AiErrorCategory.NETWORK_ERROR
                ) {
                    break
                }
                val isQuota = StudyErrorFormatter.isQuotaExhaustedError(e)
                val isUnavailable = StudyErrorFormatter.isModelUnavailableOrNotFoundError(e)
                if (isQuota || isUnavailable) {
                    AiFallbackPolicy.markModelExhausted(
                        modelId = modelId,
                        errorMessage = e.message.orEmpty(),
                        isDailyOrUnavailable = isUnavailable
                    )
                    retried = true
                    retryReason = if (isQuota) "429/Quota" else "ModelUnavailable"
                    continue
                }
                if (idx == 0) {
                    val compactSnaps = resolveCompactSnapshots()
                    val unaryRescue = runCatching {
                        withTimeout(FALLBACK_TIMEOUT_MS) {
                            model.generateContent(buildCompactFallbackContent(compactSnaps, textPrompt))
                        }
                    }.getOrNull()
                    val rescueText = unaryRescue?.text?.trim().orEmpty()
                    addMetaToAccumulator(unaryRescue?.usageMetadata)
                    if (rescueText.isNotEmpty()) {
                        actualModelId = modelId
                        latestFinishReason = unaryRescue?.candidates?.firstOrNull()?.finishReason?.name.orEmpty().trim()
                        retried = true
                        accumulated.clear()
                        accumulated.append(rescueText)
                        emit(rescueText)
                        val rescueTrunc = AiCompletenessValidator.detectTruncationReason(
                            text = rescueText,
                            finishReason = latestFinishReason,
                            isStream = false
                        )
                        if (rescueTrunc == null) {
                            AiFallbackPolicy.markModelHealthy(modelId)
                            retryReason = "UnaryRescue"
                            completedCleanly = true
                        } else {
                            retryReason = "UnaryRescue:$rescueTrunc"
                            midStreamInterrupted = true
                        }
                        break
                    }
                }
            }
        }

        if (accumulated.isBlank() && bestPartialText.isNotBlank()) {
            accumulated.append(bestPartialText)
            actualModelId = bestPartialModelId
            if (latestFinishReason.isBlank()) {
                latestFinishReason = bestPartialReason
            }
            midStreamInterrupted = true
        }

        var continuationPass = 0
        while (
            continuationPass < MAX_CONTINUATION_PASSES &&
            isOnlineProvider() &&
            accumulated.length >= 24 &&
            !isBlockedFinishReason(latestFinishReason) &&
            remainingStreamBudgetMs() >= 15_000L &&
            (midStreamInterrupted || !completedCleanly || isTokenLimitFinishReason(latestFinishReason))
        ) {
            continuationPass++
            val sdkContBudgetMs = remainingStreamBudgetMs().coerceIn(15_000L, 45_000L)
            val basePrefix = accumulated.toString()
            val continuationPrompt = buildSeamlessContinuationPrompt(
                alreadyGenerated = basePrefix,
                originalPrompt = textPrompt
            )
            val passModelId = if (continuationPass == 1) {
                actualModelId
            } else {
                candidateIds.firstOrNull { it != actualModelId && !AiFallbackPolicy.isModelExhausted(it) } ?: actualModelId
            }
            var contFinish = ""
            var contMadeProgress = false
            var contPassMeta: UsageMetadata? = null
            try {
                val contModel = getGeneralModel(passModelId, AiTaskProfile.STREAM_CONTINUATION, DEFAULT_MAX_OUTPUT_TOKENS)
                var firstContChunk = true
                collectWithStallTimeout(
                    source = contModel.generateContentStream(continuationPrompt),
                    firstItemTimeoutMs = STREAM_FIRST_CHUNK_TIMEOUT_MS.coerceAtMost(sdkContBudgetMs),
                    idleItemTimeoutMs = STREAM_IDLE_CHUNK_TIMEOUT_MS,
                    maxTotalDurationMs = sdkContBudgetMs
                ) { chunk ->
                    chunk.usageMetadata?.let { contPassMeta = it }
                    val reason = chunk.candidates.firstOrNull()?.finishReason?.name.orEmpty().trim()
                    if (reason.isNotEmpty()) contFinish = reason
                    val piece = chunk.text.orEmpty()
                    if (piece.isNotEmpty()) {
                        contMadeProgress = true
                        val nextTotal = if (firstContChunk) {
                            firstContChunk = false
                            mergeContinuationText(accumulated.toString(), piece)
                        } else {
                            accumulated.toString() + piece
                        }
                        accumulated.clear()
                        accumulated.append(nextTotal)
                        emit(nextTotal)
                    }
                }
                addMetaToAccumulator(contPassMeta)
                if (contFinish.isNotEmpty()) {
                    latestFinishReason = contFinish
                }
                if (isBlockedFinishReason(contFinish)) break
                if (contMadeProgress && !AiCompletenessValidator.isStreamOutputIncomplete(accumulated.toString(), contFinish)) {
                    AiFallbackPolicy.markModelHealthy(passModelId)
                    actualModelId = passModelId
                    midStreamInterrupted = false
                    completedCleanly = true
                    break
                }
                if (!contMadeProgress) break
            } catch (contStopped: com.google.firebase.ai.type.ResponseStoppedException) {
                addMetaToAccumulator(contStopped.response.usageMetadata)
                val stoppedReason = contStopped.response.candidates.firstOrNull()?.finishReason?.name.orEmpty().trim()
                if (stoppedReason.isNotEmpty()) contFinish = stoppedReason
                val trailingPiece = runCatching { contStopped.response.text.orEmpty() }.getOrDefault("")
                if (trailingPiece.isNotEmpty()) {
                    val merged = mergeContinuationText(accumulated.toString(), trailingPiece)
                    accumulated.clear()
                    accumulated.append(merged)
                    emit(merged)
                }
                if (stoppedReason.isNotEmpty()) latestFinishReason = stoppedReason
                if (isBlockedFinishReason(stoppedReason)) break
            } catch (contErr: CancellationException) {
                if (contErr !is TimeoutCancellationException) throw contErr
                break
            } catch (_: Exception) {
                break
            }
        }

        val finalText = accumulated.toString()
        val finalTruncReason = if (finalText.isBlank()) {
            "EmptyResponse"
        } else {
            AiCompletenessValidator.detectTruncationReason(
                text = finalText,
                finishReason = latestFinishReason,
                isStream = true
            )
        }
        val finalFailedOrTruncated = finalText.isBlank() ||
            isBlockedFinishReason(latestFinishReason) ||
            midStreamInterrupted ||
            !completedCleanly ||
            finalTruncReason != null

        // ALWAYS emit summed streaming usage (including failed/truncated/continuation passes!)
        emitUsageValues(
            modelId = actualModelId,
            taskLabel = taskLabel,
            prompt = usageAccumulator.promptTokens,
            output = usageAccumulator.outputTokens,
            total = usageAccumulator.totalTokens,
            usageMetadataAvailable = usageAccumulator.hasActualMetadata,
            durationMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L),
            retried = retried || continuationPass > 0,
            retryReason = if (continuationPass > 0 && retryReason.isBlank()) "Continue#$continuationPass" else retryReason,
            thoughtsTokens = usageAccumulator.thoughtsTokens,
            cachedContentTokens = usageAccumulator.cachedContentTokens,
            estimatedInputTokens = estimatedInputTokens,
            finishReason = latestFinishReason,
            status = when {
                !finalFailedOrTruncated -> "SUCCESS"
                isTokenLimitFinishReason(latestFinishReason) -> "TRUNCATED"
                else -> "FAILED"
            },
            errorMessage = if (finalFailedOrTruncated) (finalTruncReason ?: lastError?.message.orEmpty()) else "",
            thinkingConfigLabel = GeminiThinkingConfigResolver.resolve(actualModelId, taskProfile).label,
            transport = "FIREBASE_SDK",
            retryAttempt = continuationPass,
            payloadHash = payloadHash,
            auditContext = auditContext
        )

        if (finalText.isBlank()) {
            if (selectedModel.provider == AiProvider.GEMINI && providerKeys.allowExternalFallbackFromGemini) {
                for (altProvider in providerKeys.configuredExternalProviders()) {
                    val (altOk, _) = streamExternalProvider(altProvider, null, isRescue = true)
                    if (altOk) return@flow
                }
            }
            throw lastError ?: GeminiEmptyResponseException(
                GeminiResponseInspection(
                    modelId = actualModelId,
                    apiVersion = "firebase-sdk",
                    httpStatus = 200,
                    candidateCount = 0,
                    finishReason = latestFinishReason,
                    promptBlockReason = "",
                    blockedSafetyCategories = emptyList(),
                    visibleText = "",
                    thoughtPartCount = 0,
                    nonTextPartCount = 0,
                    hasContentObject = false,
                    isStreaming = true,
                    cause = GeminiEmptyResponseCause.EMPTY_STREAM
                )
            )
        }
        if (finalFailedOrTruncated) {
            throw IncompleteStreamException(
                partialText = finalText,
                reason = finalTruncReason ?: retryReason.ifBlank { latestFinishReason.ifBlank { "StreamInterrupted" } },
                cause = lastError
            )
        }
    }.flowOn(Dispatchers.IO)

    private fun isTokenLimitFinishReason(reason: String): Boolean =
        reason.uppercase().contains("MAX_TOKENS")

    private fun isBlockedFinishReason(reason: String): Boolean {
        val upper = reason.uppercase()
        return upper.contains("SAFETY") ||
            upper.contains("RECITATION") ||
            upper.contains("PROHIBITED") ||
            upper.contains("BLOCKLIST")
    }

    internal fun buildSeamlessContinuationPrompt(
        alreadyGenerated: String,
        originalPrompt: String = ""
    ): String {
        val tail = alreadyGenerated.takeLast(1_400)
        val groundingContext = extractCompactContinuationGrounding(originalPrompt)
        return buildString {
            appendLine("Continue the academic response below seamlessly from the exact character/word where it stopped.")
            appendLine("CRITICAL RULES:")
            appendLine("- Do NOT repeat, paraphrase, or re-introduce any earlier part.")
            appendLine("- Stay strictly grounded in the source material below; never invent facts outside the provided document.")
            appendLine("- Maintain the exact same language, tone, markdown headings, page citations, and $$ ... $$ equation formatting.")
            appendLine("- Complete all remaining concepts from the source material and finish with a clear closing takeaway.")
            if (groundingContext.isNotBlank()) {
                appendLine()
                appendLine("ORIGINAL TASK & SOURCE GROUNDING (STAY STRICTLY FAITHFUL TO THIS):")
                appendLine(groundingContext)
            }
            appendLine()
            appendLine("TAIL OF ALREADY WRITTEN TEXT:")
            append(tail)
        }.trim()
    }

    /**
     * Extracts a bounded, token-efficient grounding slice (task header + source evidence blocks)
     * from [originalPrompt] so mid-stream continuations stay anchored to the exact PDF page/topic
     * without re-sending verbose boilerplate instructions.
     */
    private fun extractCompactContinuationGrounding(
        originalPrompt: String,
        maxChars: Int = 6_000
    ): String {
        val cleaned = originalPrompt.trim()
        if (cleaned.isEmpty()) return ""
        if (cleaned.length <= maxChars) return cleaned

        val header = cleaned.take(450).trimEnd()
        val sourceMarkers = listOf(
            "TOPIC-SCOPED ORIGINAL DOCUMENT BLOCKS",
            "COMPLETE EXTRACTED BLOCKS OF PAGE",
            "SOURCE EXCERPTS FOR THIS BATCH ONLY",
            "UNCOVERED SOURCE BLOCKS",
            "SUBJECT PDF FILES",
            "SOURCE MATERIAL"
        )
        val markerIdx = sourceMarkers
            .map { cleaned.indexOf(it, ignoreCase = true) }
            .filter { it >= 0 }
            .minOrNull()

        return if (markerIdx != null && markerIdx > 450) {
            val remainingBudget = (maxChars - header.length - 40).coerceAtLeast(1_200)
            val evidenceSlice = cleaned.substring(markerIdx).take(remainingBudget).trimEnd()
            "$header\n...\n$evidenceSlice"
        } else {
            val headPart = cleaned.take(1_200).trimEnd()
            val tailBudget = (maxChars - headPart.length - 20).coerceAtLeast(1_000)
            val tailPart = cleaned.takeLast(tailBudget).trimStart()
            "$headPart\n...\n$tailPart"
        }
    }

    internal fun mergeContinuationText(prefix: String, continuationCumulative: String): String {
        if (continuationCumulative.isBlank()) return prefix
        if (prefix.isBlank()) return continuationCumulative

        val trimmedPrefixEnd = prefix.trimEnd()
        val trimmedContStart = continuationCumulative.trimStart()
        if (trimmedContStart.isEmpty()) return prefix
        if (trimmedPrefixEnd.endsWith(trimmedContStart)) return prefix

        // 1) Exact suffix/prefix overlap deduplication
        val maxWindow = minOf(trimmedPrefixEnd.length, trimmedContStart.length, 400)
        var overlapLen = 0
        for (len in maxWindow downTo 6) {
            if (trimmedPrefixEnd.regionMatches(trimmedPrefixEnd.length - len, trimmedContStart, 0, len)) {
                overlapLen = len
                break
            }
        }

        // 2) Whitespace-normalized overlap fallback for minor newline/double-space differences
        val dedupedContinuation = if (overlapLen > 0) {
            trimmedContStart.substring(overlapLen)
        } else {
            val normalizedTail = trimmedPrefixEnd.takeLast(240).replace(Regex("\\s+"), " ").trimEnd()
            val normalizedHead = trimmedContStart.take(240).replace(Regex("\\s+"), " ").trimStart()
            var normOverlap = 0
            val maxNorm = minOf(normalizedTail.length, normalizedHead.length)
            for (len in maxNorm downTo 14) {
                if (normalizedTail.regionMatches(normalizedTail.length - len, normalizedHead, 0, len)) {
                    normOverlap = len
                    break
                }
            }
            if (normOverlap > 0) {
                var rawIdx = 0
                var normCount = 0
                var prevWasSpace = false
                while (rawIdx < trimmedContStart.length && normCount < normOverlap) {
                    val ch = trimmedContStart[rawIdx]
                    if (ch.isWhitespace()) {
                        if (!prevWasSpace) {
                            normCount++
                            prevWasSpace = true
                        }
                    } else {
                        normCount++
                        prevWasSpace = false
                    }
                    rawIdx++
                }
                trimmedContStart.substring(rawIdx)
            } else {
                continuationCumulative
            }
        }

        if (dedupedContinuation.isBlank()) return prefix
        val needsSpacer = !prefix.last().isWhitespace() &&
            !dedupedContinuation.first().isWhitespace() &&
            dedupedContinuation.first() !in listOf('.', ',', '،', ';', '؛', ':', ')', ']', '؟', '!')
        return if (needsSpacer) "$prefix $dedupedContinuation" else "$prefix$dedupedContinuation"
    }

    /**
     * Multimodal Vision OCR + Scientific Diagram & Table Extractor for scanned or image-rich PDF pages.
     * Flattens transparent alpha onto white, tries the user's selected Gemini model cascade, retries once
     * with a compact image payload on transient timeouts/overloads, and never marks empty responses as valid.
     */
    suspend fun ocrAndAnalyzePage(
        bitmap: Bitmap,
        fileName: String,
        pageNumber: Int,
        language: AppLanguage,
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_8_FLASH,
        timeoutMs: Long = 30_000L,
        adaptiveWidthPx: Int = 1280,
        isEscalationPass: Boolean = false,
        auditContext: AiCallAuditContext = AiCallAuditContext(
            stage = if (isEscalationPass) "OCR_ESCALATION" else "VISION_OCR",
            pageNumbersCsv = pageNumber.toString()
        )
    ): Pair<String, Boolean> = withContext(Dispatchers.IO) {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
            throw IllegalStateException("Page bitmap is invalid or recycled for OCR.")
        }
        if (!isOnlineProvider()) {
            throw java.io.IOException("Device is offline — internet connection is required for Vision OCR.")
        }
        val startedMs = System.currentTimeMillis()
        val effectiveOcrModel = GeminiThinkingConfigResolver.routeOcrModel(selectedModel, isEscalationPass)
        val ocrTaskProfile = if (isEscalationPass) AiTaskProfile.OCR_ESCALATION else AiTaskProfile.VISION_OCR
        val resolvedThinking = GeminiThinkingConfigResolver.resolve(effectiveOcrModel.modelId, ocrTaskProfile)
        val ocrTaskLabel = if (isEscalationPass) "VisionOCR_Escalate_p$pageNumber" else "VisionOCR_p$pageNumber"

        val langHint = if (language == AppLanguage.AR) "Arabic and English" else "English and Arabic"
        val prompt = """
            You are an academic OCR and scientific document reader analyzing "$fileName" (page $pageNumber).
            Transcribe ALL visible printed or handwritten text, headings, equations, and table entries accurately in their original language ($langHint).
            Preserve logical reading order (Arabic RTL paragraphs, English/scientific terms verbatim, math/chemical formulas cleanly, and tables row-by-row).
            If the page contains a scientific diagram, chart, graph, histology/microscopy slide, or anatomical/circuit figure (even with no labels), write a concise educational description starting with [DIAGRAM_DETECTED] describing the visible structures, stains, labels, and relationships.
            If the page is genuinely blank or a decorative divider with zero readable text and zero scientific figures, output exactly: [NO_TEXT_PAGE]
            Never return an empty response. Output clean plain text only without markdown code fences. Never invent unseen content.
        """.trimIndent()

        val effectiveTimeoutMs = timeoutMs.coerceAtLeast(22_000L)
        val boundedWidth = adaptiveWidthPx.coerceIn(960, 1440)
        val rawPrimaryJpeg = encodeBitmapForVisionJpeg(bitmap, maxWidthPx = boundedWidth, quality = 78)
        val primaryInlinePart = if (isValidJpegBytes(rawPrimaryJpeg)) {
            RestInlinePart(mimeType = "image/jpeg", bytes = rawPrimaryJpeg)
        } else {
            val pngBytes = encodeBitmapForVisionPng(bitmap, maxWidthPx = boundedWidth.coerceAtMost(1024))
            if (pngBytes.isEmpty()) {
                throw IllegalStateException("Failed to encode page bitmap for Vision OCR ($fileName p.$pageNumber).")
            }
            RestInlinePart(mimeType = "image/png", bytes = pngBytes)
        }
        val compactInlinePart by lazy {
            val jpeg = encodeBitmapForVisionJpeg(bitmap, maxWidthPx = 920, quality = 64)
            if (isValidJpegBytes(jpeg)) {
                RestInlinePart(mimeType = "image/jpeg", bytes = jpeg)
            } else {
                RestInlinePart(mimeType = "image/png", bytes = encodeBitmapForVisionPng(bitmap, maxWidthPx = 800))
            }
        }
        val pngFallbackPart by lazy {
            RestInlinePart(mimeType = "image/png", bytes = encodeBitmapForVisionPng(bitmap, maxWidthPx = 800))
        }
        val estInputTokens = TokenEstimator.estimateTextTokens(prompt) +
            TokenEstimator.estimateImageTokens(boundedWidth, ((bitmap.height.toFloat() / bitmap.width.coerceAtLeast(1)) * boundedWidth).toInt())
        val payloadHash = TokenEstimator.shortSha256("$fileName|p$pageNumber|${primaryInlinePart.bytes.size}|$isEscalationPass")

        fun parseOcrOutcome(raw: String, modelLabel: String): Pair<String, Boolean> {
            val cleaned = raw
                .replace(Regex("^```(?:markdown|text)?\\s*", RegexOption.IGNORE_CASE), "")
                .replace(Regex("```\\s*$"), "")
                .trim()
            if (cleaned.isBlank()) {
                throw GeminiEmptyResponseException(
                    GeminiResponseInspection(
                        modelId = modelLabel,
                        apiVersion = "",
                        httpStatus = 200,
                        candidateCount = 1,
                        finishReason = "STOP",
                        promptBlockReason = "",
                        blockedSafetyCategories = emptyList(),
                        visibleText = "",
                        thoughtPartCount = 0,
                        nonTextPartCount = 0,
                        hasContentObject = true,
                        isStreaming = false,
                        cause = GeminiEmptyResponseCause.NO_CONTENT_OR_PARTS
                    )
                )
            }
            if (cleaned.equals("[NO_TEXT_PAGE]", ignoreCase = true) ||
                cleaned.contains("[NO_TEXT_PAGE]", ignoreCase = true) && cleaned.length <= 40
            ) {
                val marker = if (language == AppLanguage.AR) {
                    "📄 صفحة بصرية أو فاصل بدون نص مطبوع (صفحة $pageNumber)"
                } else {
                    "📄 Visual or divider page with no printed text (Page $pageNumber)"
                }
                return marker to true
            }
            val hasDiagram = cleaned.contains("[DIAGRAM_DETECTED]", ignoreCase = true)
            val formatted = cleaned
                .replace(Regex("\\[DIAGRAM_DETECTED]\\s*", RegexOption.IGNORE_CASE), "📊 ")
                .trim()
            return formatted to hasDiagram
        }

        val providerKeys = resolveProviderApiKeys()
        val customApiKey = providerKeys.geminiKey.trim()
        val effectiveGeminiOcrModel = if (effectiveOcrModel.provider == AiProvider.GEMINI) {
            effectiveOcrModel
        } else {
            GeminiModelOption.GEMINI_3_8_FLASH
        }
        val effectiveGeminiSelectedModel = if (selectedModel.provider == AiProvider.GEMINI) {
            selectedModel
        } else {
            GeminiModelOption.GEMINI_3_8_FLASH
        }
        val ocrCandidates = GeminiThinkingConfigResolver.buildOcrCandidateModelIds(
            effectiveGeminiOcrModel,
            effectiveGeminiSelectedModel
        )
        var customKeyPrimaryError: Throwable? = null

        if (effectiveOcrModel.provider != AiProvider.GEMINI && providerKeys.hasKeyFor(effectiveOcrModel.provider)) {
            val extOcrCandidates = GeminiThinkingConfigResolver.buildOcrCandidateModelIds(effectiveOcrModel, selectedModel)
            val extRes = runCatching {
                withTimeout((effectiveTimeoutMs * 2L).coerceIn(58_000L, 95_000L)) {
                    ExternalAiProvidersClient.generateContent(
                        provider = effectiveOcrModel.provider,
                        rawApiKey = providerKeys.keyFor(effectiveOcrModel.provider),
                        modelCandidates = extOcrCandidates,
                        inlineParts = listOf(primaryInlinePart),
                        textPrompt = prompt,
                        expectJson = false,
                        readTimeoutMs = 24_000,
                        maxOutputTokens = 4096
                    )
                }
            }
            if (extRes.isSuccess) {
                val res = extRes.getOrThrow()
                val parsed = parseOcrOutcome(res.text, res.modelUsed)
                emitUsageValues(
                    modelId = res.modelUsed,
                    taskLabel = ocrTaskLabel,
                    prompt = res.usage.promptTokens,
                    output = res.usage.outputTokens,
                    total = res.usage.totalTokens,
                    usageMetadataAvailable = res.usage.usageMetadataAvailable,
                    durationMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L),
                    estimatedInputTokens = estInputTokens,
                    finishReason = res.usage.finishReason,
                    status = "SUCCESS",
                    thinkingConfigLabel = "DEFAULT",
                    transport = effectiveOcrModel.provider.transportTag,
                    payloadHash = payloadHash,
                    auditContext = auditContext,
                    requestedModelId = res.requestedModelId,
                    wasFallback = res.wasFallback,
                    wasRouted = res.wasRouted,
                    routingNote = res.routingNote
                )
                return@withContext parsed
            } else {
                val err = extRes.exceptionOrNull()!!
                if (err is CancellationException && err !is TimeoutCancellationException) throw err
                customKeyPrimaryError = err
                Log.w(AI_TAG, "${effectiveOcrModel.provider.shortBadge} Vision OCR failed for $fileName p.$pageNumber; checking Gemini Vision fallback", err)
                if (customApiKey.isEmpty() && !com.example.core.isFirebaseAppCheckReadyForFallback()) {
                    throw err
                }
            }
        }

        val ocrTotalBudgetMs = (effectiveTimeoutMs * 2L).coerceIn(45_000L, 65_000L)
        val ocrDeadlineMs = startedMs + ocrTotalBudgetMs
        fun remainingOcrBudgetMs(): Long = (ocrDeadlineMs - System.currentTimeMillis()).coerceAtLeast(0L)

        if (customApiKey.isNotEmpty()) {
            val perRequestReadTimeout = 30_000
            val primaryOcrBudgetMs = remainingOcrBudgetMs().coerceAtLeast(20_000L)
            var firstError: Throwable? = null
            try {
                val res = withTimeout(primaryOcrBudgetMs + 4_000L) {
                    GeminiDirectRestClient.generateContent(
                        apiKey = customApiKey,
                        modelCandidates = ocrCandidates,
                        inlineParts = listOf(primaryInlinePart),
                        textPrompt = prompt,
                        responseSchemaKey = null,
                        readTimeoutMs = perRequestReadTimeout,
                        maxOutputTokens = 4096,
                        thinkingBudget = resolvedThinking.thinkingBudget,
                        maxCascadeModels = MAX_CASCADE_CANDIDATES,
                        totalBudgetMs = primaryOcrBudgetMs,
                        taskLabel = ocrTaskLabel,
                        onAttemptFailed = { failedModel, statusCode, errMsg ->
                            val extractedCause = Regex("""cause=([A-Z0-9_]+)""").find(errMsg)?.groupValues?.getOrNull(1)
                            emitUsageValues(
                                modelId = failedModel,
                                taskLabel = ocrTaskLabel,
                                prompt = 0,
                                output = 0,
                                total = 0,
                                usageMetadataAvailable = false,
                                durationMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L),
                                retried = false,
                                retryReason = extractedCause ?: statusCode?.let { "HTTP $it" } ?: "OcrError",
                                estimatedInputTokens = estInputTokens,
                                status = "FAILED",
                                errorMessage = errMsg,
                                thinkingConfigLabel = resolvedThinking.label,
                                transport = "DIRECT_REST",
                                payloadHash = payloadHash,
                                auditContext = auditContext
                            )
                        }
                    )
                }
                val parsed = parseOcrOutcome(res.text, res.modelUsed)
                emitUsageValues(
                    modelId = res.modelUsed,
                    taskLabel = ocrTaskLabel,
                    prompt = res.usage.promptTokens,
                    output = res.usage.outputTokens,
                    total = res.usage.totalTokens,
                    usageMetadataAvailable = res.usage.usageMetadataAvailable,
                    durationMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L),
                    thoughtsTokens = res.usage.thoughtsTokens,
                    cachedContentTokens = res.usage.cachedContentTokens,
                    estimatedInputTokens = estInputTokens,
                    finishReason = res.usage.finishReason,
                    status = "SUCCESS",
                    thinkingConfigLabel = GeminiThinkingConfigResolver.resolve(res.modelUsed, ocrTaskProfile).label,
                    transport = "DIRECT_REST",
                    payloadHash = payloadHash,
                    auditContext = auditContext,
                    requestedModelId = res.requestedModelId,
                    wasFallback = res.wasFallback,
                    wasRouted = res.wasRouted,
                    routingNote = res.routingNote
                )
                return@withContext parsed
            } catch (e: CancellationException) {
                if (e !is TimeoutCancellationException) throw e
                firstError = e
                Log.w(AI_TAG, "Custom API Vision OCR timed out for $fileName p.$pageNumber; checking compact image retry", e)
            } catch (e: GeminiApiHttpException) {
                val isBadKey = e.statusCode == 401 || e.statusCode == 403 ||
                    e.message.contains("API key not valid", ignoreCase = true) ||
                    e.message.contains("API_KEY_INVALID", ignoreCase = true)
                if (isBadKey) {
                    Log.e(AI_TAG, "Custom API Vision OCR auth error (${e.statusCode}) for $fileName p.$pageNumber", e)
                    throw e
                }
                firstError = e
                Log.w(AI_TAG, "Custom API Vision OCR HTTP ${e.statusCode} for $fileName p.$pageNumber; checking compact image retry", e)
            } catch (e: Exception) {
                if (e is java.net.UnknownHostException || e is java.net.ConnectException || !isOnlineProvider()) {
                    throw e
                }
                firstError = e
                Log.w(AI_TAG, "Custom API Vision OCR failed for $fileName p.$pageNumber; checking compact image retry", e)
            }
            customKeyPrimaryError = firstError

            if (!isOnlineProvider()) throw firstError
            val firstHttpCode = (firstError as? GeminiApiHttpException)?.statusCode
            val isDeterministicBlock = (firstError as? GeminiEmptyResponseException)
                ?.inspection?.cause?.isDeterministicContentBlock == true
            val retryPart = if (firstHttpCode == 400 && primaryInlinePart.mimeType == "image/jpeg") {
                if (pngFallbackPart.bytes.isNotEmpty()) pngFallbackPart else compactInlinePart
            } else {
                compactInlinePart
            }
            val compactOcrBudgetMs = remainingOcrBudgetMs()
            val canCompactOcrRetry = !isDeterministicBlock &&
                compactOcrBudgetMs >= 14_000L &&
                retryPart.bytes.isNotEmpty() &&
                firstHttpCode != 429 &&
                firstHttpCode != 401 &&
                firstHttpCode != 403 &&
                !(firstHttpCode == 400 && primaryInlinePart.mimeType != "image/jpeg")
            val compactParsed = if (canCompactOcrRetry) {
                try {
                    val refreshedOcrCandidates = GeminiThinkingConfigResolver.buildOcrCandidateModelIds(effectiveGeminiOcrModel, effectiveGeminiSelectedModel)
                    val compactRes = withTimeout(compactOcrBudgetMs + 3_000L) {
                        GeminiDirectRestClient.generateContent(
                            apiKey = customApiKey,
                            modelCandidates = refreshedOcrCandidates,
                            inlineParts = listOf(retryPart),
                            textPrompt = prompt,
                            responseSchemaKey = null,
                            readTimeoutMs = compactOcrBudgetMs.toInt().coerceIn(14_000, 26_000),
                            maxOutputTokens = 4096,
                            thinkingBudget = null,
                            maxCascadeModels = 2,
                            totalBudgetMs = compactOcrBudgetMs,
                            taskLabel = "$ocrTaskLabel:Compact"
                        )
                    }
                    val parsed = parseOcrOutcome(compactRes.text, compactRes.modelUsed)
                    emitUsageValues(
                        modelId = compactRes.modelUsed,
                        taskLabel = ocrTaskLabel,
                        prompt = compactRes.usage.promptTokens,
                        output = compactRes.usage.outputTokens,
                        total = compactRes.usage.totalTokens,
                        usageMetadataAvailable = compactRes.usage.usageMetadataAvailable,
                        durationMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L),
                        retried = true,
                        retryReason = if (retryPart.mimeType == "image/png") "PngRescueRetry" else "CompactJpegRetry",
                        thoughtsTokens = compactRes.usage.thoughtsTokens,
                        cachedContentTokens = compactRes.usage.cachedContentTokens,
                        estimatedInputTokens = estInputTokens,
                        finishReason = compactRes.usage.finishReason,
                        status = "SUCCESS",
                        thinkingConfigLabel = GeminiThinkingConfigResolver.resolve(compactRes.modelUsed, ocrTaskProfile).label,
                        transport = "DIRECT_REST",
                        retryAttempt = 1,
                        payloadHash = payloadHash,
                        auditContext = auditContext,
                        requestedModelId = compactRes.requestedModelId,
                        wasFallback = compactRes.wasFallback,
                        wasRouted = compactRes.wasRouted,
                        routingNote = compactRes.routingNote
                    )
                    parsed
                } catch (e: CancellationException) {
                    if (e !is TimeoutCancellationException) throw e
                    null
                } catch (e: Exception) {
                    customKeyPrimaryError = e
                    Log.w(AI_TAG, "Custom API Vision OCR compact/PNG retry failed for $fileName p.$pageNumber", e)
                    null
                }
            } else null
            if (compactParsed != null) {
                return@withContext compactParsed
            }
            if (!com.example.core.isFirebaseAppCheckReadyForFallback()) {
                throw customKeyPrimaryError
            }
        }

        // Firebase AI Logic SDK OCR cascade (strictly bounded to MAX_CASCADE_CANDIDATES within unified budget)
        var lastError: Throwable? = customKeyPrimaryError
        for ((idx, ocrModelId) in ocrCandidates.take(MAX_CASCADE_CANDIDATES).withIndex()) {
            if (!isOnlineProvider()) {
                lastError = java.io.IOException("Connection lost during Vision OCR.")
                break
            }
            val sdkOcrBudgetMs = remainingOcrBudgetMs()
            if (idx > 0 && sdkOcrBudgetMs < 10_000L) break
            val payloadPart = if (idx == 0) primaryInlinePart else compactInlinePart
            if (payloadPart.bytes.isEmpty()) continue
            val attemptTimeout = sdkOcrBudgetMs
                .coerceAtLeast(12_000L)
                .coerceAtMost(if (idx == 0) effectiveTimeoutMs else FALLBACK_TIMEOUT_MS)
            var retriedWithoutThinking = false
            while (true) {
                val attemptStart = System.currentTimeMillis()
                val candidateThinking = GeminiThinkingConfigResolver.resolve(ocrModelId, ocrTaskProfile)
                val ocrModel = getGeneralModel(ocrModelId, ocrTaskProfile, maxOutputTokensLimit = 4096)
                try {
                    val response = withTimeout(attemptTimeout) {
                        ocrModel.generateContent(
                            content {
                                inlineData(payloadPart.bytes, payloadPart.mimeType)
                                text(prompt)
                            }
                        )
                    }
                    val rawSdkText = response.text.orEmpty()
                    if (rawSdkText.isBlank()) {
                        val sdkFinish = response.candidates.firstOrNull()?.finishReason?.name.orEmpty()
                        val sdkBlock = response.promptFeedback?.blockReason?.name.orEmpty()
                        val sdkCause = when {
                            sdkBlock.isNotBlank() && !sdkBlock.equals("BLOCK_REASON_UNSPECIFIED", ignoreCase = true) ->
                                GeminiEmptyResponseCause.PROMPT_SAFETY_BLOCKED
                            sdkFinish.contains("SAFETY", ignoreCase = true) ||
                                sdkFinish.contains("PROHIBITED", ignoreCase = true) ||
                                sdkFinish.contains("BLOCKLIST", ignoreCase = true) ->
                                GeminiEmptyResponseCause.CANDIDATE_SAFETY_BLOCKED
                            sdkFinish.contains("RECITATION", ignoreCase = true) ->
                                GeminiEmptyResponseCause.RECITATION_BLOCKED
                            sdkFinish.contains("MAX_TOKENS", ignoreCase = true) ->
                                GeminiEmptyResponseCause.MAX_TOKENS_EMPTY
                            response.candidates.isEmpty() -> GeminiEmptyResponseCause.EMPTY_CANDIDATES
                            else -> GeminiEmptyResponseCause.NO_CONTENT_OR_PARTS
                        }
                        throw GeminiEmptyResponseException(
                            GeminiResponseInspection(
                                modelId = ocrModelId,
                                apiVersion = "firebase-sdk",
                                httpStatus = 200,
                                candidateCount = response.candidates.size,
                                finishReason = sdkFinish,
                                promptBlockReason = sdkBlock,
                                blockedSafetyCategories = emptyList(),
                                visibleText = "",
                                thoughtPartCount = 0,
                                nonTextPartCount = 0,
                                hasContentObject = response.candidates.isNotEmpty(),
                                isStreaming = false,
                                retryCount = idx,
                                cause = sdkCause
                            )
                        )
                    }
                    val parsed = parseOcrOutcome(rawSdkText, ocrModelId)
                    AiFallbackPolicy.markModelHealthy(ocrModelId)
                    emitUsage(
                        modelId = ocrModelId,
                        taskLabel = ocrTaskLabel,
                        meta = response.usageMetadata,
                        durationMs = (System.currentTimeMillis() - attemptStart).coerceAtLeast(1L),
                        retried = idx > 0 || retriedWithoutThinking,
                        retryReason = when {
                            retriedWithoutThinking -> "ThinkingOmittedRetry"
                            idx > 0 -> "ModelFallback"
                            else -> ""
                        },
                        estimatedInputTokens = estInputTokens,
                        finishReason = response.candidates.firstOrNull()?.finishReason?.name.orEmpty(),
                        status = "SUCCESS",
                        thinkingConfigLabel = candidateThinking.label,
                        transport = "FIREBASE_SDK",
                        retryAttempt = idx + if (retriedWithoutThinking) 1 else 0,
                        payloadHash = payloadHash,
                        auditContext = auditContext
                    )
                    return@withContext parsed
                } catch (e: CancellationException) {
                    if (e !is TimeoutCancellationException) throw e
                    lastError = e
                    emitUsage(
                        modelId = ocrModelId,
                        taskLabel = ocrTaskLabel,
                        meta = null,
                        durationMs = (System.currentTimeMillis() - attemptStart).coerceAtLeast(1L),
                        retried = idx > 0,
                        retryReason = "Timeout",
                        estimatedInputTokens = estInputTokens,
                        status = "FAILED",
                        errorMessage = "OCR timeout",
                        thinkingConfigLabel = candidateThinking.label,
                        transport = "FIREBASE_SDK",
                        retryAttempt = idx,
                        payloadHash = payloadHash,
                        auditContext = auditContext
                    )
                    break
                } catch (e: Exception) {
                    val errCat = AiRequestRetryPolicy.classifyError(e)
                    if (!retriedWithoutThinking &&
                        candidateThinking.thinkingBudget != null &&
                        errCat == AiErrorCategory.INVALID_REQUEST &&
                        GeminiThinkingConfigResolver.isThinkingConfigRejection(e.message.orEmpty())
                    ) {
                        GeminiThinkingConfigResolver.markModelRejectedThinkingBudget(ocrModelId)
                        retriedWithoutThinking = true
                        Log.w(AI_TAG, "Firebase SDK Vision OCR HTTP 400 with thinkingBudget on $ocrModelId; retrying immediately without thinkingConfig")
                        continue
                    }
                    // When the user configured a custom API key, keep the real custom-API error instead of
                    // overwriting it with a Firebase App Check failure on direct-APK / Huawei devices.
                    lastError = if (customKeyPrimaryError != null && StudyErrorFormatter.isAuthOrAppCheckError(e)) {
                        customKeyPrimaryError
                    } else {
                        e
                    }
                    Log.w(AI_TAG, "Vision OCR failed on $ocrModelId for $fileName p.$pageNumber: ${e.message}")
                    emitUsage(
                        modelId = ocrModelId,
                        taskLabel = ocrTaskLabel,
                        meta = null,
                        durationMs = (System.currentTimeMillis() - attemptStart).coerceAtLeast(1L),
                        retried = idx > 0,
                        retryReason = e.javaClass.simpleName,
                        estimatedInputTokens = estInputTokens,
                        status = "FAILED",
                        errorMessage = e.message.orEmpty(),
                        thinkingConfigLabel = candidateThinking.label,
                        transport = "FIREBASE_SDK",
                        retryAttempt = idx,
                        payloadHash = payloadHash,
                        auditContext = auditContext
                    )
                    if (StudyErrorFormatter.isAuthOrAppCheckError(e)) {
                        com.example.core.markAppCheckFallbackRejected()
                        throw lastError ?: e
                    }
                    if (errCat == AiErrorCategory.NETWORK_ERROR) {
                        throw lastError ?: e
                    }
                    val isQuota = StudyErrorFormatter.isQuotaExhaustedError(e)
                    val isUnavailable = StudyErrorFormatter.isModelUnavailableOrNotFoundError(e)
                    if (isQuota || isUnavailable) {
                        AiFallbackPolicy.markModelExhausted(
                            modelId = ocrModelId,
                            errorMessage = e.message.orEmpty(),
                            isDailyOrUnavailable = isUnavailable,
                            isUnavailable404 = isUnavailable
                        )
                    }
                    break
                }
            }
        }
        throw lastError ?: IllegalStateException("Vision OCR failed for $fileName p.$pageNumber")
    }

    private fun isValidJpegBytes(bytes: ByteArray): Boolean =
        bytes.size >= 100 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()

    private fun encodeBitmapForVisionJpeg(
        bitmap: Bitmap,
        maxWidthPx: Int,
        quality: Int
    ): ByteArray {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return ByteArray(0)
        val maxHeightPx = (maxWidthPx * 1.75f).toInt().coerceAtLeast(maxWidthPx)
        var working = bitmap
        var scaledTemp: Bitmap? = null
        if (bitmap.width > maxWidthPx || bitmap.height > maxHeightPx) {
            val scale = minOf(
                maxWidthPx.toFloat() / bitmap.width.coerceAtLeast(1).toFloat(),
                maxHeightPx.toFloat() / bitmap.height.coerceAtLeast(1).toFloat()
            )
            val targetW = (bitmap.width * scale).toInt().coerceAtLeast(1)
            val targetH = (bitmap.height * scale).toInt().coerceAtLeast(1)
            scaledTemp = runCatching { Bitmap.createScaledBitmap(bitmap, targetW, targetH, true) }.getOrNull()
            if (scaledTemp != null) working = scaledTemp
        }

        // Normalize to opaque white-backed ARGB_8888 so RGB_565 / HARDWARE / alpha bitmaps always
        // produce standards-compliant JPEG streams across all Android & Huawei/EMUI encoders.
        var flattenedTemp: Bitmap? = null
        if (working.hasAlpha() || working.config != Bitmap.Config.ARGB_8888) {
            flattenedTemp = runCatching {
                val outBmp = Bitmap.createBitmap(working.width, working.height, Bitmap.Config.ARGB_8888)
                val canvas = android.graphics.Canvas(outBmp)
                canvas.drawColor(android.graphics.Color.WHITE)
                canvas.drawBitmap(working, 0f, 0f, null)
                outBmp
            }.getOrNull()
            if (flattenedTemp != null) working = flattenedTemp
        }

        return try {
            ByteArrayOutputStream().use { out ->
                val ok = working.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(40, 95), out)
                if (ok) out.toByteArray() else ByteArray(0)
            }
        } catch (_: Exception) {
            ByteArray(0)
        } finally {
            if (flattenedTemp != null && !flattenedTemp.isRecycled) flattenedTemp.recycle()
            if (scaledTemp != null && scaledTemp !== bitmap && !scaledTemp.isRecycled) {
                scaledTemp.recycle()
            }
        }
    }

    private fun encodeBitmapForVisionPng(
        bitmap: Bitmap,
        maxWidthPx: Int
    ): ByteArray {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return ByteArray(0)
        val maxHeightPx = (maxWidthPx * 1.75f).toInt().coerceAtLeast(maxWidthPx)
        var working = bitmap
        var scaledTemp: Bitmap? = null
        if (bitmap.width > maxWidthPx || bitmap.height > maxHeightPx) {
            val scale = minOf(
                maxWidthPx.toFloat() / bitmap.width.coerceAtLeast(1).toFloat(),
                maxHeightPx.toFloat() / bitmap.height.coerceAtLeast(1).toFloat()
            )
            val targetW = (bitmap.width * scale).toInt().coerceAtLeast(1)
            val targetH = (bitmap.height * scale).toInt().coerceAtLeast(1)
            scaledTemp = runCatching { Bitmap.createScaledBitmap(bitmap, targetW, targetH, true) }.getOrNull()
            if (scaledTemp != null) working = scaledTemp
        }
        var flattenedTemp: Bitmap? = null
        if (working.hasAlpha() || working.config != Bitmap.Config.ARGB_8888) {
            flattenedTemp = runCatching {
                val outBmp = Bitmap.createBitmap(working.width, working.height, Bitmap.Config.ARGB_8888)
                val canvas = android.graphics.Canvas(outBmp)
                canvas.drawColor(android.graphics.Color.WHITE)
                canvas.drawBitmap(working, 0f, 0f, null)
                outBmp
            }.getOrNull()
            if (flattenedTemp != null) working = flattenedTemp
        }
        return try {
            ByteArrayOutputStream().use { out ->
                val ok = working.compress(Bitmap.CompressFormat.PNG, 100, out)
                if (ok) out.toByteArray() else ByteArray(0)
            }
        } catch (_: Exception) {
            ByteArray(0)
        } finally {
            if (flattenedTemp != null && !flattenedTemp.isRecycled) flattenedTemp.recycle()
            if (scaledTemp != null && scaledTemp !== bitmap && !scaledTemp.isRecycled) {
                scaledTemp.recycle()
            }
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
            "Analyze and visually model specifically: \"$focusTopic\"."
        } else {
            "Select the single most spatial, structural, or mechanistic concept in the material (e.g., cell/organelle architecture, anatomical organ/pathway, 3D molecular geometry, electromagnetic/force field, or 3D geometric solid) and design an adaptive visual model."
        }

        val prompt = """
            You are a senior scientific 3D visualization architect and university professor teaching "$subjectTitle".
            ${languagePrompt(language)}
            $focusClause

            ADAPTIVE 3D PEDAGOGICAL RULES (MANDATORY):
            1. DECIDE IF 3D TRULY ADDS VALUE FIRST:
               - Choose `recommendedModality = "MODEL_3D"` ONLY when depth, spatial arrangement, internal cross-section layers, 3D molecular angles, anatomical chambers, or 3D fields genuinely help the student understand better than a 2D sketch.
               - If the requested topic is purely a 2D graph, table, timeline, abstract definition, or algebraic derivation where 3D adds no value: set `recommendedModality = "DIAGRAM_2D"`, explain honestly in `modalityRationale`, populate `fallback2DStrokes` with 4 to 9 crisp SVG paths (0..1000 x 0..600 using M/L/Q/C/Z), and still include 3 to 5 clear conceptual nodes.
            2. NEVER REPEAT GENERIC CYLINDERS/BOXES FOR DIFFERENT CONCEPTS:
               Select domain-authentic shapes matching the real scientific domain:
               - BIOLOGY: `CELL_MEMBRANE` (translucent outer bilayer shell, layer=OUTER_SHELL, opacity=0.35), `NUCLEUS`, `MITOCHONDRION` (with cristae), `HELIX` (double helix DNA/RNA), `VESSEL_TUBE`, `ELLIPSOID`.
               - ANATOMY: `ORGAN_CHAMBER` (cutaway chambers, layer=OUTER_SHELL), `VESSEL_TUBE` (arteries/veins/airways/axons), `TISSUE_LAYER` (stacked layers), `NUCLEUS`, `SPHERE`.
               - CHEMISTRY: `ATOM_SPHERE` (arranged in real tetrahedral/planar/linear 3D bond geometry!), `ORBITAL_LOBE`, with connections using `style = "CHEMICAL_BOND"` and accurate `bondOrder` (1, 2, or 3).
               - PHYSICS: `VECTOR_ARROW` (force/velocity/field vectors), `FIELD_LINES` (magnetic/electric flux loops), `WAVE_SURFACE` (transverse wave), `SPRING_COIL`, with `style = "FORCE_VECTOR"`.
               - ENGINEERING_GEOMETRY: `PRISM`, `PYRAMID`, `CONE`, `TORUS`, `CUBOID`, `CYLINDER`, `SPHERE`.
            3. HONEST SCIENTIFIC FIDELITY:
               - Set `fidelityLevel = "SCIENTIFIC_STRUCTURAL"` only when spatial topology/geometry reflects real structure (e.g., tetrahedral CH4, DNA helix, cell cross-section, 3D force vectors, geometric solid).
               - Otherwise set `fidelityLevel = "SCHEMATIC_APPROXIMATION"` and write a clear, honest 1-sentence `fidelityDisclaimer` so a simplified teaching approximation is NEVER presented as exact anatomical or physical reality.
            4. LAYERS, CUTAWAY & PURPOSEFUL MOTION:
               - Place enclosing membranes/organs/outer casings on `layer = "OUTER_SHELL"` (radius 0.42..0.52, opacity 0.30..0.42) and internal structures on `layer = "INTERNAL"` positioned cleanly inside/around so the student's Cross-Section Cutaway slider reveals the interior smoothly!
               - Assign `motionType` (`PULSE`, `OSCILLATE`, `ORBIT`, `FLOW`, `ROTATE`) ONLY where motion teaches a real mechanism (e.g., heartbeat contraction, ion/blood flow, wave oscillation, electron orbit), and explain it in `motionDescription`.
            5. EDUCATIONAL WRITING QUALITY:
               - Write `overview`, `educationalObjective`, node `explanation`, and step `narration` in natural, clear university professor prose — NEVER output JSON keys, tool names, or internal instructions.
               - Cite exact `fileName` and 1-based `pageNumber` grounded in the uploaded material.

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
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_8_FLASH,
        lazyPageSnapshots: (suspend () -> List<PdfPageSnapshot>)? = null,
        customMemoryPromptBlock: String = ""
    ): Flow<String> {
        val sources = formatOptionalSources(chunks, pdfSources)
        val langInstruction = languagePrompt(language)
        val citationFormat = if (language == AppLanguage.AR) {
            "[اسم الملف - صفحة X | \"اقتباس حرفي قصير من الصفحة\"]"
        } else {
            "[fileName - p. X | \"short exact quote from the page\"]"
        }

        val modeDirective = when (mode) {
            StudyMode.EXPLAIN -> """
                Deliver a deeply intuitive, crystal-clear university-professor explanation that makes the student truly UNDERSTAND what every concept means and WHY it happens — NEVER give a dry literal translation of the slides!
                Walk through the material in STRICT ascending page order using clean, scannable Markdown:
                - For each page or core concept, open with `### 📄 Page X — [Clear Concept Title]` (or `### 📄 صفحة X — [عنوان واضح للفكرة]` in Arabic).
                - **What It Actually Means:** Explain the core idea in plain, natural language before diving into details.
                - **Why & How It Happens (Cause → Mechanism → Result):** Never state a fact without explaining WHY it occurs and HOW each step triggers the next (with standalone ${'$'}${'$'} ... ${'$'}${'$'} equations where relevant).
                - **Concrete Example / Analogy:** Anchor abstract ideas with a memorable real-life or clinical/practical example.
                - **Key Takeaway:** Crisp 2–3 bullet summary of the main point and common misconceptions.
                Keep paragraphs short (2–3 sentences max), use bold bullet lead-ins, and preserve exact English scientific terms in parentheses.
            """.trimIndent()
            StudyMode.SUMMARY -> """
                Create a complete, high-signal Smart Academic Summary organized by logical chapters/themes using clean `##` headings:
                - Start with a concise Executive Overview (2–3 sentences).
                - Cover EVERY major topic in the provided material in strict page order using tight, well-organized bullet points and key definitions.
                - Preserve ALL critical facts, numerical thresholds, laws, and equations (on standalone ${'$'}${'$'} ... ${'$'}${'$'} lines) without filler.
                - End with a short Exam-Ready Key Takeaways section.
            """.trimIndent()
            StudyMode.SIMPLIFIED -> """
                Explain every key concept from scratch in clear, connected human language using relatable real-life analogies — never translate literally. Explain WHY each mechanism behaves the way it does, define every specialized term before using it, link the simple intuition back to the precise scientific principle, and finish with a brief recap.
            """.trimIndent()
            StudyMode.DETAILED -> """
                Deliver a deep, comprehension-first university study guide in STRICT ascending page order — NEVER a literal translation or unformatted wall of text!
                For EVERY page/major concept, structure cleanly with:
                - `### 📄 Page X — [Concept Title]` (or `### 📄 صفحة X — [عنوان الفكرة]` in Arabic)
                - **Core Idea (What is this really saying?)** — clear intuitive meaning.
                - **Why & How (Causal Mechanism Step-by-Step)** — explain the exact reason WHY each phenomenon/step happens and HOW cause leads to effect.
                - **Intuitive Example / Clinical or Practical Link** — make the concept unforgettable.
                - **Equations, Tables & Bilingual Terms** — standalone ${'$'}${'$'} ... ${'$'}${'$'} equations explaining every symbol, plus exact Arabic/English terminology.
                - **Exam Edge & Key Takeaway** — highlight subtle distinctions and common misconceptions.
            """.trimIndent()
            StudyMode.EXAM_REVIEW -> """
                Create a complete, high-yield Pre-Exam Intensive Review:
                ## 1. Core Facts, Laws & Values
                ## 2. Subtle Exam Distinctions & Common Traps
                ## 3. High-Probability Exam Questions with Clear Model Reasoning
            """.trimIndent()
            else -> "Provide a comprehensive, clearly structured, comprehension-first academic study guide."
        }

        val customMemorySection = if (customMemoryPromptBlock.isNotBlank()) {
            "\n$customMemoryPromptBlock\n"
        } else ""

        val prompt = """
            Subject: $subjectTitle
            Scope: $scopeLabel
            $langInstruction

            Task:
            $modeDirective
            $customMemorySection
            COMPLETENESS & GROUNDING RULES (MANDATORY):
            - Deliver a COMPLETE, self-contained academic response from opening to closing takeaway — NEVER stop after an introduction or 1–2 lines.
            - Read and explain the attached study documents, page images, and excerpts directly (text, tables, equations, figures).
            - Immediately after each key statement or paragraph grounded in the material, cite its exact source inline using $citationFormat (using the exact fileName, 1-based page number, and a short 4-10 word verbatim quote from that page so the PDF viewer can highlight the exact line).
            - Never invent information not present in the student's uploaded material.

            $sources
        """.trimIndent()

        return flow {
            var latest = ""
            streamWithResilientFallback(
                selectedModel = selectedModel,
                pdfSources = pdfSources,
                pageSnapshots = pageSnapshots,
                textPrompt = prompt,
                taskLabel = mode.key,
                lazyPageSnapshots = lazyPageSnapshots
            ).collect { partial ->
                latest = partial
                emit(partial)
            }
            if (latest.isNotBlank()) {
                val qc = withContext(Dispatchers.Default) {
                    LanguageQualityControlEngine.reviewLocally(
                        rawText = latest,
                        preferredLanguage = language
                    )
                }
                if (qc.displayedText.isNotBlank() && qc.displayedText != latest) {
                    emit(qc.displayedText)
                }
            }
        }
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

            MOTION EXPLAINER MODE — REQUIRED:
            In addition to the existing chalkboard content, generate a "motionScenes"
            array for every slide. This is a cinematic educational explainer, not a
            static PowerPoint slide.

            Visual style must closely follow a high-quality educational science reel:
            - Deep navy/near-black background.
            - Very subtle stars/particles, never visually noisy.
            - One large central scientific illustration.
            - Bright orange/cyan/yellow/green accents.
            - Short labels around the illustration.
            - One or two important terms highlighted in compact colored capsules.
            - Captions appear as short readable phrases, not long paragraphs.
            - Use visual changes to explain the mechanism, not decorative movement.

            Generate 3 to 6 motionScenes per slide when the content supports it.
            Each scene must include:
            - id
            - title
            - caption
            - narration
            - visualKind
            - highlightText
            - startFraction
            - endFraction
            - callouts

            visualKind must be selected from:
            THYROID, KIDNEY, HEART, LUNGS, BRAIN, MOLECULE, CELL, GENERIC.

            Choose the visualKind that genuinely matches the source material.
            Never use a thyroid illustration for unrelated topics.
            If the topic is not represented by a supported illustration, use GENERIC.

            The startFraction/endFraction values must divide the spokenScript timeline
            into ordered, non-overlapping intervals covering 0.0 to 1.0.
            The narration in all scenes must follow the same order and meaning as
            spokenScript. Do not invent extra scientific facts.

            callouts must contain no more than 5 short labels per scene.
            Coordinates are normalized from 0.0 to 1.0.
            Keep labels away from the central illustration and avoid overlaps.

            Captions must be concise and synchronized with the spoken narration.
            Preserve scientific terms in English when appropriate.
            Keep Arabic captions natural and correctly written.

            The existing boardItems, canvasScene, checkpointQuestion, fileName,
            and pageNumber fields remain required and must continue to be generated.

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

            MANDATORY SOLVING & MATHEMATICAL NOTATION RULES:
            1. NEVER return only the final answer! Always teach step by step with crystal-clear reasoning.
            2. STRICT SYMBOLIC MATH ONLY: Never write equations or formulas using verbal words like "equals", "plus", "minus", "times", "multiplied by", "divided by", "squared", "cubed", or "square root of". ALWAYS use real mathematical symbols (=, +, −, ×, ÷, ², ³, √, ≤, ≥, ≠, ±, →, ⇌) or structured LaTeX (\frac{numerator}{denominator}, \sqrt{expression}, x^{2}, H_{2}SO_{4}, \begin{pmatrix} a & b \\ c & d \end{pmatrix}).
            3. 'recognizedProblem': Accurately transcribe the complete problem using true mathematical and chemical notation (e.g. "2x + 1 = 0" or "\frac{x^2 + 2x + 1}{x + 1} = x + 1", never verbal words).
            4. 'conceptSummary': Explain the core scientific/mathematical concept behind this problem in 2 concise sentences.
            5. 'keyFormula': Write the main formula, law, or chemical equation cleanly using real mathematical notation or LaTeX (\frac{a}{b}, \sqrt{x^2 + y^2}, a^2 + b^2 = c^2, H_2SO_4, Na^+ + Cl^- \rightarrow NaCl).
            6. 'steps': Provide 3 to 7 numbered, logical solution steps. Each step has a crisp 'title', the clean symbolic 'equation' or transformation (pure math/chemistry symbols or LaTeX, LTR-ready), and clear 'reasoning' explaining WHY that step is taken.
            7. 'finalAnswer': State the exact final answer clearly with proper mathematical notation and units.
            8. 'alternativeMethod': Provide a useful alternative method, shortcut, or verification check.
            9. 'diagramScene': Whenever helpful (geometry, graphs, physics vectors, circuits, reactions, biology pathways), include 3 to 7 clean normalized [0.10..0.90] vector drawing primitives (AXES, CURVE, ARROW, TRIANGLE, CIRCLE, RECT, LINE, LABEL) illustrating the problem setup! If purely textual with no visual diagram needed, return primitives = [].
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

            Explain clearly, intuitively, and concisely using real mathematical symbols (=, +, −, ×, ÷, ², ³, √) and LaTeX (\frac{a}{b}, \sqrt{...}) — NEVER write verbal operator words like "equals" or "plus". Check understanding gently if helpful.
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
        teachingStyle: TutorTeachingStyle = TutorTeachingStyle.SIMPLE,
        subjectMemoryContext: String = "",
        earlierConversationSummary: String = "",
        customMemoryPromptBlock: String = ""
    ): Flow<String> {
        val sources = formatOptionalSources(retrievedChunks, pdfSources)
        val hasSourcePdf = pdfSources.isNotEmpty()
        val citationFmt = if (language == AppLanguage.AR) {
            "[اسم الملف - صفحة X | \"اقتباس حرفي قصير\"]"
        } else {
            "[fileName - p. X | \"short exact quote\"]"
        }
        val externalTag = if (language == AppLanguage.AR) {
            "[توضيح علمي إضافي خارج الملفات]"
        } else {
            "[Supplementary External Scientific Context]"
        }
        val historyBlock = buildString {
            if (earlierConversationSummary.isNotBlank()) {
                appendLine(earlierConversationSummary)
            }
            recentHistory.takeLast(3).forEach { msg ->
                appendLine("${if (msg.senderRole == "USER") "Student" else "Tutor"}: ${msg.content.take(260)}")
            }
        }.trim()
        val memoryBlock = if (subjectMemoryContext.isNotBlank()) {
            "\nSUBJECT MEMORY (RELEVANT SLICE):\n$subjectMemoryContext\n"
        } else ""
        val customMemoryBlock = if (customMemoryPromptBlock.isNotBlank()) {
            "\n$customMemoryPromptBlock\n"
        } else ""
        val snippetBlock = if (!selectedSnippet.isNullOrBlank()) {
            "\nSELECTED EXCERPT:\n\"${selectedSnippet.take(600)}\"\n"
        } else ""
        val scopeNote = if (!scopeFileName.isNullOrBlank()) {
            "Scoped to file: $scopeFileName."
        } else {
            "Scoped across all uploaded files."
        }

        val prompt = """
            University tutor for "$subjectTitle". ${languagePrompt(language)}
            $scopeNote Style: ${teachingStyle.promptDirective}
            EVIDENCE-FIRST RULES (MANDATORY):
            1. Treat the retrieved SOURCE excerpts as the primary authority for claims about this course. Do not assume a fact is in the uploaded files merely because it is scientifically familiar.
            2. Before answering, identify which excerpt(s) directly support each important course-specific claim. If the excerpts do not contain enough evidence, say clearly: "لم أجد هذه المعلومة بوضوح في المقاطع المسترجعة من ملفاتك" (or the equivalent in the selected language).
            3. Never invent a file name, page number, quotation, definition, number, or citation. Cite only a file/page explicitly shown in a SOURCE header. A citation must support the sentence immediately before it.
            4. Distinguish three things: (a) what the uploaded material says, (b) a plain-language explanation/inference based on it, and (c) supplementary scientific knowledge not stated in the material. Label (c) as $externalTag and never present it as course content.
            5. If sources disagree, explain the discrepancy and cite both locations. Do not silently choose one.
            6. ${if (hasSourcePdf) "The original PDF file(s) are also attached for direct inspection. If the indexed excerpts do not answer the question, inspect the attached PDF before concluding the answer is missing." else "If no SOURCE excerpts are provided, do not claim to have checked the material. Ask the student to re-import/select the relevant pages or offer a clearly labelled general explanation."}
            7. Teach step by step at university level, explain technical terms, and preserve the scientific meaning. Put equations on standalone ${'$'}${'$'} ... ${'$'}${'$'} lines.
            Citation format immediately after each supported claim: $citationFmt (include a 4-10 word exact quote from the referenced page so the PDF viewer can highlight the exact line).
            $customMemoryBlock$memoryBlock${if (historyBlock.isNotBlank()) "RECENT CHAT (conversation continuity only; NOT source evidence):\n$historyBlock\n" else ""}$snippetBlock
            QUESTION: $question

            VERIFIED RETRIEVED EXCERPTS:
            $sources
        """.trimIndent()

        return flow {
            var latest = ""
            streamWithResilientFallback(selectedModel, pdfSources, pageSnapshots, prompt, "AiTutor").collect { partial ->
                latest = partial
                emit(partial)
            }
            if (latest.isNotBlank()) {
                val qc = withContext(Dispatchers.Default) {
                    LanguageQualityControlEngine.reviewLocally(
                        rawText = latest,
                        preferredLanguage = language
                    )
                }
                if (qc.displayedText.isNotBlank() && qc.displayedText != latest) {
                    emit(qc.displayedText)
                }
            }
        }
    }

    private val knowledgeMapBatchSchema by lazy {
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

    private val knowledgeMapCrossLinksSchema by lazy {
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

    /**
     * Analyzes one manageable semantic batch of a document to extract hierarchical topics,
     * subtopics, nested concepts, definitions, terminology, mechanisms, equations, tables,
     * figures, comparisons, clinical notes, exact page numbers, and block IDs.
     */
    suspend fun analyzeKnowledgeMapBatch(
        documentName: String,
        batchIndex: Int,
        totalBatches: Int,
        batchContent: String,
        existingMainTopicTitles: List<String>,
        language: AppLanguage,
        userSelectedModel: GeminiModelOption,
        denseBatch: Boolean = false,
        auditContext: AiCallAuditContext = AiCallAuditContext(
            stage = "KNOWLEDGE_MAP_BATCH",
            batchIndex = batchIndex
        )
    ): String {
        val model = DocumentIntelligenceModelConfig.batchIndexingModel(userSelectedModel, denseBatch)
        val existingHint = if (existingMainTopicTitles.isNotEmpty()) {
            "EXISTING MAIN TOPICS FROM EARLIER BATCHES (reuse exact title when a topic continues across pages):\n" +
                existingMainTopicTitles.take(40).joinToString("\n") { "- $it" }
        } else {
            "This is the first batch of the document."
        }
        val langHint = if (language == AppLanguage.AR) {
            "Write summaries and Arabic headings clearly while preserving exact original English/Latin scientific terminology (e.g., Glycolysis, Aldoses, Epimers) alongside Arabic when applicable."
        } else {
            "Write all titles, summaries, and terminology clearly in academic English while preserving original scientific terms."
        }

        val prompt = """
            You are a Senior Academic Knowledge Architect indexing batch ${batchIndex + 1} of $totalBatches from "$documentName".
            $langHint

            CRITICAL INDEXING RULES:
            1. This is NOT a short summary. Build a thorough hierarchical semantic index of EVERY important topic, subtopic, concept, definition, equation, table, figure, mechanism, classification, comparison, example, and clinical application in this batch.
            2. Do NOT artificially cap the number of topics. Cover ALL substantive content blocks in the batch.
            3. Use 3 hierarchy levels: level=0 (Main Topic), level=1 (Subtopic under a Main Topic), level=2 (Nested Concept / Mechanism / Definition under a Subtopic).
            4. If a topic continues from an earlier batch, reuse the EXACT parentTitle / title from EXISTING MAIN TOPICS so information distributed across non-consecutive pages merges cleanly.
            5. Put exact block IDs from the [B:...|P...|...] headers (e.g. "p7_2") ONLY in the JSON `blockIds` array and 1-based page numbers in `pageNumbers`. NEVER include internal block tags like [B:p2_1|...] or p2_1 inside `title`, `summary`, `batchSummary`, `definitions`, or `mechanisms`.
            6. Preserve scientific equations, enzymes, pathways, variable names, table data, and figure captions faithfully using clean human-readable Unicode scientific symbols (→, ⇌, ±, ×, ÷, Δ, α, β, Na⁺, K⁺, Ca²⁺, Cl⁻, H₂O).

            $existingHint

            BATCH CONTENT TO INDEX:
            $batchContent
        """.trimIndent()

        return generateWithResilientFallback(
            selectedModel = model,
            schemaKey = "doc_km_batch",
            schema = knowledgeMapBatchSchema,
            pdfSources = emptyList(),
            pageSnapshots = emptyList(),
            textPrompt = prompt,
            taskLabel = "KnowledgeMapBatch_${batchIndex + 1}_of_$totalBatches",
            taskProfile = AiTaskProfile.KNOWLEDGE_MAP_BATCH,
            auditContext = auditContext,
            propagateMaxTokens = true
        )
    }

    /**
     * Synthesizes cross-chapter relationships and an authoritative document overview
     * across all merged topics of a document's Knowledge Map.
     */
    suspend fun synthesizeKnowledgeMapCrossLinks(
        documentName: String,
        topicOutlineDigest: String,
        language: AppLanguage,
        userSelectedModel: GeminiModelOption,
        auditContext: AiCallAuditContext = AiCallAuditContext(stage = "KNOWLEDGE_MAP_SYNTHESIS")
    ): String {
        val model = DocumentIntelligenceModelConfig.crossTopicSynthesisModel(userSelectedModel)
        val langHint = languagePrompt(language)
        val prompt = """
            You are a Senior Academic Curriculum Architect finalizing the Knowledge Map for "$documentName".
            $langHint
            Below is the complete merged topic hierarchy extracted across all batches of this document.
            Tasks:
            1. Write a clear, scholarly, human-readable documentOverview describing the document's full scope and major knowledge pillars (NEVER include internal node labels like [MAIN_TOPIC], [SUBTOPIC], [B:...], or raw LaTeX backslashes in documentOverview).
            2. Identify the most important cross-chapter / cross-section conceptual relationships (crossLinks) linking distant topics (e.g., how a foundational chemistry concept connects to a later metabolic pathway or clinical application).
            3. Use ONLY exact topic titles from the outline below. Never fabricate topics.

            MERGED KNOWLEDGE MAP OUTLINE:
            $topicOutlineDigest
        """.trimIndent()

        return generateWithResilientFallback(
            selectedModel = model,
            schemaKey = "doc_km_links",
            schema = knowledgeMapCrossLinksSchema,
            pdfSources = emptyList(),
            pageSnapshots = emptyList(),
            textPrompt = prompt,
            taskLabel = "KnowledgeMapSynthesis",
            taskProfile = AiTaskProfile.KNOWLEDGE_MAP_SYNTHESIS,
            auditContext = auditContext
        )
    }

    /**
     * Workflow B: University-Professor Deep Topic Teaching Engine.
     */
    suspend fun generateDeepTopicTeachingSection(
        documentName: String,
        topicTitle: String,
        sectionTitle: String,
        sectionIndex: Int,
        totalSections: Int,
        assembledEvidence: String,
        relatedTopicsContext: String,
        language: AppLanguage,
        userSelectedModel: GeminiModelOption,
        includeExternalKnowledge: Boolean = false,
        auditContext: AiCallAuditContext = AiCallAuditContext(stage = "DEEP_TEACHING")
    ): String {
        val model = DocumentIntelligenceModelConfig.deepTeachingModel(userSelectedModel)
        val citationFmt = if (language == AppLanguage.AR) {
            "[$documentName - صفحة X]"
        } else {
            "[$documentName - p. X]"
        }
        val provenanceLegend = if (language == AppLanguage.AR) {
            """
            قواعد التمييز الصارمة بين المصادر (إلزامية):
            - (أ) المعلومات المباشرة من المستند: ضع بعدها دائماً المرجع الدقيق $citationFmt واذكر جميع التفاصيل العلمية والأرقام والإنزيمات والمعادلات والجداول الواردة فيها دون اختصار مخل.
            - (ب) الشرح التوضيحي والتبسيط من الأستاذ الذكي: ميّزه بعبارة **توضيح الأستاذ:** لتبسيط الآلية أو ربط المفاهيم.
            - (ج) المعرفة العلمية الخارجية غير الموجودة في الملف: ${if (includeExternalKnowledge) "أضفها فقط عند الضرورة القصوى وميّزها بوضوح بعبارة **إثراء علمي خارجي:** ولا تنسبها للمستند أبداً." else "لا تضف معرفة خارجية إلا لسد فجوة أساسية ضرورية للفهم، وإن أضفتها فميّزها بصراحة بعبارة **إثراء علمي خارجي:**."}
            """.trimIndent()
        } else {
            """
            STRICT PROVENANCE DISTINCTION (MANDATORY):
            - (A) Document-sourced facts: Always cite exact original page $citationFmt and preserve EVERY scientific term, step, enzyme, variable, table value, and detail from the provided blocks.
            - (B) AI pedagogical explanations/intuition: Label clearly with **Professor Explanation:**.
            - (C) External scientific knowledge not in the PDF: ${if (includeExternalKnowledge) "Include only where genuinely helpful and tag explicitly as **External Scientific Knowledge:**." else "Prioritize the uploaded document strictly; only add minimal external context if essential for comprehension, tagged explicitly as **External Scientific Knowledge:**."}
            """.trimIndent()
        }

        val sectionDirective = if (totalSections > 1) {
            "This is Part ${sectionIndex + 1} of $totalSections ($sectionTitle) of a comprehensive multi-part university lecture on \"$topicTitle\". Cover ALL source blocks provided in this part thoroughly without skipping ahead or leaving gaps."
        } else {
            "Deliver a COMPLETE, university-professor-level deep explanation of \"$topicTitle\" covering EVERY single source block provided below."
        }

        val prompt = """
            You are an elite, charismatic University Professor teaching ONLY the selected topic "$topicTitle" from "$documentName".
            ${languagePrompt(language, assembledEvidence.take(1200))}
            $sectionDirective

            STRICT TOPIC SCOPE & PAGE-ORDER CONTRACT (NON-NEGOTIABLE):
            - Explain ONLY "$topicTitle" using ONLY the topic-scoped source blocks provided below.
            - NEVER drift into, summarize, or mix content from other topics or chapters of the PDF.
            - Follow the EXACT ascending page order of the provided blocks — NEVER skip a single page or delay a page's details to the end!
            - Do NOT invent a "Related Topics" section inside this main body (any genuinely related topics are handled separately after the main explanation).

            COMPREHENSION-FIRST & ANTI-TRANSLATION STANDARDS (CRITICAL):
            1. **NEVER DO LITERAL TRANSLATION!** Do NOT merely translate English slide bullets into stiff Arabic sentences. Your #1 mission is to make the student genuinely UNDERSTAND *what the information is trying to say*, *WHY it happens*, and *HOW it works* — as if you are explaining it face-to-face to a smart student!
            2. **CLEAN VISUAL STRUCTURE PER PAGE / CONCEPT:**
               - Start every page (or logical page block) with a clear heading:
                 ${if (language == AppLanguage.AR) "`### 📄 صفحة X — [عنوان واضح للفكرة]`" else "`### 📄 Page X — [Clear Concept Title]`"}
               - Organize each concept cleanly with short, airy paragraphs (max 2–3 sentences per paragraph — NO walls of text!) and clear sub-headings whenever applicable:
                 ${if (language == AppLanguage.AR) """
                 - `#### 💡 شو الفكرة ببساطة؟` — اشرح المعنى الحقيقي للمعلومة بلغة سلسة مفهومة قبل التفاصيل، مع إبقاء المصطلح الإنجليزي بين قوسين.
                 - `#### 🔍 ليش وكيف بصير هيك؟ (السبب والآلية)` — لا تكتفِ بذكر الحقيقة؛ فسّر دائماً **ليش صار هذا الشيء؟** و**كيف تقود كل خطوة للخطوة التي تليها؟** (السبب ← الآلية ← النتيجة).
                 - `#### 🧠 مثال أو تشبيه يرسّخ الفهم` — اربط الفكرة بمثال عملي أو إكلينيكي أو تشبيه ذكي يثبّتها في الذهن.
                 - `#### 📐 المعادلات / الجداول / التفاصيل الدقيقة` — فقط عند وجودها في الصفحة: اكتب المعادلات على أسطر ${'$'}${'$'} ... ${'$'}${'$'} مستقلة واشرح كل رمز، وفسّر الجداول والمخططات بوضوح.
                 - `#### 🎯 الزبدة ونقطة الامتحان` — أهم 2–3 نقاط يجب أن يخرج بها الطالب والأخطاء الشائعة في الامتحان.
                 """.trimIndent() else """
                 - `#### 💡 Core Idea (What Is This Actually Saying?)` — intuitive plain-language explanation before jargon.
                 - `#### 🔍 Why & How Does This Happen? (Cause → Mechanism → Effect)` — never merely state a fact; explain WHY it occurs and HOW each step triggers the next.
                 - `#### 🧠 Intuitive Example / Applied Link` — concrete real-life, clinical, or worked example that makes the concept click.
                 - `#### 📐 Equations, Tables & Figures` — only when present: standalone ${'$'}${'$'} ... ${'$'}${'$'} equations with every variable explained, plus clear interpretation of tables/diagrams.
                 - `#### 🎯 Key Takeaway & Exam Edge` — 2–3 crisp bullets + common student misconceptions.
                 """.trimIndent()}
            3. Inside normal prose sentences, use clean Unicode scientific symbols (→, ⇌, ±, ×, ÷, Δ, α, β, Na⁺, K⁺, Ca²⁺, Cl⁻, H₂O) instead of raw LaTeX code.
            4. NEVER invent facts and claim they came from the PDF. If an OCR_PENDING or FAILED block appears in the evidence, explicitly inform the student which page needs OCR instead of guessing its content.
            5. NEVER output internal block headers like [B:p2_1|P2|P|COMPLETED] or block IDs (p2_1) in the explanation text; cite pages ONLY using $citationFmt.

            $provenanceLegend

            ${if (relatedTopicsContext.isNotBlank()) "SELECTED TOPIC METADATA (STRICTLY SCOPED):\n$relatedTopicsContext\n" else ""}
            TOPIC-SCOPED ORIGINAL DOCUMENT BLOCKS (IN STRICT PAGE ORDER — COVER EVERY PAGE):
            $assembledEvidence
        """.trimIndent()

        var accumulated = ""
        streamWithResilientFallback(
            selectedModel = model,
            pdfSources = emptyList(),
            pageSnapshots = emptyList(),
            textPrompt = prompt,
            taskLabel = "DeepTopicTeach_${sectionIndex + 1}_of_$totalSections",
            taskProfile = AiTaskProfile.DEEP_TEACHING,
            auditContext = auditContext
        ).collect { partial ->
            accumulated = partial
        }
        return accumulated.trim()
    }

    /**
     * Multi-stage Whole-PDF Study Batch generator for SUMMARY, DETAILED, EXPLAIN (Normal Study),
     * SIMPLIFIED, and EXAM_REVIEW. Processes ONE ordered topic/section unit cleanly without truncating
     * the document or skipping later topics.
     */
    suspend fun generateWholeStudyBatch(
        mode: StudyMode,
        subjectTitle: String,
        scopeLabel: String,
        unit: com.example.domain.intelligence.StudyBatchUnit,
        unitIndex: Int,
        totalUnits: Int,
        priorHeadingsOutline: String,
        language: AppLanguage,
        selectedModel: GeminiModelOption,
        customMemoryPromptBlock: String = "",
        pageSnapshots: List<PdfPageSnapshot> = emptyList(),
        auditContext: AiCallAuditContext = AiCallAuditContext(stage = "WHOLE_STUDY_${mode.key}")
    ): String {
        val citationFmt = if (language == AppLanguage.AR) {
            "[${unit.documentName} - صفحة X]"
        } else {
            "[${unit.documentName} - p. X]"
        }
        val pageRange = com.example.domain.intelligence.WholeDocumentStudyEngine.formatPageRange(unit.pageNumbers)
        val exactPagesList = unit.pageNumbers.distinct().sorted().joinToString(", ")

        val modeDirective = when (mode) {
            StudyMode.SUMMARY -> if (language == AppLanguage.AR) {
                """
                نمط التلخيص الشامل للمستند (الدفعة ${unitIndex + 1} من $totalUnits — "${unit.title}", صفحات: $pageRange):
                - ابدأ بعنوان واضح `## ${unitIndex + 1}. ${unit.title} (ص $pageRange)`.
                - غطِّ **كل صفحة** في القائمة ($exactPagesList) بالترتيب التصاعدي دون إهمال أي صفحة.
                - لخّص كل فكرة بأسلوب واضح ومنظم يبرز: **جوهر الفكرة**، **المصطلحات والتعاريف الدقيقة**، **السبب والنتيجة**، و**أهم الأرقام/الجداول/المعادلات** (المعادلات على أسطر ${'$'}${'$'} ... ${'$'}${'$'} مستقلة).
                - ممنوع الترجمة الحرفية الجافة؛ اجعل كل نقطة مفهومة ومركّزة.
                - لا تعِد تلخيص الدفعات السابقة ولا تختلق معلومات خارج المصدر.
                """.trimIndent()
            } else {
                """
                WHOLE-DOCUMENT SUMMARY MODE (Batch ${unitIndex + 1} of $totalUnits — "${unit.title}", Pages: $pageRange):
                - Start with `## ${unitIndex + 1}. ${unit.title} (p. $pageRange)`.
                - Cover EVERY page in ($exactPagesList) in strict ascending order without omitting a single page.
                - Deliver a structured, high-clarity summary covering: core ideas, key terms & definitions, cause-and-effect relationships, and key equations/tables/figures present in this batch.
                - Do not repeat prior batches or fabricate content outside the source.
                """.trimIndent()
            }

            StudyMode.DETAILED -> if (language == AppLanguage.AR) {
                """
                نمط الدراسة العميقة والتفصيلية (Deep Study — الدفعة ${unitIndex + 1} من $totalUnits — "${unit.title}", صفحات: $pageRange):
                - ابدأ بعنوان القسم `## ${unitIndex + 1}. ${unit.title} (ص $pageRange)`.
                - **قانون الترتيب الصارم وعدم نسيان أي صفحة (إلزامي 100%):**
                  يجب أن تمرّ على **كل صفحة واحدة تلو الأخرى بالترتيب التصاعدي الدقيق**: [$exactPagesList].
                  ممنوع تماماً تخطّي أي صفحة أو دمجها بشكل يُخفي محتواها! لكل صفحة ابدأ بعنوان فرعي واضح:
                  `### 📄 صفحة X — [عنوان يعبّر عن الفكرة الحقيقية للصفحة]`
                - **قانون الفهم العميق ومنع الترجمة الحرفية (الأهم على الإطلاق):**
                  - **ممنوع منعاً باتاً** الترجمة الحرفية أو إعادة صياغة الشرائح الإنجليزية بالعربي دون تفسير!
                  - الطالب يريد أن **يفهم المعلومة شو بدها تحكي فعلياً**، ويفهم **ليش صار هيك؟** و**كيف بتصير الآلية خطوة بخطوة؟** — كأنك أستاذ جامعي متمكّن يجلس بجانبه ويشرح له لتصبح الفكرة بديهية!
                - **التنسيق المنظم والمريح للعين داخل كل صفحة:**
                  - فقرات قصيرة (سطران إلى 3 أسطر كحد أقصى للفقرة — ممنوع كتل النص الطويلة المرهقة!).
                  - استخدم المحاور الواضحة التالية لكل صفحة (واحذف فقط المحور غير الموجود في الصفحة مثل المعادلات إن لم توجد):
                    - `#### 💡 شو الفكرة ببساطة؟` — اشرح المعنى الجوهري للمعلومة بلغة عربية سلسة وواضحة، مع إبقاء المصطلح الإنجليزي الدقيق بين قوسين.
                    - `#### 🔍 ليش وكيف بصير هيك؟ (السبب والآلية خطوة بخطوة)` — لا تكتفِ بذكر الحقيقة؛ اشرح **ليش حدث هذا الشيء**، و**كيف تؤدي الخطوة (1) إلى (2) ثم النتيجة (3)**، وماذا يحدث لو تغيّر أو توقف هذا العامل.
                    - `#### 🧠 مثال أو تشبيه يرسّخ الفهم` — قرّب الفكرة بمثال عملي أو إكلينيكي أو تشبيه بسيط يجعل الطالب لا ينساها.
                    - `#### 📐 المصطلحات / المعادلات / الجداول والمخططات` — عند وجودها: فصّل كل مصطلح أو جدول أو مخطط (واكتب المعادلات على أسطر ${'$'}${'$'} ... ${'$'}${'$'} مستقلة مع شرح كل رمز).
                    - `#### 🎯 الزبدة ونقطة الامتحان` — نقطتان أو ثلاث مركّزات تلخّص الخلاصة وفخاخ الامتحان الشائعة.
                """.trimIndent()
            } else {
                """
                DEEP STUDY MODE (Batch ${unitIndex + 1} of $totalUnits — "${unit.title}", Pages: $pageRange):
                - Start with `## ${unitIndex + 1}. ${unit.title} (p. $pageRange)`.
                - **STRICT PAGE-BY-PAGE CONTRACT (ZERO SKIPPED PAGES):**
                  Walk through EVERY SINGLE PAGE in strict ascending order: [$exactPagesList].
                  Never skip a page! Open each page cleanly with:
                  `### 📄 Page X — [Clear Title of the Core Concept]`
                - **COMPREHENSION-FIRST & ANTI-TRANSLATION RULE (MOST IMPORTANT):**
                  - NEVER just reword or translate slide bullets!
                  - Explain **what the concept actually means**, **WHY it happens**, and **HOW the mechanism works step-by-step** so the student genuinely understands instead of memorizing blindly.
                - **CLEAN VISUAL STRUCTURE PER PAGE** (short 2–3 sentence paragraphs, bold bullet lead-ins, no walls of text):
                  - `#### 💡 What Is This Actually Saying?` — crystal-clear intuitive meaning.
                  - `#### 🔍 Why & How Does This Happen? (Cause → Mechanism → Result)` — step-by-step causal reasoning explaining WHY each step occurs and what happens if a factor changes.
                  - `#### 🧠 Intuitive Example / Applied Link` — concrete real-life or clinical/practical analogy.
                  - `#### 📐 Key Terms, Equations, Tables & Diagrams` — when present: standalone ${'$'}${'$'} ... ${'$'}${'$'} equations explaining every symbol, plus clear table/figure interpretation.
                  - `#### 🎯 Core Takeaway & Exam Trap` — 2–3 high-yield bullets.
                """.trimIndent()
            }

            StudyMode.SIMPLIFIED -> if (language == AppLanguage.AR) {
                """
                نمط الشرح المبسّط الكامل (الدفعة ${unitIndex + 1} من $totalUnits — "${unit.title}", صفحات: $pageRange):
                - ابدأ بعنوان `## ${unitIndex + 1}. ${unit.title} (ص $pageRange)`.
                - غطِّ كل الصفحات ($exactPagesList) بالترتيب التصاعدي بعنوان واضح لكل صفحة `### 📄 صفحة X — ...`.
                - اشرح كل فكرة من الصفر بلغة إنسانية بسيطة وسلسة توضّح **شو المقصود** و**ليش بصير هيك** مع أمثلة تشبيهية من الحياة اليومية — ممنوع الترجمة الحرفية!
                """.trimIndent()
            } else {
                """
                COMPLETE SIMPLIFIED STUDY MODE (Batch ${unitIndex + 1} of $totalUnits — "${unit.title}", Pages: $pageRange):
                - Start with `## ${unitIndex + 1}. ${unit.title} (p. $pageRange)`.
                - Cover EVERY page ($exactPagesList) in strict ascending order using `### 📄 Page X — ...`.
                - Explain every concept from scratch in clear, beginner-friendly language focusing on WHAT it means and WHY it works with everyday analogies — never dry literal rewording.
                """.trimIndent()
            }

            StudyMode.EXAM_REVIEW -> if (language == AppLanguage.AR) {
                """
                نمط مراجعة الامتحان الشاملة (الدفعة ${unitIndex + 1} من $totalUnits — "${unit.title}", صفحات: $pageRange):
                - ابدأ بعنوان `## ${unitIndex + 1}. ${unit.title} (ص $pageRange)` وغطِّ جميع الصفحات ($exactPagesList) بالترتيب.
                - استخرج جميع النقاط عالية الأهمية للامتحان، التعاريف الدقيقة، الفروقات والمقارنات (في جداول منظمة عند اللزوم)، القوانين، و**ليش** تأتي الأسئلة فيها مع فخاخ الامتحان الشائعة.
                """.trimIndent()
            } else {
                """
                COMPREHENSIVE EXAM REVIEW MODE (Batch ${unitIndex + 1} of $totalUnits — "${unit.title}", Pages: $pageRange):
                - Start with `## ${unitIndex + 1}. ${unit.title} (p. $pageRange)` covering ALL pages ($exactPagesList) in order.
                - Extract all high-yield exam points, exact definitions, comparisons, formulas, causal reasoning ("why"), and common exam traps from this entire section.
                """.trimIndent()
            }

            else -> if (language == AppLanguage.AR) {
                """
                نمط الشرح الدراسي الكامل (الدفعة ${unitIndex + 1} من $totalUnits — "${unit.title}", صفحات: $pageRange):
                - ابدأ بعنوان `## ${unitIndex + 1}. ${unit.title} (ص $pageRange)`.
                - **التزم بالترتيب الدقيق لكل صفحة في هذه الدفعة دون نسيان أي صفحة:** [$exactPagesList].
                - لكل صفحة استخدم عنواناً واضحاً `### 📄 صفحة X — [عنوان الفكرة]`، ثم اشرحها بعمق وفهم حقيقي (وليس ترجمة حرفية!):
                  - **الفكرة ببساطة:** شو المعلومة بدها تحكي فعلياً؟
                  - **ليش وكيف؟** فسّر السبب والآلية والربط المنطقي بين الجمل بدلاً من مجرد ترجمة النقاط.
                  - **التنسيق:** فقرات قصيرة واضحة، نقاط مرتبة بعناوين غامقة، ومثال سريع يقرّب الفكرة عند الحاجة، ومعادلات على أسطر ${'$'}${'$'} ... ${'$'}${'$'} مستقلة.
                """.trimIndent()
            } else {
                """
                COMPLETE STUDY EXPLANATION MODE (Batch ${unitIndex + 1} of $totalUnits — "${unit.title}", Pages: $pageRange):
                - Start with `## ${unitIndex + 1}. ${unit.title} (p. $pageRange)`.
                - Cover EVERY page in strict ascending order without skipping any page: [$exactPagesList].
                - Open each page with `### 📄 Page X — [Concept Title]` and teach for true conceptual understanding (NEVER literal translation!):
                  - **Core Idea:** What is this actually saying?
                  - **Why & How:** Explain the causal reasoning and step-by-step mechanism behind each fact.
                  - **Clean Formatting:** Short 2–3 sentence paragraphs, bold-led bullet points, concrete examples, and standalone ${'$'}${'$'} ... ${'$'}${'$'} equations.
                """.trimIndent()
            }
        }

        val prompt = buildString {
            appendLine("Subject: $subjectTitle | Scope: $scopeLabel")
            appendLine(languagePrompt(language, unit.sourceText.take(1000)))
            appendLine()
            appendLine(modeDirective)
            appendLine()
            appendLine("MANDATORY PAGE COVERAGE CHECKLIST (STRICT ASCENDING ORDER — DO NOT SKIP ANY PAGE):")
            appendLine("- Pages in this batch: [$exactPagesList]")
            appendLine("- You MUST include a clearly formatted section for EVERY page listed above in exact ascending order.")
            if (pageSnapshots.isNotEmpty()) {
                appendLine("- Page images are attached for diagram/sparse pages (${pageSnapshots.joinToString(", ") { "p.${it.pageNumber}" }}); inspect them directly and explain all diagrams, labels, arrows, and tables they contain.")
            }
            appendLine()
            appendLine("GROUNDING, FORMATTING & ANTI-TRANSLATION RULES:")
            appendLine("- NEVER do literal sentence-by-sentence translation without explaining the underlying meaning, cause ('why'), and mechanism ('how').")
            appendLine("- Cite original pages using $citationFmt.")
            appendLine("- Cover ALL important content present in the source excerpts below; do NOT fabricate missing details.")
            appendLine("- Use clean Markdown hierarchy (`###`, `####`, bold lead-ins, compact paragraphs, tables for comparisons, and standalone ${'$'}${'$'} ... ${'$'}${'$'} math blocks).")
            if (priorHeadingsOutline.isNotBlank()) {
                appendLine()
                appendLine("PREVIOUSLY COVERED SECTIONS (DO NOT REPEAT THEM — CONTINUE SEQUENTIALLY):")
                appendLine(priorHeadingsOutline)
            }
            if (customMemoryPromptBlock.isNotBlank()) {
                appendLine()
                appendLine(customMemoryPromptBlock)
            }
            appendLine()
            appendLine("SOURCE EXCERPTS FOR THIS BATCH ONLY (IN STRICT PAGE ORDER):")
            appendLine(unit.sourceText)
        }.trim()

        val taskProfile = if (mode == StudyMode.DETAILED) AiTaskProfile.DEEP_TEACHING else AiTaskProfile.STUDY_MODE

        var accumulated = ""
        streamWithResilientFallback(
            selectedModel = selectedModel,
            pdfSources = emptyList(),
            pageSnapshots = pageSnapshots,
            textPrompt = prompt,
            taskLabel = "WholeStudy_${mode.key}_${unitIndex + 1}_of_$totalUnits",
            taskProfile = taskProfile,
            auditContext = auditContext
        ).collect { partial ->
            accumulated = partial
        }
        return accumulated.trim()
    }

    /**
     * Targeted immediate page-recovery call for WholeDocumentStudyEngine:
     * Generates ONLY the skipped page(s) with exact `### 📄 صفحة X — ...` / `### 📄 Page X — ...` headings
     * and deep causal comprehension so they splice directly into their exact ascending page position.
     */
    suspend fun repairWholeStudyMissingPages(
        mode: StudyMode,
        subjectTitle: String,
        unit: com.example.domain.intelligence.StudyBatchUnit,
        missingPages: List<Int>,
        missingSourceText: String,
        language: AppLanguage,
        selectedModel: GeminiModelOption,
        pageSnapshots: List<PdfPageSnapshot> = emptyList(),
        auditContext: AiCallAuditContext = AiCallAuditContext(stage = "WHOLE_STUDY_PAGE_REPAIR_${mode.key}")
    ): String {
        val sortedPages = missingPages.distinct().sorted()
        val citationFmt = if (language == AppLanguage.AR) "[${unit.documentName} - صفحة X]" else "[${unit.documentName} - p. X]"
        val prompt = if (language == AppLanguage.AR) {
            """
            المادة: $subjectTitle | المستند: ${unit.documentName} | الوحدة: ${unit.title}
            ${languagePrompt(language, missingSourceText.take(1000))}

            الصفحات التالية لم تُغطَّ بالكامل في المرور الأول: [${sortedPages.joinToString(", ")}].
            اشرح **هذه الصفحات فقط** بالترتيب التصاعدي الدقيق دون تكرار أي صفحة أخرى:
            - لكل صفحة ابدأ مباشرة بعنوان `### 📄 صفحة X — [عنوان واضح للفكرة الرئيسية]`.
            - ممنوع الترجمة الحرفية! اشرح بعمق وفهم حقيقي:
              - `#### 💡 شو الفكرة ببساطة؟` (المعنى الحقيقي للمعلومة بوضوح مع المصطلح الإنجليزي بين قوسين)
              - `#### 🔍 ليش وكيف بصير هيك؟` (السبب والآلية خطوة بخطوة وسبب حدوث كل نتيجة)
              - `#### 🧠 مثال يقرّب الفكرة` (إن كان مفيداً) و`#### 🎯 الزبدة ونقطة الامتحان`
            - ضع المعادلات على أسطر ${'$'}${'$'} ... ${'$'}${'$'} مستقلة واذكر المرجع $citationFmt.

            نص الصفحات المطلوب استكمالها فقط:
            $missingSourceText
            """.trimIndent()
        } else {
            """
            Subject: $subjectTitle | Document: ${unit.documentName} | Unit: ${unit.title}
            ${languagePrompt(language, missingSourceText.take(1000))}

            The following pages were missed in the initial pass: [${sortedPages.joinToString(", ")}].
            Explain ONLY these missing pages in strict ascending order without repeating other pages:
            - Start each page directly with `### 📄 Page X — [Clear Concept Title]`.
            - NEVER literally translate or merely paraphrase! Explain:
              - `#### 💡 What Is This Actually Saying?`
              - `#### 🔍 Why & How Does This Happen? (Cause → Mechanism → Result)`
              - `#### 🧠 Intuitive Example` (where helpful) & `#### 🎯 Core Takeaway`
            - Isolate equations on standalone ${'$'}${'$'} ... ${'$'}${'$'} lines and cite $citationFmt.

            SOURCE TEXT FOR THE MISSING PAGES ONLY:
            $missingSourceText
            """.trimIndent()
        }

        var accumulated = ""
        streamWithResilientFallback(
            selectedModel = selectedModel,
            pdfSources = emptyList(),
            pageSnapshots = pageSnapshots,
            textPrompt = prompt,
            taskLabel = "WholeStudyPageRepair_${mode.key}_p${sortedPages.joinToString("_")}",
            taskProfile = AiTaskProfile.DEEP_TEACHING,
            auditContext = auditContext
        ).collect { partial ->
            accumulated = partial
        }
        return accumulated.trim()
    }

    /**
     * Synthesizes a concise Final Integrated Document Recap / Review after all ordered batches
     * of a multi-topic PDF have been verified complete.
     */
    suspend fun generateWholeStudyIntegratedRecap(
        mode: StudyMode,
        scopeLabel: String,
        orderedOutline: String,
        language: AppLanguage,
        selectedModel: GeminiModelOption,
        auditContext: AiCallAuditContext = AiCallAuditContext(stage = "WHOLE_STUDY_RECAP")
    ): String {
        val prompt = if (language == AppLanguage.AR) {
            """
            اكتب قسماً ختامياً موجزاً ومنظماً بعنوان `## الخلاصة الشاملة والمراجعة المتكاملة للملف` للمستند "$scopeLabel" (نمط: ${mode.key}).
            بناءً على تسلسل المواضيع التي تمت تغطيتها بالكامل:
            $orderedOutline

            قدّم:
            1. خريطة ذهنية سريعة تربط تسلسل مواضيع الملف من البداية حتى النهاية.
            2. أبرز 5–8 أفكار محورية يجب أن يخرج بها الطالب من كامل المستند.
            3. خطة مراجعة سريعة (كيف يراجع الطالب هذه المواضيع بالترتيب دون إغفال أي موضوع).
            لا تكرر الشرح المطوّل ولا تخترع عناوين خارج القائمة أعلاه.
            """.trimIndent()
        } else {
            """
            Write a concise closing section titled `## Final Integrated Document Review` for "$scopeLabel" (mode: ${mode.key}).
            Based strictly on the verified ordered topics covered across the document:
            $orderedOutline

            Provide:
            1. A concise big-picture synthesis showing how all covered topics connect from start to finish.
            2. The top 5–8 high-yield takeaways across the entire PDF.
            3. A quick ordered study checklist so the student misses no topic.
            Do not repeat full explanations or invent topics outside the list above.
            """.trimIndent()
        }

        var accumulated = ""
        streamWithResilientFallback(
            selectedModel = selectedModel,
            pdfSources = emptyList(),
            pageSnapshots = emptyList(),
            textPrompt = prompt,
            taskLabel = "WholeStudyRecap_${mode.key}",
            taskProfile = AiTaskProfile.STUDY_MODE,
            auditContext = auditContext
        ).collect { partial ->
            accumulated = partial
        }
        return accumulated.trim()
    }

    /**
     * Targeted gap-fill pass for Deep Topic Teaching: sends ONLY uncovered critical source blocks
     * (equations, tables, definitions, figures) that were missed in the primary pass — never resends the full PDF.
     */
    suspend fun generateDeepTopicGapFill(
        documentName: String,
        topicTitle: String,
        uncoveredEvidence: String,
        language: AppLanguage,
        userSelectedModel: GeminiModelOption,
        auditContext: AiCallAuditContext = AiCallAuditContext(stage = "DEEP_TEACHING_GAP_FILL")
    ): String {
        val model = DocumentIntelligenceModelConfig.deepTeachingModel(userSelectedModel)
        val citationFmt = if (language == AppLanguage.AR) "[$documentName - صفحة X]" else "[$documentName - p. X]"
        val pageHeadingSample = if (language == AppLanguage.AR) "### 📄 صفحة X — [عنوان الفكرة]" else "### 📄 Page X — [Concept Title]"
        val prompt = """
            You are an elite University Professor completing missing pages/details of a deep academic lecture on "$topicTitle" from "$documentName".
            ${languagePrompt(language, uncoveredEvidence.take(1000))}
            The following source blocks were not yet covered in the main pass.
            RULES:
            - Explain ONLY these missing source blocks in strict ascending page order (do NOT repeat earlier sections).
            - Open each recovered page directly with `$pageHeadingSample` so it merges cleanly in exact page order.
            - NEVER do literal translation! Explain clearly **what the concept actually means**, **WHY it happens**, and **HOW the mechanism works**, with clean short paragraphs and bold bullet lead-ins.
            - Cite $citationFmt for every fact, write every formula on standalone ${'$'}${'$'} ... ${'$'}${'$'} lines with every variable explained, and never output internal block IDs like [B:p2_1|...].

            UNCOVERED SOURCE BLOCKS:
            $uncoveredEvidence
        """.trimIndent()

        var accumulated = ""
        streamWithResilientFallback(
            selectedModel = model,
            pdfSources = emptyList(),
            pageSnapshots = emptyList(),
            textPrompt = prompt,
            taskLabel = "DeepTopicGapFill",
            taskProfile = AiTaskProfile.DEEP_TEACHING,
            auditContext = auditContext
        ).collect { partial ->
            accumulated = partial
        }
        return accumulated.trim()
    }

    /**
     * Workflow A: Complete Page-Based Explanation.
     */
    suspend fun generateCompletePageExplanation(
        documentName: String,
        pageNumber: Int,
        pageBlocksContent: String,
        pageSnapshot: PdfPageSnapshot?,
        language: AppLanguage,
        userSelectedModel: GeminiModelOption,
        auditContext: AiCallAuditContext = AiCallAuditContext(
            stage = "PAGE_EXPLANATION",
            pageNumbersCsv = pageNumber.toString()
        )
    ): String {
        val model = DocumentIntelligenceModelConfig.deepTeachingModel(userSelectedModel)
        val citationFmt = if (language == AppLanguage.AR) {
            "[$documentName - صفحة $pageNumber]"
        } else {
            "[$documentName - p. $pageNumber]"
        }
        val prompt = """
            You are an elite University Professor delivering a COMPLETE, comprehension-first explanation of Page $pageNumber of "$documentName".
            ${languagePrompt(language, pageBlocksContent.take(1000))}

            WORKFLOW A — COMPLETE PAGE DEEP COMPREHENSION RULES:
            1. **NO LITERAL TRANSLATION!** Never merely translate English bullets into Arabic. Explain **what every single idea on Page $pageNumber is actually trying to say**, **WHY it happens**, and **HOW it works step-by-step**.
            2. **CLEAN VISUAL STRUCTURE:** Start with `${if (language == AppLanguage.AR) "### 📄 صفحة $pageNumber — [عنوان الفكرة الرئيسية]" else "### 📄 Page $pageNumber — [Core Concept Title]"}` and organize cleanly using short 2–3 sentence paragraphs and clear sub-headings:
               - ${if (language == AppLanguage.AR) "`#### 💡 شو الفكرة ببساطة؟` — المعنى الحقيقي الواضح لكل نقطة في الصفحة (مع المصطلحات الإنجليزية بين قوسين)." else "`#### 💡 Core Idea (What Is This Saying?)` — clear intuitive meaning of every point on the page."}
               - ${if (language == AppLanguage.AR) "`#### 🔍 ليش وكيف بصير هيك؟ (السبب والآلية)` — فسّر السبب والنتيجة والآلية الكاملة لكل مفهوم دون اختصار." else "`#### 🔍 Why & How Does This Happen?` — step-by-step causal reasoning behind every mechanism and fact."}
               - ${if (language == AppLanguage.AR) "`#### 🧠 مثال أو تشبيه يرسّخ الفهم` + `#### 📐 المعادلات / الجداول / المخططات` (المعادلات على أسطر ${'$'}${'$'} ... ${'$'}${'$'} مستقلة مع شرح كل رمز)." else "`#### 🧠 Intuitive Example` + `#### 📐 Equations, Tables & Diagrams` (standalone ${'$'}${'$'} ... ${'$'}${'$'} lines explaining every variable)."}
               - ${if (language == AppLanguage.AR) "`#### 🎯 الزبدة ونقطة الامتحان` — أهم الخلاصات والأخطاء الشائعة." else "`#### 🎯 Key Takeaway & Exam Edge` — main takeaways and common misconceptions."}
            3. Cover EVERY heading, paragraph, definition, scientific term, list item, equation, table, and diagram on Page $pageNumber — skip nothing.
            4. Cite exact source provenance as $citationFmt and distinguish:
               - Facts directly from Page $pageNumber $citationFmt
               - Additional clarifying intuition tagged as ${if (language == AppLanguage.AR) "**[توضيح الأستاذ]**" else "**[Professor Explanation]**"}
               - Any external background tagged as ${if (language == AppLanguage.AR) "**[معرفة علمية خارجية]**" else "**[External Scientific Knowledge]**"}
            5. If any diagram/table/scanned area on this page is marked OCR_PENDING or FAILED and no visual image makes it legible, explicitly inform the student instead of guessing.

            COMPLETE EXTRACTED BLOCKS OF PAGE $pageNumber:
            $pageBlocksContent
        """.trimIndent()

        var accumulated = ""
        streamWithResilientFallback(
            selectedModel = model,
            pdfSources = emptyList(),
            pageSnapshots = listOfNotNull(pageSnapshot),
            textPrompt = prompt,
            taskLabel = "CompletePageExplain_p$pageNumber",
            taskProfile = AiTaskProfile.DEEP_TEACHING,
            auditContext = auditContext
        ).collect { partial ->
            accumulated = partial
        }
        return accumulated.trim()
    }

    /**
     * Runs the independent 4-stage Language Quality Control pipeline (AI contextual review + local rules)
     * on any generated summary, explanation, or lesson text and returns structured display + speech output.
     */
    suspend fun runIndependentLanguageQualityControl(
        rawText: String,
        language: AppLanguage,
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_8_FLASH,
        sourceContextHint: String = "",
        hasEnglishTtsAvailable: Boolean = true
    ): AcademicQualityResult = autonomousTutorClient.runIndependentLanguageQualityControl(
        rawText = rawText,
        language = language,
        selectedModel = selectedModel,
        sourceContextHint = sourceContextHint,
        hasEnglishTtsAvailable = hasEnglishTtsAvailable
    )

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

    private fun languagePrompt(language: AppLanguage, sourceSample: String = ""): String {
        val coreStandards = AcademicWritingDirectives.buildPromptStandards(language, sourceSample)
        return """
            $coreStandards
            FORMATTING: Define core concept before details with smooth transitions. Place math/chemical equations on standalone ${'$'}${'$'} ... ${'$'}${'$'} lines using real symbols/LaTeX. Never output JSON keys or internal prompt directives in student prose.
        """.trimIndent()
    }

    /**
     * Distills a contiguous page window of a long document into dense, page-anchored academic facts
     * (ideas, definitions, equations, mechanisms, comparisons, exam points) for hierarchical
     * whole-document summary synthesis.
     */
    suspend fun distillDocumentSummaryWindow(
        documentName: String,
        windowIndex: Int,
        totalWindows: Int,
        pageRangeLabel: String,
        windowContent: String,
        language: AppLanguage,
        userSelectedModel: GeminiModelOption,
        auditContext: AiCallAuditContext = AiCallAuditContext(stage = "DOCUMENT_SUMMARY_DISTILL")
    ): String {
        val model = DocumentIntelligenceModelConfig.batchIndexingModel(userSelectedModel, denseBatch = true)
        val prompt = DocumentSummaryPromptBuilder.buildWindowDistillationPrompt(
            documentName = documentName,
            windowIndex = windowIndex,
            totalWindows = totalWindows,
            pageRangeLabel = pageRangeLabel,
            windowContent = windowContent,
            language = language,
            languagePromptHeader = languagePrompt(language, windowContent.take(1000))
        )

        var accumulated = ""
        streamWithResilientFallback(
            selectedModel = model,
            pdfSources = emptyList(),
            pageSnapshots = emptyList(),
            textPrompt = prompt,
            taskLabel = "DocumentSummaryDistill_${windowIndex + 1}_of_$totalWindows",
            taskProfile = AiTaskProfile.KNOWLEDGE_MAP_SYNTHESIS,
            auditContext = auditContext
        ).collect { partial ->
            accumulated = partial
        }
        return accumulated.trim()
    }

    /**
     * Synthesizes the independent whole-document Knowledge Base summary ("ملخص الملف" / "Document Summary")
     * using ALL extracted document pages (or distilled windows for long files), Knowledge Base topics,
     * Knowledge Map overview, and cross-topic relationships.
     */
    suspend fun generateComprehensiveDocumentSummary(
        documentName: String,
        totalPages: Int,
        knowledgeMapBlueprint: String,
        documentSourceMaterial: String,
        language: AppLanguage,
        userSelectedModel: GeminiModelOption,
        regenerationReason: String = "",
        coveredPageNumbers: List<Int> = emptyList(),
        unprocessedPageNumbers: List<Int> = emptyList(),
        ocrPendingPageNumbers: List<Int> = emptyList(),
        hasTables: Boolean = false,
        hasEquations: Boolean = false,
        hasFigures: Boolean = false,
        auditContext: AiCallAuditContext = AiCallAuditContext(stage = "DOCUMENT_SUMMARY")
    ): String {
        val model = DocumentIntelligenceModelConfig.crossTopicSynthesisModel(userSelectedModel)
        val prompt = DocumentSummaryPromptBuilder.buildMasterExamSummaryPrompt(
            documentName = documentName,
            totalPages = totalPages,
            coveredPageNumbers = coveredPageNumbers,
            unprocessedPageNumbers = unprocessedPageNumbers,
            ocrPendingPageNumbers = ocrPendingPageNumbers,
            hasTables = hasTables,
            hasEquations = hasEquations,
            hasFigures = hasFigures,
            knowledgeMapBlueprint = knowledgeMapBlueprint,
            documentSourceMaterial = documentSourceMaterial,
            language = language,
            languagePromptHeader = languagePrompt(language, documentSourceMaterial.take(1200)),
            regenerationReason = regenerationReason
        )

        var accumulated = ""
        streamWithResilientFallback(
            selectedModel = model,
            pdfSources = emptyList(),
            pageSnapshots = emptyList(),
            textPrompt = prompt,
            taskLabel = "DocumentSummaryMaster",
            taskProfile = AiTaskProfile.STUDY_MODE,
            auditContext = auditContext
        ).collect { partial ->
            accumulated = partial
        }
        return accumulated.trim()
    }

    /**
     * Incrementally updates ONLY the affected parts of an existing Document Summary when specific
     * pages are added or reprocessed in the Knowledge Base — preserving unaffected sections and
     * all existing page citations without re-analyzing the entire file.
     */
    suspend fun updateDocumentSummaryIncrementally(
        documentName: String,
        existingSummaryMarkdown: String,
        affectedPages: List<Int>,
        affectedPagesContent: String,
        affectedTopicsContext: String,
        language: AppLanguage,
        userSelectedModel: GeminiModelOption,
        auditContext: AiCallAuditContext = AiCallAuditContext(stage = "DOCUMENT_SUMMARY_INCREMENTAL_UPDATE")
    ): String {
        val model = DocumentIntelligenceModelConfig.crossTopicSynthesisModel(userSelectedModel)
        val citationFmt = if (language == AppLanguage.AR) {
            "[$documentName - صفحة X]"
        } else {
            "[$documentName - p. X]"
        }
        val affectedCsv = affectedPages.joinToString(", ")
        val prompt = """
            You are updating an existing, already-verified "Document Summary / ملخص الملف" for "$documentName" after specific pages were added or reprocessed in the Knowledge Base.
            ${languagePrompt(language, affectedPagesContent.take(1000))}

            AFFECTED / NEWLY UPDATED PAGES: $affectedCsv

            STRICT INCREMENTAL UPDATE RULES (NON-NEGOTIABLE):
            1. Preserve ALL unaffected sections, facts, wording, and page citations from the EXISTING DOCUMENT SUMMARY verbatim wherever they remain valid.
            2. Integrate ONLY the genuinely important academic/exam information from the UPDATED PAGES ($affectedCsv) into the appropriate existing sections (or add a concise subheading if a major new concept/mechanism/comparison appeared).
            3. If an updated page corrects or enriches a previously summarized fact from those same pages, revise ONLY that affected statement cleanly.
            4. Attach exact page citations $citationFmt for every newly added or revised detail, and NEVER delete valid page citations belonging to unaffected pages!
            5. Output the complete, clean updated Markdown document (ready to replace the active summary as the next version in history) without meta-commentary about what you changed.

            EXISTING DOCUMENT SUMMARY:
            $existingSummaryMarkdown

            AFFECTED / NEWLY UPDATED KNOWLEDGE BASE TOPICS:
            $affectedTopicsContext

            NEWLY EXTRACTED / REPROCESSED CONTENT FOR PAGES ($affectedCsv):
            $affectedPagesContent
        """.trimIndent()

        var accumulated = ""
        streamWithResilientFallback(
            selectedModel = model,
            pdfSources = emptyList(),
            pageSnapshots = emptyList(),
            textPrompt = prompt,
            taskLabel = "DocumentSummaryIncrementalUpdate",
            taskProfile = AiTaskProfile.STUDY_MODE,
            auditContext = auditContext
        ).collect { partial ->
            accumulated = partial
        }
        return accumulated.trim()
    }

    /**
     * Instant contextual AI action (Translate / Define / Explain) for text selected directly inside
     * the interactive PDF reader without losing the user's current PDF page, scroll, or zoom state.
     */
    suspend fun quickDocumentSelectionAction(
        action: PdfSelectionAiAction,
        selectedText: String,
        documentName: String,
        pageNumber: Int,
        surroundingPageContext: String = "",
        language: AppLanguage,
        userSelectedModel: GeminiModelOption,
        auditContext: AiCallAuditContext = AiCallAuditContext(stage = "PDF_SELECTION_ACTION")
    ): String {
        val cleanSelection = selectedText.trim()
        if (cleanSelection.isEmpty()) return ""
        val taskInstruction = when (action) {
            PdfSelectionAiAction.TRANSLATE -> if (language == AppLanguage.AR) {
                """
                ترجم النص المحدد بدقة علمية واضحة إلى العربية الفصحى التعليمية (مع إبقاء المصطلحات العلمية الدقيقة بين قوسين بالإنجليزية إذا كانت مهمة)، وإذا كان النص عربياً فأعد صياغته/ترجمته للإنجليزية الأكاديمية الواضحة أو اشرح معناه العلمي.
                أظهر الترجمة مباشرة دون مقدمات مطولة.
                """.trimIndent()
            } else {
                """
                Provide a clear, accurate academic translation into English (preserving key technical terms). If the text is already in English, provide a concise Arabic + plain-English equivalent.
                """.trimIndent()
            }
            PdfSelectionAiAction.DEFINE -> if (language == AppLanguage.AR) {
                """
                عرّف المصطلح أو العبارة المحددة تعريفاً علمياً دقيقاً ومركزاً للطالب الجامعي:
                1) التعريف العلمي الدقيق (مع إبقاء المصطلح الإنجليزي بين قوسين).
                2) الوظيفة / الأهمية أو الفكرة الجوهرية في سياق الصفحة.
                3) مثال سريع أو نقطة امتحان مميزة إن وجدت.
                """.trimIndent()
            } else {
                """
                Define the selected term or phrase clearly for a university student:
                1) Concise scientific definition.
                2) Role/significance in the page context.
                3) Key distinction or exam tip if relevant.
                """.trimIndent()
            }
            PdfSelectionAiAction.EXPLAIN -> if (language == AppLanguage.AR) {
                """
                اشرح المقطع المحدد شرحاً أكاديمياً مبسطاً وواضحاً للطالب:
                - وضّح المعنى والآلية خطوة بخطوة إذا تضمّن عملية أو قاعدة.
                - احتفظ بالمصطلحات العلمية الدقيقة بالإنجليزية بين قوسين.
                - ركّز على الفهم العملي السريع.
                """.trimIndent()
            } else {
                """
                Explain the selected passage clearly and concisely:
                - Break down the core idea and any mechanism or rule step by step.
                - Keep technical terminology accurate and focus on fast comprehension.
                """.trimIndent()
            }
        }

        val contextExcerpt = surroundingPageContext.trim().take(1800)
        val prompt = """
            You are ScholarAI's fast in-reader academic assistant helping a student reading "$documentName" (Page $pageNumber).
            ${languagePrompt(language, cleanSelection)}

            ACTION REQUESTED: ${action.name}
            $taskInstruction

            SELECTED TEXT:
            "$cleanSelection"

            ${if (contextExcerpt.isNotBlank()) "SURROUNDING PAGE CONTEXT (Page $pageNumber):\n$contextExcerpt" else ""}
        """.trimIndent()

        var accumulated = ""
        streamWithResilientFallback(
            selectedModel = userSelectedModel,
            pdfSources = emptyList(),
            pageSnapshots = emptyList(),
            textPrompt = prompt,
            taskLabel = "PdfSelection_${action.name}",
            taskProfile = AiTaskProfile.TUTOR_CHAT,
            auditContext = auditContext
        ).collect { partial ->
            accumulated = partial
        }
        return accumulated.trim()
    }
}

/**
 * Collects a stream with separate first-token, inter-chunk idle, and maximum total duration budgets
 * so healthy long explanations/summaries are never prematurely severed at 25 seconds while stalled
 * streams still fail fast and cascade cleanly.
 */
internal suspend fun <T> collectWithStallTimeout(
    source: Flow<T>,
    firstItemTimeoutMs: Long,
    idleItemTimeoutMs: Long,
    maxTotalDurationMs: Long,
    onItem: suspend (T) -> Unit
) = coroutineScope {
    val channel = Channel<Result<T>>(Channel.UNLIMITED)
    val producer = launch {
        try {
            source.collect { item ->
                channel.send(Result.success(item))
            }
            channel.close()
        } catch (e: CancellationException) {
            channel.close(e)
            throw e
        } catch (t: Throwable) {
            channel.send(Result.failure(t))
            channel.close()
        }
    }
    val startedAt = System.currentTimeMillis()
    var receivedAny = false
    try {
        while (true) {
            val remainingTotal = maxTotalDurationMs - (System.currentTimeMillis() - startedAt)
            if (remainingTotal <= 0L) {
                withTimeout(1L) { delay(50L) }
            }
            val stepLimit = minOf(
                if (receivedAny) idleItemTimeoutMs else firstItemTimeoutMs,
                remainingTotal.coerceAtLeast(1L)
            )
            val received = withTimeout(stepLimit) { channel.receiveCatching() }
            if (received.isClosed) {
                val err = received.exceptionOrNull()
                if (err != null) throw err
                break
            }
            received.getOrThrow().fold(
                onSuccess = { item ->
                    receivedAny = true
                    onItem(item)
                },
                onFailure = { err -> throw err }
            )
        }
    } finally {
        producer.cancel()
        channel.close()
    }
}
