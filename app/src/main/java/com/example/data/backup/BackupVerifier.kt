package com.example.data.backup

import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

data class ArchiveVerificationResult(
    val isValid: Boolean,
    val computedSha256: String,
    val errorReason: String = ""
)

/**
 * Streaming SHA-256 verification, zip path-traversal guard, and schema compatibility checks.
 * Never loads entire archives or large PDFs into RAM.
 */
object BackupVerifier {
    private const val STREAM_BUFFER_SIZE = 32 * 1024

    fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buf = ByteArray(STREAM_BUFFER_SIZE)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { b -> "%02x".format(b.toInt() and 0xFF) }
    }

    fun computeSha256(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { b -> "%02x".format(b.toInt() and 0xFF) }
    }

    /**
     * Prevents Zip Slip / path traversal attacks (e.g., `../`, absolute paths, Windows drive prefixes, null bytes).
     */
    fun isSafeRelativePath(entryName: String): Boolean {
        if (entryName.isBlank()) return false
        if (entryName.contains('\u0000')) return false
        if (entryName.startsWith("/") || entryName.startsWith("\\")) return false
        if (entryName.length >= 2 && entryName[1] == ':') return false
        val normalized = entryName.replace('\\', '/')
        val segments = normalized.split('/')
        return segments.none { it == ".." }
    }

    /**
     * Resolves a zip entry safely inside [targetDir] and enforces canonical containment.
     */
    fun resolveConfinedTarget(targetDir: File, entryName: String): File {
        if (!isSafeRelativePath(entryName)) {
            throw SecurityException("Unsafe archive entry path rejected: $entryName")
        }
        val canonicalBase = targetDir.canonicalPath
        val candidate = File(targetDir, entryName.replace('\\', '/'))
        val canonicalTarget = candidate.canonicalPath
        if (canonicalTarget != canonicalBase && !canonicalTarget.startsWith(canonicalBase + File.separator)) {
            throw SecurityException("Zip path traversal blocked for entry: $entryName")
        }
        return candidate
    }

    fun verifyFileChecksum(file: File, expectedSha256: String): ArchiveVerificationResult {
        if (!file.exists() || !file.isFile || file.length() <= 0L) {
            return ArchiveVerificationResult(
                isValid = false,
                computedSha256 = "",
                errorReason = "Backup file is missing or empty."
            )
        }
        val actual = computeSha256(file)
        if (expectedSha256.isNotBlank() && !actual.equals(expectedSha256, ignoreCase = true)) {
            return ArchiveVerificationResult(
                isValid = false,
                computedSha256 = actual,
                errorReason = "SHA-256 checksum mismatch (expected=$expectedSha256, actual=$actual)."
            )
        }
        return ArchiveVerificationResult(isValid = true, computedSha256 = actual)
    }

    fun validateManifestCompatibility(manifest: BackupManifest): Result<Unit> {
        if (manifest.manifestVersion > BackupManifest.CURRENT_MANIFEST_VERSION) {
            return Result.failure(
                IllegalStateException(
                    "Backup manifest version ${manifest.manifestVersion} requires a newer version of KNOWRA."
                )
            )
        }
        if (manifest.backupFormatVersion > BackupManifest.CURRENT_BACKUP_FORMAT_VERSION) {
            return Result.failure(
                IllegalStateException(
                    "Backup format version ${manifest.backupFormatVersion} is not supported by this app version."
                )
            )
        }
        return Result.success(Unit)
    }

    fun validateSnapshotSchema(snapshot: BackupSnapshotEntry): Result<Unit> {
        if (snapshot.backupFormatVersion > BackupManifest.CURRENT_BACKUP_FORMAT_VERSION) {
            return Result.failure(
                IllegalStateException(
                    "Snapshot format version ${snapshot.backupFormatVersion} requires a newer KNOWRA version."
                )
            )
        }
        if (snapshot.dbSchemaVersion > BackupManifest.CURRENT_DB_SCHEMA_VERSION) {
            return Result.failure(
                IllegalStateException(
                    "Backup database schema v${snapshot.dbSchemaVersion} is newer than local schema v${BackupManifest.CURRENT_DB_SCHEMA_VERSION}."
                )
            )
        }
        return Result.success(Unit)
    }

    /**
     * Verifies binary document magic-byte headers so restored PDF/Office files are guaranteed
     * to be original binary documents — never plain extracted text renamed as `.pdf`.
     */
    fun isValidBinaryDocumentHeader(file: File, fileNameOrExt: String): Boolean {
        if (!file.exists() || !file.isFile || file.length() < 8L) return false
        val ext = fileNameOrExt.substringAfterLast('.', missingDelimiterValue = fileNameOrExt)
            .lowercase()
            .trim()
        val header = ByteArray(8)
        val read = runCatching {
            FileInputStream(file).use { it.read(header) }
        }.getOrDefault(0)
        if (read < 4) return false

        return when (ext) {
            "pdf" -> read >= 5 &&
                header[0] == 0x25.toByte() && // %
                header[1] == 0x50.toByte() && // P
                header[2] == 0x44.toByte() && // D
                header[3] == 0x46.toByte() && // F
                header[4] == 0x2D.toByte()    // -
            "docx", "pptx", "xlsx", "epub", "zip" ->
                header[0] == 0x50.toByte() && // P
                    header[1] == 0x4B.toByte() && // K
                    (
                        (header[2] == 0x03.toByte() && header[3] == 0x04.toByte()) ||
                            (header[2] == 0x05.toByte() && header[3] == 0x06.toByte())
                        )
            else -> true
        }
    }

    fun inferDocumentMimeType(fileNameOrExt: String): String {
        val ext = fileNameOrExt.substringAfterLast('.', missingDelimiterValue = fileNameOrExt)
            .lowercase()
            .trim()
        return when (ext) {
            "pdf" -> "application/pdf"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            "epub" -> "application/epub+zip"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            else -> "application/octet-stream"
        }
    }
}
