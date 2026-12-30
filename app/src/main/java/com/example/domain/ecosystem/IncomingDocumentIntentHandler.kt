package com.example.domain.ecosystem

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import com.example.data.local.PdfFileEntity
import com.example.domain.pdf.PdfPageRenderer
import com.example.domain.pdf.PdfValidationResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID

sealed class IncomingValidationIssue {
    data object MissingDocument : IncomingValidationIssue()
    data object RevokedPermission : IncomingValidationIssue()
    data object CorruptedFile : IncomingValidationIssue()
    data object PasswordProtected : IncomingValidationIssue()
    data object UnsupportedFormat : IncomingValidationIssue()
    data class TooLarge(val sizeBytes: Long) : IncomingValidationIssue()
    data class Unknown(val message: String) : IncomingValidationIssue()

    fun userMessage(isAr: Boolean): String = when (this) {
        MissingDocument -> if (isAr) "تعذر العثور على الملف أو تم نقله/حذفه." else "${com.example.core.uiLabel("File could not be found or was moved/deleted")}."
        RevokedPermission -> if (isAr) "تم رفض أو إلغاء صلاحية قراءة الملف." else "${com.example.core.uiLabel("Permission to read this file was revoked or denied")}."
        CorruptedFile -> if (isAr) "الملف تالف أو لا يمكن قراءته بشكل صحيح." else "${com.example.core.uiLabel("The file appears corrupted or unreadable")}."
        PasswordProtected -> if (isAr) "هذا الملف محمي بكلمة مرور ولا يمكن فتحه حالياً." else "${com.example.core.uiLabel("This PDF is password-protected and cannot be opened yet")}."
        UnsupportedFormat -> if (isAr) "صيغة الملف غير مدعومة." else "${com.example.core.uiLabel("This file format is not supported")}."
        is TooLarge -> {
            val mb = sizeBytes / (1024.0 * 1024.0)
            if (isAr) String.format(Locale.US, "حجم الملف كبير جداً (%.1f MB). الحد الأقصى المسموح 120 MB.", mb)
            else String.format(Locale.US, "File is too large (%.1f MB). Maximum allowed size is 120 MB.", mb)
        }
        is Unknown -> message.ifBlank {
            if (isAr) "حدث خطأ غير متوقع أثناء فتح الملف." else "${com.example.core.uiLabel("An unexpected error occurred while opening the file")}."
        }
    }
}

data class IncomingFileMetadata(
    val uri: Uri,
    val displayName: String,
    val mimeType: String,
    val format: String, // PDF, DOCX, PPTX, XLSX, TXT, IMAGE, UNKNOWN
    val sizeBytes: Long,
    val contentHash: String = "",
    val stagedTempFile: File? = null,
    val pageCount: Int = 0,
    val isDuplicateOfFileId: String? = null,
    val isDuplicateTitle: String? = null,
    val duplicateKnownPage: Int? = null,
    val issue: IncomingValidationIssue? = null
) {
    val isValid: Boolean get() = issue == null && format != "UNKNOWN"
    val isPdf: Boolean get() = format == "PDF"
}

sealed class IncomingIntentPayload {
    data class OpenExternalPdf(
        val file: IncomingFileMetadata
    ) : IncomingIntentPayload()

    data class ImportFiles(
        val files: List<IncomingFileMetadata>,
        val isMultiple: Boolean
    ) : IncomingIntentPayload()

    data class SharedTextOrUrl(
        val text: String,
        val subjectTitle: String,
        val detectedUrl: String?
    ) : IncomingIntentPayload()

    data class Error(
        val issue: IncomingValidationIssue,
        val displayName: String = ""
    ) : IncomingIntentPayload()
}

/**
 * Safely parses, validates, and stages incoming ACTION_VIEW, ACTION_SEND, and ACTION_SEND_MULTIPLE
 * intents from other Android apps (Files, WhatsApp, Telegram, Gmail, Drive, Chrome, Samsung/Huawei).
 *
 * Security rules:
 * - Never trust intent MIME type or filename alone: inspect file header magic bytes.
 * - Never assume a filesystem path for content:// URIs: always read via ContentResolver.
 * - Confine all staged temporary copies strictly under cacheDir/incoming_docs.
 */
object IncomingDocumentIntentHandler {

    const val MAX_INCOMING_FILE_BYTES: Long = 120L * 1024L * 1024L // 120 MB safety cap
    private const val STAGING_DIR_NAME = "incoming_docs"

