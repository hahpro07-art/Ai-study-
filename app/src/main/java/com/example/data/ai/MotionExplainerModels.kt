package com.example.data.ai

import org.json.JSONArray
import org.json.JSONObject

enum class MotionVisualKind {
    THYROID,
    KIDNEY,
    HEART,
    LUNGS,
    BRAIN,
    MOLECULE,
    CELL,
    GENERIC;

    companion object {
        fun fromRaw(value: String?): MotionVisualKind =
            entries.firstOrNull { it.name.equals(value?.trim(), true) } ?: GENERIC
    }
}

data class MotionCallout(
    val text: String,
    val x: Float,
    val y: Float,
    val color: String = "YELLOW"
)

data class MotionScene(
    val id: String,
    val title: String,
    val caption: String,
    val narration: String,
    val visualKind: MotionVisualKind,
    val highlightText: String = "",
    val startFraction: Float,
    val endFraction: Float,
    val callouts: List<MotionCallout> = emptyList()
) {
    companion object {
        fun fromJson(obj: JSONObject?, index: Int): MotionScene? {
            if (obj == null) return null

            val narration = obj.optString("narration").trim()
            val caption = obj.optString("caption").trim()
            val title = obj.optString("title").trim()

            if (narration.isBlank() && caption.isBlank() && title.isBlank()) {
                return null
            }

            val start = obj.optDouble("startFraction", 0.0)
                .toFloat().coerceIn(0f, 0.99f)
            val end = obj.optDouble("endFraction", 1.0)
                .toFloat().coerceIn(start + 0.01f, 1f)

            val calloutArray = obj.optJSONArray("callouts") ?: JSONArray()
            val callouts = buildList {
                for (i in 0 until calloutArray.length()) {
                    val item = calloutArray.optJSONObject(i) ?: continue
                    val text = item.optString("text").trim()
                    if (text.isBlank()) continue
                    add(
                        MotionCallout(
                            text = text.take(42),
                            x = item.optDouble("x", 0.5).toFloat().coerceIn(0.04f, 0.92f),
                            y = item.optDouble("y", 0.72).toFloat().coerceIn(0.12f, 0.90f),
                            color = item.optString("color", "YELLOW").uppercase()
                        )
                    )
                }
            }

            return MotionScene(
                id = obj.optString("id").ifBlank { "motion_scene_${index + 1}" },
                title = title.take(90),
                caption = caption.take(180),
                narration = narration.take(1200),
                visualKind = MotionVisualKind.fromRaw(obj.optString("visualKind")),
                highlightText = obj.optString("highlightText").trim().take(60),
                startFraction = start,
                endFraction = end,
                callouts = callouts.take(5)
            )
        }

        fun listFromJson(array: JSONArray?): List<MotionScene> {
            if (array == null) return emptyList()
            return buildList {
                for (index in 0 until array.length()) {
                    fromJson(array.optJSONObject(index), index)?.let(::add)
                }
            }.sortedBy { it.startFraction }
                .take(12)
        }
    }
}
