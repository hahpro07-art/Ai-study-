package com.example.domain.core

/** A semester groups existing subject IDs. Moving a subject never relocates its documents. */
data class SemesterFolder(val id: String, val name: String, val subjectIds: Set<String>) {
    companion object {
        const val ROOT_DROP_TARGET_ID = "__ROOT__"

        fun decode(json: String): List<SemesterFolder> = runCatching {
            val arr = org.json.JSONArray(json)
            (0 until arr.length()).mapNotNull { index ->
                val item = arr.optJSONObject(index) ?: return@mapNotNull null
                val members = item.optJSONArray("subjects") ?: org.json.JSONArray()
                SemesterFolder(
                    id = item.getString("id"),
                    name = item.getString("name"),
                    subjectIds = (0 until members.length()).map { members.getString(it) }.toSet()
                )
            }.filter { it.name.isNotBlank() }.distinctBy { it.id }
        }.getOrDefault(emptyList())

        fun encode(folders: List<SemesterFolder>): String = org.json.JSONArray().apply {
            folders.forEach { folder ->
                put(
                    org.json.JSONObject()
                        .put("id", folder.id)
                        .put("name", folder.name)
                        .put("subjects", org.json.JSONArray(folder.subjectIds.toList()))
                )
            }
        }.toString()

        /**
         * Assigns [subjectId] to [targetFolderId] (or removes it from all folders when
         * [targetFolderId] is `null` or [ROOT_DROP_TARGET_ID]). A subject belongs to at most
         * one parent folder so moving it between folders never duplicates it.
         */
        fun assignSubject(
            folders: List<SemesterFolder>,
            subjectId: String,
            targetFolderId: String?
        ): List<SemesterFolder> {
            val cleanTarget = targetFolderId?.takeIf { it.isNotBlank() && it != ROOT_DROP_TARGET_ID }
            if (cleanTarget != null && folders.none { it.id == cleanTarget }) {
                return folders
            }
            return folders.map { folder ->
                val updatedMembers = if (folder.id == cleanTarget) {
                    folder.subjectIds + subjectId
                } else {
                    folder.subjectIds - subjectId
                }
                if (updatedMembers == folder.subjectIds) folder else folder.copy(subjectIds = updatedMembers)
            }
        }

        fun findParentFolderId(
            folders: List<SemesterFolder>,
            subjectId: String
        ): String? = folders.firstOrNull { subjectId in it.subjectIds }?.id

        fun totalDocCount(
            folder: SemesterFolder,
            docsPerSubject: Map<String, Int>
        ): Int = folder.subjectIds.sumOf { docsPerSubject[it] ?: 0 }
    }
}
