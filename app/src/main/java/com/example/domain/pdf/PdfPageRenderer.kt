package com.example.domain.pdf

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

sealed interface PdfValidationResult {
    data class Valid(val pageCount: Int) : PdfValidationResult
    data object PasswordProtected : PdfValidationResult
    data class Corrupted(val reason: String) : PdfValidationResult
}

class PdfPageRenderer {
    private val renderMutex = Mutex()

    suspend fun validatePdf(file: File): PdfValidationResult = withContext(Dispatchers.IO) {
        if (!file.exists() || file.length() < 16L) {
            return@withContext PdfValidationResult.Corrupted("File does not exist or is empty.")
        }
        renderMutex.withLock {
            var pfd: ParcelFileDescriptor? = null
            var renderer: PdfRenderer? = null
            try {
                pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                renderer = PdfRenderer(pfd)
                val count = renderer.pageCount
                if (count <= 0) {
                    PdfValidationResult.Corrupted("PDF contains zero pages.")
                } else {
                    PdfValidationResult.Valid(count)
                }
            } catch (_: SecurityException) {
                PdfValidationResult.PasswordProtected
            } catch (e: IOException) {
                PdfValidationResult.Corrupted(e.localizedMessage ?: "Invalid or corrupted PDF format.")
            } catch (e: Exception) {
                PdfValidationResult.Corrupted(e.localizedMessage ?: "Failed to inspect PDF.")
            } finally {
                runCatching { renderer?.close() }
                runCatching { pfd?.close() }
            }
        }
    }

    suspend fun renderPageBitmap(
        file: File,
        pageIndexZeroBased: Int,
        targetWidthPx: Int = 1280
    ): Bitmap? = withContext(Dispatchers.IO) {
        if (!file.exists()) return@withContext null
        renderMutex.withLock {
            var pfd: ParcelFileDescriptor? = null
            var renderer: PdfRenderer? = null
            try {
                pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                renderer = PdfRenderer(pfd)
                if (pageIndexZeroBased !in 0 until renderer.pageCount) return@withLock null

                renderer.openPage(pageIndexZeroBased).use { page ->
                    val rawW = page.width.coerceAtLeast(1).toFloat()
                    val rawH = page.height.coerceAtLeast(1).toFloat()
                    val aspect = rawH / rawW

                    var width = targetWidthPx.coerceIn(480, 2048)
                    var height = (width * aspect).toInt().coerceAtLeast(320)
                    if (height > 3200) {
                        val clampScale = 3200f / height.toFloat()
                        height = 3200
                        width = (width * clampScale).toInt().coerceAtLeast(320)
                    }

                    val bitmap = try {
                        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    } catch (_: OutOfMemoryError) {
                        val halfW = (width / 2).coerceAtLeast(360)
                        val halfH = (height / 2).coerceAtLeast(240)
                        Bitmap.createBitmap(halfW, halfH, Bitmap.Config.ARGB_8888)
                    }
                    val canvas = Canvas(bitmap)
                    canvas.drawColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                }
            } catch (_: Exception) {
                null
            } finally {
                runCatching { renderer?.close() }
                runCatching { pfd?.close() }
            }
        }
    }
}
