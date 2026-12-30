package com.example.core

import com.example.data.ai.GeminiModelOption
import kotlinx.coroutines.TimeoutCancellationException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

import com.example.data.ai.ModelAvailabilityState
import com.example.data.ai.ModelQuotaStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

data class ModelExecutionResolution(
    val requestedModelId: String,
    val attemptedModelId: String,
    val actualModelId: String,
    val wasFallback: Boolean,
    val wasRouted: Boolean,
    val routingNote: String
)

/**
 * Full-Catalog, Quota-Aware Gemini Model Cascade Manager.
 *
 * Includes ALL currently active supported Gemini 4 & Gemini 3 models (3.8 Flash, 3.6 Flash,
 * 3.5 Flash compatibility, 3.5 Flash-Lite, plus live models discovered from the user's API key),
 * never includes retired 1.x/2.x/3.1 models, and automatically advances to the next available
 * model whenever a model's tokens/quota are exhausted (HTTP 429) or unavailable (HTTP 404).
 */
object AiFallbackPolicy {

    private data class ExhaustedEntry(
        val exhaustedUntilMs: Long,
        val reason: String,
        val isUnavailable404: Boolean = false
    )

    private const val DEFAULT_RPM_COOLDOWN_MS = 65_000L
    internal const val DAILY_OR_UNAVAILABLE_COOLDOWN_MS = 24L * 60L * 60_000L

    /**
     * Canonical full priority cascade across all free-tier active Gemini generations
     * (paid Blaze-plan Gemini models are intentionally excluded).
     * `gemini-3.5-flash-lite` sits at the very end as the final ultra-light fallback so
     * higher-capability free models are always utilized before falling back to Lite.
     */
    val FULL_CASCADE_ORDER: List<String> = listOf(
        GeminiModelOption.GEMINI_4_HYDROGEN.modelId,
        GeminiModelOption.GEMINI_3_8_FLASH.modelId,
        GeminiModelOption.GEMINI_3_6_FLASH.modelId,
        GeminiModelOption.GEMINI_3_5_FLASH.modelId,
        GeminiModelOption.GEMINI_3_5_FLASH_LITE.modelId
    )

    private const val DEFAULT_OVERLOAD_COOLDOWN_MS = 45_000L
    private val exhaustedModels = ConcurrentHashMap<String, ExhaustedEntry>()
    private val temporarilyOverloadedModels = ConcurrentHashMap<String, Long>()
    private val _quotaVersion = MutableStateFlow(0L)
    val quotaVersion: StateFlow<Long> = _quotaVersion.asStateFlow()

    @Volatile
    private var exhaustedPersistenceListener: ((Map<String, Pair<Long, String>>) -> Unit)? = null

    @Volatile
    var lastWorkingModelId: String = ""
        private set

    fun setExhaustedPersistenceListener(listener: ((Map<String, Pair<Long, String>>) -> Unit)?) {
        exhaustedPersistenceListener = listener
    }

    fun exportExhaustedModels(nowMs: Long = System.currentTimeMillis()): Map<String, Pair<Long, String>> {
        val result = linkedMapOf<String, Pair<Long, String>>()
        val iterator = exhaustedModels.entries.iterator()
        while (iterator.hasNext()) {
            val (key, entry) = iterator.next()
            if (nowMs < entry.exhaustedUntilMs) {
                result[key] = entry.exhaustedUntilMs to entry.reason
            } else {
                iterator.remove()
            }
        }
        return result
    }

    fun restoreExhaustedModels(
        entries: Map<String, Pair<Long, String>>,
        nowMs: Long = System.currentTimeMillis()
    ) {
        var changed = false
        for ((rawKey, pair) in entries) {
            val key = rawKey.trim().lowercase()
            val (untilMs, reason) = pair
            if (key.isNotEmpty() && nowMs < untilMs) {
                val existing = exhaustedModels[key]
                if (existing == null || untilMs > existing.exhaustedUntilMs) {
                    exhaustedModels[key] = ExhaustedEntry(untilMs, reason.take(140))
                    changed = true
                }
            }
        }
        if (changed) {
            _quotaVersion.value = _quotaVersion.value + 1L
        }
    }

    private fun notifyPersistenceChanged(nowMs: Long = System.currentTimeMillis()) {
        exhaustedPersistenceListener?.invoke(exportExhaustedModels(nowMs))
    }

    fun isSupportedActiveTextModel(modelId: String): Boolean {
        val lower = modelId.trim().lowercase()
        return lower.startsWith("gemini-") &&
            !lower.contains("tts") &&
            !lower.contains("image") &&
            !lower.contains("banana") &&
            !lower.contains("embedding") &&
            !lower.contains("aqa") &&
            !lower.contains("veo") &&
            !lower.contains("imagen") &&
            !lower.contains("live") &&
            !lower.contains("transcribe") &&
            !lower.contains("thinking") &&
            // Exclude paid Blaze-plan Gemini models (Carbon / Argon / Neon / Pro / Ultra)
            !lower.contains("carbon") &&
            !lower.contains("argon") &&
            !lower.contains("neon") &&
            !lower.contains("-pro") &&
            !lower.contains("ultra") &&
            !lower.startsWith("gemini-1.") &&
            !lower.startsWith("gemini-2.") &&
            !lower.startsWith("gemini-3.1-")
    }

