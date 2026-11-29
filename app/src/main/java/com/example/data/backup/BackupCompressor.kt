package com.example.data.backup

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class ZipSourceEntry(
    val entryPath: String,
    val sourceFile: File
)

data class CompressedArchiveResult(
    val archiveFile: File,
    val sha256: String,
    val sizeBytes: Long,
    val entryCount: Int
)

/**
 * Streaming ZIP archive creator and extractor.
 * - Uses fixed 32 KB streaming buffers so large documents/databases never spike memory.
 * - Enforces [BackupVerifier.resolveConfinedTarget] on EVERY extracted entry to prevent Zip Slip attacks.
 */
object BackupCompressor {
    private const val BUFFER_SIZE = 32 * 1024
    private const val MAX_EXTRACTED_FILES = 10_000
    private const val MAX_EXTRACTED_TOTAL_BYTES = 2L * 1024L * 1024L * 1024L // 2 GB safety cap

    fun createZipArchive(
        entries: List<ZipSourceEntry>,
        outputZipFile: File,
        compressionLevel: Int = Deflater.DEFAULT_COMPRESSION
    ): CompressedArchiveResult {
        outputZipFile.parentFile?.mkdirs()
        var writtenCount = 0
        ZipOutputStream(BufferedOutputStream(FileOutputStream(outputZipFile), BUFFER_SIZE)).use { zos ->
            zos.setLevel(compressionLevel)
            val buffer = ByteArray(BUFFER_SIZE)
            for (item in entries) {
                if (!item.sourceFile.exists() || !item.sourceFile.isFile) continue
                if (!BackupVerifier.isSafeRelativePath(item.entryPath)) {
                    throw SecurityException("Refusing to archive unsafe entry path: ${item.entryPath}")
                }
                val entry = ZipEntry(item.entryPath.replace('\\', '/'))
                entry.time = item.sourceFile.lastModified()
                zos.putNextEntry(entry)
                BufferedInputStream(FileInputStream(item.sourceFile), BUFFER_SIZE).use { bis ->
                    while (true) {
                        val read = bis.read(buffer)
                        if (read <= 0) break
                        zos.write(buffer, 0, read)
                    }
                }
                zos.closeEntry()
                writtenCount++
            }
            zos.finish()
        }
        val sha256 = BackupVerifier.computeSha256(outputZipFile)
        return CompressedArchiveResult(
            archiveFile = outputZipFile,
            sha256 = sha256,
            sizeBytes = outputZipFile.length(),
            entryCount = writtenCount
        )
    }

    /**
     * Extracts [zipFile] into [targetDir] using streaming I/O and strict path confinement.
     * Returns the list of safely extracted files.
     */
    fun extractZipArchiveSafely(
        zipFile: File,
        targetDir: File
    ): List<File> {
        if (!targetDir.exists()) targetDir.mkdirs()
        val extractedFiles = mutableListOf<File>()
        var totalBytes = 0L
        val buffer = ByteArray(BUFFER_SIZE)

        ZipInputStream(BufferedInputStream(FileInputStream(zipFile), BUFFER_SIZE)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                val dest = BackupVerifier.resolveConfinedTarget(targetDir, entry.name)
                if (entry.isDirectory) {
                    dest.mkdirs()
                } else {
                    if (extractedFiles.size >= MAX_EXTRACTED_FILES) {
                        throw SecurityException("Archive exceeded maximum allowed entry count.")
                    }
                    dest.parentFile?.mkdirs()
                    BufferedOutputStream(FileOutputStream(dest), BUFFER_SIZE).use { bos ->
                        while (true) {
                            val read = zis.read(buffer)
                            if (read <= 0) break
                            totalBytes += read
                            if (totalBytes > MAX_EXTRACTED_TOTAL_BYTES) {
                                throw SecurityException("Archive exceeded maximum allowed extracted size.")
                            }
                            bos.write(buffer, 0, read)
                        }
                        bos.flush()
                    }
                    extractedFiles.add(dest)
                }
                zis.closeEntry()
            }
        }
        return extractedFiles
    }
}
