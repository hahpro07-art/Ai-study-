package com.example.core

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.ai.AiUsageEvent
import com.example.data.ai.AiUsageStats
import com.example.data.ai.GeminiModelOption
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.studyPrefsDataStore by preferencesDataStore(name = "study_companion_prefs")

enum class AppLanguage(val code: String) {
    AR("ar"),
    EN("en");

    val isRtl: Boolean get() = this == AR
}

enum class ThemePreference(val key: String) {
    LIGHT("light"),
    DARK("dark"),
    SYSTEM("system")
}

data class AppPreferences(
    val language: AppLanguage = AppLanguage.AR,
    val theme: ThemePreference = ThemePreference.SYSTEM,
    val selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_8_FLASH,
    val customGeminiApiKey: String = "",
    val keepScreenOn: Boolean = false,
    val handwritingSettings: com.example.domain.pdf.HandwritingToolSettings =
        com.example.domain.pdf.HandwritingToolSettings(),
    val globalAiMemory: com.example.domain.ai.GlobalAiMemoryConfig =
        com.example.domain.ai.GlobalAiMemoryConfig(),
    val customPenPresets: List<com.example.domain.pdf.CustomPenPreset> =
        com.example.domain.pdf.CustomPenPreset.defaultPresets(),
    val favoritePenColors: List<Long> = DEFAULT_FAVORITE_PEN_COLORS,
    val workspaceSplitDisplayMode: String = "SPLIT",
    val workspaceSplitRatio: Float = 0.56f
) {
    companion object {
        val DEFAULT_FAVORITE_PEN_COLORS: List<Long> = listOf(
            0xFF0F172AL,
            0xFF1E3A8AL,
            0xFFD32F2FL,
            0xFF00796BL,
            0xFF7C3AEDL,
            0xFFFACC15L
        )
    }
}

class PreferencesRepository(private val context: Context) {
    private object Keys {
        val LANGUAGE = stringPreferencesKey("app_language")
        val THEME = stringPreferencesKey("theme_preference")
        val SELECTED_MODEL = stringPreferencesKey("selected_gemini_model")
        val CUSTOM_GEMINI_API_KEY = stringPreferencesKey("custom_gemini_api_key")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")

        val PEN_SENSITIVITY = androidx.datastore.preferences.core.floatPreferencesKey("hw_pen_sensitivity")
        val ERASER_SENSITIVITY = androidx.datastore.preferences.core.floatPreferencesKey("hw_eraser_sensitivity")
        val STYLUS_DOUBLE_TAP = stringPreferencesKey("hw_stylus_double_tap")
        val STYLUS_LONG_PRESS = stringPreferencesKey("hw_stylus_long_press")
        val STYLUS_MAIN_BTN = stringPreferencesKey("hw_stylus_main_btn")
        val STYLUS_SECONDARY_BTN = stringPreferencesKey("hw_stylus_secondary_btn")
        val STYLUS_SWIPE = stringPreferencesKey("hw_stylus_swipe")
        val STYLUS_CANVAS_DOUBLE_TAP = booleanPreferencesKey("hw_stylus_canvas_double_tap")
        val PALM_REJECTION_STYLUS_ONLY = booleanPreferencesKey("hw_palm_rejection_stylus_only")
        val STYLUS_CUSTOM_DOUBLE_TAP_KEYCODE = intPreferencesKey("hw_stylus_custom_double_tap_keycode")
        val INK_SMOOTHING_LEVEL = stringPreferencesKey("hw_ink_smoothing_level")

        val WORKSPACE_SPLIT_MODE = stringPreferencesKey("workspace_split_display_mode")
        val WORKSPACE_SPLIT_RATIO = androidx.datastore.preferences.core.floatPreferencesKey("workspace_split_ratio")

        val BEAUTIFY_ENABLED = booleanPreferencesKey("hw_beautify_enabled")
        val BEAUTIFY_FONT = stringPreferencesKey("hw_beautify_font")
        val BEAUTIFY_DYNAMIC_BOLD = booleanPreferencesKey("hw_beautify_dynamic_bold")
        val BEAUTIFY_LANGUAGE = stringPreferencesKey("hw_beautify_language")
        val BEAUTIFY_UNIFY_SIZE = booleanPreferencesKey("hw_beautify_unify_size")
        val BEAUTIFY_SNAPPING = androidx.datastore.preferences.core.floatPreferencesKey("hw_beautify_snapping")

