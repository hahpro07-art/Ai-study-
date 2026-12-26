package com.example.data.backup

enum class CloudBackupProviderType(val key: String) {
    GOOGLE_DRIVE("GOOGLE_DRIVE"),
    ONEDRIVE("ONEDRIVE");

    companion object {
        fun fromKey(raw: String?): CloudBackupProviderType =
            entries.firstOrNull { it.key.equals(raw, ignoreCase = true) } ?: GOOGLE_DRIVE
    }
}

enum class BackupFrequency(val key: String) {
    ON_CHANGES("ON_CHANGES"),
    DAILY("DAILY"),
    WEEKLY("WEEKLY"),
    MANUAL_ONLY("MANUAL_ONLY");

    companion object {
        fun fromKey(raw: String?): BackupFrequency =
            entries.firstOrNull { it.key.equals(raw, ignoreCase = true) } ?: ON_CHANGES
    }
}

enum class BackupState {
    IDLE,
    PREPARING,
    COLLECTING,
    COMPRESSING,
    UPLOADING,
    VERIFYING,
    RESTORING,
    SUCCESS,
    ERROR
}

enum class ConflictResolutionStrategy(val key: String) {
    REPLACE_LOCAL("REPLACE_LOCAL"),
    KEEP_NEWER("KEEP_NEWER"),
    SKIP_EXISTING("SKIP_EXISTING")
}

data class BackupProgress(
    val state: BackupState = BackupState.IDLE,
    val fraction: Float = 0f,
    val messageAr: String = "",
    val messageEn: String = ""
)

data class BackupFileAsset(
    val assetId: String,
    val category: String, // documents, attachments, smartboard, exports
    val relativePath: String, // e.g. "study_pdfs/doc_abc.pdf"
    val fileName: String,
    val sha256: String,
    val sizeBytes: Long,
    val modifiedAtMillis: Long,
    val remoteFileId: String = ""
)

data class BackupSnapshotEntry(
    val snapshotId: String,
    val slot: String, // "latest" or "previous" or "archive"
    val createdAtMillis: Long,
    val appVersion: String,
    val dbSchemaVersion: Int,
    val backupFormatVersion: Int,
    val archiveFileName: String,
    val archiveRemoteFileId: String,
    val archiveSha256: String,
    val archiveSizeBytes: Long,
    val totalAssetSizeBytes: Long,
    val subjectCount: Int,
    val documentCount: Int,
    val conversationCount: Int,
    val messageCount: Int,
    val assetCount: Int,
    val deviceModel: String = "",
    val label: String = ""
) {
    val totalBackupBytes: Long get() = archiveSizeBytes + totalAssetSizeBytes
}

data class BackupManifest(
    val manifestVersion: Int = CURRENT_MANIFEST_VERSION,
    val backupFormatVersion: Int = CURRENT_BACKUP_FORMAT_VERSION,
    val firebaseUid: String,
    val userEmail: String = "",
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val latestSnapshot: BackupSnapshotEntry? = null,
    val previousSnapshot: BackupSnapshotEntry? = null,
    val history: List<BackupSnapshotEntry> = emptyList(),
    val assetIndex: Map<String, BackupFileAsset> = emptyMap(),
    val deletedSubjectIds: Set<String> = emptySet(),
    val deletedPdfIds: Set<String> = emptySet(),
    val historicalAssets: Map<String, Map<String, BackupFileAsset>> = emptyMap()
) {
    fun assetsFor(snapshotId: String) = historicalAssets[snapshotId] ?: assetIndex
    fun allAssets() = (assetIndex.values + historicalAssets.values.flatMap { it.values })
        .distinctBy { it.remoteFileId }

    fun allAvailableSnapshots(): List<BackupSnapshotEntry> {
        val seen = LinkedHashMap<String, BackupSnapshotEntry>()
        latestSnapshot?.let { seen[it.snapshotId] = it }
        previousSnapshot?.let { seen.putIfAbsent(it.snapshotId, it) }
        history.forEach { seen.putIfAbsent(it.snapshotId, it) }
        return seen.values.sortedByDescending { it.createdAtMillis }
    }

    companion object {
        const val CURRENT_MANIFEST_VERSION = 1
        const val CURRENT_BACKUP_FORMAT_VERSION = 1
        const val CURRENT_DB_SCHEMA_VERSION = 15
    }
}

