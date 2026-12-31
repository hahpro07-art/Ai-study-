package com.example.data.local

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.domain.pdf.DocumentFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID

data class CopiedPdfInfo(
    val fileId: String,
    val displayName: String,
    val localFile: File,
    val sizeBytes: Long,
    val format: DocumentFormat = DocumentFormat.PDF
)

class PdfStorageManager(private val context: Context) {
    private val pdfDir: File
        get() = File(context.applicationContext.filesDir, "study_pdfs").apply {
            if (!exists()) mkdirs()
        }

    suspend fun copyPdfFromUri(
        uri: Uri,
        existingFileId: String? = null,
        overrideDisplayName: String? = null
    ): CopiedPdfInfo = withContext(Dispatchers.IO) {
        val mimeType = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        val rawName = overrideDisplayName?.trim()?.takeIf { it.isNotEmpty() }
            ?: resolveRawDisplayName(uri)
        val format = DocumentFormat.detect(rawName, mimeType)
        val displayName = normalizeDisplayName(rawName, format)
        val fileId = sanitizeFileId(existingFileId)
            ?: "doc_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val ext = when {
            rawName.substringAfterLast('.', "").lowercase() in setOf(
                "pdf", "docx", "pptx", "xlsx", "epub", "txt", "md", "csv", "log",
                "jpg", "jpeg", "png", "webp", "bmp", "gif", "heic", "tif", "tiff"
            ) ->
                rawName.substringAfterLast('.').lowercase()
            else -> format.extension
        }
        val baseDir = pdfDir
        val targetFile = File(baseDir, "$fileId.$ext")
        val canonicalBase = baseDir.canonicalPath
        val canonicalTarget = targetFile.canonicalPath
        if (!canonicalTarget.startsWith(canonicalBase + File.separator)) {
            throw SecurityException("Refusing to write document outside app storage directory.")
        }

        val inputStream = context.contentResolver.openInputStream(uri)
            ?: throw IOException("Unable to open selected document URI.")

