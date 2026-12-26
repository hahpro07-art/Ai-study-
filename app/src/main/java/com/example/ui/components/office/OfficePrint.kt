package com.example.ui.components.office

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.pdf.PdfDocument
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.widget.FrameLayout
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.compositionLocalOf
import com.example.domain.pdf.PdfPageAnnotation
import com.example.ui.components.drawAnnotationToAndroidCanvas
import java.io.File
import kotlin.coroutines.resume
import kotlin.math.ceil
import kotlinx.coroutines.*
import org.json.JSONArray

internal val LocalOfficeNight = compositionLocalOf<Boolean?> { null }
internal val LocalOfficePenOnly = compositionLocalOf { false }
internal val LocalOfficeOutput = compositionLocalOf<OfficeOutput?> { null }
internal class OfficeOutput {
    var source: OfficeSource? = null
    var busy = false
}

internal data class OfficeSource(val view: WebView, val sheets: List<() -> String>)

internal fun OfficeSource.captureVisiblePage(ink: List<PdfPageAnnotation>, page: Int, spreadsheet: Boolean): Bitmap {
    val w = view.width.coerceAtLeast(1)
    val h = view.height.coerceAtLeast(1)
    val scale = minOf(1f, 2000f / maxOf(w, h))
    val bitmap = Bitmap.createBitmap((w * scale).toInt().coerceAtLeast(1),
        (h * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.scale(scale, scale)
    canvas.drawColor(android.graphics.Color.WHITE)
    view.draw(canvas)
    val viewport = (view as? DocumentWebView)?.currentBounds()
    if (viewport != null) {
        canvas.translate(viewport.left, viewport.top)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val path = Path()
        ink.filter { it.pageNumber == if (spreadsheet) page else 1 }.forEach {
            drawAnnotationToAndroidCanvas(canvas, it, viewport.width, viewport.height, paint, path)
        }
    }
    return bitmap
}

// Use the same HTML and normalized ink coordinates as the reader. A separate software
// WebView keeps pagination independent of the user's scroll position and zoom.
internal suspend fun OfficeSource.renderPdf(ink: List<PdfPageAnnotation>): File {
    val width = view.width.coerceAtLeast(1)
    val height = view.height.coerceAtLeast(1)
    val context = view.context
    val destination = File.createTempFile("print-", ".pdf", File(context.cacheDir, "incoming_docs").apply { mkdirs() })
    val pdf = PdfDocument()
    var page = 0
    try {
        sheets.forEachIndexed { index, build ->
            val html = withContext(Dispatchers.Default) { build() }
            val web = DocumentWebView(context) {}
            val activity = generateSequence(context) { (it as? android.content.ContextWrapper)?.baseContext }
                .filterIsInstance<android.app.Activity>().firstOrNull()
            val host = activity?.window?.decorView as? ViewGroup
            // WebView's renderer requires an attached view to reliably complete layout and rasterization.
            val container = FrameLayout(context).apply {
                alpha = 0f
                importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                addView(web, FrameLayout.LayoutParams(width, height))
            }
            host?.addView(container, 0, ViewGroup.LayoutParams(width, height))
            try {
                web.settings.apply {
                    javaScriptEnabled = true
                    blockNetworkLoads = true
                    allowFileAccess = false
                    allowContentAccess = false
                    useWideViewPort = true
                    loadWithOverviewMode = true
                }
                web.setLayerType(android.view.View.LAYER_TYPE_SOFTWARE, null)
                web.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
                web.layout(0, 0, width, height)
                val bounds = withTimeout(30000L) {
                    suspendCancellableCoroutine<JSONArray> { pending ->
                        web.webViewClient = object : WebViewClient() {
                            override fun onPageFinished(v: WebView, url: String?) {
                                if (!pending.isActive) return
                                v.evaluateJavascript("""(function(){
                                    var root=document.documentElement;
                                    return [root.scrollWidth,root.scrollHeight,window.devicePixelRatio,
                                        Array.from(document.querySelectorAll('.wps-page,.wps-slide-wrap'),
                                            function(e){return e.getBoundingClientRect().top;})];
                                })()""") { result ->
                                    if (pending.isActive) pending.resume(runCatching { JSONArray(result) }.getOrDefault(JSONArray()))
                                }
                            }
                        }
                        web.loadDataWithBaseURL("https://offline.scholarai.local/", html, "text/html", "utf-8", null)
                    }
                }
                val ratio = bounds.getDouble(2).toFloat()
                val geometry = web.currentBounds()
                val w = geometry.width
                val h = geometry.height
                val notes = ink.filter { it.pageNumber == index + 1 }
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                val path = Path()
                val tileWidth = width.coerceAtMost(2048)
                val tileHeight = height.coerceAtMost(2048)
                val tile = Bitmap.createBitmap(tileWidth, tileHeight, Bitmap.Config.ARGB_8888)
                try {
                    val cols = ceil(w / tileWidth).toInt().coerceAtLeast(1)
                    val rows = ceil(h / tileHeight).toInt().coerceAtLeast(1)
                    require(cols.toLong() * rows <= 1200L) { "Document too large to export at this zoom" }
                    for (row in 0 until rows) {
                        for (col in 0 until cols) {
                            val x = col * tileWidth
                            val y = row * tileHeight
                            val outW = minOf(tileWidth, ceil(w).toInt() - x).coerceAtLeast(1)
                            val outH = minOf(tileHeight, ceil(h).toInt() - y).coerceAtLeast(1)
                            web.scrollTo(x, y)
                            delay(48)
                            tile.eraseColor(android.graphics.Color.WHITE)
                            val tileCanvas = Canvas(tile)
                            tileCanvas.translate((web.scrollX - x).toFloat(), (web.scrollY - y).toFloat())
                            web.draw(tileCanvas)
                            val scale = 792f / outW
                            val sheet = pdf.startPage(PdfDocument.PageInfo.Builder(
                                792, ceil(outH * scale).toInt().coerceAtLeast(1), ++page).create())
                            try {
                                val canvas = sheet.canvas
                                canvas.scale(scale, scale)
                                canvas.drawBitmap(tile, Rect(0, 0, outW, outH), Rect(0, 0, outW, outH), paint)
                                canvas.translate(-x.toFloat(), -y.toFloat())
                                for (note in notes) drawAnnotationToAndroidCanvas(canvas, note, w, h, paint, path)
                            } finally { pdf.finishPage(sheet) }
                            yield()
                        }
                    }
                } finally { tile.recycle() }
            } finally { host?.removeView(container); container.removeView(web); web.destroy() }
        }
        check(page > 0)
        withContext(Dispatchers.IO) { destination.outputStream().use { pdf.writeTo(it) } }
        return destination
    } catch (failure: Throwable) {
        destination.delete()
        throw failure
    } finally { pdf.close() }
}