/** First-login restoration must distinguish cloud subject placeholders from complete study data. */
internal object BackupInitializationPolicy {
    private fun BackupSnapshotEntry.hasStudyContent() =
        documentCount > 0 || conversationCount > 0 || messageCount > 0 || assetCount > 0

    fun preferredSnapshot(manifest: BackupManifest): BackupSnapshotEntry? {
        val snapshots = manifest.allAvailableSnapshots()
        val latest = snapshots.firstOrNull() ?: return null
        // Recover older complete data after a legacy metadata-only backup, but never override
        // explicit deletion intent. Tombstones are applied again by the restorer.
        if (!latest.hasStudyContent() && manifest.deletedPdfIds.isEmpty() && manifest.deletedSubjectIds.isEmpty()) {
            return snapshots.firstOrNull { it.hasStudyContent() } ?: latest
        }
        return latest
    }

    fun shouldRestore(
        initialized: Boolean,
        localDocumentCount: Int,
        localPresentDocuments: Int,
        localHasDeletions: Boolean,
        candidate: BackupSnapshotEntry
    ): Boolean = !initialized ||
        (candidate.documentCount > 0 && ((localDocumentCount == 0 && !localHasDeletions) ||
            (localDocumentCount > 0 && localPresentDocuments < localDocumentCount)))

    fun wouldReplaceWithIncompleteBackup(
        manifest: BackupManifest?,
        localDocumentCount: Int,
        localDocumentAssets: Int,
        deletedPdfIds: Set<String>,
        deletedSubjectIds: Set<String>,
        localRecordedDocumentCount: Int = localDocumentCount
    ): Boolean {
        if (localDocumentCount > localDocumentAssets) return true
        val remote = manifest?.let(::preferredSnapshot) ?: return false
        // An explicit delete may legitimately leave no documents. A new phone with names only
        // or metadata but no files must never promote a blank replacement of the full snapshot.
        val missingDocuments = localRecordedDocumentCount == 0 && remote.documentCount > 0
        return missingDocuments && deletedPdfIds.isEmpty() && deletedSubjectIds.isEmpty()
    }

    fun restoreVerified(result: RestoreResult) =
        result.success && result.missingBinaryFiles == 0 && result.corruptedBinaryFiles == 0
}

data class RemoteFolderIds(
    val rootFolderId: String = "",
    val backupsFolderId: String = "",
    val latestFolderId: String = "",
    val previousFolderId: String = "",
    val documentsFolderId: String = "",
    val attachmentsFolderId: String = "",
    val smartboardFolderId: String = "",
    val exportsFolderId: String = "",
    val manifestFileId: String = ""
) {
    fun folderIdForCategory(category: String): String = when (category.lowercase()) {
        "documents" -> documentsFolderId
        "attachments" -> attachmentsFolderId
        "smartboard" -> smartboardFolderId
        "exports" -> exportsFolderId
        else -> documentsFolderId
    }
}

data class RemoteFileInfo(
    val id: String,
    val name: String,
    val mimeType: String = "",
    val sizeBytes: Long = 0L,
    val modifiedAtMillis: Long = 0L
)

data class StorageQuotaInfo(
    val totalBytes: Long,
    val usedBytes: Long,
    val availableBytes: Long
)

data class BackupRunResult(
    val success: Boolean,
    val snapshot: BackupSnapshotEntry? = null,
    val uploadedAssetsCount: Int = 0,
    val skippedUnchangedAssetsCount: Int = 0,
    val totalBytesUploaded: Long = 0L,
    val errorMessageAr: String = "",
    val errorMessageEn: String = ""
)

data class RestoreResult(
    val success: Boolean,
    val restoredSubjects: Int = 0,
    val restoredDocuments: Int = 0,
    val restoredConversations: Int = 0,
    val restoredMessages: Int = 0,
    val restoredFiles: Int = 0,
    val verifiedBinaryFiles: Int = 0,
    val missingBinaryFiles: Int = 0,
    val corruptedBinaryFiles: Int = 0,
    val rolledBackOnFailure: Boolean = false,
    val errorMessageAr: String = "",
    val errorMessageEn: String = ""
)

data class AccountSwitchNotice(
    val previousOwnerUid: String,
    val newSignedInUid: String,
    val newAccountEmail: String
)