        val GLOBAL_AI_INSTRUCTIONS = stringPreferencesKey("ai_global_instructions")
        val GLOBAL_AI_MEMORY_ENABLED = booleanPreferencesKey("ai_global_memory_enabled")
        val DOCUMENT_AI_MEMORY_ENABLED = booleanPreferencesKey("ai_document_memory_enabled")
        val SESSION_CONTEXT_ENABLED = booleanPreferencesKey("ai_session_context_enabled")
        val CUSTOM_NOTES_ENABLED = booleanPreferencesKey("ai_custom_notes_enabled")

        val CUSTOM_PEN_PRESETS_JSON = stringPreferencesKey("pdf_custom_pen_presets_json")
        val FAVORITE_PEN_COLORS_CSV = stringPreferencesKey("pdf_favorite_pen_colors_csv")

        val TOTAL_REQUESTS = longPreferencesKey("ai_total_requests")
        val TOTAL_PROMPT_TOKENS = longPreferencesKey("ai_total_prompt_tokens")
        val TOTAL_OUTPUT_TOKENS = longPreferencesKey("ai_total_output_tokens")
        val TOTAL_THOUGHTS_TOKENS = longPreferencesKey("ai_total_thoughts_tokens")
        val TOTAL_CACHED_TOKENS = longPreferencesKey("ai_total_cached_tokens")
        val TOTAL_TOKENS = longPreferencesKey("ai_total_tokens")
        val TOTAL_ESTIMATED_TOKENS = longPreferencesKey("ai_total_estimated_tokens")
        val TOTAL_ACTUAL_TOKENS = longPreferencesKey("ai_total_actual_tokens")
        val FAILED_REQUEST_COUNT = longPreferencesKey("ai_failed_request_count")
        val RETRY_COUNT = longPreferencesKey("ai_retry_count")
        val TRUNCATED_COUNT = longPreferencesKey("ai_truncated_count")
        val LAST_MODEL_ID = stringPreferencesKey("ai_last_model_id")
        val LAST_REQUESTED_MODEL_ID = stringPreferencesKey("ai_last_requested_model_id")
        val LAST_WAS_FALLBACK = booleanPreferencesKey("ai_last_was_fallback")
        val LAST_WAS_ROUTED = booleanPreferencesKey("ai_last_was_routed")
        val LAST_ROUTING_NOTE = stringPreferencesKey("ai_last_routing_note")
        val LAST_TASK_LABEL = stringPreferencesKey("ai_last_task_label")
        val LAST_PROMPT_TOKENS = intPreferencesKey("ai_last_prompt_tokens")
        val LAST_THOUGHTS_TOKENS = intPreferencesKey("ai_last_thoughts_tokens")
        val LAST_CACHED_TOKENS = intPreferencesKey("ai_last_cached_tokens")
        val LAST_OUTPUT_TOKENS = intPreferencesKey("ai_last_output_tokens")
        val LAST_TOTAL_TOKENS = intPreferencesKey("ai_last_total_tokens")
        val CACHE_HIT_COUNT = longPreferencesKey("ai_cache_hit_count")
        val UNAVAILABLE_METADATA_COUNT = longPreferencesKey("ai_unavailable_metadata_count")
        val LAST_HAS_ACTUAL_METADATA = booleanPreferencesKey("ai_last_has_actual_metadata")
        val LAST_USED_CACHE = booleanPreferencesKey("ai_last_used_cache")

        fun modelTokensKey(modelId: String) = longPreferencesKey("ai_tokens_${modelId.replace('.', '_').replace('-', '_')}")
        fun modelRequestsKey(modelId: String) = longPreferencesKey("ai_reqs_${modelId.replace('.', '_').replace('-', '_')}")
        val EXHAUSTED_MODELS_JSON = stringPreferencesKey("ai_exhausted_models_json")
    }

