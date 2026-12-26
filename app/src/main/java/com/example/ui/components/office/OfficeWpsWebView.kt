package com.example.ui.components.office

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.input.pointer.*
import androidx.compose.runtime.DisposableEffect
import kotlin.math.roundToInt
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import java.io.ByteArrayInputStream

internal fun isRobolectricRuntime(): Boolean =
    Build.FINGERPRINT.equals("robolectric", ignoreCase = true)

internal class OfficeWpsJsBridge(
    private val onCellSelectedCallback: (Int, Int) -> Unit,
    private val onSearchResultsCallback: (Int, Int) -> Unit
) {
    @JavascriptInterface
    fun onCellSelected(row: Int, col: Int) {
        onCellSelectedCallback(row, col)
    }

    @JavascriptInterface
    fun onSearchResults(total: Int, currentOneBased: Int) {
        onSearchResultsCallback(total, currentOneBased)
    }
}

/**
 * Sandboxed air-gapped Chromium WebView surface used as the default WPS-Office-grade
 * layout engine for DOCX, PPTX, and XLSX documents.
 * Supports pinch-to-zoom, pan, in-document JS search highlighting, outline/slide jump,
 * Excel cell tap callbacks, and safe external hyperlink dispatch.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun OfficeWpsWebView(
    htmlContent: String,
    htmlKey: String,
    jsCommand: String? = null,
    jsCommandNonce: Long = 0L,
    onCellSelected: (row: Int, col: Int) -> Unit = { _, _ -> },
    onSearchResults: (total: Int, currentOneBased: Int) -> Unit = { _, _ -> },
    printSheets: List<() -> String>? = null,
    testTagName: String = "office_wps_webview",
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val latestCellSelected by rememberUpdatedState(onCellSelected)
    val latestSearchResults by rememberUpdatedState(onSearchResults)
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var lastLoadedKey by remember { mutableStateOf<String?>(null) }

    val mainHandler = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    val jsBridge = remember(mainHandler) {
        OfficeWpsJsBridge(
            onCellSelectedCallback = { r, c ->
                mainHandler.post {
                    latestCellSelected(r, c)
                }
            },
            onSearchResultsCallback = { total, cur ->
                mainHandler.post {
                    latestSearchResults(total, cur)
                }
            }
        )
    }

    var isPageLoaded by remember { mutableStateOf(false) }
    val latestJsCommand by rememberUpdatedState(jsCommand)

    LaunchedEffect(jsCommandNonce, jsCommand, webViewRef, isPageLoaded) {
        val wv = webViewRef
        val cmd = jsCommand
        if (wv != null && isPageLoaded && !cmd.isNullOrBlank()) {
            wv.evaluateJavascript(cmd, null)
        }
    }

    val ink = LocalOfficeInk.current
    var bounds by remember(htmlKey) { mutableStateOf<OfficeViewport?>(null) }
    var generation by remember { mutableStateOf(0) }
    val output = LocalOfficeOutput.current
    val writing = LocalOfficeWriting.current
    val penOnly = LocalOfficePenOnly.current
    DisposableEffect(output, htmlKey, isPageLoaded, webViewRef) {
        val web = webViewRef
        if (web != null && isPageLoaded) {
            output?.source = OfficeSource(web, printSheets ?: listOf({ htmlContent }))
        }
        onDispose { if (output?.source?.view === web) output?.source = null }
    }
    val pan = if (writing) Modifier.pointerInput(webViewRef, penOnly) {
        awaitEachGesture {
            var navigating = false
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val down = event.changes.filter { it.pressed }
                val touches = down.all { it.type == PointerType.Touch }
                if (touches && down.size >= (if (penOnly) 1 else 2)) {
                    navigating = true
                    val delta = event.calculatePan()
                    webViewRef?.scrollBy((-delta.x).roundToInt(), (-delta.y).roundToInt())
                    val zoom = event.calculateZoom()
                    if (zoom.isFinite() && kotlin.math.abs(zoom - 1f) > .005f)
                        webViewRef?.zoomBy(zoom.coerceIn(.75f, 1.33f))
                }
                if (touches && navigating) event.changes.forEach { it.consume() }
            } while (event.changes.any { it.pressed })
        }
    } else Modifier
    androidx.compose.foundation.layout.Box(modifier.then(pan)) {
        androidx.compose.runtime.key(generation) {
            AndroidView(
                factory = { ctx ->
                    DocumentWebView(ctx) { next -> bounds = next }.apply {
                        settings.apply {
                            javaScriptEnabled = true
                            javaScriptCanOpenWindowsAutomatically = false
                            domStorageEnabled = false
                            allowFileAccess = false
                            allowContentAccess = false
                            @Suppress("DEPRECATION")
                            allowFileAccessFromFileURLs = false
                            @Suppress("DEPRECATION")
                            allowUniversalAccessFromFileURLs = false
                            builtInZoomControls = true
                            displayZoomControls = false
                            useWideViewPort = true
                            loadWithOverviewMode = true
                            setSupportZoom(true)
                            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            cacheMode = WebSettings.LOAD_NO_CACHE
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                safeBrowsingEnabled = true
                            }
                        }
                        overScrollMode = android.view.View.OVER_SCROLL_NEVER
                        isHorizontalScrollBarEnabled = true
                        isVerticalScrollBarEnabled = true
                        addJavascriptInterface(jsBridge, "OfficeBridge")
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                isPageLoaded = true
                                val pendingCmd = latestJsCommand
                                if (view != null && !pendingCmd.isNullOrBlank()) {
                                    view.evaluateJavascript(pendingCmd, null)
                                }
                            }

                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                val url = request?.url?.toString().orEmpty()
                                val scheme = request?.url?.scheme?.lowercase().orEmpty()
                                if (scheme in setOf("http", "https", "mailto")) {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                        )
                                    }.onFailure { err ->
                                        com.example.core.AppLogger.w("OfficeWpsWebView", "Failed to open external link", err)
                                    }
                                }
                                return true
                            }

                            override fun shouldInterceptRequest(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): WebResourceResponse? {
                                val scheme = request?.url?.scheme?.lowercase().orEmpty()
                                return if (scheme == "http" || scheme == "https") {
                                    WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                                } else {
                                    null
                                }
                            }

                            override fun onRenderProcessGone(
                                view: WebView?,
                                detail: android.webkit.RenderProcessGoneDetail?
                            ): Boolean {
                                com.example.core.AppLogger.w("OfficeWpsWebView", "WebView renderer process exited; preventing crash")
                                isPageLoaded = false
                                if (view === webViewRef) {
                                    webViewRef = null
                                    generation++
                                }
                                return true
                            }
                        }
                        isPageLoaded = false
                        loadDataWithBaseURL("https://offline.scholarai.local/", htmlContent, "text/html", "utf-8", null)
                        lastLoadedKey = htmlKey
                        webViewRef = this
                    }
                },
                update = { wv ->
                    if (lastLoadedKey != htmlKey) {
                        isPageLoaded = false
                        bounds = null
                        wv.loadDataWithBaseURL("https://offline.scholarai.local/", htmlContent, "text/html", "utf-8", null)
                        lastLoadedKey = htmlKey
                    }
                },
                onRelease = { view ->
                    if (webViewRef === view) webViewRef = null
                    view.removeJavascriptInterface("OfficeBridge")
                    view.destroy()
                },
                modifier = Modifier.fillMaxSize().testTag(testTagName)
            )
        }
        if (isPageLoaded && ink != null) bounds?.let { ink(it) }
    }
}

internal data class OfficeViewport(val left: Float, val top: Float, val width: Float, val height: Float)
internal val LocalOfficeInk = androidx.compose.runtime.compositionLocalOf<(@Composable (OfficeViewport) -> Unit)?> { null }
internal val LocalOfficeOptions = androidx.compose.runtime.compositionLocalOf<androidx.compose.runtime.MutableState<Boolean>?> { null }
internal val LocalOfficeWriting = androidx.compose.runtime.compositionLocalOf { false }

internal class DocumentWebView(
    context: android.content.Context, private val report: (OfficeViewport) -> Unit
) : WebView(context) {
    private var previous: OfficeViewport? = null

    override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
        super.onScrollChanged(l, t, oldl, oldt)
        publishBounds()
    }

    fun currentBounds(): OfficeViewport = OfficeViewport(-scrollX.toFloat(), -scrollY.toFloat(),
        maxOf(width, computeHorizontalScrollRange()).toFloat(),
        maxOf(height, computeVerticalScrollRange()).toFloat())

    private fun publishBounds() {
        val next = currentBounds()
        if (next != previous && next.width > 0 && next.height > 0) {
            previous = next
            report(next)
        }
    }

    override fun onDraw(canvas: android.graphics.Canvas) {
        super.onDraw(canvas)
        publishBounds()
    }
}