data class CloudBackupUiState(
    val isSignedIn: Boolean = false,
    val firebaseUid: String = "",
    val userEmail: String = "",
    val userDisplayName: String = "",
    val userPhotoUrl: String = "",
    val primaryProvider: CloudBackupProviderType = CloudBackupProviderType.GOOGLE_DRIVE,
    val googleDriveConnected: Boolean = false,
    val googleDriveEmail: String = "",
    val googleDriveNeedsReauth: Boolean = false,
    val autoBackupEnabled: Boolean = true,
    val wifiOnly: Boolean = true,
    val frequency: BackupFrequency = BackupFrequency.ON_CHANGES,
    val lastBackupAtMillis: Long = 0L,
    val lastBackupSizeBytes: Long = 0L,
    val lastBackupDocumentCount: Int = 0,
    val lastBackupStatus: String = "IDLE",
    val lastBackupError: String = "",
    val progress: BackupProgress = BackupProgress(),
    val availableSnapshots: List<BackupSnapshotEntry> = emptyList(),
    val isLoadingHistory: Boolean = false,
    val oneDriveConnected: Boolean = false,
    val oneDriveEmail: String = "",
    val oneDriveConfigured: Boolean = false,
    val accountSwitchNotice: AccountSwitchNotice? = null,
    val hasPendingLocalChanges: Boolean = false,
    val initialRestorePending: Boolean = false
)

/**
 * Pure-Kotlin JSON codec for [BackupManifest] and flat string maps.
 * Works identically on Android devices and pure-JVM unit tests (does not depend on Android stubbed org.json).
 */
object BackupJsonCodec {

