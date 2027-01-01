package com.example.domain.pdf

import android.content.Context
import android.net.Uri
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private const val READER_MEDIA_MARKER = "knowra_reader_media_v1"
internal enum class ReaderMediaKind(val extension: String) { AUDIO("m4a"), VIDEO("mp4") }

internal val PdfPageAnnotation.isReaderMedia: Boolean
    get() = noteTitle == READER_MEDIA_MARKER && points.isEmpty() && anchoredText.isNotBlank()

/** Reuses the existing backed-up attachments directory. No media bytes are placed into Room. */
internal object ReaderMediaAttachment {
    private val safeId = Regex("[A-Za-z0-9_-]{1,48}")
    private val safeName = Regex("[a-f0-9-]{36}\\.(m4a|mp4|webm|3gp|mkv|mov)")
    const val MAX_VIDEO_BYTES = 100L * 1024 * 1024
    const val MAX_AUDIO_BYTES = 30L * 1024 * 1024

    fun allocate(context: Context, documentId: String, extension: String): File {
        require(safeId.matches(documentId))
        val name = "${UUID.randomUUID()}.$extension"
        require(safeName.matches(name))
        val root = File(context.filesDir, "attachments/reader_media/$documentId").apply { mkdirs() }
        return File(root, name)
    }

    fun annotation(subjectId: String, documentId: String, page: Int, file: File): PdfPageAnnotation {
        require(safeId.matches(documentId) && safeName.matches(file.name) && page > 0)
        return PdfPageAnnotation(subjectId = subjectId, pdfFileId = documentId, pageNumber = page,
            noteTitle = READER_MEDIA_MARKER, anchoredText = file.name, points = emptyList())
    }

    fun embedUrl(link: String): String? {
        val uri = runCatching { java.net.URI(link.trim()) }.getOrNull() ?: return null
        if (uri.scheme != "https" || uri.rawUserInfo != null || uri.port != -1) return null
        val path = uri.path.orEmpty().trim('/')
        val id = when (uri.host?.lowercase()) {
            "youtu.be" -> path
            "youtube.com", "www.youtube.com", "m.youtube.com" -> when {
                path == "watch" -> uri.query?.split('&')?.firstOrNull { it.startsWith("v=") }?.drop(2)
                path.startsWith("shorts/") || path.startsWith("embed/") -> path.substringAfter('/')
                else -> null
            }
            "youtube-nocookie.com", "www.youtube-nocookie.com" -> if (path.startsWith("embed/")) path.substringAfter('/') else null
            "t.me" -> return if (path.matches(Regex("[A-Za-z][A-Za-z0-9_]{3,31}/[0-9]+"))) "https://t.me/$path?embed=1" else null
            else -> null
        } ?: return null
        return if (id.matches(Regex("[A-Za-z0-9_-]{11}"))) "https://www.youtube-nocookie.com/embed/$id" else null
    }

    /** Recommended videos may navigate to watch, shorts, youtu.be or embed URLs.
     * Only first-party HTTPS video destinations are accepted inside the player. */
    fun recommendedVideoEmbed(link: String): String? =
        embedUrl(link)?.takeIf { it.startsWith("https://www.youtube-nocookie.com/embed/") }

    suspend fun fetchTitle(link: String): String? = withContext(Dispatchers.IO) {
        val embed = embedUrl(link) ?: return@withContext null
        val youtube = embed.startsWith("https://www.youtube-nocookie.com/")
        val endpoint = if (youtube) "https://www.youtube.com/oembed?format=json&url=" +
            java.net.URLEncoder.encode("https://www.youtube.com/watch?v=" + embed.substringAfterLast('/'), "UTF-8") else embed
        try {
            val connection = java.net.URL(endpoint).openConnection() as java.net.HttpURLConnection
            connection.connectTimeout = 5000
            connection.readTimeout = 5000
            connection.instanceFollowRedirects = false
            try {
                if (connection.responseCode !in 200..299) return@withContext null
                val body = connection.inputStream.bufferedReader().use { reader ->
                    val buffer = CharArray(8192)
                    val out = StringBuilder()
                    while (out.length < 262144) {
                        val read = reader.read(buffer)
                        if (read < 0) break
                        out.append(buffer, 0, read)
                    }
                    out.toString()
                }
                val title = if (youtube) org.json.JSONObject(body).optString("title")
                else {
                    val match = Regex("""<meta[^>]+property=["']og:description["'][^>]+content=["']([^"']+)["']""",
                        RegexOption.IGNORE_CASE).find(body)?.groupValues?.get(1)
                    match?.let { android.text.Html.fromHtml(it, android.text.Html.FROM_HTML_MODE_LEGACY).toString() }.orEmpty()
                }
                title.trim().take(100).takeIf { it.isNotBlank() }
            } finally { connection.disconnect() }
        } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
        catch (_: Exception) { null }
    }

    fun linkedVideo(subject: String, document: String, page: Int, name: String, link: String): PdfPageAnnotation {
        require(embedUrl(link) != null && name.isNotBlank() && page > 0)
        return PdfPageAnnotation(subjectId = subject, pdfFileId = document, pageNumber = page,
            noteTitle = READER_MEDIA_MARKER, anchoredText = link.trim(), textOverlay = name.trim().take(100))
    }

    fun kind(annotation: PdfPageAnnotation): ReaderMediaKind? {
        if (!annotation.isReaderMedia || !safeName.matches(annotation.anchoredText)) return null
        return if (annotation.anchoredText.endsWith(".m4a")) ReaderMediaKind.AUDIO else ReaderMediaKind.VIDEO
    }

    fun resolve(context: Context, annotation: PdfPageAnnotation): File? {
        if (kind(annotation) == null || !safeId.matches(annotation.pdfFileId)) return null
        val root = File(context.filesDir, "attachments/reader_media/${annotation.pdfFileId}").canonicalFile
        val file = File(root, annotation.anchoredText).canonicalFile
        return file.takeIf { it.parentFile == root && it.isFile && it.length() in 1..MAX_VIDEO_BYTES }
    }

    suspend fun importVideo(context: Context, documentId: String, uri: Uri): File = withContext(Dispatchers.IO) {
        val mime = context.contentResolver.getType(uri).orEmpty()
        require(mime.startsWith("video/")) { "Not a video" }
        val ext = when (mime) {
            "video/webm" -> "webm"
            "video/3gpp" -> "3gp"
            "video/x-matroska" -> "mkv"
            "video/quicktime" -> "mov"
            else -> "mp4"
        }
        val target = allocate(context, documentId, ext)
        val temp = File(target.parentFile, target.name + ".tmp")
        try {
            val input = requireNotNull(context.contentResolver.openInputStream(uri))
            input.use { source ->
                temp.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var count = 0L
                    while (true) {
                        kotlinx.coroutines.currentCoroutineContext().ensureActive()
                        val read = source.read(buffer)
                        if (read < 0) break
                        if (read == 0) continue
                        count += read
                        require(count <= MAX_VIDEO_BYTES) { "Video too large" }
                        output.write(buffer, 0, read)
                    }
                    require(count > 0)
                }
            }
            // Validate that a video track is present before advertising the attachment.
            val retriever = android.media.MediaMetadataRetriever()
            try {
                retriever.setDataSource(temp.absolutePath)
                require(retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes")
            } finally { retriever.release() }
            check(temp.renameTo(target))
            target
        } finally { temp.delete() }
    }
}
