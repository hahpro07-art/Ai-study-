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
        existingFileId: String? = null
    ): CopiedPdfInfo = withContext(Dispatchers.IO) {
        val mimeType = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        val rawName = resolveRawDisplayName(uri)
        val format = DocumentFormat.detect(rawName, mimeType)
        val displayName = normalizeDisplayName(rawName, format)
        val fileId = existingFileId ?: "doc_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val ext = when {
            rawName.substringAfterLast('.', "").lowercase() in setOf("pdf", "docx", "pptx", "txt", "md", "jpg", "jpeg", "png", "webp") ->
                rawName.substringAfterLast('.').lowercase()
            else -> format.extension
        }
        val targetFile = File(pdfDir, "$fileId.$ext")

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

    fun deleteLocalPdf(localPath: String) {
        runCatching {
            val file = File(localPath)
            if (file.exists()) file.delete()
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