    /**
     * Ranks discovered Gemini models from highest capability / newest generation down to
     * `flash-lite` as the final fallback (never promoting flash-lite ahead of flagship/flash models).
     */
    fun capabilityRank(modelId: String): Int {
        val lower = modelId.trim().lowercase()
        val staticIdx = FULL_CASCADE_ORDER.indexOfFirst { it.equals(lower, ignoreCase = true) }
        if (staticIdx >= 0) return staticIdx
        return when {
            lower.startsWith("gemini-4") && !lower.contains("lite") -> 10
            lower.startsWith("gemini-4") -> 15
            lower.startsWith("gemini-3") && lower.contains("pro") -> 20
            lower.startsWith("gemini-3") && lower.contains("flash") && !lower.contains("lite") -> 30
            lower.startsWith("gemini-3") && !lower.contains("lite") -> 35
            lower.contains("flash-lite") || lower.contains("lite") -> 90
            else -> 50
        }
    }

    fun isModelExhausted(modelId: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val key = modelId.trim().lowercase()
        val entry = exhaustedModels[key] ?: return false
        if (nowMs >= entry.exhaustedUntilMs) {
            exhaustedModels.remove(key, entry)
            return false
        }
        return true
    }

    fun markModelExhausted(
        modelId: String,
        errorMessage: String = "",
        isDailyOrUnavailable: Boolean = false,
        isUnavailable404: Boolean = false,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val key = modelId.trim().lowercase()
        if (key.isEmpty()) return
        val lowerMsg = errorMessage.lowercase()
        val parsedRetryMs = parseRetryDelayMs(errorMessage)
        val detected404 = isUnavailable404 ||
            lowerMsg.contains("http 404") ||
            lowerMsg.contains("not found") ||
            lowerMsg.contains("no longer available") ||
            lowerMsg.contains("not supported for generatecontent")
        val isHardQuotaOrMissing = isDailyOrUnavailable ||
            detected404 ||
            lowerMsg.contains("limit: 0") ||
            lowerMsg.contains("per_day") ||
            lowerMsg.contains("per day")

        val cooldownMs = when {
            isHardQuotaOrMissing -> DAILY_OR_UNAVAILABLE_COOLDOWN_MS
            parsedRetryMs != null -> parsedRetryMs.coerceIn(30_000L, 30 * 60_000L)
            else -> DEFAULT_RPM_COOLDOWN_MS
        }
        exhaustedModels[key] = ExhaustedEntry(
            exhaustedUntilMs = nowMs + cooldownMs,
            reason = errorMessage.take(140),
            isUnavailable404 = detected404
        )
        _quotaVersion.value = _quotaVersion.value + 1L
        notifyPersistenceChanged(nowMs)
    }

    /**
     * Temporarily deprioritizes a model that just returned HTTP 503 / 502 / 504 or timed out
     * before streaming, so subsequent sections/retries route directly to healthy models for 45s
     * without falsely marking the model as quota-exhausted in UI.
     */
    fun markModelTemporarilyOverloaded(
        modelId: String,
        cooldownMs: Long = DEFAULT_OVERLOAD_COOLDOWN_MS,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val key = modelId.trim().lowercase()
        if (key.isEmpty()) return
        val until = nowMs + cooldownMs.coerceIn(15_000L, 120_000L)
        temporarilyOverloadedModels[key] = until
        // Also deprioritize compatibility-routed alias targeting the same overloaded backend (3.5 -> 3.6)
        GeminiModelOption.findExactOrNull(key)?.compatibilityRoutedTo?.lowercase()?.let { target ->
            temporarilyOverloadedModels[target] = until
        }
        GeminiModelOption.entries
            .filter { it.compatibilityRoutedTo?.equals(key, ignoreCase = true) == true }
            .forEach { alias -> temporarilyOverloadedModels[alias.modelId.lowercase()] = until }
    }

    fun markModelHealthy(modelId: String) {
        val key = modelId.trim().lowercase()
        if (key.isEmpty()) return
        lastWorkingModelId = modelId.trim()
        temporarilyOverloadedModels.remove(key)
        if (exhaustedModels.remove(key) != null) {
            _quotaVersion.value = _quotaVersion.value + 1L
            notifyPersistenceChanged()
        }
    }

    fun clearExhaustedModels() {
        lastWorkingModelId = ""
        temporarilyOverloadedModels.clear()
        if (exhaustedModels.isNotEmpty()) {
            exhaustedModels.clear()
            _quotaVersion.value = _quotaVersion.value + 1L
            notifyPersistenceChanged()
        }
    }