    val preferencesFlow: Flow<AppPreferences> = context.studyPrefsDataStore.data.map { prefs ->
        val lang = AppLanguage.entries.firstOrNull { it.code == prefs[Keys.LANGUAGE] }
            ?: AppLanguage.AR
        val theme = ThemePreference.entries.firstOrNull { it.key == prefs[Keys.THEME] }
            ?: ThemePreference.SYSTEM
        val model = GeminiModelOption.fromModelId(prefs[Keys.SELECTED_MODEL])
        val customKey = SecureLocalKeyCipher.decryptOrPlaintext(prefs[Keys.CUSTOM_GEMINI_API_KEY].orEmpty())
        val keepOn = prefs[Keys.KEEP_SCREEN_ON] ?: false
        val hwSettings = com.example.domain.pdf.HandwritingToolSettings(
            penSensitivity = (prefs[Keys.PEN_SENSITIVITY] ?: 1.0f).coerceIn(
                com.example.domain.pdf.HandwritingToolSettings.MIN_PEN_SENSITIVITY,
                com.example.domain.pdf.HandwritingToolSettings.MAX_PEN_SENSITIVITY
            ),
            eraserSensitivity = (prefs[Keys.ERASER_SENSITIVITY] ?: 1.0f).coerceIn(
                com.example.domain.pdf.HandwritingToolSettings.MIN_ERASER_SENSITIVITY,
                com.example.domain.pdf.HandwritingToolSettings.MAX_ERASER_SENSITIVITY
            ),
            stylusDoubleTapAction = com.example.domain.pdf.StylusShortcutAction.fromKey(
                prefs[Keys.STYLUS_DOUBLE_TAP],
                com.example.domain.pdf.StylusShortcutAction.TOGGLE_ERASER
            ),
            stylusButtonLongPressAction = com.example.domain.pdf.StylusShortcutAction.fromKey(
                prefs[Keys.STYLUS_LONG_PRESS],
                com.example.domain.pdf.StylusShortcutAction.NONE
            ),
            stylusMainButtonAction = com.example.domain.pdf.StylusShortcutAction.fromKey(
                prefs[Keys.STYLUS_MAIN_BTN],
                com.example.domain.pdf.StylusShortcutAction.TOGGLE_ERASER
            ),
            stylusSecondaryButtonAction = com.example.domain.pdf.StylusShortcutAction.fromKey(
                prefs[Keys.STYLUS_SECONDARY_BTN],
                com.example.domain.pdf.StylusShortcutAction.NONE
            ),
            stylusSwipeAction = com.example.domain.pdf.StylusShortcutAction.fromKey(
                prefs[Keys.STYLUS_SWIPE],
                com.example.domain.pdf.StylusShortcutAction.NONE
            ),
            enableCanvasStylusDoubleTap = prefs[Keys.STYLUS_CANVAS_DOUBLE_TAP] ?: false,
            palmRejectionStylusOnly = prefs[Keys.PALM_REJECTION_STYLUS_ONLY] ?: false,
            customDoubleTapKeyCode = prefs[Keys.STYLUS_CUSTOM_DOUBLE_TAP_KEYCODE] ?: 0,
            smoothingLevel = com.example.domain.pdf.InkSmoothingLevel.fromKey(prefs[Keys.INK_SMOOTHING_LEVEL]),
            beautification = com.example.domain.pdf.HandwritingBeautificationSettings(
                enabled = prefs[Keys.BEAUTIFY_ENABLED] ?: false,
                writingFont = com.example.domain.pdf.HandwritingStylePreset.fromKey(prefs[Keys.BEAUTIFY_FONT]),
                dynamicBold = prefs[Keys.BEAUTIFY_DYNAMIC_BOLD] ?: false,
                writingLanguage = com.example.domain.pdf.HandwritingLanguageMode.fromKey(prefs[Keys.BEAUTIFY_LANGUAGE]),
                unifySizeAndSpacing = prefs[Keys.BEAUTIFY_UNIFY_SIZE] ?: false,
                snappingIntensity = (prefs[Keys.BEAUTIFY_SNAPPING]
                    ?: com.example.domain.pdf.HandwritingBeautificationSettings.SNAP_STANDARD).coerceIn(
                    com.example.domain.pdf.HandwritingBeautificationSettings.MIN_SNAPPING,
                    com.example.domain.pdf.HandwritingBeautificationSettings.MAX_SNAPPING
                )
            )
        )
        val globalMem = com.example.domain.ai.GlobalAiMemoryConfig(
            globalInstructions = prefs[Keys.GLOBAL_AI_INSTRUCTIONS].orEmpty(),
            globalMemoryEnabled = prefs[Keys.GLOBAL_AI_MEMORY_ENABLED] ?: true,
            documentMemoryEnabled = prefs[Keys.DOCUMENT_AI_MEMORY_ENABLED] ?: true,
            sessionContextEnabled = prefs[Keys.SESSION_CONTEXT_ENABLED] ?: true,
            customNotesEnabled = prefs[Keys.CUSTOM_NOTES_ENABLED] ?: true
        )
        val penPresets = com.example.domain.pdf.CustomPenPreset.decodeList(
            prefs[Keys.CUSTOM_PEN_PRESETS_JSON].orEmpty()
        )
        val favColorsRaw = prefs[Keys.FAVORITE_PEN_COLORS_CSV].orEmpty()
        val favColors = if (favColorsRaw.isBlank()) {
            AppPreferences.DEFAULT_FAVORITE_PEN_COLORS
        } else {
            favColorsRaw.split(",").mapNotNull { it.trim().toLongOrNull() }
                .ifEmpty { AppPreferences.DEFAULT_FAVORITE_PEN_COLORS }
        }
        AppPreferences(
            language = lang,
            theme = theme,
            selectedModel = model,
            customGeminiApiKey = customKey,
            keepScreenOn = keepOn,
            handwritingSettings = hwSettings,
            globalAiMemory = globalMem,
            customPenPresets = penPresets,
            favoritePenColors = favColors,
            workspaceSplitDisplayMode = prefs[Keys.WORKSPACE_SPLIT_MODE] ?: "SPLIT",
            workspaceSplitRatio = (prefs[Keys.WORKSPACE_SPLIT_RATIO] ?: 0.56f).coerceIn(0.25f, 0.75f)
        )
    }