    private val SUPPORTED_FORMATS = setOf("PDF", "DOCX", "PPTX", "XLSX", "TXT", "IMAGE")

    fun isIncomingDocumentIntent(intent: Intent?): Boolean {
        val action = intent?.action ?: return false
        return action == Intent.ACTION_VIEW ||
            action == Intent.ACTION_SEND ||
            action == Intent.ACTION_SEND_MULTIPLE
    }

    /**
     * Pure helper to detect a document format from magic bytes, falling back carefully to MIME/extension.
     */
    fun detectFormatFromHeaderAndMeta(
        headerBytes: ByteArray,
        mimeType: String,
        displayName: String
    ): String {
        // 1. Magic-byte inspection (strongest trust signal)
        if (headerBytes.size >= 4 &&
            headerBytes[0] == '%'.code.toByte() &&
            headerBytes[1] == 'P'.code.toByte() &&
            headerBytes[2] == 'D'.code.toByte() &&
            headerBytes[3] == 'F'.code.toByte()
        ) {
            return "PDF"
        }
        // PNG
        if (headerBytes.size >= 8 &&
            headerBytes[0] == 0x89.toByte() && headerBytes[1] == 0x50.toByte() &&
            headerBytes[2] == 0x4E.toByte() && headerBytes[3] == 0x47.toByte()
        ) return "IMAGE"
        // JPEG
        if (headerBytes.size >= 3 &&
            headerBytes[0] == 0xFF.toByte() && headerBytes[1] == 0xD8.toByte() &&
            headerBytes[2] == 0xFF.toByte()
        ) return "IMAGE"
        // WEBP (RIFF....WEBP)
        if (headerBytes.size >= 12 &&
            headerBytes[0] == 'R'.code.toByte() && headerBytes[1] == 'I'.code.toByte() &&
            headerBytes[2] == 'F'.code.toByte() && headerBytes[3] == 'F'.code.toByte() &&
            headerBytes[8] == 'W'.code.toByte() && headerBytes[9] == 'E'.code.toByte() &&
            headerBytes[10] == 'B'.code.toByte() && headerBytes[11] == 'P'.code.toByte()
        ) return "IMAGE"
        // ZIP-based Office Open XML (PK\x03\x04)
        val isZipHeader = headerBytes.size >= 4 &&
            headerBytes[0] == 0x50.toByte() && headerBytes[1] == 0x4B.toByte() &&
            headerBytes[2] == 0x03.toByte() && headerBytes[3] == 0x04.toByte()

        val lowerName = displayName.lowercase(Locale.US)
        val lowerMime = mimeType.lowercase(Locale.US)
        if (isZipHeader) {
            return when {
                lowerName.endsWith(".docx") || lowerMime.contains("wordprocessingml") -> "DOCX"
                lowerName.endsWith(".pptx") || lowerMime.contains("presentationml") -> "PPTX"
                lowerName.endsWith(".xlsx") || lowerMime.contains("spreadsheetml") -> "XLSX"
                else -> "UNKNOWN"
            }
        }

        // Plain text fallback (only if MIME or extension agrees and header has no NUL bytes)
        val hasNul = headerBytes.any { it == 0.toByte() }
        if (!hasNul && (lowerMime.startsWith("text/plain") || lowerName.endsWith(".txt") || lowerName.endsWith(".md"))) {
            return "TXT"
        }

        return when {
            lowerMime == "application/pdf" || lowerName.endsWith(".pdf") -> "PDF"
            lowerMime.startsWith("image/") -> "IMAGE"
            else -> "UNKNOWN"
        }
    }

    fun extractFirstUrl(text: String): String? {
        val regex = Regex("https?://[^\\s<>\"']+", RegexOption.IGNORE_CASE)
        return regex.find(text)?.value?.trimEnd('.', ',', ';', ')', ']')
    }