    /**
     * Resolves transparent model execution telemetry separating:
     * - [requestedModelId]: what the user or caller originally asked for (e.g., `gemini-3.5-flash`)
     * - [attemptedModelId]: which cascade candidate was actually invoked over HTTP
     * - [actualModelId]: the `modelVersion` reported back by Gemini API (e.g., `gemini-3.6-flash`)
     */
    fun resolveExecutionMetadata(
        requestedModelId: String,
        attemptedModelId: String,
        reportedModelVersion: String
    ): ModelExecutionResolution {
        val cleanRequested = requestedModelId.removePrefix("models/").trim().ifBlank { attemptedModelId.trim() }
        val cleanAttempted = attemptedModelId.removePrefix("models/").trim().ifBlank { cleanRequested }
        val cleanReported = reportedModelVersion.removePrefix("models/").trim()
        val actual = cleanReported.ifBlank { cleanAttempted }
        val wasFallback = !cleanAttempted.equals(cleanRequested, ignoreCase = true)
        val wasServerRouted = cleanReported.isNotBlank() && !cleanReported.equals(cleanAttempted, ignoreCase = true)
        val isKnown35To36Route = cleanAttempted.equals(GeminiModelOption.GEMINI_3_5_FLASH.modelId, ignoreCase = true) &&
            actual.startsWith("gemini-3.6-flash", ignoreCase = true)
        val note = when {
            wasServerRouted && isKnown35To36Route ->
                "$cleanRequested → $actual (API auto-routed 3.5 → 3.6)"
            wasServerRouted && wasFallback ->
                "$cleanRequested → fallback $cleanAttempted → $actual"
            wasServerRouted ->
                "$cleanAttempted → $actual (API routed)"
            wasFallback ->
                "$cleanRequested → $actual (fallback)"
            else -> ""
        }
        return ModelExecutionResolution(
            requestedModelId = cleanRequested,
            attemptedModelId = cleanAttempted,
            actualModelId = actual,
            wasFallback = wasFallback,
            wasRouted = wasServerRouted,
            routingNote = note
        )
    }

    fun getQuotaStatusMap(
        nowMs: Long = System.currentTimeMillis(),
        liveDiscoveredModels: Collection<String> = emptyList()
    ): Map<String, ModelQuotaStatus> {
        val liveLowerSet = liveDiscoveredModels.map { it.removePrefix("models/").trim().lowercase() }.toSet()
        val allTrackedIds = GeminiModelOption.entries.map { it.modelId }
        return allTrackedIds.associateWith { id ->
            val key = id.lowercase()
            val option = GeminiModelOption.findExactOrNull(id)
            val entry = exhaustedModels[key]
            if (entry != null && nowMs < entry.exhaustedUntilMs) {
                val state = if (entry.isUnavailable404) {
                    ModelAvailabilityState.UNAVAILABLE_404
                } else {
                    ModelAvailabilityState.QUOTA_EXHAUSTED
                }
                ModelQuotaStatus(
                    modelId = id,
                    isExhausted = true,
                    cooldownRemainingSeconds = ((entry.exhaustedUntilMs - nowMs) / 1000L).coerceAtLeast(1L),
                    reason = entry.reason,
                    availabilityState = state,
                    isUnavailable404 = entry.isUnavailable404,
                    routedTargetModelId = option?.compatibilityRoutedTo
                )
            } else {
                if (entry != null) exhaustedModels.remove(key, entry)
                val state = when {
                    option?.compatibilityRoutedTo != null -> ModelAvailabilityState.COMPATIBILITY_ROUTED
                    liveLowerSet.isNotEmpty() && key in liveLowerSet -> ModelAvailabilityState.LIVE_VERIFIED
                    else -> ModelAvailabilityState.AVAILABLE
                }
                ModelQuotaStatus(
                    modelId = id,
                    isExhausted = false,
                    availabilityState = state,
                    routedTargetModelId = option?.compatibilityRoutedTo
                )
            }
        }
    }

    /**
     * Builds the FULL ordered cascade starting from [selectedModel], then stepping through
     * EVERY remaining supported Gemini model down to the final supported version (`gemini-3.5-flash-lite`),
     * plus any additional live discovered models from the API key.
     *
     * Quota-exhausted models are automatically bypassed in favor of models that still have tokens;
     * if every model is currently in cooldown, they are returned ordered by earliest cooldown expiry
     * so the user can always probe again.
     */
    fun buildCandidateModelIds(
        selectedModel: GeminiModelOption,
        extraDiscoveredModels: List<String> = emptyList(),
        nowMs: Long = System.currentTimeMillis()
    ): List<String> {
        val fullBaseOrder = buildFullStaticOrder(selectedModel)
        val filteredDiscovered = extraDiscoveredModels
            .map { it.trim() }
            .filter { isSupportedActiveTextModel(it) }
            .sortedBy { capabilityRank(it) }

        val combined = (fullBaseOrder + filteredDiscovered)
            .distinctBy { it.lowercase() }

        return orderByQuotaAvailability(combined, nowMs)
    }