    val usageStatsFlow: Flow<AiUsageStats> = context.studyPrefsDataStore.data.map { prefs ->
        val perModelTokens = buildMap {
            GeminiModelOption.entries.forEach { option ->
                put(option.modelId, prefs[Keys.modelTokensKey(option.modelId)] ?: 0L)
            }
        }
        val perModelRequests = buildMap {
            GeminiModelOption.entries.forEach { option ->
                put(option.modelId, prefs[Keys.modelRequestsKey(option.modelId)] ?: 0L)
            }
        }
        AiUsageStats(
            totalRequests = prefs[Keys.TOTAL_REQUESTS] ?: 0L,
            totalPromptTokens = prefs[Keys.TOTAL_PROMPT_TOKENS] ?: 0L,
            totalOutputTokens = prefs[Keys.TOTAL_OUTPUT_TOKENS] ?: 0L,
            totalThoughtsTokens = prefs[Keys.TOTAL_THOUGHTS_TOKENS] ?: 0L,
            totalCachedTokens = prefs[Keys.TOTAL_CACHED_TOKENS] ?: 0L,
            totalTokens = prefs[Keys.TOTAL_TOKENS] ?: 0L,
            totalEstimatedTokens = prefs[Keys.TOTAL_ESTIMATED_TOKENS] ?: 0L,
            totalActualTokens = prefs[Keys.TOTAL_ACTUAL_TOKENS] ?: 0L,
            failedRequestCount = prefs[Keys.FAILED_REQUEST_COUNT] ?: 0L,
            retryCount = prefs[Keys.RETRY_COUNT] ?: 0L,
            truncatedCount = prefs[Keys.TRUNCATED_COUNT] ?: 0L,
            cacheHitCount = prefs[Keys.CACHE_HIT_COUNT] ?: 0L,
            unavailableMetadataCount = prefs[Keys.UNAVAILABLE_METADATA_COUNT] ?: 0L,
            lastHasActualUsageMetadata = prefs[Keys.LAST_HAS_ACTUAL_METADATA] ?: true,
            lastUsedCache = prefs[Keys.LAST_USED_CACHE] ?: false,
            lastModelId = prefs[Keys.LAST_MODEL_ID].orEmpty(),
            lastRequestedModelId = prefs[Keys.LAST_REQUESTED_MODEL_ID].orEmpty(),
            lastWasFallback = prefs[Keys.LAST_WAS_FALLBACK] ?: false,
            lastWasRouted = prefs[Keys.LAST_WAS_ROUTED] ?: false,
            lastRoutingNote = prefs[Keys.LAST_ROUTING_NOTE].orEmpty(),
            lastTaskLabel = prefs[Keys.LAST_TASK_LABEL].orEmpty(),
            lastPromptTokens = prefs[Keys.LAST_PROMPT_TOKENS] ?: 0,
            lastOutputTokens = prefs[Keys.LAST_OUTPUT_TOKENS] ?: 0,
            lastThoughtsTokens = prefs[Keys.LAST_THOUGHTS_TOKENS] ?: 0,
            lastCachedTokens = prefs[Keys.LAST_CACHED_TOKENS] ?: 0,
            lastTotalTokens = prefs[Keys.LAST_TOTAL_TOKENS] ?: 0,
            perModelTokens = perModelTokens,
            perModelRequests = perModelRequests
        )
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.studyPrefsDataStore.edit { it[Keys.LANGUAGE] = language.code }
    }

