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
import android.webkit.WebViewClient
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import java.io.ByteArrayInputStream
import kotlin.math.abs
import kotlin.math.roundToInt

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

private fun WebView.attachOfficeBridge(bridge: OfficeWpsJsBridge) {
    addJavascriptInterface(bridge, "OfficeBridge")
}

/**
 * Scroll/size state read inside GPU graphicsLayer & draw phases so ink annotations
 * track WebView scrolling synchronously without recomposing or lagging behind text.
 */
@Stable
internal class OfficeViewportState {
    var leftPx by mutableFloatStateOf(0f)
    var topPx by mutableFloatStateOf(0f)
    var widthPx by mutableFloatStateOf(0f)
    var heightPx by mutableFloatStateOf(0f)
    var hasBounds by mutableStateOf(false)

    fun update(next: OfficeViewport) {
        if (next.width <= 0f || next.height <= 0f) return
        if (leftPx != next.left) leftPx = next.left
        if (topPx != next.top) topPx = next.top
        if (widthPx != next.width) widthPx = next.width
        if (heightPx != next.height) heightPx = next.height
        if (!hasBounds) hasBounds = true
    }

    fun reset() {
        leftPx = 0f
        topPx = 0f
        widthPx = 0f
        heightPx = 0f
        hasBounds = false
    }

    fun snapshot(): OfficeViewport = OfficeViewport(leftPx, topPx, widthPx, heightPx)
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
    var webViewRef by remember(htmlKey) { mutableStateOf<WebView?>(null) }
    var lastLoadedKey by remember(htmlKey) { mutableStateOf<String?>(null) }

    val mainHandler = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    val jsBridge: OfficeWpsJsBridge = remember(mainHandler) {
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

    var isPageLoaded by remember(htmlKey) { mutableStateOf(false) }
    val latestJsCommand by rememberUpdatedState(jsCommand)

    LaunchedEffect(jsCommandNonce, jsCommand, webViewRef, isPageLoaded) {
        val wv = webViewRef
        val cmd = jsCommand
        if (wv != null && isPageLoaded && !cmd.isNullOrBlank()) {
            wv.evaluateJavascript(cmd, null)
        }
    }

    val ink = LocalOfficeInk.current
    val viewportState = remember(htmlKey) { OfficeViewportState() }
    var generation by remember(htmlKey) { mutableIntStateOf(0) }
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
                    if (zoom.isFinite() && abs(zoom - 1f) > .005f)
                        webViewRef?.zoomBy(zoom.coerceIn(.75f, 1.33f))
                }
                if (touches && navigating) event.changes.forEach { it.consume() }
            } while (event.changes.any { it.pressed })
        }
    } else Modifier
    Box(modifier.then(pan)) {
        key(htmlKey, generation) {
            AndroidView(
                factory = { ctx ->
                    DocumentWebView(ctx) { next -> viewportState.update(next) }.apply {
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
                        attachOfficeBridge(jsBridge)
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                isPageLoaded = true
                                (view as? DocumentWebView)?.let { dwv ->
                                    dwv.post { dwv.publishBoundsNow() }
                                    dwv.postDelayed({ dwv.publishBoundsNow() }, 180L)
                                }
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
                                viewportState.reset()
                                if (view === webViewRef) {
                                    webViewRef = null
                                    generation++
                                }
                                return true
                            }
                        }
                        isPageLoaded = false
                        viewportState.reset()
                        loadDataWithBaseURL("https://offline.scholarai.local/", htmlContent, "text/html", "utf-8", null)
                        lastLoadedKey = htmlKey
                        webViewRef = this
                    }
                },
                update = { wv ->
                    if (lastLoadedKey != htmlKey) {
                        isPageLoaded = false
                        viewportState.reset()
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
        if (isPageLoaded && ink != null && viewportState.hasBounds) {
            androidx.compose.runtime.CompositionLocalProvider(
                LocalOfficeViewportState provides viewportState
            ) {
                ink(OfficeViewport(0f, 0f, viewportState.widthPx, viewportState.heightPx))
            }
        }
    }
}

internal data class OfficeViewport(val left: Float, val top: Float, val width: Float, val height: Float)
internal val LocalOfficeViewportState = compositionLocalOf<OfficeViewportState?> { null }
internal val LocalOfficeInk = compositionLocalOf<(@Composable (OfficeViewport) -> Unit)?> { null }
internal val LocalOfficeOptions = compositionLocalOf<androidx.compose.runtime.MutableState<Boolean>?> { null }
internal val LocalOfficeWriting = compositionLocalOf { false }

internal class DocumentWebView(
    context: android.content.Context,
    private val report: (OfficeViewport) -> Unit
) : WebView(context) {
    private var previous: OfficeViewport? = null

    override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
        super.onScrollChanged(l, t, oldl, oldt)
        publishBoundsNow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) {
            post { publishBoundsNow() }
        }
    }

    fun currentBounds(): OfficeViewport {
        val contentW = maxOf(width, computeHorizontalScrollRange()).toFloat()
        val contentH = maxOf(height, computeVerticalScrollRange()).toFloat()
        val maxScrollX = (contentW - width).coerceAtLeast(0f)
        val maxScrollY = (contentH - height).coerceAtLeast(0f)
        val clampedScrollX = scrollX.toFloat().coerceIn(0f, maxScrollX)
        val clampedScrollY = scrollY.toFloat().coerceIn(0f, maxScrollY)
        return OfficeViewport(-clampedScrollX, -clampedScrollY, contentW, contentH)
    }

    fun publishBoundsNow() {
        if (width <= 0 || height <= 0) return
        val next = currentBounds()
        if (next != previous && next.width > 0 && next.height > 0) {
            previous = next
            report(next)
        }
    }
}
