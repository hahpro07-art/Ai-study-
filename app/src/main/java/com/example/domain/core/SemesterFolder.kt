package com.example.domain.core

/** A semester groups existing subject IDs. Moving a subject never relocates its documents. */
internal data class SemesterFolder(val id: String, val name: String, val subjectIds: Set<String>) {
    companion object {
        fun decode(json: String): List<SemesterFolder> = runCatching {
            val arr = org.json.JSONArray(json)
            (0 until arr.length()).mapNotNull { index ->
                val item = arr.optJSONObject(index) ?: return@mapNotNull null
                val members = item.optJSONArray("subjects") ?: org.json.JSONArray()
                SemesterFolder(item.getString("id"), item.getString("name"),
                    (0 until members.length()).map { members.getString(it) }.toSet())
            }.filter { it.name.isNotBlank() }.distinctBy { it.id }
        }.getOrDefault(emptyList())
        fun encode(folders: List<SemesterFolder>): String = org.json.JSONArray().apply {
            folders.forEach { folder ->
                put(org.json.JSONObject().put("id", folder.id).put("name", folder.name)
                    .put("subjects", org.json.JSONArray(folder.subjectIds.toList())))
            }
        }.toString()
    }
}