    fun escapeJson(value: String): String {
        val sb = StringBuilder(value.length + 16)
        for (ch in value) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                else -> if (ch.code < 0x20) {
                    sb.append("\\u%04x".format(ch.code))
                } else {
                    sb.append(ch)
                }
            }
        }
        return sb.toString()
    }

    fun encodeStringMap(map: Map<String, String>): String {
        val sb = StringBuilder("{")
        var first = true
        for ((k, v) in map) {
            if (!first) sb.append(',')
            first = false
            sb.append('"').append(escapeJson(k)).append("\":\"").append(escapeJson(v)).append('"')
        }
        sb.append('}')
        return sb.toString()
    }

    fun decodeStringMap(json: String): Map<String, String> {
        val parsed = MiniJsonParser(json).parseValue() as? Map<*, *> ?: return emptyMap()
        val out = LinkedHashMap<String, String>()
        for ((k, v) in parsed) {
            if (k is String && v != null) {
                out[k] = v.toString()
            }
        }
        return out
    }

    fun encodeManifest(manifest: BackupManifest): String {
        val sb = StringBuilder(2048)
        sb.append('{')
        sb.append("\"manifestVersion\":").append(manifest.manifestVersion).append(',')
        sb.append("\"backupFormatVersion\":").append(manifest.backupFormatVersion).append(',')
        sb.append("\"firebaseUid\":\"").append(escapeJson(manifest.firebaseUid)).append("\",")
        sb.append("\"userEmail\":\"").append(escapeJson(manifest.userEmail)).append("\",")
        sb.append("\"updatedAtMillis\":").append(manifest.updatedAtMillis).append(',')
        sb.append("\"latestSnapshot\":").append(manifest.latestSnapshot?.let(::encodeSnapshot) ?: "null").append(',')
        sb.append("\"previousSnapshot\":").append(manifest.previousSnapshot?.let(::encodeSnapshot) ?: "null").append(',')
        sb.append("\"history\":[")
        manifest.history.forEachIndexed { idx, entry ->
            if (idx > 0) sb.append(',')
            sb.append(encodeSnapshot(entry))
        }
        sb.append("],\"assetIndex\":{")
        var firstAsset = true
        for ((k, asset) in manifest.assetIndex) {
            if (!firstAsset) sb.append(',')
            firstAsset = false
            sb.append('"').append(escapeJson(k)).append("\":").append(encodeAsset(asset))
        }
        sb.append("},\"historicalAssets\":{")
        for ((index, entry) in manifest.historicalAssets.entries.withIndex()) {
            if (index > 0) sb.append(',')
            sb.append('"').append(escapeJson(entry.key)).append("\":[")
            entry.value.values.forEachIndexed { i, asset ->
                if (i > 0) sb.append(',')
                sb.append(encodeAsset(asset))
            }
            sb.append(']')
        }
        sb.append("},\"deletedSubjectIds\":[")
        manifest.deletedSubjectIds.forEachIndexed { idx, id ->
            if (idx > 0) sb.append(',')
            sb.append('"').append(escapeJson(id)).append('"')
        }
        sb.append("],\"deletedPdfIds\":[")
        manifest.deletedPdfIds.forEachIndexed { idx, id ->
            if (idx > 0) sb.append(',')
            sb.append('"').append(escapeJson(id)).append('"')
        }
        sb.append("]}")
        return sb.toString()
    }

    fun decodeManifest(json: String): BackupManifest? {
        if (json.isBlank()) return null
        return runCatching {
            val obj = MiniJsonParser(json).parseValue() as? Map<*, *> ?: return null
            val latest = (obj["latestSnapshot"] as? Map<*, *>)?.let(::decodeSnapshot)
            val previous = (obj["previousSnapshot"] as? Map<*, *>)?.let(::decodeSnapshot)
            val historyRaw = obj["history"] as? List<*> ?: emptyList<Any>()
            val history = historyRaw.mapNotNull { (it as? Map<*, *>)?.let(::decodeSnapshot) }
            val assetsRaw = obj["assetIndex"] as? Map<*, *> ?: emptyMap<Any, Any>()
            val assets = LinkedHashMap<String, BackupFileAsset>()
            for ((k, v) in assetsRaw) {
                val key = k as? String ?: continue
                val assetMap = v as? Map<*, *> ?: continue
                decodeAsset(assetMap)?.let { assets[key] = it }
            }
            val historical = mutableMapOf<String, Map<String, BackupFileAsset>>()
            (obj["historicalAssets"] as? Map<*, *>)?.forEach { (id, values) ->
                if (id is String && values is List<*>) {
                    historical[id] = values.mapNotNull { (it as? Map<*, *>)?.let(::decodeAsset) }.associateBy { it.assetId }
                }
            }
            val deletedSubjects = (obj["deletedSubjectIds"] as? List<*>)
                ?.mapNotNull { (it as? String)?.takeIf(String::isNotBlank) }
                ?.toSet()
                .orEmpty()
            val deletedPdfs = (obj["deletedPdfIds"] as? List<*>)
                ?.mapNotNull { (it as? String)?.takeIf(String::isNotBlank) }
                ?.toSet()
                .orEmpty()
            BackupManifest(
                manifestVersion = obj.intVal("manifestVersion", BackupManifest.CURRENT_MANIFEST_VERSION),
                backupFormatVersion = obj.intVal("backupFormatVersion", BackupManifest.CURRENT_BACKUP_FORMAT_VERSION),
                firebaseUid = obj.strVal("firebaseUid"),
                userEmail = obj.strVal("userEmail"),
                updatedAtMillis = obj.longVal("updatedAtMillis", 0L),
                latestSnapshot = latest,
                previousSnapshot = previous,
                history = history,
                assetIndex = assets,
                historicalAssets = historical,
                deletedSubjectIds = deletedSubjects,
                deletedPdfIds = deletedPdfs
            )
        }.getOrNull()
    }

    private fun encodeSnapshot(s: BackupSnapshotEntry): String = buildString {
        append('{')
        append("\"snapshotId\":\"").append(escapeJson(s.snapshotId)).append("\",")
        append("\"slot\":\"").append(escapeJson(s.slot)).append("\",")
        append("\"createdAtMillis\":").append(s.createdAtMillis).append(',')
        append("\"appVersion\":\"").append(escapeJson(s.appVersion)).append("\",")
        append("\"dbSchemaVersion\":").append(s.dbSchemaVersion).append(',')
        append("\"backupFormatVersion\":").append(s.backupFormatVersion).append(',')
        append("\"archiveFileName\":\"").append(escapeJson(s.archiveFileName)).append("\",")
        append("\"archiveRemoteFileId\":\"").append(escapeJson(s.archiveRemoteFileId)).append("\",")
        append("\"archiveSha256\":\"").append(escapeJson(s.archiveSha256)).append("\",")
        append("\"archiveSizeBytes\":").append(s.archiveSizeBytes).append(',')
        append("\"totalAssetSizeBytes\":").append(s.totalAssetSizeBytes).append(',')
        append("\"subjectCount\":").append(s.subjectCount).append(',')
        append("\"documentCount\":").append(s.documentCount).append(',')
        append("\"conversationCount\":").append(s.conversationCount).append(',')
        append("\"messageCount\":").append(s.messageCount).append(',')
        append("\"assetCount\":").append(s.assetCount).append(',')
        append("\"label\":\"").append(escapeJson(s.label)).append("\",")
        append("\"deviceModel\":\"").append(escapeJson(s.deviceModel)).append('"')
        append('}')
    }

    private fun decodeSnapshot(m: Map<*, *>): BackupSnapshotEntry = BackupSnapshotEntry(
        snapshotId = m.strVal("snapshotId"),
        slot = m.strVal("slot", "latest"),
        createdAtMillis = m.longVal("createdAtMillis", 0L),
        appVersion = m.strVal("appVersion"),
        dbSchemaVersion = m.intVal("dbSchemaVersion", BackupManifest.CURRENT_DB_SCHEMA_VERSION),
        backupFormatVersion = m.intVal("backupFormatVersion", BackupManifest.CURRENT_BACKUP_FORMAT_VERSION),
        archiveFileName = m.strVal("archiveFileName"),
        archiveRemoteFileId = m.strVal("archiveRemoteFileId"),
        archiveSha256 = m.strVal("archiveSha256"),
        archiveSizeBytes = m.longVal("archiveSizeBytes", 0L),
        totalAssetSizeBytes = m.longVal("totalAssetSizeBytes", 0L),
        subjectCount = m.intVal("subjectCount", 0),
        documentCount = m.intVal("documentCount", 0),
        conversationCount = m.intVal("conversationCount", 0),
        messageCount = m.intVal("messageCount", 0),
        assetCount = m.intVal("assetCount", 0),
        label = m.strVal("label"),
        deviceModel = m.strVal("deviceModel")
    )

    private fun encodeAsset(a: BackupFileAsset): String = buildString {
        append('{')
        append("\"assetId\":\"").append(escapeJson(a.assetId)).append("\",")
        append("\"category\":\"").append(escapeJson(a.category)).append("\",")
        append("\"relativePath\":\"").append(escapeJson(a.relativePath)).append("\",")
        append("\"fileName\":\"").append(escapeJson(a.fileName)).append("\",")
        append("\"sha256\":\"").append(escapeJson(a.sha256)).append("\",")
        append("\"sizeBytes\":").append(a.sizeBytes).append(',')
        append("\"modifiedAtMillis\":").append(a.modifiedAtMillis).append(',')
        append("\"remoteFileId\":\"").append(escapeJson(a.remoteFileId)).append('"')
        append('}')
    }

    private fun decodeAsset(m: Map<*, *>): BackupFileAsset? {
        val id = m.strVal("assetId")
        val rel = m.strVal("relativePath")
        if (id.isBlank() || rel.isBlank()) return null
        return BackupFileAsset(
            assetId = id,
            category = m.strVal("category", "documents"),
            relativePath = rel,
            fileName = m.strVal("fileName"),
            sha256 = m.strVal("sha256"),
            sizeBytes = m.longVal("sizeBytes", 0L),
            modifiedAtMillis = m.longVal("modifiedAtMillis", 0L),
            remoteFileId = m.strVal("remoteFileId")
        )
    }

    internal fun Map<*, *>.strVal(key: String, default: String = ""): String =
        (this[key] as? String) ?: default

    internal fun Map<*, *>.intVal(key: String, default: Int = 0): Int = when (val v = this[key]) {
        is Number -> v.toInt()
        is String -> v.toIntOrNull() ?: default
        else -> default
    }

    internal fun Map<*, *>.longVal(key: String, default: Long = 0L): Long = when (val v = this[key]) {
        is Number -> v.toLong()
        is String -> v.toLongOrNull() ?: default
        else -> default
    }

    internal fun Map<*, *>.floatVal(key: String, default: Float = 0f): Float = when (val v = this[key]) {
        is Number -> v.toFloat()
        is String -> v.toFloatOrNull() ?: default
        else -> default
    }

    internal fun Map<*, *>.boolVal(key: String, default: Boolean = false): Boolean = when (val v = this[key]) {
        is Boolean -> v
        is String -> v.toBooleanStrictOrNull() ?: default
        is Number -> v.toInt() != 0
        else -> default
    }
}

