package com.example.domain.pdf

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.local.PdfFileEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest

enum class DuplicateResolutionChoice {
    OVERWRITE_EXISTING,
    KEEP_BOTH_NUMBERED,
    SKIP
}

data class PreparedImportFile(
    val uri: Uri,
    val displayName: String,
    val sizeBytes: Long,
    val contentHash: String,
    val existingDuplicate: PdfFileEntity?,
    val suggestedNumberedName: String,
    val choice: DuplicateResolutionChoice = DuplicateResolutionChoice.KEEP_BOTH_NUMBERED
)

object DuplicateFileDetector {

    private val trailingCopyNumberRegex = Regex("""^(.*)\s+\((\d+)\)$""")

    /**
     * Produces a unique filename by appending ` (2)`, ` (3)`, etc. before the file extension,
     * preserving existing extensions and colliding neither with existing files nor prior choices.
     */
    fun buildNumberedCopyName(
        originalName: String,
        existingNames: Collection<String>
    ): String {
        val cleanOriginal = originalName.trim().ifBlank { "Document.pdf" }
        val dotIdx = cleanOriginal.lastIndexOf('.')
        val hasExt = dotIdx in 1 until cleanOriginal.length - 1
        val rawStem = if (hasExt) cleanOriginal.substring(0, dotIdx) else cleanOriginal
        val ext = if (hasExt) cleanOriginal.substring(dotIdx) else ""

        val match = trailingCopyNumberRegex.matchEntire(rawStem)
        val baseStem = match?.groupValues?.getOrNull(1)?.trim()?.ifBlank { rawStem } ?: rawStem
        val normalizedExisting = existingNames.map { it.trim().lowercase() }.toSet()

        var candidateNum = 2
        while (candidateNum < 1000) {
            val candidate = "$baseStem ($candidateNum)$ext"
            if (candidate.lowercase() !in normalizedExisting) {
                return candidate
            }
            candidateNum++
        }
        return "$baseStem (${System.currentTimeMillis() % 10000})$ext"
    }

    /**
     * Inspects picked SAF/Share URIs for filenames, sizes, SHA-256 content hashes,
     * and matches against [allActiveFiles] so the user can choose to overwrite or keep a numbered copy.
     */
    suspend fun inspectImportUris(
        context: Context,
        uris: List<Uri>,
        allActiveFiles: List<PdfFileEntity>
    ): List<PreparedImportFile> = withContext(Dispatchers.IO) {
        val takenNames = allActiveFiles.map { it.displayName }.toMutableList()

        uris.distinctBy { it.toString() }.mapIndexed { idx, uri ->
            val (rawName, sizeBytes) = queryUriMetadata(context, uri, fallbackIndex = idx + 1)
            val contentHash = computeUriSha256(context, uri)
            val match = findMatchingExistingFile(
                rawName = rawName,
                contentHash = contentHash,
                sizeBytes = sizeBytes,
                allActiveFiles = allActiveFiles
            )
            val numberedName = buildNumberedCopyName(rawName, takenNames)
            if (match != null) {
                takenNames.add(numberedName)
            } else {
                takenNames.add(rawName)
            }
            PreparedImportFile(
                uri = uri,
                displayName = rawName,
                sizeBytes = sizeBytes,
                contentHash = contentHash,
                existingDuplicate = match,
                suggestedNumberedName = numberedName,
                choice = DuplicateResolutionChoice.KEEP_BOTH_NUMBERED
            )
        }
    }

    internal fun findMatchingExistingFile(
        rawName: String,
        contentHash: String,
        sizeBytes: Long,
        allActiveFiles: List<PdfFileEntity>
    ): PdfFileEntity? {
        if (contentHash.isNotBlank()) {
            allActiveFiles.firstOrNull {
                it.contentHash.isNotBlank() && it.contentHash.equals(contentHash, ignoreCase = true)
            }?.let { return it }
        }
        return allActiveFiles.firstOrNull { existing ->
            existing.displayName.equals(rawName, ignoreCase = true) &&
                (sizeBytes <= 0L || existing.fileSizeBytes <= 0L || existing.fileSizeBytes == sizeBytes || contentHash.isBlank())
        } ?: allActiveFiles.firstOrNull { existing ->
            existing.displayName.equals(rawName, ignoreCase = true)
        }
    }

    private fun queryUriMetadata(
        context: Context,
        uri: Uri,
        fallbackIndex: Int
    ): Pair<String, Long> {
        var name: String? = null
        var size = -1L
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) name = cursor.getString(nameIdx)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                }
            }
        }
        val cleanName = name?.trim()?.takeIf { it.isNotEmpty() }
            ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: "Document_$fallbackIndex.pdf"
        return cleanName to size.coerceAtLeast(0L)
    }

    private fun computeUriSha256(context: Context, uri: Uri): String = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        context.contentResolver.openInputStream(uri)?.use { input ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        } ?: return ""
        digest.digest().joinToString("") { "%02x".format(it) }
    }.getOrDefault("")
}