    fun sanitizeFileName(raw: String, fallbackFormat: String): String {
        val stripped = raw.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[\\x00-\\x1F\\x7F<>:\"/\\\\|?*]"), "_")
            .trim()
            .take(120)
        if (stripped.isNotBlank()) return stripped
        val ext = when (fallbackFormat) {
            "PDF" -> "pdf"
            "DOCX" -> "docx"
            "PPTX" -> "pptx"
            "XLSX" -> "xlsx"
            "TXT" -> "txt"
            "IMAGE" -> "jpg"
            else -> "bin"
        }
        return "Shared_Document_${System.currentTimeMillis() % 100000}.$ext"
    }

    suspend fun parseAndStageIntent(
        context: Context,
        intent: Intent,
        existingFiles: List<PdfFileEntity>,
        knownReadingPagesByFileId: Map<String, Int>,
        pageRenderer: PdfPageRenderer
    ): IncomingIntentPayload? = withContext(Dispatchers.IO) {
        val action = intent.action ?: return@withContext null
        when (action) {
            Intent.ACTION_VIEW -> {
                val uri = intent.data ?: return@withContext IncomingIntentPayload.Error(
                    IncomingValidationIssue.MissingDocument
                )
                tryTakeReadPermission(context, intent, uri)
                val meta = inspectAndStageUri(
                    context = context,
                    uri = uri,
                    hintMime = intent.type.orEmpty(),
                    existingFiles = existingFiles,
                    knownReadingPagesByFileId = knownReadingPagesByFileId,
                    pageRenderer = pageRenderer,
                    stageIfPdf = true
                )
                if (meta.issue != null) {
                    IncomingIntentPayload.Error(meta.issue, meta.displayName)
                } else if (meta.isPdf) {
                    IncomingIntentPayload.OpenExternalPdf(meta)
                } else {
                    IncomingIntentPayload.ImportFiles(listOf(meta), isMultiple = false)
                }
            }

            Intent.ACTION_SEND -> {
                val streamUri = getParcelableUriCompat(intent, Intent.EXTRA_STREAM)
                if (streamUri != null) {
                    tryTakeReadPermission(context, intent, streamUri)
                    val meta = inspectAndStageUri(
                        context = context,
                        uri = streamUri,
                        hintMime = intent.type.orEmpty(),
                        existingFiles = existingFiles,
                        knownReadingPagesByFileId = knownReadingPagesByFileId,
                        pageRenderer = pageRenderer,
                        stageIfPdf = true
                    )
                    IncomingIntentPayload.ImportFiles(listOf(meta), isMultiple = false)
                } else {
                    val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
                    val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.trim().orEmpty()
                    if (sharedText.isBlank()) {
                        IncomingIntentPayload.Error(IncomingValidationIssue.MissingDocument)
                    } else {
                        IncomingIntentPayload.SharedTextOrUrl(
                            text = sharedText.take(200_000),
                            subjectTitle = subject.ifBlank {
                                val firstUrl = extractFirstUrl(sharedText)
                                if (firstUrl != null) "Shared Link" else "Shared Study Text"
                            }.take(120),
                            detectedUrl = extractFirstUrl(sharedText)
                        )
                    }
                }
            }

            Intent.ACTION_SEND_MULTIPLE -> {
                val uris = getParcelableUriListCompat(intent, Intent.EXTRA_STREAM)
                if (uris.isEmpty()) {
                    IncomingIntentPayload.Error(IncomingValidationIssue.MissingDocument)
                } else {
                    val staged = uris.take(25).map { uri ->
                        tryTakeReadPermission(context, intent, uri)
                        inspectAndStageUri(
                            context = context,
                            uri = uri,
                            hintMime = intent.type.orEmpty(),
                            existingFiles = existingFiles,
                            knownReadingPagesByFileId = knownReadingPagesByFileId,
                            pageRenderer = pageRenderer,
                            stageIfPdf = false
                        )
                    }
                    IncomingIntentPayload.ImportFiles(staged, isMultiple = true)
                }
            }

            else -> null
        }
    }

    private fun tryTakeReadPermission(context: Context, intent: Intent, uri: Uri) {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) return
        val takeFlags = intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION
        if (takeFlags != 0) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }

    private suspend fun inspectAndStageUri(
        context: Context,
        uri: Uri,
        hintMime: String,
        existingFiles: List<PdfFileEntity>,
        knownReadingPagesByFileId: Map<String, Int>,
        pageRenderer: PdfPageRenderer,
        stageIfPdf: Boolean
    ): IncomingFileMetadata {
        val resolver = context.contentResolver
        var rawName = ""
        var reportedSize = -1L

        val scheme = uri.scheme?.lowercase(Locale.US).orEmpty()
        if (scheme == ContentResolver.SCHEME_CONTENT) {
            try {
                resolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIdx >= 0 && !cursor.isNull(nameIdx)) rawName = cursor.getString(nameIdx).orEmpty()
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) reportedSize = cursor.getLong(sizeIdx)
                    }
                }
            } catch (_: SecurityException) {
                return IncomingFileMetadata(
                    uri = uri,
                    displayName = "Document",
                    mimeType = hintMime,
                    format = "UNKNOWN",
                    sizeBytes = 0L,
                    issue = IncomingValidationIssue.RevokedPermission
                )
            } catch (_: Exception) {
                // Proceed to stream check below
            }
        } else if (scheme == ContentResolver.SCHEME_FILE) {
            val filePath = uri.path.orEmpty()
            if (filePath.isNotBlank()) {
                val f = File(filePath)
                rawName = f.name
                if (f.exists()) reportedSize = f.length()
            }
        } else {
            return IncomingFileMetadata(
                uri = uri,
                displayName = uri.lastPathSegment.orEmpty().ifBlank { "Document" },
                mimeType = hintMime,
                format = "UNKNOWN",
                sizeBytes = 0L,
                issue = IncomingValidationIssue.UnsupportedFormat
            )
        }

        if (reportedSize > MAX_INCOMING_FILE_BYTES) {
            return IncomingFileMetadata(
                uri = uri,
                displayName = sanitizeFileName(rawName, "PDF"),
                mimeType = hintMime,
                format = "PDF",
                sizeBytes = reportedSize,
                issue = IncomingValidationIssue.TooLarge(reportedSize)
            )
        }

        val resolvedMime = runCatching { resolver.getType(uri) }.getOrNull().orEmpty().ifBlank { hintMime }
        val stagingDir = File(context.cacheDir, STAGING_DIR_NAME).apply { mkdirs() }
        val stagingDirCanonical = stagingDir.canonicalPath
        cleanupOldStagedFiles(stagingDir)

        val tempTarget = File(stagingDir, "in_${UUID.randomUUID().toString().replace("-", "").take(12)}.tmp")
        if (!tempTarget.canonicalPath.startsWith(stagingDirCanonical)) {
            return IncomingFileMetadata(
                uri = uri,
                displayName = sanitizeFileName(rawName, "UNKNOWN"),
                mimeType = resolvedMime,
                format = "UNKNOWN",
                sizeBytes = 0L,
                issue = IncomingValidationIssue.Unknown("Invalid destination path")
            )
        }

        val digest = MessageDigest.getInstance("SHA-256")
        val header = ByteArray(16)
        var headerLen = 0
        var copiedBytes = 0L

        try {
            val input = resolver.openInputStream(uri)
                ?: return IncomingFileMetadata(
                    uri = uri,
                    displayName = sanitizeFileName(rawName, "UNKNOWN"),
                    mimeType = resolvedMime,
                    format = "UNKNOWN",
                    sizeBytes = 0L,
                    issue = IncomingValidationIssue.MissingDocument
                )
            input.use { stream ->
                FileOutputStream(tempTarget).use { out ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val read = stream.read(buf)
                        if (read <= 0) break
                        if (headerLen < header.size) {
                            val toCopy = minOf(read, header.size - headerLen)
                            System.arraycopy(buf, 0, header, headerLen, toCopy)
                            headerLen += toCopy
                        }
                        copiedBytes += read
                        if (copiedBytes > MAX_INCOMING_FILE_BYTES) {
                            tempTarget.delete()
                            return IncomingFileMetadata(
                                uri = uri,
                                displayName = sanitizeFileName(rawName, "PDF"),
                                mimeType = resolvedMime,
                                format = "PDF",
                                sizeBytes = copiedBytes,
                                issue = IncomingValidationIssue.TooLarge(copiedBytes)
                            )
                        }
                        digest.update(buf, 0, read)
                        out.write(buf, 0, read)
                    }
                }
            }
        } catch (_: SecurityException) {
            tempTarget.delete()
            return IncomingFileMetadata(
                uri = uri,
                displayName = sanitizeFileName(rawName, "UNKNOWN"),
                mimeType = resolvedMime,
                format = "UNKNOWN",
                sizeBytes = 0L,
                issue = IncomingValidationIssue.RevokedPermission
            )
        } catch (_: java.io.FileNotFoundException) {
            tempTarget.delete()
            return IncomingFileMetadata(
                uri = uri,
                displayName = sanitizeFileName(rawName, "UNKNOWN"),
                mimeType = resolvedMime,
                format = "UNKNOWN",
                sizeBytes = 0L,
                issue = IncomingValidationIssue.MissingDocument
            )
        } catch (e: Exception) {
            tempTarget.delete()
            return IncomingFileMetadata(
                uri = uri,
                displayName = sanitizeFileName(rawName, "UNKNOWN"),
                mimeType = resolvedMime,
                format = "UNKNOWN",
                sizeBytes = 0L,
                issue = IncomingValidationIssue.Unknown(e.localizedMessage.orEmpty())
            )
        }

        if (copiedBytes == 0L) {
            tempTarget.delete()
            return IncomingFileMetadata(
                uri = uri,
                displayName = sanitizeFileName(rawName, "UNKNOWN"),
                mimeType = resolvedMime,
                format = "UNKNOWN",
                sizeBytes = 0L,
                issue = IncomingValidationIssue.CorruptedFile
            )
        }

        val format = detectFormatFromHeaderAndMeta(header.copyOf(headerLen), resolvedMime, rawName)
        val safeName = sanitizeFileName(rawName, format)
        if (format !in SUPPORTED_FORMATS) {
            tempTarget.delete()
            return IncomingFileMetadata(
                uri = uri,
                displayName = safeName,
                mimeType = resolvedMime,
                format = format,
                sizeBytes = copiedBytes,
                issue = IncomingValidationIssue.UnsupportedFormat
            )
        }

        val hashHex = digest.digest().joinToString("") { "%02x".format(it) }
        val finalTempFile = if (format == "PDF" || stageIfPdf) {
            val ext = if (format == "PDF") "pdf" else format.lowercase(Locale.US)
            val renamed = File(stagingDir, "view_${hashHex.take(16)}.$ext")
            if (renamed.exists()) {
                tempTarget.delete()
                renamed
            } else {
                if (tempTarget.renameTo(renamed)) renamed else tempTarget
            }
        } else {
            tempTarget.delete()
            null
        }

        var pageCount = 0
        var pdfIssue: IncomingValidationIssue? = null
        if (format == "PDF" && finalTempFile != null) {
            when (val validation = pageRenderer.validatePdf(finalTempFile)) {
                is PdfValidationResult.Valid -> pageCount = validation.pageCount
                is PdfValidationResult.PasswordProtected -> pdfIssue = IncomingValidationIssue.PasswordProtected
                is PdfValidationResult.Corrupted -> pdfIssue = IncomingValidationIssue.CorruptedFile
            }
            if (pdfIssue != null) {
                finalTempFile.delete()
            }
        }

        // Duplicate detection via content hash first, then same display name + size
        val matchedExisting = existingFiles.firstOrNull { existing ->
            !existing.isTrashed && (
                (existing.contentHash.isNotBlank() && existing.contentHash.equals(hashHex, ignoreCase = true)) ||
                    (existing.displayName.equals(safeName, ignoreCase = true) && existing.fileSizeBytes == copiedBytes && copiedBytes > 0L)
                )
        }

        return IncomingFileMetadata(
            uri = uri,
            displayName = safeName,
            mimeType = resolvedMime,
            format = format,
            sizeBytes = copiedBytes,
            contentHash = hashHex,
            stagedTempFile = if (pdfIssue == null) finalTempFile else null,
            pageCount = pageCount,
            isDuplicateOfFileId = matchedExisting?.id,
            isDuplicateTitle = matchedExisting?.displayName,
            duplicateKnownPage = matchedExisting?.let { knownReadingPagesByFileId[it.id] ?: it.lastReadPage },
            issue = pdfIssue
        )
    }

    private fun cleanupOldStagedFiles(dir: File) {
        val cutoff = System.currentTimeMillis() - (24L * 60L * 60L * 1000L)
        dir.listFiles()?.forEach { file ->
            if (file.isFile && file.lastModified() < cutoff) {
                runCatching { file.delete() }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun getParcelableUriCompat(intent: Intent, key: String): Uri? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(key, Uri::class.java)
        } else {
            intent.getParcelableExtra(key)
        }

    @Suppress("DEPRECATION")
    private fun getParcelableUriListCompat(intent: Intent, key: String): List<Uri> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayListExtra(key, Uri::class.java).orEmpty()
        } else {
            intent.getParcelableArrayListExtra<Uri>(key).orEmpty()
        }
}