    suspend fun setTheme(theme: ThemePreference) {
        context.studyPrefsDataStore.edit { it[Keys.THEME] = theme.key }
    }

    suspend fun setSelectedModel(model: GeminiModelOption) {
        context.studyPrefsDataStore.edit { it[Keys.SELECTED_MODEL] = model.modelId }
    }

    suspend fun setKeepScreenOn(enabled: Boolean) {
        context.studyPrefsDataStore.edit { it[Keys.KEEP_SCREEN_ON] = enabled }
    }

    suspend fun setHandwritingSettings(settings: com.example.domain.pdf.HandwritingToolSettings) {
        context.studyPrefsDataStore.edit { prefs ->
            prefs[Keys.PEN_SENSITIVITY] = settings.penSensitivity.coerceIn(
                com.example.domain.pdf.HandwritingToolSettings.MIN_PEN_SENSITIVITY,
                com.example.domain.pdf.HandwritingToolSettings.MAX_PEN_SENSITIVITY
            )
            prefs[Keys.ERASER_SENSITIVITY] = settings.eraserSensitivity.coerceIn(
                com.example.domain.pdf.HandwritingToolSettings.MIN_ERASER_SENSITIVITY,
                com.example.domain.pdf.HandwritingToolSettings.MAX_ERASER_SENSITIVITY
            )
            prefs[Keys.STYLUS_DOUBLE_TAP] = settings.stylusDoubleTapAction.name
            prefs[Keys.STYLUS_LONG_PRESS] = settings.stylusButtonLongPressAction.name
            prefs[Keys.STYLUS_MAIN_BTN] = settings.stylusMainButtonAction.name
            prefs[Keys.STYLUS_SECONDARY_BTN] = settings.stylusSecondaryButtonAction.name
            prefs[Keys.STYLUS_SWIPE] = settings.stylusSwipeAction.name
            prefs[Keys.STYLUS_CANVAS_DOUBLE_TAP] = settings.enableCanvasStylusDoubleTap
            prefs[Keys.PALM_REJECTION_STYLUS_ONLY] = settings.palmRejectionStylusOnly
            prefs[Keys.STYLUS_CUSTOM_DOUBLE_TAP_KEYCODE] = settings.customDoubleTapKeyCode
            prefs[Keys.INK_SMOOTHING_LEVEL] = settings.smoothingLevel.name
            prefs[Keys.BEAUTIFY_ENABLED] = settings.beautification.enabled
            prefs[Keys.BEAUTIFY_FONT] = settings.beautification.writingFont.name
            prefs[Keys.BEAUTIFY_DYNAMIC_BOLD] = settings.beautification.dynamicBold
            prefs[Keys.BEAUTIFY_LANGUAGE] = settings.beautification.writingLanguage.name
            prefs[Keys.BEAUTIFY_UNIFY_SIZE] = settings.beautification.unifySizeAndSpacing
            prefs[Keys.BEAUTIFY_SNAPPING] = settings.beautification.clampedIntensity
        }
    }