/**
 * Compact, strict recursive-descent JSON parser usable in both Android and pure-JVM unit tests.
 */
internal class MiniJsonParser(private val src: String) {
    private var idx = 0

    fun parseValue(): Any? {
        skipWs()
        if (idx >= src.length) return null
        return when (src[idx]) {
            '{' -> parseObject()
            '[' -> parseArray()
            '"' -> parseString()
            't', 'f' -> parseBoolean()
            'n' -> parseNull()
            else -> parseNumber()
        }
    }

    private fun parseObject(): Map<String, Any?> {
        val map = LinkedHashMap<String, Any?>()
        idx++ // '{'
        skipWs()
        if (idx < src.length && src[idx] == '}') {
            idx++
            return map
        }
        while (idx < src.length) {
            skipWs()
            if (idx >= src.length || src[idx] != '"') break
            val key = parseString()
            skipWs()
            if (idx >= src.length || src[idx] != ':') break
            idx++
            val value = parseValue()
            map[key] = value
            skipWs()
            if (idx < src.length && src[idx] == ',') {
                idx++
            } else if (idx < src.length && src[idx] == '}') {
                idx++
                break
            } else {
                break
            }
        }
        return map
    }

    private fun parseArray(): List<Any?> {
        val list = ArrayList<Any?>()
        idx++ // '['
        skipWs()
        if (idx < src.length && src[idx] == ']') {
            idx++
            return list
        }
        while (idx < src.length) {
            list.add(parseValue())
            skipWs()
            if (idx < src.length && src[idx] == ',') {
                idx++
            } else if (idx < src.length && src[idx] == ']') {
                idx++
                break
            } else {
                break
            }
        }
        return list
    }

