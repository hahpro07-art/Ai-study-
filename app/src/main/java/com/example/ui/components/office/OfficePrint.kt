package com.example.ui.components.office

import android.graphics.Paint
import android.graphics.Path
import android.graphics.pdf.PdfDocument
import android.view.View.MeasureSpec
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
            val web = WebView(context)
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
                val w = maxOf(width.toFloat(), bounds.getInt(0) * ratio)
                val h = maxOf(height.toFloat(), bounds.getInt(1) * ratio)
                web.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(ceil(h).toInt(), MeasureSpec.EXACTLY))
                web.layout(0, 0, width, ceil(h).toInt())
                val offsets = bounds.getJSONArray(3)
                val cuts = mutableListOf(0f)
                for (i in 1 until offsets.length()) {
                    val y = offsets.getDouble(i).toFloat() * ratio
                    if (y > cuts.last() && y < h) cuts.add(y)
                }
                cuts.add(h)
                val notes = ink.filter { it.pageNumber == index + 1 }
                val paint = Paint(Paint.ANTI_ALIAS_FLAG)
                val path = Path()
                for ((start, end) in cuts.zipWithNext()) {
                    val count = ceil((end - start) / (w * 1.6f)).toInt().coerceAtLeast(1)
                    val span = (end - start) / count
                    val scale = 792f / w
                    repeat(count) { part ->
                        yield()
                        val info = PdfDocument.PageInfo.Builder(792, ceil(span * scale).toInt().coerceAtLeast(1), ++page).create()
                        val sheet = pdf.startPage(info)
                        try {
                            val canvas = sheet.canvas
                            canvas.scale(scale, scale)
                            canvas.translate(0f, -start - span * part)
                            web.draw(canvas)
                            for (note in notes) drawAnnotationToAndroidCanvas(canvas, note, w, h, paint, path)
                        } finally { pdf.finishPage(sheet) }
                    }
                }
            } finally { web.destroy() }
        }
        check(page > 0)
        withContext(Dispatchers.IO) { destination.outputStream().use { pdf.writeTo(it) } }
        return destination
    } catch (failure: Throwable) {
        destination.delete()
        throw failure
    } finally { pdf.close() }
}