    fun orderByQuotaAvailability(
        candidates: List<String>,
        nowMs: Long = System.currentTimeMillis()
    ): List<String> {
        val distinct = candidates.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
        if (distinct.isEmpty()) return FULL_CASCADE_ORDER

        val available = mutableListOf<String>()
        val overloaded = mutableListOf<Pair<String, Long>>()
        val exhausted = mutableListOf<Pair<String, Long>>()

        for (id in distinct) {
            val key = id.lowercase()
            val entry = exhaustedModels[key]
            if (entry != null && nowMs < entry.exhaustedUntilMs) {
                exhausted.add(id to entry.exhaustedUntilMs)
                continue
            } else if (entry != null) {
                exhaustedModels.remove(key, entry)
            }

            val overloadUntil = temporarilyOverloadedModels[key]
            if (overloadUntil != null && nowMs < overloadUntil) {
                overloaded.add(id to overloadUntil)
            } else {
                if (overloadUntil != null) temporarilyOverloadedModels.remove(key, overloadUntil)
                available.add(id)
            }
        }

        // If the primary preferred model is currently bypassed (overloaded or quota-exhausted)
        // and we have a proven healthy lastWorkingModelId among available candidates, promote it first
        // so consecutive sections (e.g. DeepTopicTeach 2..5) stop hitting overloaded models repeatedly.
        val primaryKey = distinct.first().lowercase()
        val primaryBypassed = available.none { it.equals(primaryKey, ignoreCase = true) }
        val stickyModel = lastWorkingModelId.trim()
        if (primaryBypassed && stickyModel.isNotEmpty()) {
            val stickyIdx = available.indexOfFirst { it.equals(stickyModel, ignoreCase = true) }
            if (stickyIdx > 0) {
                val promoted = available.removeAt(stickyIdx)
                available.add(0, promoted)
            }
        }

        // Always try healthy models first, then briefly-overloaded (503/timeout) models, then quota-exhausted models
        val overloadedTail = overloaded.sortedBy { it.second }.map { it.first }
        val exhaustedTail = exhausted.sortedBy { it.second }.map { it.first }
        return available + overloadedTail + exhaustedTail
    }

    private fun buildFullStaticOrder(selectedModel: GeminiModelOption): List<String> {
        // Start with the preferred Gemini version, cascade through every remaining
        // supported Gemini version (preserving 3.5-flash-lite as final fallback).
        return when (selectedModel) {
            GeminiModelOption.GEMINI_4_HYDROGEN -> listOf(
                GeminiModelOption.GEMINI_4_HYDROGEN.modelId,
                GeminiModelOption.GEMINI_3_8_FLASH.modelId,
                GeminiModelOption.GEMINI_3_6_FLASH.modelId,
                GeminiModelOption.GEMINI_3_5_FLASH.modelId,
                GeminiModelOption.GEMINI_3_5_FLASH_LITE.modelId
            )
            GeminiModelOption.GEMINI_3_8_FLASH -> listOf(
                GeminiModelOption.GEMINI_3_8_FLASH.modelId,
                GeminiModelOption.GEMINI_3_6_FLASH.modelId,
                GeminiModelOption.GEMINI_3_5_FLASH.modelId,
                GeminiModelOption.GEMINI_4_HYDROGEN.modelId,
                GeminiModelOption.GEMINI_3_5_FLASH_LITE.modelId
            )
            GeminiModelOption.GEMINI_3_6_FLASH -> listOf(
                GeminiModelOption.GEMINI_3_6_FLASH.modelId,
                GeminiModelOption.GEMINI_3_8_FLASH.modelId,
                GeminiModelOption.GEMINI_3_5_FLASH.modelId,
                GeminiModelOption.GEMINI_4_HYDROGEN.modelId,
                GeminiModelOption.GEMINI_3_5_FLASH_LITE.modelId
            )
            GeminiModelOption.GEMINI_3_5_FLASH -> listOf(
                GeminiModelOption.GEMINI_3_5_FLASH.modelId,
                GeminiModelOption.GEMINI_3_6_FLASH.modelId,
                GeminiModelOption.GEMINI_3_8_FLASH.modelId,
                GeminiModelOption.GEMINI_4_HYDROGEN.modelId,
                GeminiModelOption.GEMINI_3_5_FLASH_LITE.modelId
            )
            GeminiModelOption.GEMINI_3_5_FLASH_LITE -> listOf(
                GeminiModelOption.GEMINI_3_5_FLASH_LITE.modelId,
                GeminiModelOption.GEMINI_3_6_FLASH.modelId,
                GeminiModelOption.GEMINI_3_8_FLASH.modelId,
                GeminiModelOption.GEMINI_3_5_FLASH.modelId,
                GeminiModelOption.GEMINI_4_HYDROGEN.modelId
            )
        }
    }

