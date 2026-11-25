package com.example.core

import android.content.Context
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
    val customGeminiApiKey: String = ""
)

class PreferencesRepository(private val context: Context) {
    private object Keys {
        val LANGUAGE = stringPreferencesKey("app_language")
        val THEME = stringPreferencesKey("theme_preference")
        val SELECTED_MODEL = stringPreferencesKey("selected_gemini_model")
        val CUSTOM_GEMINI_API_KEY = stringPreferencesKey("custom_gemini_api_key")

        val TOTAL_REQUESTS = longPreferencesKey("ai_total_requests")
        val TOTAL_PROMPT_TOKENS = longPreferencesKey("ai_total_prompt_tokens")
        val TOTAL_OUTPUT_TOKENS = longPreferencesKey("ai_total_output_tokens")
        val TOTAL_TOKENS = longPreferencesKey("ai_total_tokens")
        val LAST_MODEL_ID = stringPreferencesKey("ai_last_model_id")
        val LAST_TASK_LABEL = stringPreferencesKey("ai_last_task_label")
        val LAST_PROMPT_TOKENS = intPreferencesKey("ai_last_prompt_tokens")
        val LAST_OUTPUT_TOKENS = intPreferencesKey("ai_last_output_tokens")
        val LAST_TOTAL_TOKENS = intPreferencesKey("ai_last_total_tokens")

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
        val customKey = prefs[Keys.CUSTOM_GEMINI_API_KEY].orEmpty().trim()
        AppPreferences(
            language = lang,
            theme = theme,
            selectedModel = model,
            customGeminiApiKey = customKey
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
            totalTokens = prefs[Keys.TOTAL_TOKENS] ?: 0L,
            lastModelId = prefs[Keys.LAST_MODEL_ID].orEmpty(),
            lastTaskLabel = prefs[Keys.LAST_TASK_LABEL].orEmpty(),
            lastPromptTokens = prefs[Keys.LAST_PROMPT_TOKENS] ?: 0,
            lastOutputTokens = prefs[Keys.LAST_OUTPUT_TOKENS] ?: 0,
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

    suspend fun setCustomGeminiApiKey(apiKey: String) {
        val trimmed = apiKey.trim()
        context.studyPrefsDataStore.edit { prefs ->
            if (trimmed.isEmpty()) {
                prefs.remove(Keys.CUSTOM_GEMINI_API_KEY)
            } else {
                prefs[Keys.CUSTOM_GEMINI_API_KEY] = trimmed
            }
        }
    }

    suspend fun getCustomGeminiApiKeyNow(): String {
        return context.studyPrefsDataStore.data.first()[Keys.CUSTOM_GEMINI_API_KEY].orEmpty().trim()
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
        val safePrompt = event.promptTokens.coerceAtLeast(0)
        val safeOutput = event.outputTokens.coerceAtLeast(0)
        val safeTotal = event.totalTokens.coerceAtLeast(safePrompt + safeOutput)
        context.studyPrefsDataStore.edit { prefs ->
            prefs[Keys.TOTAL_REQUESTS] = (prefs[Keys.TOTAL_REQUESTS] ?: 0L) + 1L
            prefs[Keys.TOTAL_PROMPT_TOKENS] = (prefs[Keys.TOTAL_PROMPT_TOKENS] ?: 0L) + safePrompt.toLong()
            prefs[Keys.TOTAL_OUTPUT_TOKENS] = (prefs[Keys.TOTAL_OUTPUT_TOKENS] ?: 0L) + safeOutput.toLong()
            prefs[Keys.TOTAL_TOKENS] = (prefs[Keys.TOTAL_TOKENS] ?: 0L) + safeTotal.toLong()
            prefs[Keys.LAST_MODEL_ID] = event.modelId
            prefs[Keys.LAST_TASK_LABEL] = event.taskLabel
            prefs[Keys.LAST_PROMPT_TOKENS] = safePrompt
            prefs[Keys.LAST_OUTPUT_TOKENS] = safeOutput
            prefs[Keys.LAST_TOTAL_TOKENS] = safeTotal

            val mTokKey = Keys.modelTokensKey(event.modelId)
            val mReqKey = Keys.modelRequestsKey(event.modelId)
            prefs[mTokKey] = (prefs[mTokKey] ?: 0L) + safeTotal.toLong()
            prefs[mReqKey] = (prefs[mReqKey] ?: 0L) + 1L
        }
    }

    suspend fun resetAiUsage() {
        context.studyPrefsDataStore.edit { prefs ->
            prefs[Keys.TOTAL_REQUESTS] = 0L
            prefs[Keys.TOTAL_PROMPT_TOKENS] = 0L
            prefs[Keys.TOTAL_OUTPUT_TOKENS] = 0L
            prefs[Keys.TOTAL_TOKENS] = 0L
            prefs[Keys.LAST_MODEL_ID] = ""
            prefs[Keys.LAST_TASK_LABEL] = ""
            prefs[Keys.LAST_PROMPT_TOKENS] = 0
            prefs[Keys.LAST_OUTPUT_TOKENS] = 0
            prefs[Keys.LAST_TOTAL_TOKENS] = 0
            GeminiModelOption.entries.forEach { option ->
                prefs[Keys.modelTokensKey(option.modelId)] = 0L
                prefs[Keys.modelRequestsKey(option.modelId)] = 0L
            }
        }
    }
}