    private fun parseString(): String {
        idx++ // '"'
        val sb = StringBuilder()
        while (idx < src.length) {
            val ch = src[idx++]
            if (ch == '"') return sb.toString()
            if (ch == '\\' && idx < src.length) {
                when (val esc = src[idx++]) {
                    '"' -> sb.append('"')
                    '\\' -> sb.append('\\')
                    '/' -> sb.append('/')
                    'b' -> sb.append('\b')
                    'f' -> sb.append('\u000C')
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    'u' -> {
                        if (idx + 4 <= src.length) {
                            val hex = src.substring(idx, idx + 4)
                            sb.append(hex.toInt(16).toChar())
                            idx += 4
                        }
                    }
                    else -> sb.append(esc)
                }
            } else {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun parseBoolean(): Boolean {
        return if (src.startsWith("true", idx)) {
            idx += 4
            true
        } else if (src.startsWith("false", idx)) {
            idx += 5
            false
        } else {
            false
        }
    }

    private fun parseNull(): Any? {
        if (src.startsWith("null", idx)) idx += 4
        return null
    }

    private fun parseNumber(): Number {
        val start = idx
        while (idx < src.length && src[idx] in "-+0123456789.eE") idx++
        val token = src.substring(start, idx)
        return if (token.contains('.') || token.contains('e', true)) {
            token.toDoubleOrNull() ?: 0.0
        } else {
            token.toLongOrNull() ?: 0L
        }
    }

    private fun skipWs() {
        while (idx < src.length && src[idx].isWhitespace()) idx++
    }
}

/** A null label removes an older snapshot. An empty label clears the custom name. */
internal fun BackupManifest.editSnapshot(id: String, label: String?): BackupManifest {
    require(id.isNotBlank() && allAvailableSnapshots().any { it.snapshotId == id })
    require(label != null || (latestSnapshot != null && latestSnapshot.snapshotId != id))
    fun edit(entry: BackupSnapshotEntry): BackupSnapshotEntry? =
        if (entry.snapshotId != id) entry else label?.let { entry.copy(label = it.trim().take(80)) }
    return copy(
        latestSnapshot = latestSnapshot?.let(::edit),
        previousSnapshot = previousSnapshot?.let(::edit),
        history = history.mapNotNull(::edit),
        historicalAssets = if (label == null) historicalAssets - id else historicalAssets,
        updatedAtMillis = System.currentTimeMillis()
    )
}