        inputStream.use { input ->
            FileOutputStream(targetFile).use { output ->
                val buffer = ByteArray(16 * 1024)
                var total = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                    total += read
                }
                output.flush()
                if (total < 4L) {
                    targetFile.delete()
                    throw IOException("Selected file is empty or invalid.")
                }
            }
        }

        CopiedPdfInfo(
            fileId = fileId,
            displayName = displayName,
            localFile = targetFile,
            sizeBytes = targetFile.length(),
            format = format
        )
    }

    private fun historyFolder(id: String): File {
        require(sanitizeFileId(id) == id)
        return File(pdfDir, ".history/$id")
    }

    suspend fun versions(id: String): List<File> = withContext(Dispatchers.IO) {
        historyFolder(id).listFiles().orEmpty().filter { it.extension == "pdf" && it.isFile }
            .sortedByDescending { it.name }
    }

    suspend fun preserveVersion(doc: PdfFileEntity) = withContext(Dispatchers.IO) {
        if (DocumentFormat.fromStored(doc.docFormat) != DocumentFormat.PDF) return@withContext
        val original = resolveLocalPdfFile(context, doc) ?: return@withContext
        if (original.canonicalFile.parentFile != pdfDir.canonicalFile) return@withContext
        val folder = historyFolder(doc.id).apply { mkdirs() }
        val temp = File.createTempFile("saving", ".tmp", folder)
        try {
            original.copyTo(temp, overwrite = true)
            check(temp.length() == original.length())
            check(temp.renameTo(File(folder, "${System.currentTimeMillis()}.pdf")))
            versions(doc.id).drop(3).forEach { it.delete() }
        } finally {
            temp.delete()
        }
    }

    suspend fun clearVersions(id: String) = withContext(Dispatchers.IO) {
        if (sanitizeFileId(id) == id) {
            historyFolder(id).deleteRecursively()
            File(context.applicationContext.filesDir, "attachments/reader_media/$id").deleteRecursively()
        }
        val prefs = context.getSharedPreferences("library_cards", Context.MODE_PRIVATE)
        prefs.edit().remove("cover:$id").remove("lock:$id").apply()
    }

    /** Unique immutable revision path; the document ID itself stays unchanged. */
    internal fun allocateRevisionFile(id: String): File {
        require(sanitizeFileId(id) == id)
        return File(pdfDir, "$id.rev_${UUID.randomUUID().toString().take(12)}.pdf")
    }

    fun allocateGeneratedPdfFile(prefix: String = "note"): Pair<String, File> {
        val safePrefix = prefix.replace(Regex("[^a-zA-Z0-9_]"), "").take(12).ifBlank { "note" }
        val fileId = "${safePrefix}_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val targetFile = File(pdfDir, "$fileId.pdf")
        return fileId to targetFile
    }

    fun deleteLocalPdf(localPath: String) {
        if (localPath.isBlank()) return
        runCatching {
            val file = File(localPath)
            val allowedRoot = context.applicationContext.filesDir.canonicalPath
            val targetCanonical = file.canonicalPath
            if (targetCanonical.startsWith(allowedRoot + File.separator) && file.exists() && file.isFile) {
                file.delete()
            }
        }
    }

    companion object {
        internal fun sanitizeFileId(rawId: String?): String? {
            if (rawId.isNullOrBlank()) return null
            val clean = rawId.replace(Regex("[^a-zA-Z0-9_-]"), "").take(48)
            return clean.takeIf { it.isNotBlank() }
        }

        /**
         * Resolves the best local [File] for a [PdfFileEntity], automatically recovering across
         * `/data/user/0` vs `/data/data` symlinks, relative backup paths (`study_pdfs/doc_xxx.pdf`),
         * or package-name changes after restore.
         */
        fun resolveLocalPdfFile(context: Context, pdfFile: PdfFileEntity?): File? {
            if (pdfFile == null) return null
            val rawPath = pdfFile.localPath.trim()
            if (rawPath.isNotBlank()) {
                val direct = File(rawPath)
                if (direct.exists() && direct.isFile && direct.length() > 16L) {
                    return direct
                }
            }
            val filesRoot = context.applicationContext.filesDir
            val pdfDir = File(filesRoot, "study_pdfs")
            if (rawPath.isNotBlank() && !rawPath.startsWith("/")) {
                val relCandidate = File(filesRoot, rawPath)
                if (relCandidate.exists() && relCandidate.isFile && relCandidate.length() > 16L) {
                    return relCandidate
                }
            }
            val fileName = rawPath.replace('\\', '/').substringAfterLast('/').takeIf { it.isNotBlank() }
            if (fileName != null) {
                val byName = File(pdfDir, fileName)
                if (byName.exists() && byName.isFile && byName.length() > 16L) {
                    return byName
                }
            }
            val ext = pdfFile.docFormat.lowercase().ifBlank { "pdf" }
            val byIdExt = File(pdfDir, "${pdfFile.id}.$ext")
            if (byIdExt.exists() && byIdExt.isFile && byIdExt.length() > 16L) {
                return byIdExt
            }
            val byIdPdf = File(pdfDir, "${pdfFile.id}.pdf")
            if (byIdPdf.exists() && byIdPdf.isFile && byIdPdf.length() > 16L) {
                return byIdPdf
            }
            val matchedInDir = pdfDir.listFiles()?.firstOrNull { f ->
                f.isFile && f.length() > 16L && f.name.startsWith("${pdfFile.id}.", ignoreCase = true)
            }
            if (matchedInDir != null) {
                return matchedInDir
            }
            return if (fileName != null) {
                File(pdfDir, fileName)
            } else {
                byIdPdf
            }
        }
    }

    suspend fun saveSmartboardImage(
        subjectId: String,
        elementId: String,
        bitmap: android.graphics.Bitmap
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.applicationContext.filesDir, "smartboard_images").apply {
            if (!exists()) mkdirs()
        }
        val safeSubject = subjectId.replace(Regex("[^a-zA-Z0-9_-]"), "").take(24)
        val safeElement = elementId.replace(Regex("[^a-zA-Z0-9_-]"), "").take(24)
        val target = File(dir, "${safeSubject}_${safeElement}_${System.currentTimeMillis()}.png")
        FileOutputStream(target).use { out ->
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 92, out)
            out.flush()
        }
        target
    }

    private fun resolveRawDisplayName(uri: Uri): String {
        val queried = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else null
                }
        }.getOrNull()

        return queried?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')
            ?: "StudyDoc_${System.currentTimeMillis() % 10000}"
    }

    private fun normalizeDisplayName(raw: String, format: DocumentFormat): String {
        val hasKnownExt = raw.contains('.') && raw.substringAfterLast('.').length in 2..5
        return if (hasKnownExt) raw else "$raw.${format.extension}"
    }
}
