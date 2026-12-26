package com.example.domain.pdf

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipFile

/** Extract actual embedded images without taking a giant screenshot or blocking the UI. */
internal object DocumentImageExport {
    private const val MAX_IMAGES = 30
    private const val MAX_BYTES = 30L * 1024 * 1024
    private val extensions = setOf("png", "jpg", "jpeg", "gif", "webp", "bmp", "tif", "tiff")

    suspend fun extract(context: Context, file: File, format: String, page: Int): List<File> =
        withContext(Dispatchers.IO) {
            val root = File(context.cacheDir, "incoming_docs").apply { mkdirs() }
            val out = File(root, "pictures-" + java.util.UUID.randomUUID()).apply { mkdirs() }
            val results = mutableListOf<File>()
            var bytes = 0L
            try {
                if (format.equals("PDF", true)) {
                    PDDocument.load(file).use { doc ->
                        if (page !in 1..doc.numberOfPages) return@use
                        val visited = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Any, Boolean>())
                        suspend fun walk(resources: PDResources?, depth: Int) {
                            if (resources == null || depth > 6 || !visited.add(resources.cosObject)) return
                            for (name in resources.xObjectNames) {
                                currentCoroutineContext().ensureActive()
                                if (results.size >= MAX_IMAGES || bytes >= MAX_BYTES) break
                                when (val image = resources.getXObject(name)) {
                                    is PDFormXObject -> walk(image.resources, depth + 1)
                                    is PDImageXObject -> {
                                        if (image.width.toLong() * image.height > 12_000_000L ||
                                            !visited.add(image.cosObject)) continue
                                        val bitmap = image.image ?: continue
                                        try {
                                            val target = File(out, "page-" + page + "-image-" + (results.size + 1) + ".png")
                                            target.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                                            if (bytes + target.length() <= MAX_BYTES && target.length() > 0L) {
                                                bytes += target.length()
                                                results.add(target)
                                            } else target.delete()
                                        } finally { bitmap.recycle() }
                                    }
                                }
                            }
                        }
                        walk(doc.getPage(page - 1).resources, 0)
                    }
                } else {
                    ZipFile(file).use { zip ->
                        val entries = zip.entries()
                        while (entries.hasMoreElements() && results.size < MAX_IMAGES && bytes < MAX_BYTES) {
                            currentCoroutineContext().ensureActive()
                            val entry = entries.nextElement()
                            val ext = entry.name.substringAfterLast('.').lowercase()
                            if (entry.isDirectory || !entry.name.contains("/media/") || ext !in extensions ||
                                entry.size !in 1..(MAX_BYTES - bytes)) continue
                            val target = File(out, "image-" + (results.size + 1) + "." + ext)
                            zip.getInputStream(entry).use { source ->
                                target.outputStream().use { sink ->
                                    val buffer = ByteArray(16384)
                                    var total = 0L
                                    while (true) {
                                        currentCoroutineContext().ensureActive()
                                        val count = source.read(buffer)
                                        if (count < 0) break
                                        total += count
                                        check(total <= MAX_BYTES - bytes) { "Embedded image too large" }
                                        sink.write(buffer, 0, count)
                                    }
                                }
                            }
                            bytes += target.length()
                            results.add(target)
                        }
                    }
                }
                if (results.isEmpty()) out.deleteRecursively()
                results
            } catch (failure: Throwable) {
                out.deleteRecursively()
                throw failure
            }
        }

    fun share(context: Context, images: List<File>): Boolean {
        if (images.isEmpty()) return false
        return runCatching {
            val uris = ArrayList<Uri>(images.map {
                FileProvider.getUriForFile(context, context.packageName + ".fileprovider", it)
            })
            val send = Intent(if (uris.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).apply {
                type = "image/*"
                if (uris.size == 1) putExtra(Intent.EXTRA_STREAM, uris[0])
                else putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
    }
}