    suspend fun setWorkspaceSplitLayout(mode: String, ratio: Float) {
        context.studyPrefsDataStore.edit { prefs ->
            prefs[Keys.WORKSPACE_SPLIT_MODE] = mode
            prefs[Keys.WORKSPACE_SPLIT_RATIO] = ratio.coerceIn(0.25f, 0.75f)
        }
    }

    suspend fun setGlobalAiMemory(config: com.example.domain.ai.GlobalAiMemoryConfig) {
        context.studyPrefsDataStore.edit { prefs ->
            prefs[Keys.GLOBAL_AI_INSTRUCTIONS] = config.globalInstructions.trim().take(4000)
            prefs[Keys.GLOBAL_AI_MEMORY_ENABLED] = config.globalMemoryEnabled
            prefs[Keys.DOCUMENT_AI_MEMORY_ENABLED] = config.documentMemoryEnabled
            prefs[Keys.SESSION_CONTEXT_ENABLED] = config.sessionContextEnabled
            prefs[Keys.CUSTOM_NOTES_ENABLED] = config.customNotesEnabled
        }
    }

    suspend fun setCustomPenPresets(presets: List<com.example.domain.pdf.CustomPenPreset>) {
        val safe = presets.take(12)
        context.studyPrefsDataStore.edit { prefs ->
            prefs[Keys.CUSTOM_PEN_PRESETS_JSON] = com.example.domain.pdf.CustomPenPreset.encodeList(safe)
        }
    }

    suspend fun setFavoritePenColors(colors: List<Long>) {
        val safe = colors.distinct().take(12)
        context.studyPrefsDataStore.edit { prefs ->
            prefs[Keys.FAVORITE_PEN_COLORS_CSV] = safe.joinToString(",")
        }
    }

    suspend fun setCustomGeminiApiKey(apiKey: String) {
        val trimmed = apiKey.trim()
        context.studyPrefsDataStore.edit { prefs ->
            if (trimmed.isEmpty()) {
                prefs.remove(Keys.CUSTOM_GEMINI_API_KEY)
            } else {
                prefs[Keys.CUSTOM_GEMINI_API_KEY] = SecureLocalKeyCipher.encrypt(trimmed)
            }
        }
    }

    suspend fun getCustomGeminiApiKeyNow(): String {
        val raw = context.studyPrefsDataStore.data.first()[Keys.CUSTOM_GEMINI_API_KEY].orEmpty().trim()
        if (raw.isEmpty()) return ""
        val decrypted = SecureLocalKeyCipher.decryptOrPlaintext(raw)
        if (decrypted.isNotEmpty() && !SecureLocalKeyCipher.isEncrypted(raw)) {
            // Seamlessly migrate legacy plaintext key to Android Keystore AES-256-GCM encryption
            runCatching { setCustomGeminiApiKey(decrypted) }
        }
        return decrypted
    }

