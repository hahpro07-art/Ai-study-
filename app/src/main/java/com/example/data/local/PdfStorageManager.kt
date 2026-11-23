package com.example.data.local

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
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
    val sizeBytes: Long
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
        val displayName = resolveDisplayName(uri)
        val fileId = existingFileId ?: "pdf_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val targetFile = File(pdfDir, "$fileId.pdf")

        val inputStream = context.contentResolver.openInputStream(uri)
            ?: throw IOException("Unable to open selected PDF URI.")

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
                if (total < 16L) {
                    targetFile.delete()
                    throw IOException("Selected file is empty or invalid.")
                }
            }
        }

        CopiedPdfInfo(
            fileId = fileId,
            displayName = displayName,
            localFile = targetFile,
            sizeBytes = targetFile.length()
        )
    }

    fun deleteLocalPdf(localPath: String) {
        runCatching {
            val file = File(localPath)
            if (file.exists()) file.delete()
        }
    }

    private fun resolveDisplayName(uri: Uri): String {
        val queried = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else null
                }
        }.getOrNull()

        val raw = queried?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')
            ?: "Lecture_${System.currentTimeMillis() % 10000}.pdf"

        return if (raw.endsWith(".pdf", ignoreCase = true)) raw else "$raw.pdf"
    }
}
