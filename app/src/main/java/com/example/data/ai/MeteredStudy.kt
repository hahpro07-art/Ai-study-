package com.example.data.ai

import android.util.Base64
import com.example.BuildConfig
import com.example.core.prepareFirebaseAppCheckForRequest
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.functions.FirebaseFunctions
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

internal object MeteredStudy {
    val enabled = BuildConfig.METERED_STUDY
    data class View(val uid: String, val daily: Int, val weekly: Int, val monthly: Int,
                    val nextDay: Long, val nextWeek: Long, val renews: Long,
                    val sixHour: Int = daily, val nextSlot: Long = nextDay)
    val view = MutableStateFlow<View?>(null)

    private suspend fun request(uid: String, data: Map<String, Any>): Map<*, *> {
        prepareFirebaseAppCheckForRequest()
        val auth = FirebaseAuth.getInstance()
        check(uid == auth.currentUser?.uid)
        val result = FirebaseFunctions.getInstance().getHttpsCallable("knowraStudy")
            .withTimeout(130, TimeUnit.SECONDS).call(data).await().data as Map<*, *>
        check(uid == auth.currentUser?.uid)
        val values = result["view"] as? Map<*, *> ?: result
        fun number(key: String) = values[key] as Number
        view.value = View(uid, number("daily").toInt(), number("weekly").toInt(), number("monthly").toInt(),
            number("nextDay").toLong(), number("nextWeek").toLong(), number("renews").toLong(),
            (values["sixHour"] as? Number)?.toInt() ?: number("daily").toInt(),
            (values["nextSlot"] as? Number)?.toLong() ?: number("nextDay").toLong())
        return result
    }

    suspend fun refresh(uid: String) {
        request(uid, mapOf("usageOnly" to true))
    }

    suspend fun generate(model: GeminiModelOption, prompt: String, media: List<RestInlinePart>,
                         json: Boolean, maxOutput: Int, label: String, record: (AiUsageEvent) -> Unit
    ): String = withContext(Dispatchers.IO) {
        val uid = checkNotNull(FirebaseAuth.getInstance().currentUser?.uid)
        val parts = buildList<Map<String, Any>> {
            for (part in media) {
                part.label?.let { add(mapOf("text" to it)) }
                add(mapOf("inlineData" to mapOf("mimeType" to part.mimeType,
                    "data" to Base64.encodeToString(part.bytes, Base64.NO_WRAP))))
            }
            add(mapOf("text" to prompt))
        }
        val result = request(uid, mapOf("id" to UUID.randomUUID().toString(), "model" to model.modelId,
            "parts" to parts, "json" to json, "maxOutput" to maxOutput))
        val usage = result["usage"] as Map<*, *>
        fun count(name: String) = (usage[name] as? Number)?.toInt() ?: 0
        record(AiUsageEvent(model.modelId, label, count("promptTokenCount"), count("candidatesTokenCount"),
            count("totalTokenCount"), thoughtsTokens = count("thoughtsTokenCount"),
            cachedContentTokens = count("cachedContentTokenCount"), transport = "METERED_FUNCTION"))
        result["text"] as String
    }
}