    private fun parseRetryDelayMs(errorMessage: String): Long? {
        if (errorMessage.isBlank()) return null
        val hmsMatch = Regex("retry\\s+in\\s+(?:(\\d+)h)?(?:(\\d+)m)?(\\d+(?:\\.\\d+)?)s", RegexOption.IGNORE_CASE)
            .find(errorMessage)
        if (hmsMatch != null) {
            val h = hmsMatch.groupValues[1].toLongOrNull() ?: 0L
            val m = hmsMatch.groupValues[2].toLongOrNull() ?: 0L
            val s = hmsMatch.groupValues[3].toDoubleOrNull() ?: 0.0
            val totalMs = ((h * 3600L + m * 60L) * 1000L) + (s * 1000.0).toLong()
            if (totalMs > 0L) return totalMs
        }
        val secMatch = Regex("retry-after[:\\s]+(\\d+(?:\\.\\d+)?)", RegexOption.IGNORE_CASE)
            .find(errorMessage)
        val sec = secMatch?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: return null
        return (sec * 1000.0).toLong()
    }
}

/**
 * Pure file naming utilities ensuring multi-format renames preserve `.docx`, `.pptx`, `.txt`, `.jpg`, `.png`, etc.
 */
object FileNameUtils {
    private val supportedExtensions = setOf(
        ".pdf", ".docx", ".pptx", ".txt", ".md", ".csv",
        ".jpg", ".jpeg", ".png", ".webp"
    )

    fun splitBaseAndExtension(fileName: String): Pair<String, String> {
        val trimmed = fileName.trim()
        val lastDot = trimmed.lastIndexOf('.')
        if (lastDot <= 0 || lastDot >= trimmed.lastIndex) {
            return trimmed to ""
        }
        val base = trimmed.substring(0, lastDot)
        val ext = trimmed.substring(lastDot)
        return base to ext
    }

    fun preserveExtensionOnRename(
        oldFileName: String,
        newInput: String,
        defaultExtension: String = ".pdf"
    ): String {
        val cleanInput = newInput.trim()
        if (cleanInput.isEmpty()) return oldFileName.trim()

        val (_, oldExt) = splitBaseAndExtension(oldFileName)
        val targetExt = oldExt.ifBlank { defaultExtension }
        val lowerInput = cleanInput.lowercase()

        if (targetExt.isNotBlank() && lowerInput.endsWith(targetExt.lowercase())) {
            return cleanInput
        }

        // If user explicitly provided a recognized extension that matches a valid file type, respect it;
        // otherwise preserve the original file's extension without mangling.
        val (_, inputExt) = splitBaseAndExtension(cleanInput)
        if (inputExt.isNotBlank() && inputExt.lowercase() in supportedExtensions && oldExt.isBlank()) {
            return cleanInput
        }

        val cleanBase = if (targetExt.isNotBlank() && lowerInput.endsWith(".")) {
            cleanInput.dropLast(1)
        } else {
            cleanInput
        }
        return if (targetExt.isNotBlank()) "$cleanBase$targetExt" else cleanBase
    }
}

enum class StudyErrorCategory {
    APP_CHECK_OR_FIREBASE_TOKEN,
    CLOUD_ACCESS_DENIED,
    INVALID_CUSTOM_API_KEY,
    QUOTA_LIMIT,
    MODEL_UNAVAILABLE,
    INVALID_REQUEST,
    SERVER_OVERLOAD,
    TIMEOUT,
    NETWORK,
    GENERAL
}

/**
 * Huawei / HarmonyOS / EMUI hardware & GMS compatibility utilities.
 */
object HuaweiDeviceCompat {
    fun isHuaweiOrHonorDevice(
        manufacturer: String = android.os.Build.MANUFACTURER.orEmpty(),
        brand: String = android.os.Build.BRAND.orEmpty()
    ): Boolean {
        val combined = "$manufacturer $brand".lowercase()
        return combined.contains("huawei") ||
            combined.contains("honor") ||
            combined.contains("hisilicon")
    }

    fun isGooglePlayServicesAvailable(context: android.content.Context): Boolean {
        return runCatching {
            val info = context.packageManager.getPackageInfo("com.google.android.gms", 0)
            info != null
        }.getOrDefault(false)
    }
}

/**
 * Walks deep cause chains and translates cryptic Firebase/AppCheck/REST quota walls into
 * short, actionable Arabic & English diagnostics.
 */
object StudyErrorFormatter {

    private val urlRegex = Regex("https?://\\S+")
    private val whitespaceRegex = Regex("\\s+")

    fun collectCauseChainMessages(error: Throwable, maxDepth: Int = 6): List<String> =
        generateSequence(error) { it.cause }
            .take(maxDepth)
            .flatMap { throwable ->
                sequenceOf(
                    throwable.javaClass.simpleName,
                    throwable.localizedMessage?.trim().orEmpty(),
                    throwable.message?.trim().orEmpty()
                )
            }
            .filter { it.isNotBlank() }
            .distinct()
            .toList()

    fun isAppCheckError(error: Throwable): Boolean {
        val combined = collectCauseChainMessages(error).joinToString(" ").lowercase()
        return containsAppCheckSignature(combined)
    }