    suspend fun getExhaustedModelsNow(nowMs: Long = System.currentTimeMillis()): Map<String, Pair<Long, String>> {
        val raw = context.studyPrefsDataStore.data.first()[Keys.EXHAUSTED_MODELS_JSON].orEmpty()
        if (raw.isBlank()) return emptyMap()
        return runCatching {
            val root = org.json.JSONObject(raw)
            val result = linkedMapOf<String, Pair<Long, String>>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val modelId = keys.next()
                val item = root.optJSONObject(modelId) ?: continue
                val untilMs = item.optLong("untilMs", 0L)
                val reason = item.optString("reason")
                if (untilMs > nowMs) {
                    result[modelId] = untilMs to reason
                }
            }
            result
        }.getOrDefault(emptyMap())
    }

    suspend fun saveExhaustedModels(entries: Map<String, Pair<Long, String>>) {
        val encoded = runCatching {
            val root = org.json.JSONObject()
            for ((modelId, pair) in entries) {
                root.put(
                    modelId,
                    org.json.JSONObject()
                        .put("untilMs", pair.first)
                        .put("reason", pair.second.take(140))
                )
            }
            root.toString()
        }.getOrNull() ?: return
        context.studyPrefsDataStore.edit { prefs ->
            if (entries.isEmpty()) {
                prefs.remove(Keys.EXHAUSTED_MODELS_JSON)
            } else {
                prefs[Keys.EXHAUSTED_MODELS_JSON] = encoded
            }
        }
    }

    suspend fun recordAiUsage(event: AiUsageEvent) {
        val safePrompt = if (event.usageMetadataAvailable) event.promptTokens.coerceAtLeast(0) else 0
        val safeOutput = if (event.usageMetadataAvailable) event.outputTokens.coerceAtLeast(0) else 0
        val safeThoughts = if (event.usageMetadataAvailable) event.thoughtsTokens.coerceAtLeast(0) else 0
        val safeCached = if (event.usageMetadataAvailable) event.cachedContentTokens.coerceAtLeast(0) else 0
        val safeTotal = if (event.usageMetadataAvailable) {
            event.totalTokens.coerceAtLeast(safePrompt + safeOutput + safeThoughts)
        } else {
            event.estimatedInputTokens.coerceAtLeast(0)
        }
        val apiCount = event.apiRequestCount.coerceAtLeast(0)
        val statusUpper = event.status.uppercase()
        val finishUpper = event.finishReason.uppercase()
        val isFailure = statusUpper.contains("FAIL") || statusUpper.contains("ERROR") || statusUpper.contains("TIMEOUT")
        val isTruncated = finishUpper.contains("MAX_TOKENS") || statusUpper.contains("TRUNCAT")

        context.studyPrefsDataStore.edit { prefs ->
            prefs[Keys.TOTAL_REQUESTS] = (prefs[Keys.TOTAL_REQUESTS] ?: 0L) + apiCount.toLong()
            if (event.usedCache) {
                prefs[Keys.CACHE_HIT_COUNT] = (prefs[Keys.CACHE_HIT_COUNT] ?: 0L) + 1L
            }
            if (apiCount > 0 && !event.usageMetadataAvailable) {
                prefs[Keys.UNAVAILABLE_METADATA_COUNT] = (prefs[Keys.UNAVAILABLE_METADATA_COUNT] ?: 0L) + 1L
                prefs[Keys.TOTAL_ESTIMATED_TOKENS] = (prefs[Keys.TOTAL_ESTIMATED_TOKENS] ?: 0L) + safeTotal.toLong()
            }
            if (isFailure && apiCount > 0) {
                prefs[Keys.FAILED_REQUEST_COUNT] = (prefs[Keys.FAILED_REQUEST_COUNT] ?: 0L) + 1L
            }
            if ((event.retried || event.retryAttempt > 0) && apiCount > 0) {
                prefs[Keys.RETRY_COUNT] = (prefs[Keys.RETRY_COUNT] ?: 0L) + 1L
            }
            if (isTruncated && apiCount > 0) {
                prefs[Keys.TRUNCATED_COUNT] = (prefs[Keys.TRUNCATED_COUNT] ?: 0L) + 1L
            }
            if (event.usageMetadataAvailable) {
                prefs[Keys.TOTAL_PROMPT_TOKENS] = (prefs[Keys.TOTAL_PROMPT_TOKENS] ?: 0L) + safePrompt.toLong()
                prefs[Keys.TOTAL_OUTPUT_TOKENS] = (prefs[Keys.TOTAL_OUTPUT_TOKENS] ?: 0L) + safeOutput.toLong()
                prefs[Keys.TOTAL_THOUGHTS_TOKENS] = (prefs[Keys.TOTAL_THOUGHTS_TOKENS] ?: 0L) + safeThoughts.toLong()
                prefs[Keys.TOTAL_CACHED_TOKENS] = (prefs[Keys.TOTAL_CACHED_TOKENS] ?: 0L) + safeCached.toLong()
                prefs[Keys.TOTAL_ACTUAL_TOKENS] = (prefs[Keys.TOTAL_ACTUAL_TOKENS] ?: 0L) + safeTotal.toLong()
                prefs[Keys.TOTAL_TOKENS] = (prefs[Keys.TOTAL_TOKENS] ?: 0L) + safeTotal.toLong()
            }
            prefs[Keys.LAST_MODEL_ID] = event.modelId
            prefs[Keys.LAST_REQUESTED_MODEL_ID] = event.requestedModelId.ifBlank { event.modelId }
            prefs[Keys.LAST_WAS_FALLBACK] = event.wasFallback
            prefs[Keys.LAST_WAS_ROUTED] = event.wasRouted
            prefs[Keys.LAST_ROUTING_NOTE] = event.routingNote.take(180)
            prefs[Keys.LAST_TASK_LABEL] = event.taskLabel
            prefs[Keys.LAST_PROMPT_TOKENS] = safePrompt
            prefs[Keys.LAST_OUTPUT_TOKENS] = safeOutput
            prefs[Keys.LAST_THOUGHTS_TOKENS] = safeThoughts
            prefs[Keys.LAST_CACHED_TOKENS] = safeCached
            prefs[Keys.LAST_TOTAL_TOKENS] = safeTotal
            prefs[Keys.LAST_HAS_ACTUAL_METADATA] = event.usageMetadataAvailable
            prefs[Keys.LAST_USED_CACHE] = event.usedCache

            if (apiCount > 0 && event.modelId.isNotBlank()) {
                val mTokKey = Keys.modelTokensKey(event.modelId)
                val mReqKey = Keys.modelRequestsKey(event.modelId)
                if (event.usageMetadataAvailable) {
                    prefs[mTokKey] = (prefs[mTokKey] ?: 0L) + safeTotal.toLong()
                }
                prefs[mReqKey] = (prefs[mReqKey] ?: 0L) + apiCount.toLong()
            }
        }
    }

    suspend fun resetAiUsage() {
        context.studyPrefsDataStore.edit { prefs ->
            prefs[Keys.TOTAL_REQUESTS] = 0L
            prefs[Keys.TOTAL_PROMPT_TOKENS] = 0L
            prefs[Keys.TOTAL_OUTPUT_TOKENS] = 0L
            prefs[Keys.TOTAL_THOUGHTS_TOKENS] = 0L
            prefs[Keys.TOTAL_CACHED_TOKENS] = 0L
            prefs[Keys.TOTAL_TOKENS] = 0L
            prefs[Keys.TOTAL_ESTIMATED_TOKENS] = 0L
            prefs[Keys.TOTAL_ACTUAL_TOKENS] = 0L
            prefs[Keys.FAILED_REQUEST_COUNT] = 0L
            prefs[Keys.RETRY_COUNT] = 0L
            prefs[Keys.TRUNCATED_COUNT] = 0L
            prefs[Keys.CACHE_HIT_COUNT] = 0L
            prefs[Keys.UNAVAILABLE_METADATA_COUNT] = 0L
            prefs[Keys.LAST_HAS_ACTUAL_METADATA] = true
            prefs[Keys.LAST_USED_CACHE] = false
            prefs[Keys.LAST_MODEL_ID] = ""
            prefs[Keys.LAST_REQUESTED_MODEL_ID] = ""
            prefs[Keys.LAST_WAS_FALLBACK] = false
            prefs[Keys.LAST_WAS_ROUTED] = false
            prefs[Keys.LAST_ROUTING_NOTE] = ""
            prefs[Keys.LAST_TASK_LABEL] = ""
            prefs[Keys.LAST_PROMPT_TOKENS] = 0
            prefs[Keys.LAST_OUTPUT_TOKENS] = 0
            prefs[Keys.LAST_THOUGHTS_TOKENS] = 0
            prefs[Keys.LAST_CACHED_TOKENS] = 0
            prefs[Keys.LAST_TOTAL_TOKENS] = 0
            GeminiModelOption.entries.forEach { option ->
                prefs[Keys.modelTokensKey(option.modelId)] = 0L
                prefs[Keys.modelRequestsKey(option.modelId)] = 0L
            }
        }
    }
}