    fun isAuthOrAppCheckError(error: Throwable): Boolean {
        val combined = collectCauseChainMessages(error).joinToString(" ").lowercase()
        return containsAppCheckSignature(combined) ||
            containsInvalidKeySignature(combined) ||
            combined.contains("http 401") ||
            combined.contains("http 403") ||
            combined.contains("permission_denied") ||
            combined.contains("permission denied") ||
            combined.contains("unauthenticated")
    }

    fun isTransientOverloadOrRateLimit(error: Throwable): Boolean {
        val combined = collectCauseChainMessages(error).joinToString(" ").lowercase()
        return containsServerOverloadSignature(combined) || containsQuotaSignature(combined)
    }

    fun isQuotaExhaustedError(error: Throwable): Boolean {
        val combined = collectCauseChainMessages(error).joinToString(" ").lowercase()
        return containsQuotaSignature(combined)
    }

    fun isModelUnavailableOrNotFoundError(error: Throwable): Boolean {
        val combined = collectCauseChainMessages(error).joinToString(" ").lowercase()
        return combined.contains("http 404") ||
            combined.contains("status 404") ||
            combined.contains("not found") ||
            combined.contains("no longer available") ||
            combined.contains("not supported for generatecontent") ||
            combined.contains("billing") ||
            combined.contains("blaze")
    }

    fun isVertexApiDisabledError(error: Throwable): Boolean {
        val combined = collectCauseChainMessages(error).joinToString(" ").lowercase()
        return containsVertexApiDisabledSignature(combined)
    }

    fun classifyError(error: Throwable, hasCustomApiKey: Boolean): StudyErrorCategory {
        val chain = generateSequence(error) { it.cause }.take(6).toList()
        val combined = collectCauseChainMessages(error).joinToString(" ").lowercase()

        // Explicit Firebase App Check / "firebase token" / placeholder token always points to App Check
        if (containsAppCheckSignature(combined)) {
            return StudyErrorCategory.APP_CHECK_OR_FIREBASE_TOKEN
        }

        if (containsServerOverloadSignature(combined)) {
            return StudyErrorCategory.SERVER_OVERLOAD
        }

        if (containsQuotaSignature(combined)) {
            return StudyErrorCategory.QUOTA_LIMIT
        }

        if (hasCustomApiKey && (
                containsVertexApiDisabledSignature(combined) ||
                    containsInvalidKeySignature(combined) ||
                    combined.contains("http 401") ||
                    combined.contains("http 403") ||
                    combined.contains("status 401") ||
                    combined.contains("status 403")
                )
        ) {
            return StudyErrorCategory.INVALID_CUSTOM_API_KEY
        }

        if (combined.contains("http 404") ||
            combined.contains("status 404") ||
            combined.contains("not supported for generatecontent") ||
            combined.contains("no longer available") ||
            (combined.contains("models/") && combined.contains("not found"))
        ) {
            return StudyErrorCategory.MODEL_UNAVAILABLE
        }

        if (combined.contains("http 400") ||
            combined.contains("status 400") ||
            combined.contains("invalid_argument") ||
            combined.contains("invalid argument")
        ) {
            return StudyErrorCategory.INVALID_REQUEST
        }

        // A generic HTTP rejection alone cannot identify the attestation provider.
        if (!hasCustomApiKey && (
                combined.contains("http 401") ||
                    combined.contains("http 403") ||
                    combined.contains("status 401") ||
                    combined.contains("status 403") ||
                    combined.contains("unauthenticated") ||
                    combined.contains("permission_denied") ||
                    combined.contains("permission denied") ||
                    combined.contains("attestation") ||
                    combined.contains("auth token") ||
                    combined.contains("invalid token") ||
                    combined.contains("token fetch") ||
                    combined.contains("obtain token")
                )
        ) {
            return StudyErrorCategory.CLOUD_ACCESS_DENIED
        }

        if (chain.any { it is TimeoutCancellationException || it is SocketTimeoutException } ||
            combined.contains("timed out") ||
            combined.contains("timeout")
        ) {
            return StudyErrorCategory.TIMEOUT
        }

        if (chain.any { it is UnknownHostException || it is ConnectException } ||
            combined.contains("unable to resolve host") ||
            combined.contains("failed to connect") ||
            combined.contains("no address associated")
        ) {
            return StudyErrorCategory.NETWORK
        }

        return StudyErrorCategory.GENERAL
    }

    fun formatDetailedError(
        error: Throwable,
        isArabic: Boolean,
        hasCustomApiKey: Boolean,
        fallbackAr: String,
        fallbackEn: String
    ): String {
        val base = if (isArabic) fallbackAr else com.example.core.uiLabel(fallbackEn)
        val diag = com.example.data.ai.AiErrorDiagnostics.classify(error)
        if (diag.category == com.example.data.ai.AiNetworkErrorCategory.HTTP_413_PAYLOAD_TOO_LARGE ||
            diag.category == com.example.data.ai.AiNetworkErrorCategory.STREAMING_INTERRUPTED ||
            diag.category == com.example.data.ai.AiNetworkErrorCategory.INVALID_JSON_RESPONSE ||
            diag.category == com.example.data.ai.AiNetworkErrorCategory.EMPTY_RESPONSE_BLOCKED ||
            diag.category == com.example.data.ai.AiNetworkErrorCategory.EMPTY_RESPONSE_THOUGHT_ONLY ||
            diag.category == com.example.data.ai.AiNetworkErrorCategory.EMPTY_RESPONSE_NO_CONTENT
        ) {
            val hint = if (isArabic) diag.userMessageAr else com.example.core.uiLabel(diag.userMessageEn)
            return "$base\n$hint"
        }
        return when (classifyError(error, hasCustomApiKey)) {
            StudyErrorCategory.APP_CHECK_OR_FIREBASE_TOKEN -> {
                val hint = if (isArabic) {
                    "تعذّر التحقق من أمان الجهاز (Firebase App Check). تحقق من الاتصال وخدمات Google، وإذا كان التطبيق مبنياً من GitHub فتأكد من تطابق بصمة التوقيع (SHA-1/SHA-256) ومفتاح recaptcha_site_key في Firebase (أو إعداد FIREBASE_APPCHECK_DEBUG_TOKEN لبناء Debug)."
                } else {
                    "${com.example.core.uiLabel("Device verification failed (Firebase App Check). Check your connection and Google services. For GitHub-built APKs, verify the signing SHA-1/SHA-256 and recaptcha_site_key match Firebase (or configure FIREBASE_APPCHECK_DEBUG_TOKEN for Debug builds")})."
                }
                "$base\n$hint"
            }

            StudyErrorCategory.CLOUD_ACCESS_DENIED -> if (isArabic) {
                "$base\nرفضت الخدمة الطلب. تحقق من تسجيل الدخول وصلاحيات خدمة الذكاء الاصطناعي."
            } else {
                "$base\n${com.example.core.uiLabel("Cloud access was denied. Check sign-in and AI service permissions")}."
            }

            StudyErrorCategory.INVALID_CUSTOM_API_KEY -> {
                val hint = if (isVertexApiDisabledError(error)) {
                    if (isArabic) {
                        "مفتاح Vertex Express (AQ.) يتطلب تفعيل واجهة Vertex AI / Agent Platform API (aiplatform.googleapis.com) في مشروع Google Cloud Console، أو يمكنك استبداله بمفتاح Google AI Studio مجاني يبدأ بـ AIza... ليعمل فوراً بدون إعدادات سحابية."
                    } else {
                        "${com.example.core.uiLabel("Your Vertex Express key (AQ.) requires enabling Vertex AI / Agent Platform API (aiplatform.googleapis.com) in Google Cloud Console, or switch to a free Google AI Studio key (AIza...) to work immediately with zero setup")}."
                    }
                } else {
                    if (isArabic) {
                        "مفتاح Gemini API المدخل غير صالح أو لا يملك الصلاحية. تحقّق من المفتاح في «محرك Gemini / مفتاح API» (يُفضّل مفتاح AIza... من Google AI Studio)."
                    } else {
                        "${com.example.core.uiLabel("Your custom Gemini API key appears invalid or lacks permission. Please verify it in")} \"${com.example.core.uiLabel("AI Engine / API Key")}\" (${com.example.core.uiLabel("AIza... Google AI Studio keys are recommended")})."
                    }
                }
                "$base\n$hint"
            }

            StudyErrorCategory.QUOTA_LIMIT -> {
                val hint = if (isArabic) {
                    "تم تجاوز الحصة المجانية المؤقتة لهذا النموذج. بدّل النموذج إلى «Gemini 3.8 Flash» أو «3.6 Flash» أو «3.5 Flash-Lite» أو أدخل مفتاح AI Studio من «محرك Gemini»."
                } else {
                    "${com.example.core.uiLabel("Temporary Gemini quota limit reached on this model. Switch to Gemini 3.8 Flash / 3.6 Flash / 3.5 Flash-Lite or add an AI Studio key via AI Engine settings")}."
                }
                "$base\n$hint"
            }

            StudyErrorCategory.MODEL_UNAVAILABLE -> {
                val hint = if (isArabic) {
                    "النموذج المطلوب غير متاح حالياً على هذا المفتاح (HTTP 404). سيحوّل التطبيق تلقائياً أو يمكنك اختيار «Gemini 3.8 Flash» أو «Gemini 3.6 Flash»."
                } else {
                    "${com.example.core.uiLabel("The requested model is currently unavailable on this API key (HTTP 404). The app will cascade automatically, or select Gemini 3.8 Flash / Gemini 3.6 Flash")}."
                }
                "$base\n$hint"
            }

            StudyErrorCategory.INVALID_REQUEST -> {
                val detail = sanitizeRawMessage(error)
                val hint = if (isArabic) {
                    "رفض الخادم صيغة الطلب (HTTP 400). قد يكون حجم المرفق كبيراً جداً أو أحد المعاملات غير مدعوم على هذا النموذج.${if (detail.isNotBlank()) " ($detail)" else ""}"
                } else {
                    "The request payload was rejected by Gemini (HTTP 400). The attachment may be too large or a parameter is unsupported on this model.${if (detail.isNotBlank()) " ($detail)" else ""}"
                }
                "$base\n$hint"
            }

            StudyErrorCategory.SERVER_OVERLOAD -> {
                val diagCode = diag.httpStatusCode
                val hint = if (diagCode in listOf(500, 502, 504)) {
                    if (isArabic) diag.userMessageAr else com.example.core.uiLabel(diag.userMessageEn)
                } else if (isArabic) {
                    "خوادم المزوّد تشهد ضغطاً مؤقتاً عالياً (HTTP 503). اضغط «إعادة المحاولة» الآن أو بدّل النموذج إلى «Gemini 3.6 Flash» أو «Gemini 3.5 Flash-Lite»."
                } else {
                    "${com.example.core.uiLabel("AI provider servers are experiencing temporary high demand (HTTP 503). Tap")} \"${com.example.core.uiLabel("Retry")}\" ${com.example.core.uiLabel("now or switch to Gemini 3.6 Flash or Gemini 3.5 Flash-Lite")}."
                }
                "$base\n$hint"
            }

            StudyErrorCategory.TIMEOUT -> {
                val hint = if (isArabic) {
                    "انتهت مهلة الاتصال بالخادم لطول المحتوى. حاول مجدداً أو اختر «Gemini 3.5 Flash-Lite» للسرعة."
                } else {
                    "${com.example.core.uiLabel("The request timed out due to payload size or slow network. Retry or switch to Gemini 3.5 Flash-Lite")}."
                }
                "$base\n$hint"
            }

            StudyErrorCategory.NETWORK -> {
                val hint = if (isArabic) {
                    "تعذّر الوصول إلى خادم Gemini. تأكد من اتصال الإنترنت ثم أعد المحاولة."
                } else {
                    "${com.example.core.uiLabel("Could not reach Gemini servers. Please check your internet connection and retry")}."
                }
                "$base\n$hint"
            }

            StudyErrorCategory.GENERAL -> {
                val detail = sanitizeRawMessage(error)
                if (detail.isNotBlank()) "$base\n$detail" else base
            }
        }
    }

    fun sanitizeRawMessage(error: Throwable): String {
        val raw = generateSequence(error) { it.cause }
            .take(6)
            .mapNotNull { it.localizedMessage?.trim()?.takeIf { msg -> msg.isNotBlank() } }
            .firstOrNull { !it.equals(error.javaClass.simpleName, ignoreCase = true) }
            .orEmpty()

        if (raw.isBlank()) return ""

        val cleanedLines = raw.lines()
            .asSequence()
            .map { line -> line.replace(urlRegex, "").trim() }
            .filter { line ->
                val lower = line.lowercase()
                line.isNotBlank() &&
                    !lower.startsWith("quota exceeded for metric:") &&
                    !lower.startsWith("generate_content_free_tier") &&
                    !lower.startsWith("for more information on this error") &&
                    !lower.startsWith("to monitor your current usage") &&
                    !lower.startsWith("please retry in")
            }
            .joinToString(" ")
            .replace(whitespaceRegex, " ")
            .trim()

        return com.example.data.ai.AiSecretRedactor.redact(cleanedLines).take(200)
    }

    private fun containsAppCheckSignature(combinedLower: String): Boolean =
        combinedLower.contains("appcheck") ||
            combinedLower.contains("app check") ||
            combinedLower.contains("firebase token") ||
            combinedLower.contains("placeholder token") ||
            combinedLower.contains("firebaseappcheck") ||
            combinedLower.contains("debug_secret") ||
            combinedLower.contains("attestation")

    private fun containsVertexApiDisabledSignature(combinedLower: String): Boolean =
        combinedLower.contains("aiplatform.googleapis.com") ||
            combinedLower.contains("agent platform api") ||
            combinedLower.contains("has not been used in project")

    private fun containsInvalidKeySignature(combinedLower: String): Boolean =
        combinedLower.contains("api key not valid") ||
            combinedLower.contains("api_key_invalid") ||
            combinedLower.contains("invalid api key")

    private fun containsServerOverloadSignature(combinedLower: String): Boolean =
        combinedLower.contains("http 503") ||
            combinedLower.contains("status 503") ||
            combinedLower.contains("http 502") ||
            combinedLower.contains("http 504") ||
            combinedLower.contains("http 500") ||
            combinedLower.contains("high demand") ||
            combinedLower.contains("experiencing high demand") ||
            combinedLower.contains("model is overloaded") ||
            combinedLower.contains("overloaded") ||
            combinedLower.contains("service unavailable") ||
            combinedLower.contains("temporarily unavailable")

    private fun containsQuotaSignature(combinedLower: String): Boolean =
        combinedLower.contains("quota exceeded") ||
            combinedLower.contains("limit: 0") ||
            combinedLower.contains("rate-limits") ||
            combinedLower.contains("rate limit") ||
            combinedLower.contains("resource_exhausted") ||
            combinedLower.contains("http 429") ||
            combinedLower.contains("status 429") ||
            combinedLower.contains("too many requests")
}
